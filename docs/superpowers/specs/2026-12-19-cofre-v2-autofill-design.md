# Cofre v2 — preenchimento automático (design)

Data: 19/12/2026. Base: `main` fe990ad (v1.0.0). A spec da v1 (`2026-12-18-cofre-design.md`) continua valendo; nenhuma decisão dela é reaberta aqui. Pesquisas em `docs/superpowers/research/2026-12-19-v2-autofill/` (citadas como `[01 §N]`, `[02 §N]`, `[03 §N]`, `[04 §N]`, `[05 §N]`, `[06 §N]`; `[04 V#n]` = seção "Verificação (19/12/2026)" de 04, item n, que prevalece sobre o corpo de 04).

## 1. Objetivo e não-objetivos

Objetivo: o Cofre preenche usuário e senha em apps nativos e em navegadores (Chrome, Firefox e os da allowlist), oferece salvar credenciais novas pelo pop-up do Android e, no teclado compatível, sugere inline. Tudo local, sem `INTERNET`, sem enfraquecer nada da v1 (Argon2id, AES-256-GCM, lock ao sair, 72 h/reboot, backoff).

Não-objetivos da v2 (decisão D1): `CredentialProviderService`, passkeys, login com Google, Digital Asset Links, sincronização, modo de compatibilidade, serviço de acessibilidade próprio, "modo paranoico", índice em claro, lista "nunca salvar", importação de outros gerenciadores.

Antiobjetivos (a v2 falha mesmo funcionando): `INTERNET` no manifesto mesclado; credencial entregue a app ou site que não casou; qualquer valor (usuário, senha, pacote, domínio) em log, `clientState`, extras persistentes, Toast ou exceção; gravação pelo `onSaveRequest` sem confirmação do usuário; cofre aberto por causa do autofill além do necessário.

## 2. Decisões fechadas (vinculantes, D1–D16)

