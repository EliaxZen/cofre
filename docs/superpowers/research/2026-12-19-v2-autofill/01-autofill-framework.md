# 01 - Android Autofill Framework para o Cofre v2

Data: 19/12/2026. Escopo: Cofre (Kotlin/Compose, so local, sem INTERNET, minSdk 30, targetSdk 37, compileSdk 37.1), aparelho principal POCO X7 Pro (HyperOS).

Convencao: cada fato traz a URL da fonte. Itens sem confirmacao em fonte primaria nesta pesquisa estao marcados **INCERTO** (ou "de memoria, nao reconfirmado") e devem ser validados no aparelho antes de virarem decisao.

Fontes primarias principais (todas developer.android.com):
- Guia: https://developer.android.com/identity/autofill/autofill-services
- Guia (apps cliente / testes): https://developer.android.com/identity/autofill/autofill-optimize
- Inline/teclado: https://developer.android.com/guide/topics/text/ime-autofill
- AutofillService: https://developer.android.com/reference/android/service/autofill/AutofillService
- FillResponse.Builder: https://developer.android.com/reference/android/service/autofill/FillResponse.Builder
- Dataset.Builder: https://developer.android.com/reference/android/service/autofill/Dataset.Builder
- SaveInfo.Builder: https://developer.android.com/reference/android/service/autofill/SaveInfo.Builder
- SaveInfo: https://developer.android.com/reference/kotlin/android/service/autofill/SaveInfo
- FillRequest: https://developer.android.com/reference/android/service/autofill/FillRequest
- ViewNode: https://developer.android.com/reference/android/app/assist/AssistStructure.ViewNode
- Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE: https://developer.android.com/reference/android/provider/Settings#ACTION_REQUEST_SET_AUTOFILL_SERVICE
- Blog Chrome 3P: https://android-developers.googleblog.com/2024/10/chrome-3p-autofill-services.html e https://android-developers.googleblog.com/2025/02/chrome-3p-autofill-services-update.html
- Behavior changes: https://developer.android.com/about/versions/15/behavior-changes-all , .../16/behavior-changes-all , .../17/behavior-changes-all

---

## 1. Declaracao do servico (manifesto e XML)

Fonte: https://developer.android.com/identity/autofill/autofill-services

O `<service>` precisa de: `android:name` (subclasse de `AutofillService`), `android:permission="android.permission.BIND_AUTOFILL_SERVICE"`, `<intent-filter>` com a action `android.service.autofill.AutofillService` e `<meta-data android:name="android.autofill">` apontando para um XML (constantes `SERVICE_INTERFACE = "android.service.autofill.AutofillService"` e `SERVICE_META_DATA = "android.autofill"`: https://developer.android.com/reference/android/service/autofill/AutofillService).

```xml
<service
    android:name=".autofill.CofreAutofillService"
    android:label="@string/app_name"
    android:exported="true"
    android:permission="android.permission.BIND_AUTOFILL_SERVICE">
    <intent-filter>
        <action android:name="android.service.autofill.AutofillService" />
    </intent-filter>
    <meta-data
        android:name="android.autofill"
        android:resource="@xml/autofill_service_config" />
</service>
```

`exported="true"` e necessario por ter intent-filter em targetSdk >= 31 (regra geral de manifesto; a permissao BIND_AUTOFILL_SERVICE e de assinatura do sistema, entao so o sistema consegue ligar). Nota: a pagina de autofill-services nao mostra `exported`; isso e regra geral do Android 12+ (INCERTO quanto a citar fonte especifica nesta pesquisa).

```xml
<!-- res/xml/autofill_service_config.xml -->
<autofill-service
    xmlns:android="http://schemas.android.com/apk/res/android"
    android:settingsActivity="com.exemplo.cofre.SettingsActivity"
    android:supportsInlineSuggestions="true" />
```

- `settingsActivity`: activity de configuracao aberta pela tela de Configuracoes do sistema (exemplo no guia acima).
- `supportsInlineSuggestions="true"`: obrigatorio para receber `InlineSuggestionsRequest` (https://developer.android.com/guide/topics/text/ime-autofill e https://developer.android.com/reference/android/service/autofill/FillRequest : "The Autofill Service must set supportsInlineSuggestions in its XML").
- `compatibility-package`: ver secao 9.
- Sem permissao INTERNET: o servico nao exige. `BIND_AUTOFILL_SERVICE` e declarada no `<service>`, nao em `<uses-permission>`.
- Aviso de politica: "Autofill services must not use information for purposes other than providing suggestions" (autofill-services).

## 2. Ciclo de vida, timeouts e CancellationSignal

Fonte: https://developer.android.com/reference/android/service/autofill/AutofillService

Fluxo: usuario foca campo editavel (`notifyViewEntered`) -> sistema cria `ViewStructure` -> faz bind e chama `onConnected()` -> `onFillRequest(FillRequest, CancellationSignal, FillCallback)` -> servico responde por `FillCallback.onSuccess(FillResponse?)` -> `onDisconnected()` e unbind -> UI aparece. Cada chamada faz bind, espera a resposta e desfaz o bind. Chamadas sao stateless; o processo pode ser morto entre elas, entao estado precisa ser guardado pelo servico (clientState, banco).

- O servico DEVE chamar `onSuccess` ou `onFailure` em toda requisicao; senao "the request will eventually time out and be discarded". A pagina nao da o valor do timeout. **INCERTO**: de memoria do AOSP, o `RemoteFillService` usa um timeout de ordem de 5 s para fill (constante `TIMEOUT_REMOTE_REQUEST_MILLIS`); nao confirmado aqui. Projetar para responder em bem menos de 1 s.
- `CancellationSignal`: "The system will use this to notify you that the fill result is no longer needed and you should stop handling this fill request in order to save resources" (mesma pagina). Registrar `setOnCancelListener` e abortar trabalho (ex.: cancelar a coroutine).
- `onSaveRequest` exige chamar `SaveCallback.onSuccess()` ou `onSuccess(IntentSender)` "right away" mesmo que o trabalho real seja adiado.
- `onConnected()`: doc recomenda inicializar la, nao em `onCreate()`.
- `onDisconnected()`: nao fazer chamadas ao `AutofillManager` que exijam ser o servico atual.
- `onBind` e `final` e as chamadas NAO chegam na thread principal (mesma pagina). Logo: nada de acessar UI; usar coroutines proprias.
- API 36: `getFillEventHistory()` foi deprecado; novo `onSessionDestroyed(FillEventHistory)` chamado quando o contexto de autofill termina (mesma pagina).
- API 31: `onSavedDatasetsInfoRequest(SavedDatasetsInfoCallback)` chamado pelas Configuracoes do sistema para mostrar info dos datasets salvos (sem timeout, mas responder em poucos segundos). Util para mostrar "N senhas" na tela de sistema.

Esqueleto Kotlin:

```kotlin
class CofreAutofillService : AutofillService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onFillRequest(req: FillRequest, signal: CancellationSignal, cb: FillCallback) {
        val job = scope.launch {
            try {
                val ctx = req.fillContexts.last()
                val parsed = StructureParser.parse(ctx.structure, req)
                cb.onSuccess(ResponseBuilder.build(this@CofreAutofillService, req, parsed))
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { cb.onFailure("erro") }
        }
        signal.setOnCancelListener { job.cancel() }
    }

    override fun onSaveRequest(req: SaveRequest, cb: SaveCallback) { /* secao 7 */ }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
```

Cuidado (armadilha): se o job for cancelado, nao chame o callback depois de cancelado de forma duplicada; chamar `onSuccess` duas vezes lanca `IllegalStateException` em `SaveCallback` (documentado) e comportamento analogo em `FillCallback` (INCERTO para FillCallback).

## 3. Parse do AssistStructure

Fonte: https://developer.android.com/reference/android/app/assist/AssistStructure.ViewNode e guia autofill-services (exemplo `traverseStructure`).

Percurso: `structure.windowNodeCount` -> `getWindowNodeAt(i).rootViewNode` -> recursao por `getChildAt`. Usar o ULTIMO `FillContext` em `request.fillContexts` para a tela atual (guia). Quando houver varios contextos (FLAG_DELAY_SAVE), cada fill request tem um contexto (doc da `FillRequest.getFillContexts()`: "starting on Android Q, it could also include contexts from requests whose SaveInfo had FLAG_DELAY_SAVE").

Campos uteis de `ViewNode` (API entre parenteses):
- `autofillId` (26), `autofillHints` (26, String[]), `autofillType`/`autofillValue` (26), `autofillOptions`.
- `inputType` (26): bits de `InputType`. Detectar senha por `TYPE_TEXT_VARIATION_PASSWORD`, `TYPE_TEXT_VARIATION_WEB_PASSWORD`, `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD`, `TYPE_NUMBER_VARIATION_PASSWORD`; e-mail por `TYPE_TEXT_VARIATION_EMAIL_ADDRESS` / `WEB_EMAIL_ADDRESS`.
- `idEntry` (23, nome do recurso, ex. "password", "et_email"), `hint` (23, texto de dica), `hintIdEntry` (30), `textIdEntry` (28), `contentDescription`, `className`, `idPackage`.
- `htmlInfo` (26): atributos HTML (`type`, `name`, `id`, `autocomplete`) em WebView/navegadores; o guia diz que apps web tendem a seguir o atributo `autocomplete` do W3C.
- `webDomain` (26) e `webScheme` (28). **Aviso oficial**: "an autofill service cannot trust the value reported by this method without verifying its authenticity" (ver secao 12, seguranca web).
- `isFocused` (23): campo que originou a requisicao; usar para decidir particao e para fluxos manuais.
- `importantForAutofill` (28): AUTO/YES/NO/..._EXCLUDE_DESCENDANTS.
- `maxTextLength` (28), `visibility`, `isEnabled`, `isAssistBlocked`.
- API 37: `getAutofillNoiseInjectedData()` (texto sensivel e removido de `getText()` e vem como payload com ruido). **INCERTO** quanto ao efeito pratico para um gerenciador local; ler `getAutofillValue()` no save (a doc de `onSaveRequest` manda usar `getAutofillValue()`, nao `getText()`).
- `getText()` pode vir mascarado; ver "Compatibility mode" abaixo e a doc de onSaveRequest.

`FillRequest` (https://developer.android.com/reference/android/service/autofill/FillRequest): flags `FLAG_MANUAL_REQUEST` (1, usuario pediu preenchimento explicito, por ex. menu "Preencher automaticamente" ou app que desabilitou autofill), `FLAG_COMPATIBILITY_MODE_REQUEST` (2), `FLAG_SUPPORTS_FILL_DIALOG` (64, deprecated no API 36: sempre suportado). `getHints()` (API 34) vem populado quando a deteccao de campos da plataforma esta ligada; nesse caso o servico deve devolver datasets via `Dataset.Builder.setField(hint, Field)` mesmo sem ter detectado o tipo. `getClientState()`, `getInlineSuggestionsRequest()`, `getDelayedFillIntentSender()` (33, para FLAG_DELAY_FILL).

Dica oficial: dar preferencia a `autofillHints`; se ausentes, heuristica propria (guia). A plataforma nao valida hints; qualquer valor chega.

### Heuristicas para usuario/e-mail e senha (proposta, nao e norma)

Ordem de confianca (a primeira que casar vence):
1. `autofillHints` contendo: `username`, `emailAddress`, `newUsername` (usuario); `password`, `newPassword` (senha) (constantes em https://developer.android.com/reference/androidx/autofill/HintConstants, citado em autofill-optimize). Distinguir `new*` para nao oferecer senha existente em tela de cadastro (oferecer sugestao de gerar senha, fase futura).
2. `htmlInfo`: `autocomplete` com `username`, `email`, `current-password`, `new-password`; senao `type="password"` / `type="email"` / `type="text"` + `name|id` contendo user/login/email.
3. `inputType`: variacoes de senha e de e-mail (acima).
4. `idEntry`, `hint`, `contentDescription`: regex multi-idioma, incluindo pt-BR: `senha|password|pass|pwd`, `usu[aá]rio|login|e-?mail|email|conta|cpf`. Cuidado com falsos positivos ("confirmar senha").
5. Posicao: campo de texto imediatamente antes do campo de senha na ordem da arvore costuma ser o usuario.
Descartar nos invisiveis (`visibility != VISIBLE`), `!isEnabled`, e campos dentro de `isAssistBlocked`.
Cenario sem campo de senha (tela de e-mail apenas): ver secao 8.
Registrar so metadados nos logs de debug; NUNCA logar valores de campos.

## 4. FillResponse, Dataset e apresentacoes

### RemoteViews (legado) vs Presentations API (Android 13+)
Fonte: https://developer.android.com/reference/android/service/autofill/Dataset.Builder e FillResponse.Builder.

- `Dataset.Builder(RemoteViews)` e todos os `setValue(...)` estao deprecated no API 33. Substituto: `Dataset.Builder(Presentations)` / `Dataset.Builder()` + `setField(AutofillId, Field)`. O `Field` agrupa valor (`setValue`), filtro (`setFilter`) e `Presentations` (menu = `setMenuPresentation(RemoteViews)`, inline = `setInlinePresentation`, dialog = `setDialogPresentation`).
- Como o minSdk do Cofre e 30, e a API 33 so existe a partir do Android 13, e preciso um ramo: `if (SDK_INT >= 33) Presentations/Field else RemoteViews/setValue`. Alternativa: continuar com os metodos deprecated (continuam funcionando) e so usar a API nova onde ela agrega (dialog). Recomendacao na secao 14.
- Obs. da doc: "Theme does not work with RemoteViews layout. Avoid hardcoded text color or background color" (Dataset.Builder). Usar estilos `?android:attr/...` e testar em modo claro/escuro.
- A doc exige que, sem presentation no construtor, o dataset nao aparece na UI daquele campo (nota em `setValue(AutofillId, AutofillValue)`).

```kotlin
@RequiresApi(33)
fun datasetApi33(userId: AutofillId, passId: AutofillId, e: Credencial,
                 menu: RemoteViews, inline: InlinePresentation?): Dataset {
    fun field(value: String) = Field.Builder()
        .setValue(AutofillValue.forText(value))
        .setPresentations(
            Presentations.Builder().setMenuPresentation(menu).apply {
                inline?.let { setInlinePresentation(it) }
            }.build()
        ).build()
    return Dataset.Builder()
        .setId(e.id)                       // rastreio; vem de volta em SaveRequest.getDatasetIds()
        .setField(userId, field(e.usuario))
        .setField(passId, field(e.senha))
        .build()
}
```

```kotlin
fun datasetLegado(userId: AutofillId, passId: AutofillId, e: Credencial, menu: RemoteViews) =
    Dataset.Builder(menu)                   // deprecated no 33, mas ok para minSdk 30
        .setId(e.id)
        .setValue(userId, AutofillValue.forText(e.usuario))
        .setValue(passId, AutofillValue.forText(e.senha))
        .build()
```

Filtro: o filtro padrao compara o texto digitado com o valor do dataset. Para campos sensiveis (senha) a doc recomenda `filter = null` (desabilita filtragem) (`setValue(..., Pattern filter...)`). Datasets que exigem autenticacao podem ser filtrados passando um valor texto (API 28+) ou um filtro explicito.

Limite de tamanho: manter no maximo ~20 datasets por resposta (Binder); para mais, paginar com dataset autenticado falso "proximos 10" (https://developer.android.com/reference/android/service/autofill/FillResponse.Builder, `addDataset`; guia: "no more than 20").

### Deteccao de campos pela plataforma (classificacao)
- `FillResponse.Builder.setFieldClassificationIds(ids)` (API 28) para "field classification" (suspeita), e `setDetectedFieldClassifications(Set<FieldClassification>)` (API 34) quando o servico tem certeza do tipo (FillResponse.Builder). Para o Cofre isso e opcional; so ajuda a plataforma a mostrar o dialog certo. **INCERTO** o beneficio pratico.
- Fill dialog (API 33): `setFillDialogTriggerIds`, `setDialogHeader`; dialog aparece quando a activity acabou de abrir e o campo ainda nao tem foco (Dataset docs, secao "FillDialogUI"). No API 36 todas as requisicoes suportam fill dialog por padrao (FillRequest.FLAG_SUPPORTS_FILL_DIALOG deprecated). Header/footer RemoteViews nao funcionam com inline (FillResponse.Builder).

### Regras do FillResponse.Builder.build()
Lanca `IllegalStateException` se nao houver nenhum de: dataset, autenticacao, saveInfo, disableAutofill, clientState ou fieldClassificationIds; e se `setHeader/Footer` forem usados sem dataset (FillResponse.Builder). Ou seja: para "nao tenho nada", chamar `callback.onSuccess(null)` (guia: "it passes null to onSuccess()").

## 5. Autenticacao (cofre bloqueado)

Fontes: https://developer.android.com/identity/autofill/autofill-services (secao "Require user authentication"), FillResponse.Builder e Dataset.Builder.

Dois pontos de autenticacao:
1. Resposta inteira: `FillResponse.Builder.setAuthentication(ids, intentSender, presentation)`. Servico devolve resposta VAZIA marcada como "requer autenticacao" e com uma presentation tipo "Desbloquear Cofre". Ao tocar, o sistema inicia a activity; ao terminar ela devolve `RESULT_OK` com `AutofillManager.EXTRA_AUTHENTICATION_RESULT` = `FillResponse` totalmente populado (ou `null` se nao ha o que preencher). Esse e o caso do Cofre bloqueado.
2. Dataset individual: `Dataset.Builder.setAuthentication(intentSender)`; o resultado e um `Dataset` (substitui e preenche na hora) ou `FillResponse`. Util como segunda barreira (pedir biometria para cada senha) ou para exigir confirmacao em casos de casamento fraco (secao 12). Excecao: se o dataset original tem inline presentation "pinned", ele nao e substituido (Dataset.Builder).

Regras criticas da documentacao:
- O `PendingIntent` NAO pode ser `FLAG_IMMUTABLE`: "the platform needs to fill in the authentication arguments" (FillResponse.Builder e Dataset.Builder). Usar `FLAG_MUTABLE | FLAG_CANCEL_CURRENT` (exemplo oficial usa `FLAG_CANCEL_CURRENT`). Armadilha de lint: o Android Lint reclama de mutable PendingIntent; suprimir de forma localizada com comentario.
- As extras recebidas incluem a estrutura da tela (`AutofillManager.EXTRA_ASSIST_STRUCTURE`) e o `client state` (`EXTRA_CLIENT_STATE`). O guia mostra `intent.getParcelableExtra(EXTRA_ASSIST_STRUCTURE)`; em API 33+ usar a versao tipada `getParcelableExtra(name, Class)`.
- Android 12: "Extras must be non-null on the intent being set... Do not use Activity.setResult(int), instead use setResult(int, Intent) with non-null extras" (FillResponse.Builder, deprecated setAuthentication). Sempre devolver `Intent` com extras (mesmo `Bundle.EMPTY`), inclusive no cancelamento.
- `presentation` e obrigatoria quando ha authentication, e proibida sem ela (IllegalArgumentException por combinacoes em `setAuthentication`).
- A activity de auth roda na pilha da activity sendo preenchida ("as part of your activity's stack"); o app cliente nao pode recriar a view structure em `onStart/onResume` (autofill-optimize), senao quebra o preenchimento apos a auth. Problema do cliente, nao nosso.
- Rotulos nao sensiveis ("Conta do banco") devem ficar sem criptografia para aparecerem no dataset antes da auth; dados sensiveis cifrados (guia). Se rotulo = e-mail, tratar como sensivel.
- A resposta enviada no resultado precisa ser serializavel (Parcelable); nada de segredo em Intent persistente. A senha so existe no `FillResponse` devolvido ao sistema.

Esboco (resposta bloqueada):

```kotlin
val authIntent = Intent(this, AutofillAuthActivity::class.java)
val sender = PendingIntent.getActivity(
    this, requestCode, authIntent,
    PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE   // NUNCA FLAG_IMMUTABLE
).intentSender

val pres = RemoteViews(packageName, R.layout.autofill_unlock).apply {
    setTextViewText(R.id.label, "Desbloquear Cofre")
}
val resp = FillResponse.Builder()
    .setAuthentication(arrayOf(parsed.userId, parsed.passId).filterNotNull().toTypedArray(), sender, pres)
    .setSaveInfo(saveInfo)           // permitido? ver nota abaixo
    .build()
```

Nota: `setSaveInfo` junto com `setAuthentication` e a combinacao usada no sample oficial; **INCERTO** se a doc proibe. Em caso de duvida, colocar o SaveInfo na resposta devolvida pela activity de auth.

Auth activity (resumo):
- Chamar `BiometricPrompt` (ou senha mestra) -> abrir `Cofre` por chave do Keystore -> consultar credenciais para o pacote/dominio que veio da estrutura (reparsear `EXTRA_ASSIST_STRUCTURE` com o mesmo parser) -> montar `FillResponse` -> `setResult(RESULT_OK, Intent().putExtra(EXTRA_AUTHENTICATION_RESULT, resp))`.
- Se o usuario cancelar: `setResult(RESULT_CANCELED, Intent().putExtras(Bundle.EMPTY))` e `finish()`.
- `BiometricPrompt` exige `FragmentActivity`; a activity precisa de tema sem barra e `excludeFromRecents`, `taskAffinity=""` para nao poluir o historico de tarefas (INCERTO se o `launchMode` interfere no retorno; testar).

## 6. Inline suggestions no teclado

Fontes: https://developer.android.com/guide/topics/text/ime-autofill e FillRequest.

- Requer Android 11 (API 30): coincide com minSdk 30 do Cofre.
- Duas condicoes: (a) `supportsInlineSuggestions="true"` no XML do servico, (b) o IME atual tambem suporta (`<input-method android:supportsInlineSuggestions="true">`). Se qualquer um nao suportar, cai no menu dropdown.
- Em `onFillRequest`: `request.inlineSuggestionsRequest` e `null` se o IME nao suporta. Ele traz `maxSuggestionCount` e `inlinePresentationSpecs` (tamanho e estilos). Se vierem menos specs que sugestoes, a ultima spec e reutilizada.
- Para cada dataset, criar um `InlinePresentation(slice, spec, pinned)` e passar no `Dataset`. A UI do slice e construida com `androidx.autofill.inline.v1.InlineSuggestionUi` (v1) e `UiVersions`; o IME nao ve o conteudo ate o usuario escolher (privacidade). Aviso oficial: "Although the IME is supposed to use the suggestions your service provides, this behavior isn't ensured."
- **INCERTO**: versao atual de `androidx.autofill:autofill` (de memoria, 1.1.x estavel e 1.2/1.3 em alpha/beta em 2025). Conferir em https://developer.android.com/jetpack/androidx/releases/autofill na hora de implementar. Em `InlineSuggestionUi.newContentBuilder(PendingIntent attributionIntent)` o `attributionIntent` e obrigatorio; ele abre a activity do servico ao tocar no icone de atribuicao; nao deve ser FLAG_IMMUTABLE problematico (o doc de InlineSuggestionUi nao foi lido; INCERTO).
- Para o Cofre bloqueado, usar `FillResponse.setAuthentication(ids, sender, Presentations)` com `Presentations.Builder().setMenuPresentation(rv).setInlinePresentation(inline)` (API 33) ou o overload `setAuthentication(ids, sender, rv, inlinePresentation)` (API 30, deprecated no 33): na doc, e obrigatorio informar inlinePresentation para auth no fluxo inline (FillResponse.Builder).
- Tooltip inline: segunda `InlinePresentation` opcional (`inlineTooltipPresentation`, API 31).
- Poucos IMEs honram inline: Gboard sim; teclados de terceiros/HyperOS (Xiaomi) **INCERTO**. O Cofre deve funcionar 100% so com o menu dropdown e tratar inline como bonus.

## 7. SaveInfo e onSaveRequest

Fontes: https://developer.android.com/reference/android/service/autofill/SaveInfo.Builder , https://developer.android.com/reference/kotlin/android/service/autofill/SaveInfo , guia autofill-services.

### Quando o pop-up "Salvar" aparece
A `onSaveRequest` dispara quando, apos um destes eventos: a activity termina; o app chama `AutofillManager.commit()`; todas as views `required` ficam invisiveis (so com `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`); o usuario toca na view definida em `setTriggerId`. E so se TODAS as condicoes forem verdadeiras: `SaveInfo` nao nulo e sem `FLAG_DELAY_SAVE`; todos os `requiredIds` com valor nao vazio; pelo menos uma view mudou (nao e igual ao valor do dataset nem ao inicial); nenhum dataset da ultima resposta casa completamente com a tela; usuario tocou em "Salvar" na UI do sistema.
Consequencia importante: se o usuario digitou exatamente o que ja esta no dataset oferecido, NAO ha pop-up (comportamento desejado, evita duplicata).

Se a `SaveInfo` nao tiver required ids, optional ids nem `FLAG_DELAY_SAVE`, o dialogo so dispara se a deteccao da plataforma estiver ativa (`FillRequest.getHints()` nao vazio) (`build()` em SaveInfo.Builder).

### Flags (SaveInfo.Builder.setFlags)
- `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`: dispara quando as views required somem (apps de uma activity so que trocam de fragment sem commit). Padrao ligado no modo de compatibilidade (guia).
- `FLAG_DONT_SAVE_ON_FINISH`: nao dispara no `finish()` da activity (usar com FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE/trigger para controlar quando salvar). O texto detalhado da constante nao foi lido; descricao acima e **INCERTO** em detalhes.
- `FLAG_DELAY_SAVE` (valor 4, API 29): adia a UI de salvar; "the FillContext is delivered in future fill requests and save request of an activity belonging to the same task" (https://developer.android.com/reference/android/service/autofill/SaveInfo). Para login em varias telas (usuario numa, senha na outra) (guia: "Starting with Android 10").

Outros metodos: `setTriggerId` (API 28, botao "Entrar" que limpa campos antes do commit), `setNegativeAction(style, IntentSender)` com estilos CANCEL/REJECT/NEVER (para "Nunca salvar para este app"), `setPositiveAction(POSITIVE_BUTTON_STYLE_SAVE|CONTINUE)` (API 30; CONTINUE util em fluxo multi-tela), `setDescription`/`setCustomDescription`, `setOptionalIds`, `addSanitizer`, `setValidator`. Tipos: `SAVE_DATA_TYPE_PASSWORD`, `USERNAME`, `EMAIL_ADDRESS` etc. (combinaveis com `or`).

```kotlin
val save = SaveInfo.Builder(
    SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD,
    arrayOf(userId, passId)                      // required
).setNegativeAction(SaveInfo.NEGATIVE_BUTTON_STYLE_NEVER, neverSender) // opcional
 .build()
```

Observacao do guia: para o Builder de Dataset sem valor real (so para SaveInfo) o exemplo usa `setValue(id, null, notUsed)` com presentation "nao usada"; isso e padrao para criar uma resposta que so tem SaveInfo? O guia mostra isso dentro de um dataset; `FillResponse.build()` aceita so `setSaveInfo` (ver regra do build). Para "nada a oferecer mas quero salvar" usar `FillResponse.Builder().setSaveInfo(save).build()`.

### onSaveRequest
```kotlin
override fun onSaveRequest(req: SaveRequest, cb: SaveCallback) {
    val parsed = StructureParser.parse(req.fillContexts.last().structure, null)
    val user = parsed.user?.autofillValue?.takeIf { it.isText }?.textValue?.toString()
    val pass = parsed.pass?.autofillValue?.takeIf { it.isText }?.textValue?.toString()   // use getAutofillValue, nao getText
    val ident = identidade(parsed)   // pacote+cert OU dominio verificado (secao 12)
    pendingSaves.put(ident, PendingSave(user, pass))  // memoria curta, ver abaixo
    // Cofre bloqueado: nao grava ainda; abre activity que pede biometria
    cb.onSuccess(IntentSender)   // ver abaixo
}
```

- Doc de `onSaveRequest`: ler valores com `ViewNode.getAutofillValue()`; `getText()` pode nao ser o mais recente. Em modo de compatibilidade, senha pode vir mascarada ("****"); verificar o inputType antes de salvar (AutofillService, compat mode).
- Antes do pop-up: o usuario ja viu a UI do SISTEMA ("Salvar no Cofre?"). A UI do sistema nao pede biometria.
- **Salvar com cofre bloqueado**: `SaveCallback.onSuccess(IntentSender)` serve exatamente para "the service requires extra work, for example launching an activity asking the user to authenticate first"; a intent "will be launched from the context of the activity being autofilled and hence will be part of that activity's stack" (https://developer.android.com/reference/android/service/autofill/SaveCallback). Fluxo recomendado: `onSaveRequest` guarda os valores em memoria (so processo, nunca em disco claro; tempo de vida curto) -> `cb.onSuccess(sender da SaveActivity)` -> SaveActivity autentica (biometria/senha mestra) -> cifra e grava no banco -> mostra confirmacao -> `finish()`. Se o cofre ja estiver desbloqueado (sessao ativa curta), gravar direto e chamar `cb.onSuccess()`.
- Se o processo morrer entre `onSaveRequest` e a auth, o salvamento se perde. Alternativa: cifrar os valores com uma chave de Keystore sem auth (chave de "buffer") e guardar por poucos minutos; **INCERTO** quanto a ser desejavel (amplia superficie). Preferir memoria.
- `PendingIntent` do save: mutavel nao e exigido pela doc de SaveCallback; pode ser IMMUTABLE (INCERTO). Testar.

### Login em duas etapas (e-mail numa tela, senha na outra)
Dois metodos oficiais:
1. Mesma activity com varias telas/fragments (guia "Save data split in multiple screens"): na 1a resposta, `setClientState(Bundle)` com os AutofillIds dos campos parciais; na 2a requisicao, ler `request.clientState`, e na 2a resposta adicionar esses ids como required/optional no `SaveInfo` com `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE`; no `onSaveRequest`, usar os varios `FillContext` (um por fill request) para ler cada campo (https://developer.android.com/reference/android/service/autofill/AutofillService#MultipleStepsSave).
2. Activities diferentes na mesma task: `FLAG_DELAY_SAVE` na 1a tela (so e-mail). O contexto e entregue nos fill requests futuros e no save da mesma task (`FillRequest.getFillContexts` inclui contextos de requests com DELAY_SAVE). Na 2a tela (senha), colocar SaveInfo normal (sem DELAY) com required = ids da senha; no save, juntar o e-mail dos contextos anteriores. `setPositiveAction(CONTINUE)` pode ser usado se o servico quiser prosseguir (INCERTO).
Armadilha: o ID do campo de e-mail da 1a tela nao e valido na 2a activity; guardar no clientState o VALOR digitado nao e possivel (o valor so chega no save); entao ler o valor do `FillContext` anterior no save.
Quirk: apps que usam o mesmo campo para e-mail e depois senha (single field que muda tipo) quebram esses fluxos; INCERTO como cada app reage. Coberto em testes manuais.

## 8. Telas "so e-mail" e "so senha"
- Tela so com usuario: oferecer o username mesmo sem campo de senha (hint `username`/`emailAddress`). Dataset preenche so esse campo.
- Tela so com senha (segunda etapa): oferecer a senha filtrando por dominio/pacote; se mais de uma conta casa, mostrar todas (cada dataset preenche so a senha; label do usuario na presentation).
- Se ha duas contas para o mesmo dominio: um dataset por conta, ordem por uso recente (usar `Dataset.setId` + `onSessionDestroyed(FillEventHistory)` no API 36+ ou `getFillEventHistory` antes).

## 9. Modo de compatibilidade

Fontes: https://developer.android.com/reference/android/service/autofill/AutofillService e https://developer.android.com/identity/autofill/autofill-services (secao Compatibility mode e "Specify the maximum Chrome versions").

- Permite usar a arvore de acessibilidade como estrutura de autofill para apps/navegadores que nao implementam a API.
- Declarado por `<compatibility-package android:name="pkg" android:maxLongVersionCode="N"/>` dentro do `<autofill-service>`.
- Limitacoes oficiais: `FLAG_MANUAL_REQUEST` nunca vem; senhas podem vir mascaradas; save pode nao disparar (usar `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE` ou `setTriggerId`); navegadores podem mostrar a propria UI; o usuario deve poder desligar por app.
- **Chrome**: parou de suportar compat mode a partir da v137; o guia manda declarar `maxLongVersionCode="711900039"` para `com.android.chrome`, `com.chrome.beta`, `com.chrome.dev`, `com.chrome.canary` para evitar instabilidade. A partir do Chrome 135 o Chrome conversa com servicos de autofill nativamente (blog: https://android-developers.googleblog.com/2025/02/chrome-3p-autofill-services-update.html ; guia secao "Enable autofill on Chrome").
- Para teste local de compat mode: `adb shell settings get global autofill_compat_mode_allowed_packages` e `adb shell settings put global autofill_compat_mode_allowed_packages pkg1[resId1]:pkg2[...]` (resId do campo de URL para navegadores) (guia).
- Recomendacao: NAO usar modo de compatibilidade no Cofre v2, exceto, talvez, se testes mostrarem um navegador importante (ex.: Samsung Internet, Firefox) sem suporte nativo. Compat mode aumenta superficie (ler URL por acessibilidade nao verificavel) e a pagina cita que pode causar instabilidade. **INCERTO** quais navegadores ainda dependem dele em 2026.

## 10. setIgnoredIds, setFlags, disableAutofill e "responder vazio"

Fonte: https://developer.android.com/reference/android/service/autofill/FillResponse.Builder

- `setIgnoredIds(AutofillId...)` (API 26): views que nao devem disparar novas `onFillRequest` (ex.: campo de captcha). Use para campos nao preenchiveis na tela.
- `setFlags(int)`: `FLAG_TRACK_CONTEXT_COMMITED` (rastrear se o contexto foi commitado; ativado automaticamente por `setFieldClassificationIds`), `FLAG_DISABLE_ACTIVITY_ONLY` (disableAutofill vale so para a activity), `FLAG_DELAY_FILL` (resposta atrasada via `FillRequest.getDelayedFillIntentSender()` + `AutofillService.EXTRA_FILL_RESPONSE`; API 33).
- `disableAutofill(durationMillis)` (API 28): desliga autofill para o app/activity ate a duracao, ate trocar o servico ou reiniciar o aparelho. Nao pode ser combinado com dataset/auth/saveInfo/clientState (IllegalStateException). Casos de uso: o proprio Cofre (nunca preencher o app Cofre), apps na denylist (ex.: suites de escritorio).
- "Responder vazio sempre" (`onSuccess(null)` em toda tela) e uma experiencia ruim: o sistema fica abrindo bind a cada foco de campo, gasta bateria, e o usuario nao ve nenhum sinal de que o servico esta ativo nem tem como pedir preenchimento manual. A doc pede `disableAutofill` quando o servico sabe que nao pode preencher o app (otimizacao). Politica do Cofre: (1) tela sem campos reconheciveis -> `onSuccess(null)` e `setIgnoredIds` nos ids irrelevantes; (2) app sem credenciais salvas mas com campos reconhecidos -> responder com `SaveInfo` (para o pop-up de salvar) e, se a requisicao for manual (`FLAG_MANUAL_REQUEST`), mostrar uma entrada "Abrir Cofre" via `setAuthentication` para o usuario escolher; (3) pacotes/dominios que o usuario marcou "nunca" -> `disableAutofill`.
- Chamar `disableAutofill` por tempo curto no proprio pacote do Cofre (`applicationContext.packageName`) para nao autofillar a propria tela de login (que nao deve oferecer senhas guardadas).

## 11. Mudancas de comportamento Android 14 a 17 relevantes

Resultado da leitura das paginas "behavior changes" de todas as versoes (URLs no topo). Apenas itens que afetam autofill/auth/PendingIntent.

- Android 13 (API 33): nova API de `Presentations`/`Field` e fill dialog; deprecacoes dos `setValue` e do `FillResponse.setAuthentication(RemoteViews)` (FillResponse.Builder, Dataset.Builder). Impacto: duplicar caminho de codigo (secao 4).
- Android 14 (API 34): `FillRequest.getHints()` e `Dataset.setField(hint, Field)` + `setFieldForAllHints` (deteccao de campos da plataforma), `setDetectedFieldClassifications`, `setIconResourceId`, `setServiceDisplayNameResourceId`, `setShowSaveDialogIcon`/`FillDialogIcon` (FillResponse.Builder). Opcional para o Cofre; **INCERTO** se vale usar. As paginas de behavior change do 14 nao foram lidas; apenas as APIs acima.
- Android 15 (API 35): a pagina behavior-changes-all menciona (a) estado "stopped" cancela todos os PendingIntents do app (relevante: depois de "Forcar parada" os `IntentSender`s ja entregues ao sistema deixam de funcionar, o proximo fill os recria; isto nao e problema, mas explica falhas em teste); (b) protecao de conteudo sensivel durante compartilhamento de tela; (c) restricoes de rede em background. NADA especifico sobre autofill nessa pagina (https://developer.android.com/about/versions/15/behavior-changes-all). Restricoes de lancamento de activity em background (BAL) para apps targetando 15 estao em outra pagina (behavior-changes-15), **nao lida**.
- Android 16 (API 36): `onSessionDestroyed(FillEventHistory)` novo e `getFillEventHistory()` deprecado; `FLAG_SUPPORTS_FILL_DIALOG` deprecado (sempre ativo) (referencias de AutofillService/FillRequest). Em behavior-changes-all do 16: **Intent redirection hardening** por padrao: se o app abre um sub-intent recebido em extras de outro intent, o sistema aplica protecao; ha `Intent.removeLaunchSecurityProtection()` (https://developer.android.com/about/versions/16/behavior-changes-all). Para o Cofre: nao reabrir intents vindos de extras do sistema; a Activity de auth deve so LER as extras (AssistStructure) e nunca fazer `startActivity` de intents de terceiros. Nada explicito sobre autofill ou BAL nessa pagina.
- Android 17 (API 37): paginas behavior-changes-all nao mencionam autofill. Mencionam (a) limite de memoria por app (processos do servico de autofill devem ser leves; ver `ApplicationExitInfo.REASON_MEMORY_LIMITER`), (b) limite de 50.000 chaves no Keystore por app targeting 37 (nao ligado ao Cofre, mas nao criar uma chave por item) , (c) protecao de OTP via SMS ampliada, (d) restauracao de visibilidade de IME. Novo na API 37: `ViewNode.getAutofillNoiseInjectedData()` (secao 3). **INCERTO**: lista completa de mudancas de autofill do 17 (nao li a pagina "behavior-changes-17" para apps targeting 37 nem notas de release 17). Reler antes de subir targetSdk de fato.
- Background Activity Launch ao abrir a Activity de auth: a activity de auth e iniciada pelo SISTEMA a partir do `IntentSender` que voce entregou (no contexto da activity preenchida), nao por `startActivity` do servico em background; portanto nao esta sujeita a BAL do mesmo jeito. Isto e raciocinio a partir da doc ("the intent will be launched from the context of the activity being autofilled"), nao uma afirmacao explicita de BAL. **INCERTO**: confirmar no aparelho com targetSdk 37. Em contrapartida, NAO tente abrir a activity do app via `startActivity` dentro de `onFillRequest` (servico em background): sera bloqueado.
- PendingIntent mutabilidade: auth precisa ser mutavel (secao 5). Em targetSdk >= 34, PendingIntents mutaveis com intent implicita sao proibidos: usar intent explicita (componente da propria app). Fonte: regra geral do Android 14 (https://developer.android.com/about/versions/14/behavior-changes-14), **INCERTO**: pagina nao relida aqui.
- Credential Manager vs Autofill: Credential Manager e a API unificada para senha + passkeys; servicos de autofill continuam funcionando em paralelo. A pagina de autofill do guia fala de passkeys no Chrome ("Autofill using another service" cobre senhas, passkeys, enderecos, pagamento). Um app de senhas pode ser tambem Credential Provider (`CredentialProviderService`, Android 14+); isso e escopo diferente e maior (**INCERTO**; nao pesquisado nesta tarefa; sugerir um estudo proprio se login com Google/passkeys forem metas).

## 12. Seguranca: o servico ve todas as telas de login

Fonte principal: AutofillService (secoes "Package verification" e "Web security"; https://developer.android.com/reference/android/service/autofill/AutofillService).

- **Apps nativos**: antes de oferecer dados especificos de um app, comparar o hash do certificado de assinatura do app (obtido por `PackageManager.getPackageInfo(pkg, GET_SIGNING_CERTIFICATES)`) com os hashes guardados no momento do salvamento (doc: "the service should compare the app's signing certificate hashes with those stored at save time"). Guardar `(pacote, sha256 do cert de assinatura)` por credencial. Considerar rotacao de chaves (`SigningInfo.getApkContentsSigners`/`signingCertificateHistory`).
- **Web**: o `webDomain` reportado pelo navegador nao e confiavel por si so ("cannot trust ... without verifying its authenticity"). A doc manda verificar com a Public Suffix List e Digital Asset Links antes de preencher; se a verificacao falhar, avisar o usuario primeiro. Digital Asset Links exige rede (o Cofre nao tem INTERNET).
  Decisao para o Cofre sem INTERNET: (1) confiar no `webDomain` apenas quando o pacote do navegador (e certificado) estiver em allowlist de navegadores conhecidos (Chrome, Firefox, Edge, Brave, Samsung Internet...), pois o navegador e quem preenche esse campo; (2) casamento por dominio registravel (eTLD+1) usando uma copia embutida da Public Suffix List (arquivo no APK, atualizado a cada release), nao por substring; (3) HTTPS apenas (`webScheme == "https"`); (4) sem casamento exato: nao preencher automaticamente; mostrar dataset autenticado com aviso ("Domínio diferente do salvo. Confirmar?"), usando `Dataset.setAuthentication`. (5) apps nativos que abrem WebView: o `packageName` e do app, o `webDomain` da view web e do conteudo; so aceitar se ambos baterem com o que foi salvo.
- Nunca preencher em campos de apps sem `webDomain` quando a credencial foi salva para dominio: exigir confirmacao.
- Antes de entregar qualquer senha: biometria/senha mestra (secao 5). Considerar "sessao de desbloqueio" curta (ex.: 30 s ate 5 min configuravel) para nao pedir biometria em cada campo de um mesmo login; trade-off documentado.
- Servico NAO deve logar valores, nem guardar a `AssistStructure`, nem escrever senhas em ClientState (Bundle passa pelo sistema e volta em requests futuros; guardar apenas IDs e flags, nunca senha).
- O `FillResponse` e o `Dataset` com senha trafegam via Binder para o system_server e depois para o app alvo. Isso e inerente ao autofill.
- Marcar o proprio app do Cofre com `FLAG_SECURE` nas telas de senha (fora do escopo autofill).
- Configuracao `android:allowBackup`/telas: fora de escopo.

## 13. Como o usuario escolhe o servico, e como testar

### Escolha do servico
- Caminho padrao (AOSP/Pixel): Configuracoes > Sistema > Idiomas e entrada > Avancado > Assistencia de entrada > Servico de preenchimento automatico (autofill-optimize). Em Pixel recente tambem aparece como Configuracoes > Senhas, passkeys e contas > Servico preferencial (**INCERTO**: nome exato varia por versao).
- Intent para o app pedir isso: `Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE` com `data = Uri.parse("package:$packageName")`; `RESULT_OK` se o usuario escolher um servico do pacote chamador; chamar antes `AutofillManager.isAutofillSupported()` (true) e `hasEnabledAutofillServices()` (false). (https://developer.android.com/reference/android/provider/Settings#ACTION_REQUEST_SET_AUTOFILL_SERVICE e guia autofill-services). Usar `registerForActivityResult(StartActivityForResult)` para detectar o resultado e nao insistir se negar.
- Doc oficial: nao fazer pedidos frequentes demais (autofill-services, nota "Be mindful of the frequency").
- Caminho no HyperOS/MIUI (POCO X7 Pro): **INCERTO**. De memoria do usuario/comunidade: Configuracoes > Configuracoes adicionais > Idioma e entrada (ou "Teclado e metodo de entrada") > Servico de preenchimento automatico (o nome do item varia: "Autofill service" / "Preenchimento automatico"). Xiaomi tambem tem o "Xiaomi Passwords"/"Google" como padrao. Validar no aparelho e documentar o texto exato com screenshots no QA. O Intent oficial `ACTION_REQUEST_SET_AUTOFILL_SERVICE` deve funcionar tambem na HyperOS (e AOSP-based) mas **INCERTO** se a OEM customiza a tela.
- HyperOS: restricoes de inicio automatico / economia de bateria agressiva podem matar o processo do servico; orientar o usuario a permitir "Inicio automatico" e "Sem restricoes" de bateria para o Cofre (**INCERTO**: nao testado; relatos de comunidade de que MIUI mata servicos em background). O sistema faz bind direto no servico de autofill, entao em geral nao depende de FGS, mas matar o processo atrasa a primeira resposta.
- Chrome: usuario precisa ir em Chrome > Configuracoes > Servicos de preenchimento automatico > "Preencher usando outro servico" (nome do texto: "Autofill using another service") e reiniciar o Chrome (blog 2024/10). Apps podem ler o estado via ContentProvider do Chrome (`autofill_third_party_mode`) e abrir a tela do Chrome com `Intent(ACTION_APPLICATION_PREFERENCES)` + categorias `DEFAULT`, `APP_BROWSER`, `PREFERENCE` (guia). Isso exige `<queries>` e `READ_USER_DICTIONARY` (guia) - **ATENCAO**: `READ_USER_DICTIONARY` e permissao de tempo de execucao sensivel; avaliar custo/beneficio para o Cofre (aparece no consentimento). Alternativa: so mostrar passo a passo na UI.
  Versao do Chrome: suporte nativo a partir do 135 (blog 2025/02); modo de compat removido a partir do 137 (guia). O usuario escreveu Chrome 135 no prompt; confere.
- Firefox, Brave, Edge, Samsung Internet: **INCERTO** suporte a autofill de terceiros; testar cada um no aparelho.

### Testes e depuracao
- Definir servico por adb (de memoria; nao reconfirmado nesta sessao): `adb shell settings put secure autofill_service com.exemplo.cofre/.autofill.CofreAutofillService`; para voltar ao padrao `adb shell settings delete secure autofill_service`; ver: `adb shell settings get secure autofill_service`. Em Android 14+ pode exigir tambem `autofill_user_data`? **INCERTO**.
- `adb shell cmd autofill` (servico de sistema "autofill"): subcomandos de memoria: `list sessions`, `get log_level`, `set log_level verbose`, `get max_partitions`, `set max_partitions N`, `get max_visible_datasets`, `set max_visible_datasets N`, `reset`, `list` , `set saved_password_count`. **INCERTO**: confirmar com `adb shell cmd autofill help` no POCO (a saida lista os comandos validos naquele build).
- Logs: `adb logcat -s AutofillManager:V AutofillManagerService:V AutofillSession:V` (tags de memoria; **INCERTO**). Para `AutofillManager` no app cliente, habilitar `setLogLevel` via `cmd autofill set log_level verbose` e filtrar por "autofill". Tambem `adb shell dumpsys autofill` mostra sessoes, flags e servico atual.
- Compat mode: `adb shell settings put global autofill_compat_mode_allowed_packages ...` (guia).
- Apps de exemplo do Google: Autofill Framework sample (Java e Kotlin) em https://github.com/android/input-samples/tree/main/AutofillFramework e .../AutofillFrameworkKotlin. Contem servico de exemplo (incluindo `HeuristicsService`, auth, multi-partition) e activities cliente (inclusive antipatterns como `BadViewStructureCreationSignInActivity`). Use como clientes de teste e como referencia de auth/DELAY_SAVE (guia autofill-optimize). Estado de manutencao do sample em 2026: **INCERTO**.
- Campos a testar manualmente: app nativo View, app Compose (Compose usa `Modifier.semantics { contentType = ContentType.Username }` + `LocalAutofill`/`AutofillTree`; Compose 1.7+; **INCERTO** versao exata), WebView, Chrome (com e sem modo 3P), Firefox, app de banco real, tela 2 etapas (Google/Microsoft), tela de cadastro (new-password), app com campo sem hints, app com `importantForAutofill=no`.
- Testes automatizados: Parser puro em JVM (fixtures de `ViewNode` mockadas ou criadas via `ViewStructure` falsa) + testes instrumentados com a activity cliente propria do Cofre (`androidTest`) usando `UiAutomator` para tocar no campo e checar a sugestao (**INCERTO** viabilidade do HyperOS em CI).

## 14. Decisoes recomendadas para o Cofre

1. Implementar `AutofillService` proprio (`CofreAutofillService`), sem permissao INTERNET, `exported=true`, `BIND_AUTOFILL_SERVICE`, `settingsActivity` apontando para uma tela de config (ativar servico, lista "nunca neste app", ajuda do Chrome), `supportsInlineSuggestions=true`.
2. Responder SEMPRE rapido: parser puro, sem I/O de rede, consulta ao banco local usando indice por pacote+cert e por dominio registravel. Registrar `CancellationSignal`. Chamar `onSuccess(null)` quando nao houver campos reconheciveis.
3. Cofre bloqueado: `FillResponse.setAuthentication` com activity de auth (`BiometricPrompt` + senha mestra como fallback), `PendingIntent` `FLAG_MUTABLE | FLAG_CANCEL_CURRENT`, intent explicita, `setResult(RESULT_OK, Intent com extras nao nulos)`. Cofre desbloqueado dentro de janela curta configuravel: responder datasets direto, mas com `Dataset.setAuthentication` para casamento fraco.
4. Casamento seguro: app nativo = pacote + hash SHA-256 do cert salvo na gravacao; web = dominio registravel (PSL embutida) + `https` + navegador em allowlist; qualquer outra coisa = dataset autenticado com aviso, nunca preenchimento silencioso.
5. Salvar: `SaveInfo` com required ids = campo de senha (usuario como optional se so existir senha em tela), `SAVE_DATA_TYPE_USERNAME or PASSWORD`, `setNegativeAction(NEVER)` para "nunca para este app". No `onSaveRequest`, guardar em memoria e abrir `SaveActivity` via `SaveCallback.onSuccess(IntentSender)` quando o cofre estiver bloqueado; ler valores com `getAutofillValue()`. Gravar so apos biometria.
6. Duas etapas: usar `clientState` + `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE` na mesma activity, e `FLAG_DELAY_SAVE` quando houver activities diferentes. Aceitar que nem todo app funcionara; documentar lista de apps testados.
7. Apresentacoes: ramificar por `Build.VERSION.SDK_INT >= 33` (Presentations/Field) vs. legado, com `RemoteViews` sem cores fixas. Maximo de 20 datasets. Inline: implementar so apos o menu estar estavel; fallback sempre.
8. Nao usar modo de compatibilidade nem acessibilidade. Declarar `compatibility-package` do Chrome so se for preciso limitar versoes (se nao declaramos nenhum compat, nao precisa declarar o maxLongVersionCode; a doc pede isso para quem JA usava compat mode).
9. Desativar autofill no proprio app (`disableAutofill` por poucos segundos no proprio pacote) e dar `importantForAutofill="noExcludeDescendants"` nas telas internas do Cofre.
10. UX de ativacao: botao "Ativar no Android" via `ACTION_REQUEST_SET_AUTOFILL_SERVICE`, checagem `hasEnabledAutofillServices()` e passos do Chrome ("Preencher usando outro servico") + guia HyperOS com screenshots. Nao usar `READ_USER_DICTIONARY` (permissao sensivel) so para detectar o modo do Chrome; so mostrar instrucao.
11. Aferir o POCO X7 Pro (HyperOS) em fase 0 do projeto: confirmar caminho de Configuracoes, comportamento de bateria/inicio automatico e se Gboard/teclado padrao suporta inline.
12. Logs: `BuildConfig.DEBUG` apenas; nunca valores; usar `adb shell cmd autofill set log_level verbose` apenas para diagnostico externo.
13. targetSdk 37: reler `behavior-changes-17` e as notas de release do 17 especificamente por autofill antes do release; revalidar BAL com a Activity de auth.

## 15. Armadilhas

1. `FLAG_IMMUTABLE` no `PendingIntent` de autenticacao: o sistema nao consegue preencher extras; autofill falha silenciosamente ou a activity nao recebe a estrutura (FillResponse.Builder, Dataset.Builder).
2. Android 12: `setResult(RESULT_CANCELED)` sem `Intent`/extras pode derrubar o app preenchido (nota no `setAuthentication`). Sempre `setResult(code, Intent().putExtras(Bundle.EMPTY))`.
3. `onFillRequest` fora da thread principal; callbacks podem ser chamados de qualquer thread, mas UMA vez. Nao chamar callback apos cancelamento.
4. Nao responder (timeout) = o campo "trava" sem UI. Sempre `onSuccess(null)` ou `onFailure`.
5. `FillResponse.build()` vazio lanca `IllegalStateException`; "sem dados" e `callback.onSuccess(null)`.
6. Dataset sem presentation nao aparece; dataset de auth precisa de presentation no campo; filtro padrao esconde senha se usar `AutofillValue` como filtro (usar filtro null em campos sensiveis).
7. Confiar em `webDomain` sem verificar = preencher credencial em site de phishing. Confiar so em nome de pacote sem certificado = app clone.
8. Colocar senha no `clientState` ou em extras do Intent: vai pelo sistema e pode voltar em requests futuros.
9. Guardar a `AssistStructure` ou `ViewNode` apos o callback: a estrutura pode ser invalida; extrair dados e soltar.
10. `getText()` em `onSaveRequest`: pode vir desatualizado/mascarado; usar `getAutofillValue()`.
11. Em modo de compatibilidade: senha mascarada ("****") pode ser salva por engano. Evitar compat mode.
12. `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE` em apps com varias telas na mesma activity pode disparar salvamento cedo demais (antes da senha). Combinar com `setTriggerId`/clientState.
13. Pop-up de salvar nao aparece quando o usuario digita exatamente o valor de um dataset oferecido (esperado), ou quando o app nao chama `commit()`/nao termina a activity (SPA/single-activity) (SaveInfo).
14. Em apps single-activity (Compose/Navigation) o `finish()` quase nunca ocorre; salvamento depende de `commit()` do app, de `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE` ou de trigger. Cobrir nos testes.
15. Android 15: Forcar parada cancela PendingIntents; no QA pos-"force stop" a primeira interacao pode falhar ate o proximo fill.
16. HyperOS pode matar o processo / bloquear inicio; o primeiro autofill depois fica lento. Testar com e sem restricoes de bateria.
17. Chrome: sem a opcao "Preencher usando outro servico" ligada, o Chrome usa o gerenciador proprio e o Cofre nao recebe nada; a plataforma de autofill nem chama o servico. Pesquisar a maior fonte de "nao funciona" no suporte.
18. Inline suggestions: IME sem suporte ignora; `InlinePresentation` fora do tamanho da spec e descartado; `attributionIntent` obrigatorio em `InlineSuggestionUi` (INCERTO nos detalhes).
19. Limite Binder: respostas grandes (muitos datasets/RemoteViews pesadas) estouram `TransactionTooLargeException`. Maximo ~20.
20. Lint `UnsafeIntentLaunch`/`MutablePendingIntent`: o aviso e esperado; suprimir com justificativa.
21. Intent redirection hardening (Android 16): a Activity de auth nao deve reencaminhar intents/sub-intents de extras. Apenas ler `EXTRA_ASSIST_STRUCTURE`/`EXTRA_CLIENT_STATE`.
22. O servico ve telas de todos os apps: nao envie nada para fora (sem INTERNET resolve), nao grave estruturas em disco, nao conserve em logs.
23. Duplicacao de contas: se o usuario salvou duas vezes o mesmo `(dominio, usuario)`, atualizar em vez de duplicar; perguntar "atualizar senha?" em vez de salvar novo.
24. Presentations API no 33+ e RemoteViews no 30-32: testar os dois caminhos no emulador (API 30/31 e 34+), nao so no POCO.

## 16. Lacunas (INCERTO) para validar no aparelho/AOSP antes de implementar
- Valor exato do timeout de `onFillRequest` e `onSaveRequest` (AOSP `Session`/`RemoteFillService`).
- Lista oficial dos subcomandos de `cmd autofill` (rodar `adb shell cmd autofill help` no POCO).
- Texto/caminho exato de preenchimento automatico no HyperOS.
- Versao atual de `androidx.autofill:autofill` e API final de `InlineSuggestionUi` / attribution intent.
- Se a doc oficial restringe BAL para o `IntentSender` de autenticacao em targetSdk 37.
- Restricao de `PendingIntent` mutavel com intent implicita em targetSdk 34+ (usar explicita; relido em https://developer.android.com/about/versions/14/behavior-changes-14).
- Mudancas de autofill especificas do Android 17 (ler release notes 17 e behavior-changes-17).
- Quais navegadores (Firefox/Brave/Edge/Samsung Internet) usam autofill de terceiros nativamente em 2026.
- Se `setSaveInfo` junto com `setAuthentication` na mesma resposta e aceito sem restricoes.
- Credential Manager / `CredentialProviderService` como complemento para passkeys (fora do escopo desta pesquisa).