- **D1 Escopo.** `AutofillService` com preenchimento, pop-up "Salvar" (`SaveInfo`/`onSaveRequest`) e inline suggestions como bônus (API 30+). Sem `CredentialProviderService`, sem passkeys, sem login com Google (exigem rede ou não trazem ganho). Credential Manager e passkeys ficam em "Futuro (v3)" (§14), com o teste de 30 min no POCO como pré-requisito [02 §7].
- **D2 Identidade do pedinte.** Pacote + SHA-256 do certificado atual de assinatura (`SigningInfo`). Domínio web só é aceito se o pacote for navegador da allowlist fechada, conferida por pacote + SHA-256 do certificado. Os SHA-256 dos navegadores nunca são digitados à mão: são coletados dos APKs instalados no POCO X7 Pro (`adb shell pm path` + `adb pull` + `apksigner verify --print-certs`) para Chrome, Firefox, Brave, Edge, Samsung Internet (se houver), Mi Browser e DuckDuckGo. Navegador que não estiver no aparelho fica fora da allowlist até ser coletado.
- **D3 Sem Digital Asset Links.** Exige rede. A associação app↔site é confirmada pelo usuário na primeira vez e marcada "não verificada pelo site". Não existe casamento por nome nem heurística pacote↔domínio.
- **D4 Casamento web.** Por domínio registrável (eTLD+1) com a Public Suffix List embarcada como asset (MPL 2.0 citada no README, script/task para atualizar a cada release). Só `https` (`http` exige confirmação). IDN normalizado para punycode. WebView de app que não é navegador recebe só itens vinculados ao PACOTE e, quando o campo focado é conteúdo web dentro do app (origem não nula), o preenchimento exige confirmação mostrando o domínio da página (mitigação AutoSpill/AutoFail; a doc oficial manda tratar app com WebView como "app pedindo credencial de domínio"). Nada de credencial nem `SaveInfo` em compatibility mode. Cada iframe vale pela própria origem.
- **D5 Bloqueado × aberto.** Bloqueado: `FillResponse.setAuthentication` com texto fixo e idêntico para qualquer pedido; nenhum índice em claro; nada revela se existe item. Aberto: datasets com `Dataset.setAuthentication` quando a política exigir (regra de 72 h/reboot etc., §8 R24). A Activity de autenticação reutiliza `LockScreen`, `BiometricUnlocker`, `PlatformHardening` (`FLAG_SECURE`), o backoff e `Clocks.passwordRequired`, com `setHideOverlayWindows(true)` quando disponível.
- **D6 Salvar.** `onSaveRequest` nunca grava direto: sempre abre a Activity de confirmação do Cofre, com padrão "salvar como novo". Atualizar item existente mostra o diff e exige desbloqueio. Valores lidos com `getAutofillValue()`. Login em duas telas usa `clientState` (o usuário guardado) e `FLAG_DELAY_SAVE` quando preciso.
- **D7 Acessibilidade.** Se houver serviço de acessibilidade de terceiros ativo, o Cofre mostra aviso e pede confirmação antes de preencher. Não bloqueia. Sem "modo paranoico" (YAGNI). Isto substitui a regra 28 de 04 §8 [04 V#16, regra 8].
- **D8 Formato.** Vínculos (pacotes+cert e domínios) entram no JSON do corpo como `"v":2` [06 §1.2]. O header `COFRE1` não muda. Migração preguiçosa. Export/import continuam compatíveis com cofres v1. App v1.0.0 que abrir corpo v2 falha fechado, sem apagar nada (documentado, §9.3).
  - **D8a (interpretação, a confirmar).** Ao ler um corpo v1, o domínio do campo `url` (digitado pelo próprio usuário) vira vínculo de domínio em memória e é gravado só na próxima gravação. É domínio↔domínio, nunca pacote↔domínio, e continua passando por D4. Se o dono preferir confirmação item a item [06 §1.2: "a derivação é sugestão"], basta desligar a derivação (um `if` em `ItemsJson.decode`); ver §15.
- **D9 Lock.** A primeira task corrige o bug: o observer `ON_STOP` sai de `MainActivity.onCreate` para `CofreApp`/`AppGraph`, com teste. Senão o processo iniciado só pelo autofill nunca bloqueia [06 §3.4].
- **D10 CI.** `check-apk.sh` aceita exportado só o `service` com `android.permission.BIND_AUTOFILL_SERVICE` e nome exato; qualquer outro exportado falha; o script passa a conferir `android:permission`. `INTERNET` continua proibida; dependência que a adicione leva `tools:node="remove"` e o check confere o manifesto mesclado.
- **D11 Dependências.** Nenhuma nova, salvo inevitável. Se entrar `androidx.autofill` (para `InlineSuggestionUi`), regenerar `verification-metadata.xml` (só sha256, sem `trusted`/`lenient`) e os lockfiles conforme o README. Kotlin 2.4.21, AGP 9.5.3.
- **D12 Campos.** Cascata `autofillHints` → `inputType` → `htmlInfo`/atributos → `idEntry`/`hint` com lista própria pt-BR e en ("senha", "password", "usuário", "usuario", "e-mail", "email", "login", "cpf", "entrar"…). Função pura com testes JVM de tabela. Nenhuma cópia de código GPL ou All Rights Reserved [05 §8].
- **D13 UI.** Ajustes: botão "Ativar preenchimento automático" (`ACTION_REQUEST_SET_AUTOFILL_SERVICE`), estado do serviço, instruções do Chrome, diagnóstico simples (serviço ativo? outro serviço ativo?). Tela do item: editar vínculos de app e domínio.
- **D14 Versão.** v2.0.0 por commit vazio com footer `Release-As: 2.0.0`, porque o formato do corpo não abre na v1.0.0. A instalação da v2.0.0 sobre a v1.0.0 via Obtainium cumpre a T15 pendente da v1 (teste de atualização) [06 §9.1].
- **D15 Minors da v1.** Os que tocam as mesmas áreas viram passos nas tasks afetadas (tabela em §13); os demais ficam em §13.2 "fora do escopo" e vão para a revisão final.
- **D16 Spike.** Os itens NÃO CONFIRMADOS da pesquisa viram a Task 0 (spike no aparelho) com critérios de aceite (§12). O resultado pode ajustar tasks seguintes, registrando uma Ruling no ledger.

## 3. Arquitetura

### 3.1 Componentes (pacote `io.github.eliaxzen.cofre`)

```
vault/
  ItemLinks.kt        AppLink(pkg, certs), ItemLinks(apps, domains)
  ItemsJson.kt        v1|v2 lê, v2 grava
  ItemMatcher.kt      puro: Identity + itens -> Match(kind)
autofill/
  CofreAutofillService.kt    fino: parse -> engine -> builder; sem KDF, sem disco
  StructureAdapter.kt        AssistStructure -> List<FieldInfo> (Android)
  FieldClassifier.kt         puro: FieldInfo -> FieldRole (D12)
  FormParser.kt              puro: campos -> ParsedForm (grupo por origem)
  IdentityPolicy.kt          puro: (pkg, certs, webDomain, ...) -> Identity
  RequesterResolver.kt       Android: getPackageInfo/SigningInfo/isInstantApp
  BrowserAllowlist.kt        carrega assets/browsers.json (pkg + SHA-256)
  domain/HostNormalizer.kt, PublicSuffixList.kt, SiteMatcher.kt   puros
  FillEngine.kt              puro: estado do cofre + identidade + config -> FillPlan
  ResponseBuilder.kt         Android: FillPlan -> FillResponse/Dataset (RemoteViews)
  AccessibilityProbe.kt      puro + adaptador: serviço de terceiros ativo?
  AutofillAuthActivity.kt    FragmentActivity, não exportada
  SaveConfirmActivity.kt     FragmentActivity, não exportada
  PendingSaveStore.kt        memória, TTL 120 s, zera no lock
  InlinePresenter.kt         (Task 12, condicional)
security/ProcessLockObserver.kt   observer de processo (D9)
assets/public_suffix_list.dat (+ .sha256), assets/browsers.json
res/xml/autofill_service.xml, res/layout/autofill_item.xml, autofill_unlock.xml
```

`AndroidManifest.xml`: um `<service>` exportado (`BIND_AUTOFILL_SERVICE`, intent-filter `android.service.autofill.AutofillService`, meta-data `android.autofill`), duas Activities `exported=false`. Sem `android:process` (um processo, um `AppGraph`, um `Mutex` sobre `vault.cofre`) [06 §3.3]. `settingsActivity` do XML aponta para `MainActivity` (já exportada), para não abrir outro exportado.

### 3.2 Fluxo de preenchimento (cofre bloqueado, o caso comum)

```
app/navegador ──foco no campo──> sistema ──bind──> CofreAutofillService.onFillRequest
   (o cofre quase sempre está Locked: lock em ON_STOP)
   1 StructureAdapter  : AssistStructure -> FieldInfo[]  (+ origem por nó)
   2 FormParser        : acha campo de usuário/senha do grupo do campo focado
                         nada reconhecível / pacote == próprio / compat -> onSuccess(null)
   3 FillEngine        : state==NoVault -> null ; Locked -> RequireUnlock
   4 ResponseBuilder   : FillResponse.setAuthentication(ids, IntentSender, "Desbloquear o Cofre")
                         (idêntico para qualquer pedido; sem SaveInfo, salvo Ruling do spike S8)
sistema mostra "Desbloquear o Cofre" ──toque──> AutofillAuthActivity (task do app alvo)
   5 recebe EXTRA_ASSIST_STRUCTURE (só lê) -> repete 1-2 -> RequesterResolver (TOCTOU)
   6 LockScreen: digital (BiometricUnlocker.unlockWithKey) ou senha mestra (Argon2 no repo)
       regras v1: backoff, Clocks.passwordRequired (72 h/reboot), Wrong(0) = bloqueado sem erro
   7 Unlocked -> IdentityPolicy -> ItemMatcher -> matches
       0 itens  : seletor manual + "Associar e preencher" (D3, confirmação)
       1 exato  : segue; >1: seletor na Activity (nunca na lista do app alvo)
       fraco (R14/R15/R31/R5): tela de confirmação com o motivo
   8 setResult(RESULT_OK, Intent(EXTRA_AUTHENTICATION_RESULT = FillResponse com 1 Dataset)); finish
   9 se entrou Locked e MainActivity não está STARTED: repo.lock()  (desbloqueio efêmero, R49)
```

### 3.3 Fluxo com o cofre aberto (raro: janela dividida/PiP)

```
FillEngine: Unlocked + identidade -> ItemMatcher
   para cada match: exige auth (Dataset.setAuthentication -> AutofillAuthActivity em modo "reauth")
        se  Clocks.passwordRequired(state)         (72 h ou reboot)
         ou match fraco (outro host do eTLD+1, http, host sem eTLD+1)
         ou campo web dentro de app que não é navegador (WEB_IN_APP)
         ou serviço de acessibilidade de terceiros ativo
   senão: Dataset com valor direto (usuário+senha), só título+usuário na apresentação
   modo "reauth": se passwordRequired -> repo.lock() e LockScreen pede a senha mestra.
Máximo 10 datasets por resposta.
```

### 3.4 Fluxo de salvar

```
usuário envia o formulário ──> sistema: "Salvar no Cofre?" (UI do sistema, sem biometria)
   CofreAutofillService.onSaveRequest(req, cb)
     1 re-parse dos FillContexts; valores por getAutofillValue() (não getText)
     2 identidade atestada (R39); compat -> descarta; rate limit por pacote (R41)
     3 PendingSaveStore.put(CharArray, TTL 120 s)      ← nada em disco
     4 cb.onSuccess(IntentSender -> SaveConfirmActivity)   ← NUNCA grava aqui
SaveConfirmActivity (hardening, não exportada)
     5 LockScreen se Locked; mostra App/Site, usuário, senha mascarada + tamanho
     6 [Salvar como novo] (padrão)  |  [Atualizar "<item>"…] -> diff mascarado, exige desbloqueio
     7 repo.upsert(item com links do pedinte atestado); PendingSaveStore.clear(); lock efêmero
duas telas: tela 1 (só usuário): SaveInfo FLAG_DELAY_SAVE + clientState{id do campo, sessão};
            tela 2 (senha): SaveInfo normal; no save o usuário vem dos FillContexts anteriores.
```

## 4. Modelo de dados e migração

Arquivo `vault.cofre`: cabeçalho de 88 B (`COFRE1`, versão 1, KDF, salt, nonceVK, VK embrulhada), AADs e AEAD inalterados [06 §1.1]. Só o JSON do corpo evolui:

```
{"v":2,"items":[{ ...campos da v1..., "links":{
    "apps":   [{"pkg":"com.exemplo.app","certs":["<sha256 hex minúsculo, 64>", ...]}],
    "domains":["exemplo.com","login.exemplo.com"] }}]}
```

- `certs` = o conjunto COMPLETO de signatários atuais daquela identidade, ordenado, hex minúsculo de 64 caracteres. Casamento = igualdade de conjuntos (R3). Duas identidades do mesmo pacote (Play × sideload) = dois `AppLink`.
- `domains` = host normalizado (minúsculo, punycode, sem esquema/porta/caminho/ponto final). Domínio registrável é calculado na hora pela PSL; não é armazenado.
- `VaultItem` ganha `val links: ItemLinks = ItemLinks.EMPTY` como último campo, com default (construtores posicionais dos testes não quebram) [06 §1.2].
- **Leitura**: `v` ∈ {1, 2}; qualquer outro valor → `IllegalArgumentException`. Campos novos via `opt*`. Corpo v1 → `links` vazio, mais D8a (domínio derivado de `url`, se parsear como https/host válido).
- **Escrita**: sempre `"v":2`, em `persist`, `create`, `changePassword`. Nenhuma gravação só para migrar.
- **Export/import**: `exportTo` copia bytes (já leva os vínculos); `import` decodifica via `ItemsJson.decode` (v1 e v2); import substitui o cofre (vínculos incluídos), semântica v1 inalterada. Backup v2 importado por v1.0.0 vira "arquivo inválido".
- **Downgrade**: v1.0.0 abrindo corpo v2 falha no `require` de `ItemsJson.decode` e nunca regrava o arquivo (o `unlock` falha antes do `persist`); nada é apagado. Obtainium só sobe versão; README documenta (§9.3).
- Errata de v1 (D15): os arquivos ficam em `filesDir`, não em `noBackupFilesDir` como diz a spec v1 §6.1; `allowBackup=false` + `dataExtractionRules` excluem tudo, então não vaza. A v2 não move arquivos; a errata vai no README e aqui.

## 5. Modelo de ameaça

Tabela de [04 §7] com as correções de [04 V]. Coluna Teste: J = JVM, I = instrumentado, M = roteiro manual no aparelho (§11). Bloqueantes marcados com (B).

| # | Ameaça | Mitigação (regras) | Teste |
|---|---|---|---|
| T1 (B) | App falso com pacote/nome parecido pede credencial (Aonzo) | Só pacote + conjunto de SHA-256; sem mapa pacote→domínio (R3, R8) | J `ItemMatcher` cert diferente; M app falso `…spiketarget` com outra chave |
| T2 (B) | App malicioso declara `webDomain` falso | `webDomain` só de navegador da allowlist (R10, R11) | J `IdentityPolicy`; I app que chama `setWebDomain("banco.exemplo")` |
| T3 | Navegador falso (pacote de browser, outra chave) | Allowlist com certificado (R10) | J pkg `com.android.chrome` + cert errado → `Denied`; M |
| T4 (B) | AutoSpill/AutoFail: WebView do app host, campo nativo, iframes | Webview de não-navegador só por pacote e com confirmação do domínio da página (`WEB_IN_APP`); grupo por origem; só o grupo do campo focado (R11, R17) | J `FormParser` árvore mista; I app com WebView + `EditText` oculto; M |
| T5 | Instant app impostor | `isInstantApp` → nada (R7). **NÃO CONFIRMADO** em aparelho: o comportamento de `getPackageInfo` para instant apps não foi testado [04 V#19]; sem infraestrutura de teste, vale só a recusa | J política com `isInstant=true` |
| T6 | Certificado do app mudou/rotação | Sem match automático; confirmação com fingerprint antigo/novo após desbloqueio (R4, R5) | J; M reassinar APK de teste |
| T7 | Homógrafo/IDN, sufixo de string | Rótulos, punycode, sem aproximado, PSL privada (R12, R13, R16) | J `test_psl` oficial + `exemplo.com` × `evilexemplo.com`, `xn--` |
| T8 | Subdomínio de conteúdo de usuário/takeover | Outro host do mesmo eTLD+1 só com confirmação (R14); PSL PRIVATE separa `a.github.io`/`b.github.io` | J |
| T9 | `http` ou sem scheme | `http` só com confirmação; scheme nulo = sem credencial (R15) | J; M |
| T10 | Overlay/tapjacking na Activity de auth/save | `PlatformHardening`, `filterTouchesWhenObscured`, `setHideOverlayWindows`, atraso de 1 s (R28, R29). `FLAG_SECURE` e untrusted touches NÃO CONFIRMADOS na doc [04 V#18] | M app com `SYSTEM_ALERT_WINDOW` sobre o botão |
| T11 | Task hijacking | `taskAffinity=""`, `noHistory`, `exported=false`, intent explícito (R28); S11 valida com BiometricPrompt | M |
| T12 | A11y maliciosa lê o que foi preenchido | **Aviso + confirmação, sem bloqueio** (D7, R31); UI do Cofre com `setAccessibilityDataSensitive` (v1). Melhor esforço, não garantia | J `AccessibilityProbe`; M serviço de teste |
| T13 | Logs vazam dados | Sem `Log`/`println`; R8; `check-no-log.sh` (R32) | CI; M `adb logcat` no fluxo inteiro |
| T14 | Screenshot/gravação/recentes | `PlatformHardening`, `excludeFromRecents` (R28) | M |
| T15 | Clipboard | Autofill não usa clipboard (R34) | J/lint: nenhuma referência a `ClipboardGuard` em `autofill/` (grep no CI do plano) |
| T16 (B) | Cofre bloqueado revela algo | Resposta idêntica para qualquer pedido; sem índice em claro (R23, R26) | J `FillEngine` bloqueado: plano idêntico com/sem item; I inspeciona o `FillResponse` |
| T17 (B) | Valor secreto na resposta antes de auth | **Corrigido por D5:** bloqueado = nenhum valor; aberto = valor direto só com match exato e política limpa; qualquer gatilho de R24 → `Dataset.setAuthentication` sem valor (R24) | J `FillEngine` (tabela de gatilhos); I inspeciona o `FillResponse` |
| T18 (B) | Save forjado sobrescreve item | `onSaveRequest` não grava; confirmação; padrão novo; update com diff e desbloqueio (R38–R40) | J `SaveDecision`; I `commit()` com credencial igual a item existente |
| T19 | Save de campo que não é login | `SaveInfo` só PASSWORD/USERNAME com senha obrigatória (R37) | J `FormParser`; M cartão/endereço/OTP |
| T20 | Dados em memória após lock | `PendingSaveStore` zera no lock/TTL; sem promessa sobre `String` (R35) | J |
| T21 | Backup/ADB extrai arquivos | Inalterado da v1 (R36) | CI `check-apk.sh` + M `adb backup` |
| T22 | Inline expõe título ao IME | Inline desligado por padrão, opt-in (R27); a doc não garante o comportamento do IME [01 §6] | M |

## 6. Regras normativas (DEVE / NÃO DEVE)

**Identidade** (T1, T3, T5, T6)
- R1. O serviço DEVE derivar o pacote pedinte somente de `AssistStructure.getActivityComponent()`. Até o spike S1 passar, a spec NÃO DEVE chamá-lo de "atestado pelo sistema" [04 V#1].
- R2. NÃO DEVE usar `ViewNode.getIdPackage()`, texto, hint, nome do app ou ícone como identidade.
- R3. DEVE comparar o conjunto COMPLETO de SHA-256 dos certificados atuais (`GET_SIGNING_CERTIFICATES`, `apkContentsSigners`) com o conjunto guardado: hex minúsculo de 64 caracteres, igualdade de conjuntos [04 V#2].
- R4. NÃO DEVE aceitar como atual certificado que só aparece em `signingCertificateHistory`.
- R5. Mudança de certificado DEVE exigir desbloqueio e confirmação mostrando fingerprint antigo e novo; NÃO DEVE migrar em silêncio.
- R6. NÃO DEVE preencher se `getPackageInfo` falhar (inclusive por visibilidade de pacote) ou se a identidade não for verificável [04 V#3].
- R7. NÃO DEVE entregar credencial a instant app (`isInstantApp == true`).
- R8. NÃO DEVE existir mapa embutido pacote→domínio nem casamento por similaridade de nome/pacote.
- R9. Ao criar vínculo de app, DEVE avisar que a autenticidade não é confirmável pelo site e só gravar com consentimento explícito [04 V#2].

**Web** (T2, T3, T4, T7–T9)
- R10. `webDomain`/`webScheme` DEVEM valer só se o pacote for navegador da allowlist: pacote + conjunto de SHA-256 [04 V#5].
- R11. Fora da allowlist DEVE ignorar `webDomain`; WebView de app que não é navegador DEVE casar só itens vinculados ao PACOTE+cert, e, se o grupo focado tem origem web (campo dentro do WebView), DEVE exigir confirmação com o domínio da página (`AuthReason.WEB_IN_APP`), mesmo com match exato; NÃO DEVE preencher campos nativos a partir de um pedido cujo grupo focado é web, nem o inverso (R17).
- R12. O casamento DEVE comparar rótulos do host normalizado (punycode, minúsculo, sem ponto final); NÃO DEVE usar sufixo de string nem "contém".
- R13. DEVE embarcar a PSL (ICANN + PRIVATE) como asset inalterado com SHA-256 fixo, validada com `test_psl.txt`; DEVE exibir a data da lista; DEVE citar MPL 2.0 no README; DEVE ter script de atualização rodado a cada release e falhar o release se a lista tiver mais de 180 dias; NÃO DEVE depender de OkHttp/Guava para isso [04 §2.2, 04 V#15].
- R14. Host igual ao vínculo = casamento exato. Mesmo eTLD+1 com host diferente DEVE exigir confirmação do usuário mostrando o host real.
- R15. Só `https` casa direto. `http` DEVE exigir confirmação com aviso; scheme nulo em navegador da allowlist NÃO DEVE receber credencial (`Denied`; decisão fechada, só o S12 pode abrir exceção por Ruling); hosts sem eTLD+1 válido (IP, `localhost`, `.local`, sem ponto) NÃO DEVEM receber credencial automática (host exato só com confirmação).
- R16. Hosts `xn--` DEVEM ser exibidos em ASCII nas confirmações; NÃO DEVE haver casamento aproximado ou por confusáveis.
- R17. Cada nó/iframe DEVE valer pela própria origem; o preenchimento DEVE cobrir só o grupo de campos de uma origem (a do campo focado) e NÃO DEVE misturar origens [04 V#9].
- R18. Requisição com `FLAG_COMPATIBILITY_MODE_REQUEST` NÃO DEVE receber credencial nem `SaveInfo`; o manifesto NÃO DEVE declarar `compatibility-package` [04 V#5, regra nova 5].

**Associação offline** (T1, T8)
- R19. NÃO DEVE existir `INTERNET` nem consulta a Digital Asset Links; o manifesto mesclado DEVE ser verificado a cada build.
- R20. Vínculos DEVEM nascer só de ação explícita do usuário (salvar, "associar", edição) e DEVEM aparecer como "não verificado pelo site".
- R21. Associar um app a item que já tem outro app DEVE exigir passo extra.
- R22. A derivação de D8a DEVE ser só domínio↔domínio e NÃO DEVE gerar vínculo de pacote.

**Exposição** (T16, T17, T22)
- R23. Bloqueado: DEVE responder só com `FillResponse.setAuthentication`, texto fixo e idêntico, sem revelar existência ou quantidade de itens.
- R24. Aberto: DEVE usar `Dataset.setAuthentication` (sem valor) quando houver qualquer gatilho: `Clocks.passwordRequired` verdadeiro; match fraco (R14, R15); campo web dentro de app que não é navegador (R11); serviço de acessibilidade de terceiros ativo (R31). Sem gatilho, dataset com valor direto, só com match exato. O `FillResponse` NÃO DEVE conter valor secreto quando exigir auth.
- R25. A Activity de autenticação DEVE reutilizar `LockScreen`, `BiometricUnlocker`, `PlatformHardening`, backoff e `Clocks.passwordRequired`, e DEVE reavaliar a identidade do pedinte antes de devolver o resultado (TOCTOU) [04 §1.2].
- R26. A apresentação DEVE mostrar só título e usuário; NÃO DEVE existir índice em claro (domínios, pacotes, títulos, contagens, HMAC).
- R27. Sugestões inline DEVEM vir desligadas por padrão (opt-in nos Ajustes).

**UI sensível** (T10, T11, T14)
- R28. `AutofillAuthActivity` e `SaveConfirmActivity` DEVEM ser `exported=false`, `taskAffinity=""`, `excludeFromRecents`, `noHistory` (sujeito a S11), `configChanges` para rotação, e chamar `PlatformHardening.apply` (`FLAG_SECURE`, recents, `setHideOverlayWindows` só em SDK ≥ 31 com a permissão declarada e tratando `SecurityException`, `filterTouchesWhenObscured`) [04 V#17].
- R29. Botões de salvar, associar e confiar em novo certificado DEVEM descartar toques obscurecidos e só habilitar 1 s depois de exibidos.
- R30. As Activities DEVEM só LER os extras recebidos; NÃO DEVEM reencaminhar intents (hardening do Android 16) [01 §11].
- R31. Com serviço de acessibilidade de terceiros ativo (qualquer serviço habilitado cujo app não seja de sistema, por máscara de todos os feedbacks), DEVE mostrar aviso e pedir confirmação antes de preencher; NÃO DEVE bloquear; DEVE ser documentado como melhor esforço [04 V#16].

**Higiene** (T13, T15, T20, T21)
- R32. NÃO DEVE haver `Log`/`println` nem valor de `AssistStructure`, `AutofillValue`, usuário, senha, pacote, domínio ou id de item em log, exceção ou Toast.
- R33. NÃO DEVE haver segredo em `clientState`, extras de Intent ou Toast. Extras de Intent entre serviço e Activities só levam `mode`, `reason`, `itemId` (UUID aleatório, só com o cofre aberto) e `saveToken` (referência de uso único); a resposta bloqueada leva só `mode`. `clientState` leva só ids de campo e marcador de sessão (e o usuário digitado só se S9 provar que não chega pelos `FillContext`; nunca a senha).
- R34. O fluxo NÃO DEVE usar clipboard nem `ClipboardGuard`.
- R35. `PendingSaveStore` DEVE guardar em `CharArray`, TTL 120 s, zerar no lock e ao concluir; a spec NÃO promete remoção de `String` da memória.
- R36. `allowBackup=false`, `dataExtractionRules` e a ausência de `INTERNET` da v1 DEVEM permanecer.

**Salvar** (T18, T19)
- R37. `SaveInfo` DEVE usar `SAVE_DATA_TYPE_PASSWORD` (com `USERNAME` se houver), campo de senha obrigatório, só em formulário de login ou cadastro (`password`/`new-password`); NÃO DEVE existir para cartão, endereço, OTP, busca, nem para páginas `http` (o vínculo exige `https`).
- R38. `onSaveRequest` NÃO DEVE gravar; DEVE abrir `SaveConfirmActivity` por `SaveCallback.onSuccess(IntentSender)`.
- R39. DEVE ler valores com `getAutofillValue()`; DEVE tratar o pedido como não confiável; o vínculo criado DEVE usar a identidade atestada (pkg+cert, ou navegador da allowlist + host https), nunca o `webDomain` de não-navegador.
- R40. O padrão DEVE ser "salvar como novo"; atualizar DEVE mostrar o diff (senha antiga × nova mascaradas, com tamanho) e exigir desbloqueio; NÃO DEVE existir sobrescrita silenciosa.
- R41. DEVE haver limite de 1 pedido de save por pacote a cada 30 s (os demais são descartados em silêncio).
- R42. Login em duas telas DEVE usar `FLAG_DELAY_SAVE` na tela só-usuário e `clientState`; `setFlags` DEVE ser chamado uma vez com as flags combinadas [05 §7.4].

**Serviço** (T16, perf)
- R43. A heurística de campos DEVE ser função pura (D12), ignorar nós invisíveis, desabilitados ou `isAssistBlocked`, ter lista de negação ("buscar", "pesquisar", "cupom", "confirmar senha", "repita a senha"…) e NÃO DEVE copiar código ou listas de KeePassDX, Bitwarden, Proton Pass ou Keyguard.
- R44. DEVE chamar o callback exatamente uma vez, honrar `CancellationSignal`, responder `onSuccess(null)` quando não houver o que oferecer (nunca `FillResponse` vazio) e NÃO DEVE preencher o próprio pacote.
- R45. NÃO DEVE executar KDF nem desbloquear no serviço; NÃO DEVE ler disco na requisição além de PSL/allowlist já em cache; o serviço só lê `repo.state`.
- R46. O manifesto DEVE ter o serviço como único exportado além do launcher e do `ProfileInstallReceiver`, sem `android:process`; `check-apk.sh` DEVE exigir nome exato e `BIND_AUTOFILL_SERVICE` (D10).
- R47. Dependência nova só se inevitável (D11), com regeneração de verification-metadata e lockfiles e `INTERNET` removida.

**Dados e lock**
- R48. `COFRE1`, KDF, AADs e `parseHeader` NÃO DEVEM mudar; o corpo DEVE ler `v` 1 e 2, gravar sempre 2, nunca gravar só para migrar, e rejeitar outros `v`; import/export DEVEM continuar compatíveis com v1.
- R49. O observer de ciclo de vida do processo DEVE viver em `CofreApp`/`AppGraph`. A Activity que entrou com o cofre bloqueado DEVE chamar `repo.lock()` ao terminar, exceto se `MainActivity` estiver STARTED.
- R50. Backoff, `security.json` e a regra de 72 h/reboot DEVEM ser os da v1 (contador único); `UnlockResult.Wrong(0)` DEVE ser tratado como "bloqueado, sem erro".

**Teste e entrega**
- R51. Cada linha T1–T22 DEVE ter teste (J, I ou M) antes do release; os (B) são bloqueantes.
- R52. O release DEVE ser 2.0.0 por `Release-As: 2.0.0`, com mesmo `applicationId` e mesmo certificado; DEVE atualizar a v1.0.0 pelo Obtainium.
- R53. Os Ajustes DEVEM trazer o que D13 lista e os textos de §10.

## 7. Detecção de campos (D12)

Entrada: `FieldInfo(autofillId, hints, inputType, htmlType, htmlName, htmlId, htmlAutocomplete, idEntry, hint, contentDescription, className, visible, enabled, focused, origin)`. Saída: `FieldRole` ∈ {USERNAME, PASSWORD, NEW_PASSWORD, OTP, OTHER}.

Ordem (primeira que casa vence): (1) `autofillHints` (`username`, `emailAddress`, `newUsername` → usuário; `password` → senha; `newPassword` → nova senha; `smsOTPCode`/`one-time-code` → OTP); (2) `inputType` (variações de senha/e-mail); (3) `htmlInfo` (`autocomplete` `username|email|current-password|new-password`, `type=password|email`); (4) palavras em `idEntry`/`hint`/`contentDescription`/`htmlName`/`htmlId` sem acento e sem caixa: usuário = {usuario, user, login, e-mail, email, conta, cpf, entrar com}, senha = {senha, password, pwd, pass}, negação = {buscar, pesquisar, search, cupom, confirmar, repita, repeat, confirm, nova senha → NEW_PASSWORD}. "Nova senha"/"cadastro" gera NEW_PASSWORD (só `SaveInfo`, sem preenchimento). Se há senha e nenhum usuário explícito, usuário = último campo de texto visível antes da senha. Tela só-usuário e só-senha são válidas. A lista pt-BR/en é escrita do zero na Task 5 (tabela de testes é a especificação).

## 8. Política de resposta (resumo executável)

| Condição | Resposta |
|---|---|
| pacote == `applicationId`, compat, nada reconhecível, `NoVault` | `onSuccess(null)` |
| `Locked` | `setAuthentication` genérico (R23) |
| `Unlocked`, 0 matches | `setAuthentication` para "Escolher no Cofre" só em pedido manual (`FLAG_MANUAL_REQUEST`); senão `FillResponse` só com `SaveInfo` se o formulário for de login ou cadastro (R37), senão `null` |
| `Locked`, S8 falhou | `FillResponse` com um `Dataset` genérico autenticado mais `SaveInfo` (fallback do plano); texto e extras idênticos |
| `Unlocked`, match exato, sem gatilho | `Dataset` com valor (R24) |
| `Unlocked`, match exato com gatilho / match fraco | `Dataset.setAuthentication` sem valor |

## 9. Compatibilidade e rollout

### 9.1 Ativação
`ACTION_REQUEST_SET_AUTOFILL_SERVICE` com `package:io.github.eliaxzen.cofre`; falha da intent → diálogo com o caminho manual (Configurações > Idiomas e entrada > Serviço de preenchimento automático; texto exato do HyperOS vem do spike S6). Não pedir com frequência [01 §13].

### 9.2 Chrome e navegadores
Chrome ≥ 135 só envia ao Cofre se "Preencher usando outro serviço" estiver ligado e o Chrome reiniciado [01 §13, 03 §2.1]. O Cofre NÃO usa `READ_USER_DICTIONARY` nem lê o `ContentProvider` do Chrome: só mostra instrução. Navegadores fora da allowlist são tratados como app comum (R11).

### 9.3 Downgrade e versões
v1.0.0 não abre corpo v2 (falha fechada, nada apagado). Reinstalar a v1 sobre a v2 mantém o arquivo; só a v2.0.0+ o lê. README documenta (R48).

## 10. UX e textos (pt-BR)

- Resposta bloqueada (RemoteViews): **"Desbloquear o Cofre"** (fixo, ícone do app).
- Prompt biométrico do autofill: título **"Preencher com o Cofre"**; senha mestra: tela de bloqueio da v1.
- Cabeçalho da Activity: "Preencher em: <rótulo do app>" ou "Preencher em: exemplo.com". Seletor: "Escolha a conta".
- Aviso permanente nos vínculos: "Associação feita por você, não verificada pelo site."
- Sem vínculo: "Nenhum item está associado a este app. Escolha o item e confirme a associação." Botões: **"Associar e preencher"**, **"Cancelar"**.
- Outro host: "O item foi salvo para exemplo.com, mas esta página é login.exemplo.com. Preencher mesmo assim?" Botões "Preencher" / "Cancelar".
- HTTP: "Esta página não usa HTTPS. Suas credenciais podem ser interceptadas. Preencher mesmo assim?"
- Certificado mudou: "A assinatura deste app mudou." / "Salva: AB:CD:… (primeiros e últimos bytes)" / "Atual: EF:01:…" / "Só confirme se você atualizou o app por uma fonte confiável." Botão **"Confiar na nova assinatura"** (habilita após 1 s).
- Acessibilidade: "Um serviço de acessibilidade de terceiros está ativo (<nome>). Ele pode ler o que for preenchido. Preencher mesmo assim?" Botões "Preencher" / "Cancelar".
- WebView em app: "Este formulário é uma página web (<domínio em ASCII>) dentro do app <rótulo>. Preencher mesmo assim?" Botões "Preencher" / "Cancelar".
- Salvar: título **"Salvar no Cofre?"**; linhas App/Site, Usuário, Senha "••••••••• (N caracteres)"; botões **"Salvar como novo item"** (padrão), **"Atualizar item existente…"** (só se houver item com o mesmo vínculo e usuário), "Cancelar". Atualizar: "Senha atual ••••••••• (12) → nova ••••••••• (16)", botão "Atualizar senha" (exige desbloqueio).
- Ajustes > "Preenchimento automático": estado "Ativo" / "Inativo" / "Outro serviço ativo: <nome>"; botão **"Ativar preenchimento automático"**; "No Chrome: Configurações > Serviços de preenchimento automático > Preencher usando outro serviço, e reinicie o Chrome."; interruptor "Sugestões no teclado (experimental)" desligado; diagnóstico: "Serviço do Cofre ativo: sim/não", "Outro serviço ativo: nenhum/<nome>", "Navegadores reconhecidos instalados: …".
- Tela do item: seção "Preenchimento automático" com "Apps vinculados", "Sites vinculados", "Adicionar site", "Sugerir a partir da URL".

## 11. Estratégia de teste

- **JVM** (JUnit 4, sem Robolectric, fakes à mão, padrão v1 [06 §6]): `ItemsJsonV2Test`, `ItemMatcherTest`, `IdentityPolicyTest`, `HostNormalizerTest`, `PublicSuffixListTest` (com `test_psl.txt` oficial), `SiteMatcherTest`, `FieldClassifierTest` e `FormParserTest` (tabelas), `FillEngineTest` (T16/T17), `SaveDecisionTest` (T18/T19), `AccessibilityProbeTest`, `PendingSaveStoreTest`, `ProcessLockObserverTest`, `BrowserAllowlistTest`, `LockPolicyTest` (desbloqueio efêmero), `test-check-apk.sh` sobre manifestos de exemplo.
- **Instrumentados** (`androidTest`, só no aparelho): adaptador `StructureAdapter` com `ViewStructure` real, `FillResponse` sem valor secreto (T16/T17), `CertDigest` contra `PackageManager`, allowlist × pacotes instalados, latência (`FillLatencyTest`).
- **Roteiro manual** no POCO X7 Pro (Task 17, lista fechada para `qa-check`): app nativo com/sem cert; Chrome (toggle ligado); Firefox; WebView de terceiro + app falso com WebView e `EditText`; login em duas telas (Firefox e app); app falso com mesmo nome/pacote e outro cert; cofre bloqueado (resposta idêntica); typosquat; http; iframe; salvar novo, atualizar, duplicado, formulário de cartão; a11y de teste; overlay; `adb logcat` limpo; `adb backup`; Obtainium.

Metas de desempenho: `onFillRequest` responde bem abaixo do timeout medido em S5 (meta: ≤ 10 % do timeout e nunca > 500 ms, caminho bloqueado ≤ 100 ms com processo quente); zero KDF no serviço com cofre aberto ou fechado; PSL e allowlist carregadas uma vez por processo em `Dispatchers.Default` (parse da PSL ≤ 50 ms alvo); desbloqueio na Activity mantém a meta v1 (< 1 s); abertura da Activity de autenticação ≤ 500 ms após o toque. Medição: `android.os.Trace` (sem log) e `FillLatencyTest`.

## 12. Spike no aparelho (Task 0) — critérios de aceite

| Id | Pergunta (origem) | Aceite |
|---|---|---|
| S1 | `getActivityComponent()` reflete o app real? [04 V#1] | App `spiketarget` com cert B e pacote X; app impostor com nome parecido tenta `setWebDomain`/ViewStructure forjado; o serviço lê sempre o pacote da Activity real. Vale o teste e, quando acessível, a leitura do AOSP (`Session.java`). Se o valor puder ser forjado: R1 vira "NÃO USAR" e a v2 segue o caminho "v2 sem autofill" da tabela de decisões do plano (só a Task 1 vira release) |
| S2 | `getPackageInfo` do serviço sem `QUERY_ALL_PACKAGES` [04 V#3] | `getPackageInfo(pkg, GET_SIGNING_CERTIFICATES)` do pacote que está pedindo funciona em Android 15/16; senão aplica-se a tabela do plano: `<queries>` com intent de launcher mais navegadores e, se ainda falhar, `QUERY_ALL_PACKAGES` (decisão já tomada, com Ruling no ledger) |
| S3 | Activity de auth abre pelo `IntentSender` (BAL) [04 V#14, 01 §11] | Abre sobre o app alvo no Android do POCO (15 e 16 se houver), com e sem `allowCrossUidActivitySwitchFromBelow` |
| S4 | `FLAG_MUTABLE` necessário? [04 V#13] | Teste com `FLAG_IMMUTABLE` falha e com `FLAG_MUTABLE` passa (ou ambos passam); fixa a flag da Task 9 |
| S5 | Timeout de `onFillRequest`/`onSaveRequest` [01 §2] | Serviço que atrasa a resposta em passos de 1 s até o sistema descartar; registra o valor |
| S6 | Caminho no HyperOS, intent, bateria/autostart [01 §13, 05 §5] | Texto exato do caminho; `ACTION_REQUEST_SET_AUTOFILL_SERVICE` funciona e retorna `RESULT_OK`; serviço continua respondendo após 30 min e após force-stop do app |
| S7 | Inline no Gboard; respostas rápidas descartadas [01 §6, 05 §3] | Sugestão inline aparece; medir se resposta < 500 ms é descartada. Se inline não aparecer, a Task 12 é cancelada por Ruling |
| S8 | `setSaveInfo` + `setAuthentication` na mesma resposta [01 §5] | Aceito e o pop-up "Salvar" aparece depois do preenchimento manual; senão a resposta bloqueada usa `Dataset` genérico autenticado mais `SaveInfo` (fallback do plano; `SaveInfo` só na resposta da Activity NÃO é aceitável, pois site novo digitado à mão nunca dispararia o salvar) |
| S9 | Usuário da tela 1 chega nos `FillContext` com `FLAG_DELAY_SAVE`? [01 §7] | `onSaveRequest` lê o usuário da tela 1; senão `clientState` leva o usuário (R33) |
| S10 | `Dataset.Builder(RemoteViews)` legado renderiza no target 37 [01 §4] | Dataset e auth aparecem e preenchem em Android 15/16; senão usar `Presentations` (API 33+) com ramo |
| S11 | `noHistory`+`excludeFromRecents`+`taskAffinity=""` com `BiometricPrompt` [04 §4.8] | A Activity sobrevive ao prompt e ao rotacionar; senão tirar `noHistory` (Ruling) |
| S12 | `webDomain`/`webScheme` reais no Chrome e Firefox [03 §2.1, 04 V#6] | Anota formato (porta? scheme nulo? iframe?) e a flag de compat; ajusta `HostNormalizer` |
| S13 | Opcional, 30 min: provedor de terceiros (KeePassDX/Bitwarden) aparece no Credential Manager do POCO e funciona no Chrome [02 §7] | Só informa a v3; não bloqueia nada |

## 13. Minors da v1 (D15)

### 13.1 Entram na v2 (Task entre parênteses)
`import` zera a VK se `store.write` falhar (T2); `Wrong(0)` tratado na Activity (T10); `IOException` em `BioVault.unlock` não desativa a biometria e `enable()` recria a chave após invalidação (T15); `security.read()` em disco na main/`LockScreen` (T8); rotação com formulário aberto (T10, `configChanges`); `SettingsScreen` com persistência cancelável (T13); regex `MainActivity$` do `check-apk.sh` (T7); divergência `noBackupFilesDir` × `filesDir` (errata, T14); documentação do `PerfSeedReceiver` (T14).

### 13.2 Fora do escopo (vão para a revisão final, T16)
`vaultKeyChanged` sem coletor; `KdfUnavailableException` genérica; folga do calibrador; jank/baseline antigo e variantes de perf duplicadas; SAF + Home e SAF + tela apagada; alarme do clipboard em Doze; `ClipboardGuard.commit()` síncrono; `CofreTextField` com `String`; guarda do seletor após 5 min; `back()` guardado; `contentDescription` do campo secreto; `setAutoLockMs` RMW; release antes do APK anexado; integridade `build`→`sign`; Dependabot × KSP; as 16 baixas de `task-13-security-review.md`.

## 14. Futuro (v3)

Pré-requisito: o teste de 30 min no POCO X7 Pro (S13): um provedor de terceiros aparece nas configurações e funciona no Chrome; se não, a decisão é ficar só no autofill [02 §7]. Candidatos: `CredentialProviderService` só-senha (`TYPE_PASSWORD_CREDENTIAL`, `@RequiresApi(34)`, mesmo motor de casamento, sem `androidx.credentials-play-services-auth`); passkeys só com origem web via navegador privilegiado + allowlist embarcada, recusando apps nativos; verificação DAL por módulo/app companheiro com `INTERNET` isolada (quebra a invariante offline, descartado por ora); índice HMAC com chave Keystore (só se a latência exigir); "nunca salvar para este app".

## 15. Riscos e itens a confirmar

1. S1/S2/S3 podem invalidar premissas (identidade forjável, sem visibilidade de pacote, Activity de auth que não abre). Cada resultado tem decisão pré-tomada na tabela "Decisões pré-tomadas do spike" do plano; só S1 FAIL e S3 sem saída levam ao caminho "v2 sem autofill" (Task 1 como v1.0.1), sem pedir decisão.
2. HyperOS: bateria/autostart pode matar o serviço; caminho de ativação desconhecido até S6.
3. Chrome sem o toggle ligado não chama o Cofre (causa nº 1 de "não funciona"); só instrução, sem detecção.
4. D8a (domínio derivado da `url`): decisão de usabilidade a confirmar pelo dono.
5. Inline depende de IME e possivelmente de `androidx.autofill` (supply chain); Task 12 é condicional.
6. Instant apps (R7/T5) não são testáveis no aparelho; vale a recusa por política.
7. QA exige depuração USB ligada: fazer antes do passo "revogar depuração" do checklist da v1 [06 §9.1].
8. Merge do PR de release do release-please exige bypass do dono (sem checks por ser `GITHUB_TOKEN`) [06 §7.4].
