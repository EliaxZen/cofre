# Cofre v2 — Autofill Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** O Cofre preenche usuário e senha em apps e navegadores, oferece salvar credenciais novas e (bônus) sugere inline, tudo offline, publicado como v2.0.0 e instalado por cima da v1.0.0 pelo Obtainium.

**Architecture:** Um `AutofillService` fino (sem KDF, sem disco) sobre funções puras testáveis na JVM: heurística de campos, política de identidade (pacote + SHA-256 do certificado; domínio só de navegador da allowlist), casamento por eTLD+1 com a PSL embarcada e `FillEngine`. Cofre bloqueado = resposta de autenticação genérica; a Activity de autenticação reutiliza `LockScreen`/`BiometricUnlocker`/`PlatformHardening`. `onSaveRequest` só abre a Activity de confirmação. Vínculos moram no JSON do corpo (`"v":2`); o header `COFRE1` não muda.

**Tech Stack:** Kotlin 2.4.21, AGP 9.5.3, Compose (BOM 2026.12.00), plataforma `android.service.autofill.*`, `java.net.IDN`, PSL como asset, JUnit 4. Sem dependência nova, salvo `androidx.autofill` na Task 12 (condicional).

**Spec:** `docs/superpowers/specs/2026-12-19-cofre-v2-autofill-design.md` (ler inteira, mais a spec v1 `2026-12-18-cofre-design.md`, antes de qualquer task). Pesquisas: `docs/superpowers/research/2026-12-19-v2-autofill/01…06`; `04` prevalece pela seção "Verificação (19/12/2026)". Regras citadas como R1–R53 e decisões como D1–D16 são as da spec.

**Ordem (desvio deliberado da lista pedida):** spike → lock → formato → PSL/matcher → campos → **allowlist** → **check-apk** → LockScreen reutilizável → serviço → Activity de auth → salvar → inline → UI → README → minors → revisão → QA → release. A allowlist e o `check-apk.sh` sobem para antes do serviço: o serviço precisa da allowlist para casar navegadores, e o CI ficaria vermelho (componente exportado novo) se o `check-apk.sh` não fosse estendido antes do manifesto [06 §7.1, ordem sugerida 5].

**Marcador [DONO]:** só estes passos exigem a pessoa física: (a) tocar na digital; (b) ativar o serviço de autofill nas configurações do Android; (c) ligar "Preencher usando outro serviço" no Chrome; (d) no release: mergear o PR do release-please (bypass de admin) e aprovar o Environment `release` pelo Chrome do celular em modo "site para computador". Todo o resto é do agente.

## Global Constraints

- `applicationId` `io.github.eliaxzen.cofre` (debug `.debug`), pacote raiz `io.github.eliaxzen.cofre`; mesmo certificado de assinatura da v1 (fingerprint em `.github/signing-cert-sha256.txt`). `minSdk 30`, `compileSdk 37`, `targetSdk 37`. Kotlin `2.4.21`, AGP `9.5.3`.
- Sem `android.permission.INTERNET` no manifesto mesclado (`tools:node="remove"` mantido); `allowBackup="false"`, `dataExtractionRules` excluindo tudo; sem `android:process`; sem `compatibility-package`.
- Exportados no APK: exatamente `io.github.eliaxzen.cofre.MainActivity`, `androidx.profileinstaller.ProfileInstallReceiver` e o `service` `io.github.eliaxzen.cofre.autofill.CofreAutofillService` com `android:permission="android.permission.BIND_AUTOFILL_SERVICE"`. `AutofillAuthActivity` e `SaveConfirmActivity`: `exported=false`.
- Nenhum `android.util.Log`/`println`/`printStackTrace` em `app/src/main`; nenhum valor de `AssistStructure`, `AutofillValue`, usuário, senha, pacote, domínio ou id de item em log, exceção, Toast ou `clientState`. Extras de Intent entre serviço e Activities só levam `mode`, `reason`, `itemId` (UUID aleatório sem conteúdo, só em resposta com o cofre aberto) e `saveToken` (referência de uso único à memória, nunca o valor); a resposta bloqueada leva só `mode=UNLOCK`.
- Formato: `COFRE1`, versão 1, 88 B de cabeçalho, AADs e KDF inalterados; corpo `{"v":2,"items":[…]}`; leitura de `v` 1 e 2; escrita sempre 2; outros `v` → `IllegalArgumentException`.
- `AppLink.certs` = conjunto completo de signatários atuais, SHA-256 em hex minúsculo de 64 caracteres, ordenado. Domínio guardado = host normalizado (minúsculo, punycode, sem porta/caminho/ponto final).
- Resposta bloqueada: `FillResponse.setAuthentication` com o texto fixo **"Desbloquear o Cofre"**; prompt biométrico do autofill **"Preencher com o Cofre"**; máximo de 10 datasets; Save: máximo 1 pedido por pacote a cada 30 s (30 000 ms); `PendingSaveStore` TTL 120 000 ms; botões de salvar/associar/confiar-no-certificado habilitam após 1 000 ms.
- `PendingIntent` do auth: `FLAG_CANCEL_CURRENT or FLAG_MUTABLE` (a doc oficial proíbe `FLAG_IMMUTABLE`: o sistema preenche `EXTRA_ASSIST_STRUCTURE`), intent explícito e **`requestCode` único por PendingIntent** (contador `AtomicInteger`): `Intent.filterEquals` ignora extras, então dois datasets com o mesmo `requestCode` seriam o mesmo PendingIntent e o segundo cancelaria o primeiro. O `IntentSender` do salvar usa `FLAG_IMMUTABLE` e `requestCode` único. Resultado do auth sempre `setResult(code, Intent)` com extras não nulos (nunca `setResult(code)` sozinho).
- API legada `Dataset.Builder(RemoteViews)` / `FillResponse.setAuthentication(ids, sender, RemoteViews)` em todos os níveis, com `@Suppress("DEPRECATION")` (valor final fixado por S10). Sem `READ_USER_DICTIONARY`, sem `QUERY_ALL_PACKAGES` salvo Ruling do S2.
- PSL: `app/src/main/assets/public_suffix_list.dat` inalterado + `.sha256`; MPL 2.0 no README; no máximo 180 dias de idade no release.
- Textos de UI em pt-BR (os de spec §10, copiados nas tasks); tema preto puro `#000000`.
- Conventional Commits; cada task = branch `feat/v2-tN-<nome>` → PR → merge (main protegida). Versão só muda por `Release-As: 2.0.0` na Task 18; não editar `version.txt` nem `.release-please-manifest.json` à mão.
- Rulings: toda divergência do plano vira entrada `Ruling NN` em `.superpowers/sdd/2026-12-19-cofre-v2-autofill-plan/progress.md` (ledger, dentro do repo `cofre`, fora do git). Antes de usar a API de qualquer lib nova: Context7 + versão estável atual.
- Se um build falhar com executável bloqueado: checar eventos ASR do Defender e pedir ao dono `Add-MpPreference -AttackSurfaceReductionOnlyExclusions <pasta>`. Nunca contornar.
- **Gate** (rodar ao fim de cada task, na raiz do repo, tudo deve passar):
  `./gradlew testDebugUnitTest ktlintCheck lint assembleRelease` → `BUILD SUCCESSFUL`;
  `scripts/check-no-log.sh` → exit 0;
  `scripts/check-apk.sh app/build/outputs/apk/release/app-release-unsigned.apk` → exit 0, imprime `check-apk OK:`.
- Atalhos: `M/` = `app/src/main/kotlin/io/github/eliaxzen/cofre/`; `T/` = `app/src/test/kotlin/io/github/eliaxzen/cofre/`; `AT/` = `app/src/androidTest/kotlin/io/github/eliaxzen/cofre/`; `ASSETS/` = `app/src/main/assets/`.

## Review Focus

1. **`url` lixo em item v1** (`"senha do wifi"`, vazio, só espaços, `javascript:alert(1)`, `http://`) → nenhum domínio derivado, sem exceção, item abre normal. Teste na Task 3.
2. **Formulário com senha + confirmação + campo invisível de captcha/honeypot** → só campos visíveis e habilitados, o oculto nunca é preenchido nem aciona save. Teste na Task 5.
3. **0, 1 e 11+ itens casando** → `null` / um dataset / no máximo 10 datasets, nenhuma resposta vazia. Teste na Task 9.
4. **Usuário cancela a Activity de auth** (Voltar, rotação, toque fora, processo morto durante o desbloqueio) → `RESULT_CANCELED` com extras não nulos, nada gravado, cofre volta `Locked`. Teste na Task 10.
5. **Save com usuário vazio, senha igual à de item existente, dois saves do mesmo app em < 30 s, `onSaveRequest` depois do TTL** → nada gravado sem confirmação, duplicata vira "Atualizar", excedente descartado em silêncio. Teste na Task 11.

---

## File Structure

| Arquivo | Responsabilidade | Task |
|---|---|---|
| `M/security/ProcessLockObserver.kt`, `CofreApp.kt`, `AppGraph.kt`, `MainActivity.kt` | observer de processo, `mainActivityStarted` | 1 |
| `M/vault/ItemLinks.kt`, `VaultItem.kt`, `ItemsJson.kt`, `FileVaultRepository.kt` | formato v2, migração, import | 2 (3 liga a derivação D8a) |
| `M/autofill/domain/HostNormalizer.kt`, `PublicSuffixList.kt`, `SiteMatcher.kt`, `ASSETS/public_suffix_list.dat`, `scripts/update-psl.sh`, `scripts/check-psl.sh` | host, PSL, casamento de site | 3 |
| `M/autofill/IdentityPolicy.kt`, `M/vault/ItemMatcher.kt` | identidade pura, casamento de itens | 4 |
| `M/autofill/FieldInfo.kt`, `FieldClassifier.kt`, `FormParser.kt` | heurística de campos | 5 |
| `ASSETS/browsers.json`, `M/autofill/BrowserAllowlist.kt`, `scripts/collect-browser-certs.sh` | allowlist coletada no aparelho | 6 |
| `scripts/check-apk.sh`, `scripts/check-exported.awk`, `scripts/test-check-apk.sh`, `scripts/testdata/*` | exceção estreita do CI | 7 |
| `M/ui/screens/LockScreen.kt`, `M/security/BiometricUnlocker.kt`, `AppGraph.kt` | `LockScreen` reutilizável, cache de `SecurityState` | 8 |
| `M/autofill/CofreAutofillService.kt`, `StructureAdapter.kt`, `RequesterResolver.kt`, `CertDigest.kt`, `FillEngine.kt`, `ResponseBuilder.kt`, `AccessibilityProbe.kt`, `AuthExtras.kt`, manifesto, `res/xml/autofill_service.xml`, layouts | serviço de preenchimento | 9 |
| `M/autofill/AutofillAuthActivity.kt`, `AuthContent.kt`, `AuthFlow.kt`, `EphemeralLockPolicy.kt` | Activity de autenticação | 10 |
| `M/autofill/SaveConfirmActivity.kt`, `PendingSaveStore.kt`, `SaveDecision.kt`, `SaveInfoPlanner.kt`, `SaveRateLimiter.kt` | salvar | 11 |
| `M/autofill/InlinePresenter.kt`, catálogo/lockfiles | inline (condicional) | 12 |
| `M/ui/screens/AutofillSettingsScreen.kt`, `M/ui/components/LinksEditor.kt`, `AppNav.kt`, `EditScreen.kt`, `DetailScreen.kt`, `SettingsScreen.kt` | UI | 13 |
| `README.md` | docs | 14 |
| `M/security/BiometricUnlocker.kt` (`BioVault`) | minors de biometria | 15 |
| `docs/superpowers/research/2026-12-19-v2-autofill/07…09-*.md` | spike, revisão, QA | 0, 16, 17 |

Grupos paralelos possíveis (worktrees separadas, sem arquivos em comum): após T2: {T3→T4}, {T5}, {T7}; T6 depende de T4 (usa `BrowserTrust`); T8 independe de T3–T7. T9 em diante é sequencial.

---

## Decisões pré-tomadas do spike (nenhum resultado exige parar para perguntar)

A sessão autônoma aplica a coluna "Se FAIL" sozinha e registra a Ruling no ledger. Só o caminho "v2 sem autofill" encerra a execução.

| Id | Se FAIL ou resultado inesperado | Efeito |
|---|---|---|
| S1 | O componente puder ser forjado, ou a leitura do AOSP (`Session.java`, `setActivityComponent`) mostrar que o sistema não sobrescreve o valor. Valem o teste com o `impostor` **e** a leitura do código quando acessível; se a leitura não for possível, vale só o teste, registrado como limitação | **"v2 sem autofill"**: não executar as Tasks 2–18. Mergear só a Task 1 como `fix(security): ...` (lança v1.0.1 pelo release-please), escrever `07-spike-resultados.md` com a evidência e encerrar com relatório. Nada de autofill sem identidade confiável |
| S2 | `getPackageInfo` do pacote pedinte lança `NameNotFoundException` sem visibilidade | 1) declarar no manifesto `<queries><intent><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent></queries>` mais um `<package>` por navegador de `browsers.json`; repetir o S2. 2) Se ainda falhar para apps com launcher, adicionar `android.permission.QUERY_ALL_PACKAGES` (permissão `normal`, distribuição fora da Play, sem relação com `INTERNET`) e registrar Ruling. App sem launcher e invisível continua `UNVERIFIABLE` (fail closed), documentado no README |
| S3 | A Activity de auth não abre sobre o app alvo | Criar o `PendingIntent` com `ActivityOptions` e `setPendingIntentCreatorBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED)` (conferir nível de API no Context7) passado em `PendingIntent.getActivity(..., options.toBundle())`. Se ainda falhar: "v2 sem autofill" como em S1 |
| S4 | A doc oficial já proíbe `FLAG_IMMUTABLE` no auth ("the platform needs to fill in the authentication arguments"). O S4 só confirma | Flag fixa: `FLAG_CANCEL_CURRENT or FLAG_MUTABLE`, intent explícito (`setComponent`/`setPackage`). Se `FLAG_MUTABLE` falhar no aparelho: tratar como S3 |
| S5 | Qualquer valor medido | Metas de §11 valem como estão (≤ 500 ms). Se o timeout medido for menor que 1 s, registrar Ruling e reduzir a meta para 30 % do timeout |
| S6 | `ACTION_REQUEST_SET_AUTOFILL_SERVICE` falha, ou o serviço para de responder após 30 min ou `force-stop` | Intent falha: o botão abre direto o diálogo com o caminho manual do HyperOS observado. Serviço morre: os Ajustes e o README mandam liberar "Autostart" e bateria "Sem restrições" para o Cofre; o diagnóstico (Task 13) mostra esse aviso. Não bloqueia a release |
| S7 | Inline não aparece, ou resposta rápida é descartada | Task 12 cancelada por Ruling (já previsto). Se só a resposta rápida for descartada, o atraso de `500 - elapsed` ms da Task 12 |
| S8 | `setSaveInfo` junto com `setAuthentication` for rejeitado | A resposta bloqueada passa a ser `FillResponse` com **um** `Dataset` genérico (`setValue(id, null, apresentação)` em cada id do grupo, `Dataset.setAuthentication(IntentSender UNLOCK)`) mais `SaveInfo`. Texto e extras idênticos para qualquer pedido (R23). O resultado da Activity vira `Dataset` (preenche direto, sem segundo toque). Vale também como caminho principal se o S10 mostrar que o resultado `FillResponse` exige segundo toque |
| S9 | O usuário da tela 1 não chega nos `FillContext` | `clientState` leva o usuário (exceção prevista em R33), apagado no fim do save; registrar Ruling |
| S10 | `Dataset.Builder(RemoteViews)` não renderiza ou não preenche | `ResponseBuilder` usa `Presentations` (`Dataset.Builder(Presentations)`, `FillResponse.Builder.setAuthentication(ids, sender, Presentations)`) quando `SDK_INT >= 33`, e a API legada abaixo disso. Registrar também se o resultado `FillResponse` da auth pede segundo toque (informativo) |
| S11 | A Activity não sobrevive ao `BiometricPrompt` ou à rotação | Remover só `noHistory`; se ainda falhar, remover também `excludeFromRecents`. Compensar com `finishAndRemoveTask()` no `onStop` quando não houver prompt nem troca de configuração. Registrar Ruling |
| S12 | `webDomain` vem com porta, com caminho, ou `webScheme` nulo | Porta: `HostNormalizer.normalize` descarta `:porta` numérica (1–65535) e o teste de `"exemplo.com:8443"` passa a esperar `"exemplo.com"`. Caminho: usar `hostOfUrl`. `webScheme` nulo em navegador da allowlist: mantém `Denied(BROWSER_WITHOUT_WEB_DOMAIN)` (R15), o navegador entra no README como "não preenche sites" e a Task 17 registra a limitação em vez de FAIL |
| S13 | Qualquer | Só informa a v3 |

### Task 0: Spike no aparelho (D16)

Código descartável: nada daqui entra em `main` exceto o relatório. `Log` é permitido só neste código (branch nunca enviada ao remoto).

**Files:**
- Create (branch `spike/v2-autofill`, nunca mergeada): `app/src/debug/kotlin/io/github/eliaxzen/cofre/spike/SpikeAutofillService.kt`, `SpikeAuthActivity.kt`, `app/src/debug/AndroidManifest.xml` (declara os dois, com `BIND_AUTOFILL_SERVICE`).
- Create (fora do repo, em `C:\Users\Administrator\Documents\GitHub\cofre-qa-apps\`, repo Gradle próprio, nunca enviado): módulos `target` (`applicationId io.github.eliaxzen.cofre.spiketarget`: Activity com login nativo, outra com `WebView`+`EditText` nativo oculto, tela de e-mail e tela de senha separadas), `impostor` (mesmo `label` do `target`, pacote parecido `io.github.eliaxzen.cofre.spiketarge1`, assinado com keystore descartável gerada por `keytool` na pasta de scratch).
- Create (via PR de docs, branch `docs/v2-spike-results`): `docs/superpowers/research/2026-12-19-v2-autofill/07-spike-resultados.md`.

**Interfaces:** Produces: tabela S1–S13 (PASS/FAIL + valor medido) e Rulings que as tasks 2–12 consomem (S1 → R1; S2 → manifesto `<queries>`/`QUERY_ALL_PACKAGES`; S4 → flag do PendingIntent; S5 → metas de desempenho; S6 → texto de ativação e leitura do serviço atual; S7 → Task 12; S8 → onde vai o `SaveInfo`; S9 → R33; S10 → API de apresentação; S11 → `noHistory`; S12 → `HostNormalizer`).

- [ ] **Step 1:** Conferir o aparelho: `adb devices` lista o POCO X7 Pro; `adb shell getprop ro.build.version.release` e `ro.mi.os.version.name` anotados. Criar `git switch -c spike/v2-autofill` a partir de `main`. Criar o ledger `.superpowers/sdd/2026-12-19-cofre-v2-autofill-plan/progress.md`.
- [ ] **Step 2:** Implementar `SpikeAutofillService` (debug) que, em `onFillRequest`, registra com `Log.i("SPIKE", …)` apenas metadados: `getActivityComponent()`, `webDomain`/`webScheme` por nó e flags do `FillRequest`; responde com `setAuthentication` apontando para `SpikeAuthActivity` (PendingIntent com flag configurável por extra do `adb`) e, noutro modo, com um `Dataset` legado `RemoteViews`.
- [ ] **Step 3:** Instalar (`adb install -r`) cofre debug + `target` + `impostor`; ativar o serviço por adb: `adb shell settings put secure autofill_service io.github.eliaxzen.cofre.debug/io.github.eliaxzen.cofre.spike.SpikeAutofillService`.
- [ ] **Step 4:** Executar e registrar cada item (critérios de aceite na spec §12): S1 (impostor chamando `setWebDomain("banco.exemplo")`; confirmar que o pacote lido vem do componente real), S2 (`getPackageInfo(pkg, GET_SIGNING_CERTIFICATES)` do serviço, com e sem `<queries>`), S3 (auth abre sobre o app alvo), S4 (`FLAG_IMMUTABLE` × `FLAG_MUTABLE`), S5 (atraso da resposta de 1 em 1 s até o sistema descartar; idem `onSaveRequest`), S8 (`setSaveInfo` + `setAuthentication`), S9 (`FLAG_DELAY_SAVE` e usuário da tela 1 nos `FillContext`), S10 (RemoteViews legado renderiza e preenche), S12 (Chrome e Firefox: `webDomain`/`webScheme`, porta, iframe, flag de compat; o Chrome precisa de "Preencher usando outro serviço").
- [ ] **Step 5 [DONO]:** S6: o dono ativa o serviço pelo caminho de Configurações do HyperOS e pelo botão que dispara `ACTION_REQUEST_SET_AUTOFILL_SERVICE` (tocando OK no diálogo do sistema); o agente anota o texto exato do caminho, verifica `RESULT_OK`, se `Settings.Secure.getString(contentResolver, "autofill_service")` é legível sem permissão, e se o serviço segue respondendo após 30 min e após `adb shell am force-stop`.
- [ ] **Step 6 [DONO]:** S11 e S3 com biometria: `SpikeAuthActivity` com `noHistory`, `excludeFromRecents`, `taskAffinity=""` abre `BiometricPrompt`; o dono toca na digital; a Activity precisa sobreviver ao prompt e à rotação. S7: com Gboard, conferir inline; testar resposta imediata × atrasada 500 ms.
- [ ] **Step 7:** Opcional, 30 min (S13): instalar KeePassDX ou Bitwarden e ver se aparece como provedor em Configurações > Senhas e contas e se funciona no Chrome. Só anotar.
- [ ] **Step 8:** Restaurar o aparelho: `adb shell settings delete secure autofill_service`; `adb uninstall io.github.eliaxzen.cofre.debug` e dos apps de teste (mantenha os de `cofre-qa-apps` instaláveis por script para a Task 17).
- [ ] **Step 9:** Escrever `07-spike-resultados.md` (tabela S1–S13: resultado, valor, Ruling); para cada FAIL registrar a Ruling no ledger e dizer qual task muda. Aplicar a tabela "Decisões pré-tomadas do spike" acima a cada FAIL; nenhum resultado exige parar para perguntar. S1 FAIL e S3 sem saída encerram pelo caminho "v2 sem autofill" da tabela. Abrir PR só com esse arquivo: `git switch -c docs/v2-spike-results main`, `git add docs/superpowers/research/2026-12-19-v2-autofill/07-spike-resultados.md`, commit `docs: v2 autofill spike results`. Descartar `spike/v2-autofill` (`git branch -D`, sem push).

### Task 1: Corrigir o lock: observer de processo em CofreApp (D9)

**Files:**
- Create: `M/security/ProcessLockObserver.kt`
- Modify: `M/CofreApp.kt`, `M/AppGraph.kt`, `M/MainActivity.kt` (remover `processObserver`, o `addObserver` em `onCreate` e o `removeObserver` em `onDestroy`)
- Test: `T/security/ProcessLockObserverTest.kt`

**Interfaces:**
- Produces:
  - `class ProcessLockObserver(private val onForeground: () -> Unit, private val onBackground: () -> Unit) : DefaultLifecycleObserver` (`onStart` → `onForeground()`, `onStop` → `onBackground()`).
  - `AppGraph.processLockObserver: ProcessLockObserver` (corpo: `onForeground = { autoLock.onAppForeground(); clipboard.clearIfDue() }`, `onBackground = autoLock::onAppBackground`).
  - `@Volatile var AppGraph.mainActivityStarted: Boolean` (setado em `MainActivity.onStart`/`onStop`).
  - `CofreApp.onCreate`: depois de `graph = AppGraph(this)`, `ProcessLifecycleOwner.get().lifecycle.addObserver(graph.processLockObserver)` (uma vez por processo).

- [ ] **Step 1: testes que falham** (`LifecycleRegistry.createUnsafe(owner)` com um `LifecycleOwner` fake; se a versão do lifecycle no catálogo não tiver `createUnsafe`, chamar `onStart/onStop` direto):
  - `stop locks the vault even when no activity ever registered`: `FakeRepo` e `AutoLock` montados como em `AutoLockTest`; repo `Unlocked`; `ON_START` depois `ON_STOP` → repo `Locked`.
  - `start after stop cancels nothing already locked` e `stop while suspendFor is active defers the lock` (reusa a semântica de `AutoLock`).
  - `observer calls foreground on start and background on stop` com lambdas contadoras.
- [ ] **Step 2:** `./gradlew testDebugUnitTest --tests '*ProcessLockObserverTest*'` → FAIL (símbolos não existem).
- [ ] **Step 3:** Implementar conforme as assinaturas; mover o comentário "Without onStart a SAF/BiometricPrompt round trip would leave the deferred lock armed." para `ProcessLockObserver`.
- [ ] **Step 4:** mesmo comando → PASS. Rodar o Gate.
- [ ] **Step 5:** Verificação no aparelho (agente): instalar debug, `adb shell am force-stop io.github.eliaxzen.cofre.debug`, abrir só pelo app (registrar que o lock continua funcionando: abrir, ir para Home, reabrir → tela de bloqueio). O cenário "só autofill" é fechado na Task 10.
- [ ] **Step 6:** Commit `fix(security): lock on process stop even when MainActivity never started`.

### Task 2: Formato v2: vínculos no corpo, migração e import

**Files:**
- Create: `M/vault/ItemLinks.kt`
- Modify: `M/vault/VaultItem.kt`, `M/vault/ItemsJson.kt`, `M/vault/FileVaultRepository.kt` (`import`)
- Test: `T/vault/ItemsJsonV2Test.kt`; ampliar `T/vault/FileVaultRepositoryTest.kt`

**Interfaces:**
- Produces:
  - `data class AppLink(val pkg: String, val certs: List<String>)`; `data class ItemLinks(val apps: List<AppLink> = emptyList(), val domains: List<String> = emptyList()) { val isEmpty: Boolean; companion object { val EMPTY = ItemLinks() } }`.
  - `VaultItem(…, val links: ItemLinks = ItemLinks.EMPTY)` como último parâmetro; `toString` continua sem expor nada.
  - `ItemsJson.VERSION = 2`; `decode` aceita `v` ∈ {1, 2}, senão `IllegalArgumentException`; `encode` sempre `"v":2` e omite `links` quando vazio; `links` lido por `optJSONObject`/`optJSONArray`.

- [ ] **Step 1: testes que falham** (`ItemsJsonV2Test`):
  - `encode writes version 2` (JSON contém `"v":2`).
  - `roundtrip keeps links and unicode`: app `{pkg:"com.exemplo.app", certs:[64×"a", 64×"b"]}`, domínios `["exemplo.com","xn--e1afmkfd.xn--p1ai"]`, título `"Ação 🔐"`.
  - `decode v1 body gives empty links` com o literal `{"v":1,"items":[{"id":"1","title":"t"}]}`.
  - `decode rejects v0 and v3` e `decode rejects malformed json` → `IllegalArgumentException`/`JSONException` conforme o decode atual (manter o comportamento atual para malformado).
  - `empty links are omitted from json`.
- [ ] **Step 2:** testes em `FileVaultRepositoryTest`:
  - `v1 vault file opens and is not rewritten by unlock` (cria o corpo v1 com `VaultCodec`+JSON literal; após `unlock` os bytes do arquivo são idênticos).
  - `first upsert after v1 open writes v2` (arquivo muda, corpo decodificado tem `"v":2`).
  - `import accepts v1 backup and v2 backup`; `import rejects body with v 3` → `ImportResult.InvalidFile`.
  - `export then import keeps links`.
- [ ] **Step 3:** `./gradlew testDebugUnitTest --tests '*ItemsJson*' --tests '*FileVaultRepositoryTest*'` → FAIL.
- [ ] **Step 4:** Implementar. Em `import`: `val opened = …; var committed = false; try { …; committed = true } finally { if (!committed) opened.vk.fill(0) }` (minor T5: VK zerada se `store.write` falhar; no sucesso a VK vira a viva e não é zerada).
- [ ] **Step 5:** mesmo comando → PASS; Gate.
- [ ] **Step 6:** Commit `feat(vault): v2 item links in vault body, lazy migration`.

### Task 3: PSL embarcada, host e casamento de site (R12–R16, R22)

**Files:**
- Create: `M/autofill/domain/HostNormalizer.kt`, `PublicSuffixList.kt`, `SiteMatcher.kt`; `ASSETS/public_suffix_list.dat`, `ASSETS/public_suffix_list.dat.sha256`; `scripts/update-psl.sh`, `scripts/check-psl.sh`; `app/src/test/resources/test_psl.txt`
- Modify: `M/vault/ItemsJson.kt` (derivação D8a), `.github/workflows/release.yml` (passo `scripts/check-psl.sh` no job `build`, depois de `check-no-log.sh`)
- Test: `T/autofill/domain/HostNormalizerTest.kt`, `PublicSuffixListTest.kt`, `SiteMatcherTest.kt`; ampliar `T/vault/ItemsJsonV2Test.kt`

**Interfaces:**
- Produces:
  - `object HostNormalizer { fun normalize(raw: String): String?; fun hostOfUrl(url: String): String? }`: minúsculas (`Locale.ROOT`), tira ponto final, `java.net.IDN.toASCII` (falha → `null`), só `[a-z0-9.-]`, rótulo ≤ 63, host ≤ 253, sem rótulo vazio; `hostOfUrl` aceita `https://…` ou sem esquema (assume https), rejeita `http`, `javascript:` e texto com espaço.
  - `class PublicSuffixList { fun registrableDomain(host: String): String?; val versionDate: String?; companion object { fun parse(dat: String): PublicSuffixList; fun fromAssets(context: Context): PublicSuffixList } }`: algoritmo oficial (regras normais, `*.`, `!`), seções ICANN e PRIVATE; IP, host sem ponto ou que é sufixo público → `null`; `versionDate` = valor da linha `// VERSION:`.
  - `enum class SiteMatch { EXACT, SAME_SITE, NONE }`; `class SiteMatcher(private val psl: PublicSuffixList) { fun match(requestHost: String, savedHost: String): SiteMatch }` (EXACT = hosts iguais; SAME_SITE = mesmo registrável e hosts diferentes; NONE caso contrário; host sem registrável só EXACT).

- [ ] **Step 1:** Baixar a lista e o teste oficial: `curl -fsSL https://publicsuffix.org/list/public_suffix_list.dat -o app/src/main/assets/public_suffix_list.dat` e `curl -fsSL https://raw.githubusercontent.com/publicsuffix/list/main/tests/test_psl.txt -o app/src/test/resources/test_psl.txt`; confirmar o cabeçalho `Mozilla Public License` e as marcas `===BEGIN ICANN DOMAINS===` e `===BEGIN PRIVATE DOMAINS===` (`grep -c`, esperado 1 cada); gravar `sha256sum` em `public_suffix_list.dat.sha256`. Escrever `scripts/update-psl.sh` (repete o download e o hash) e `scripts/check-psl.sh` (hash confere com `.sha256`; data de `// VERSION:` com no máximo 180 dias; senão exit 1 com mensagem).
- [ ] **Step 2: testes que falham:**
  - `HostNormalizerTest`: `"Login.Exemplo.COM."` → `"login.exemplo.com"`; `"раураl.com"` → começa com `"xn--"` e `!= "paypal.com"`; `"exemplo.com:8443"` → `null` (porta fora do contrato; ajustar após S12); `"a b.com"`, `""`, `"-a.com"`, rótulo de 64 chars → `null`; `hostOfUrl("https://Login.Exemplo.com/p?x=1")` → `"login.exemplo.com"`; `hostOfUrl("senha do wifi")`, `("javascript:alert(1)")`, `("http://x.com")`, `("   ")`, `("")` → `null`; `hostOfUrl("exemplo.com")` → `"exemplo.com"`.
  - `PublicSuffixListTest`: roda cada linha de `test_psl.txt` (`checkPublicSuffix(entrada, esperado)`; `null` esperado → `registrableDomain == null`); `registrableDomain("a.github.io") == "a.github.io"` e `("b.github.io")` ≠ ele; `("www.exemplo.com.br") == "exemplo.com.br"`; `("localhost")`, `("192.168.0.1")`, `("com")` → `null`; `parse` do asset real tem `versionDate` não nulo.
  - `SiteMatcherTest`: `exemplo.com`×`evilexemplo.com` NONE; `exemplo.com.evil.com`×`exemplo.com` NONE; `login.exemplo.com`×`exemplo.com` SAME_SITE; `a.github.io`×`b.github.io` NONE; `x.com.br`×`y.com.br` NONE; mesmos hosts EXACT; `localhost`×`localhost` EXACT, `localhost`×`outro` NONE; IP igual EXACT, IP diferente NONE.
  - `ItemsJsonV2Test` (Review Focus 1): corpo v1 com `url` `"https://Login.Exemplo.com/p"` → `links.domains == ["login.exemplo.com"]`; `url` `"senha do wifi"`, `""`, `"   "`, `"javascript:alert(1)"`, `"http://x.com"` → `domains` vazio e sem exceção; corpo v2 NÃO deriva (usa só o que está no JSON).
- [ ] **Step 3:** `./gradlew testDebugUnitTest --tests '*domain*' --tests '*ItemsJson*'` → FAIL.
- [ ] **Step 4:** Implementar. `ItemsJson.decode`: para `v == 1`, `links = ItemLinks(domains = listOfNotNull(HostNormalizer.hostOfUrl(url)))` (D8a: só domínio↔domínio; nunca pacote). Parser da PSL: ignora comentários e linhas vazias, para na primeira palavra após espaço, `Locale.ROOT`.
- [ ] **Step 5:** mesmo comando → PASS; `scripts/check-psl.sh` → exit 0; Gate.
- [ ] **Step 6:** Commit `feat(autofill): public suffix list, host normalization and site matcher`.

### Task 4: Identidade e casamento de itens (R1–R11, R14, R15, R18)

**Files:**
- Create: `M/autofill/IdentityPolicy.kt`, `M/vault/ItemMatcher.kt`
- Test: `T/autofill/IdentityPolicyTest.kt`, `T/vault/ItemMatcherTest.kt`

**Interfaces:**
- Consumes: `HostNormalizer`, `SiteMatcher`, `VaultItem`, `AppLink`, `Category` (Tasks 2 e 3).
- Produces:
  - `fun interface BrowserTrust { fun isTrusted(pkg: String, certs: Set<String>): Boolean }`.
  - `sealed interface Identity { data class App(val pkg: String, val certs: Set<String>) : Identity; data class Web(val browserPkg: String, val host: String, val scheme: String) : Identity; data class Denied(val reason: DenyReason) : Identity }`; `enum class DenyReason { OWN_PACKAGE, COMPAT_MODE, UNVERIFIABLE, INSTANT_APP, BROWSER_WITHOUT_WEB_DOMAIN }`.
  - `object IdentityPolicy { fun resolve(pkg: String?, certs: Set<String>?, isInstantApp: Boolean, compat: Boolean, webDomain: String?, webScheme: String?, ownPackage: String, trust: BrowserTrust): Identity }`. Ordem: pkg nulo/vazio → `UNVERIFIABLE`; `pkg == ownPackage` → `OWN_PACKAGE`; `compat` → `COMPAT_MODE`; `certs` nulo/vazio → `UNVERIFIABLE`; `isInstantApp` → `INSTANT_APP`; se `trust.isTrusted(pkg, certs)`: `webDomain` normalizado + `webScheme` ∈ {`https`,`http`} → `Web`, senão `BROWSER_WITHOUT_WEB_DOMAIN`; se não é navegador: `App(pkg, certs)` ignorando `webDomain`/`webScheme`.
  - `enum class MatchKind { EXACT_APP, EXACT_SITE, SAME_SITE_OTHER_HOST }`; `data class Match(val item: VaultItem, val kind: MatchKind, val weak: Boolean)` (`weak` = host diferente do mesmo eTLD+1, `http`, ou host sem eTLD+1); `class ItemMatcher(private val sites: SiteMatcher) { fun match(items: List<VaultItem>, who: Identity): List<Match>; fun certChanged(items: List<VaultItem>, who: Identity.App): List<VaultItem>; fun manualCandidates(items: List<VaultItem>): List<VaultItem> }`. Só `Category.LOGIN` com `password` não vazio; ordenação EXACT antes de SAME_SITE, depois favorito, depois título; `Denied` → vazio.

- [ ] **Step 1: testes que falham** (`IdentityPolicyTest`, confiança por `BrowserTrust` fake que aceita `("com.android.chrome", {"c1"})`):
  - pacote do Chrome com cert `{"c1"}`, `webDomain="login.exemplo.com"`, `https` → `Web("com.android.chrome","login.exemplo.com","https")`.
  - **T3:** pacote `com.android.chrome` com cert `{"outro"}` → `App(...)` (não navegador) e `webDomain` ignorado.
  - **T2:** pacote `com.fake.app` com `webDomain="banco.exemplo"` → `App("com.fake.app", …)`, nunca `Web`.
  - navegador sem `webDomain` ou com `webScheme=null` → `Denied(BROWSER_WITHOUT_WEB_DOMAIN)`; `compat=true` → `COMPAT_MODE`; `isInstantApp=true` → `INSTANT_APP`; `certs=null` → `UNVERIFIABLE`; `pkg == ownPackage` → `OWN_PACKAGE`; `pkg=null` → `UNVERIFIABLE`.
- [ ] **Step 2:** `ItemMatcherTest`:
  - **T1:** item vinculado a `com.banco.app` com certs `{"a"}`; pedinte `App("com.banco.app", {"b"})` → vazio, e `certChanged` devolve o item; pedinte `App("com.banco.app.fake", {"a"})` → vazio.
  - `app match requires set equality`: item com certs `["a","b"]` × pedinte `{"a"}` → vazio; `{"b","a"}` → `EXACT_APP`.
  - `web exact`: domínio `login.exemplo.com` × `Web(host=login.exemplo.com, https)` → `EXACT_SITE, weak=false`.
  - `web same site other host` → `SAME_SITE_OTHER_HOST, weak=true`; **T8** `a.github.io` × `b.github.io` → vazio; **T7** `exemplo.com.evil.com` → vazio; punycode `xn--…` igual → casa.
  - `http` → `weak=true`; host sem eTLD+1 (`localhost`) igual → `weak=true`.
  - item `CARD`/`NOTE`/`WIFI` ou `LOGIN` com senha vazia nunca casa; item sem `links` nunca casa; ordenação (exato, favorito, título).
  - `Identity.Denied` → vazio; `manualCandidates` = todos os `LOGIN` com senha, favoritos primeiro.
- [ ] **Step 3:** `./gradlew testDebugUnitTest --tests '*IdentityPolicyTest*' --tests '*ItemMatcherTest*'` → FAIL; **Step 4:** implementar; **Step 5:** PASS; Gate.
- [ ] **Step 6:** Commit `feat(autofill): requester identity policy and item matcher`.

### Task 5: Heurística de campos (D12, R17, R43)

**Files:**
- Create: `M/autofill/FieldInfo.kt`, `FieldClassifier.kt`, `FormParser.kt`
- Test: `T/autofill/FieldClassifierTest.kt`, `T/autofill/FormParserTest.kt`

**Interfaces:**
- Produces:
  - `data class FieldInfo(val id: Int, val hints: List<String>, val inputType: Int, val htmlType: String?, val htmlName: String?, val htmlId: String?, val htmlAutocomplete: String?, val idEntry: String?, val hint: String?, val contentDescription: String?, val className: String?, val editable: Boolean, val visible: Boolean, val enabled: Boolean, val assistBlocked: Boolean, val focused: Boolean, val origin: String?)` (`id` = índice estável; o adaptador Android mapeia para `AutofillId`; `origin` = `webDomain` do ancestral mais próximo, `null` para nativo).
  - `enum class FieldRole { USERNAME, PASSWORD, NEW_PASSWORD, OTP, OTHER }`; `object FieldClassifier { fun classify(f: FieldInfo): FieldRole }`.
  - `data class ParsedForm(val usernameId: Int?, val passwordId: Int?, val newPasswordIds: List<Int>, val origin: String?) { val isLogin: Boolean; val isSignup: Boolean }`; `object FormParser { fun parse(fields: List<FieldInfo>): ParsedForm? }`.
- Regras (a tabela de testes é a especificação): ordem hints → `inputType` → HTML → palavras; palavras comparadas sem acento e sem caixa. Usuário: `usuario`, `user`, `login`, `e-mail`, `email`, `conta`, `cpf`. Senha: `senha`, `password`, `pwd`, `pass`. Nova senha: `nova senha`, `new password`, `new-password`, `criar senha`, `crie uma senha`. Negação (→ OTHER): `buscar`, `pesquisar`, `search`, `cupom`, `confirmar`, `confirme`, `repita`, `repeat`, `confirm`. Escrever as listas do zero (R43: nada copiado de KeePassDX/Bitwarden/Proton/Keyguard). Nós `!editable`, `!visible`, `!enabled` ou `assistBlocked` → OTHER. `inputType` com literais: texto `0x1`, `VARIATION_PASSWORD 0x80`, `VISIBLE_PASSWORD 0x90`, `WEB_PASSWORD 0xe0`, `EMAIL_ADDRESS 0x20`, `WEB_EMAIL_ADDRESS 0xd0`, número `0x2` + `NUMBER_VARIATION_PASSWORD 0x10`.
- `FormParser`: grupo = campos com a mesma `origin` do campo `focused` (sem foco: primeiro grupo que tem senha); dentro do grupo, `usernameId` = USERNAME focado/primeiro, ou o último campo de texto editável visível antes da senha; tela só-usuário (USERNAME sem senha) é válida; só NEW_PASSWORD → `isSignup`; só OTP/OTHER → `null`.

- [ ] **Step 1: testes que falham** (`FieldClassifierTest`, tabela `(descrição, FieldInfo, esperado)`):
  - hints: `["password"]`→PASSWORD; `["newPassword"]`→NEW_PASSWORD; `["username"]`/`["emailAddress"]`/`["newUsername"]`→USERNAME; `["smsOTPCode"]`→OTP; `["creditCardNumber"]`→OTHER; hints vencem o tipo (`["username"]` com `inputType` de senha → USERNAME).
  - `inputType`: `0x81`→PASSWORD, `0x91`→PASSWORD, `0xe1`→PASSWORD, `0x12`→PASSWORD, `0x21`→USERNAME, `0xd1`→USERNAME.
  - HTML: `autocomplete="current-password"`→PASSWORD; `"new-password"`→NEW_PASSWORD; `"username"`→USERNAME; `type="password"`→PASSWORD; `type="email"`→USERNAME.
  - palavras: `idEntry="et_senha"`, `hint="Digite sua senha"`, `hint="SENHA"`→PASSWORD; `idEntry="edt_usuario"`, `hint="Usuário"`, `hint="USUARIO"`, `hint="CPF"`, `hint="E-mail ou usuário"`→USERNAME; `hint="Nova senha"`→NEW_PASSWORD; `hint="Confirmar senha"`, `"Repita a senha"`, `"Buscar"`, `"Pesquisar produtos"`, `"Cupom de desconto"`→OTHER; botão (`editable=false`)→OTHER.
  - `visible=false`, `enabled=false`, `assistBlocked=true`→OTHER mesmo com hint de senha.
- [ ] **Step 2:** `FormParserTest`: usuário+senha → `isLogin`; só senha (tela 2) → `usernameId == null`; só usuário (tela 1) → `isLogin`, `passwordId == null`; senha sem usuário explícito → usuário = campo de texto anterior; cadastro (NEW_PASSWORD + confirmação) → `isSignup`, `passwordId == null`; **Review Focus 2:** senha + confirmação + campo invisível `hint="senha"` → o invisível nunca aparece em nenhum id; OTP isolado → `null`; formulário de busca → `null`; **T4/R17:** campos de `origin="banco.exemplo"` e `origin="evil.example"` na mesma árvore, foco no primeiro → só os ids do primeiro grupo; nativo (`origin=null`) + web misturados com foco no web → só o grupo web.
- [ ] **Step 3:** `./gradlew testDebugUnitTest --tests '*FieldClassifierTest*' --tests '*FormParserTest*'` → FAIL; **Step 4:** implementar; **Step 5:** PASS; Gate.
- [ ] **Step 6:** Commit `feat(autofill): pt-BR and en field detection heuristics`.

### Task 6: Allowlist de navegadores coletada no aparelho (D2, R10)

**Files:**
- Create: `scripts/collect-browser-certs.sh`, `ASSETS/browsers.json`, `M/autofill/BrowserAllowlist.kt`, `T/autofill/BrowserAllowlistTest.kt`, `AT/autofill/BrowserAllowlistDeviceTest.kt`

**Interfaces:**
- Consumes: `BrowserTrust` (Task 4).
- Produces: `data class BrowserEntry(val pkg: String, val label: String, val certs: Set<String>)`; `class BrowserAllowlist(private val entries: List<BrowserEntry>) : BrowserTrust { companion object { fun fromJson(json: String): BrowserAllowlist; fun fromAssets(context: Context): BrowserAllowlist }; val packages: List<String> }`. Formato do asset: `{"collectedAt":"AAAA-MM-DD","device":"POCO X7 Pro","browsers":[{"pkg":"…","label":"…","versionName":"…","sha256":["<64 hex minúsculo>"]}]}`; `isTrusted` = pacote igual e conjunto de certs igual ao de alguma entrada daquele pacote; `fromJson` lança `IllegalArgumentException` para SHA que não seja `[0-9a-f]{64}`.

- [ ] **Step 1:** Listar o que há no aparelho: `adb shell pm list packages` filtrado por `com.android.chrome`, `org.mozilla.firefox`, `com.brave.browser`, `com.microsoft.emmx`, `com.sec.android.app.sbrowser`, `com.mi.globalbrowser`, `com.android.browser`, `com.duckduckgo.mobile.android`. Navegador ausente fica fora e é registrado no PR (e em `07-spike-resultados.md`, seção "Allowlist") com a frase "fora da allowlist até ser coletado".
- [ ] **Step 2:** `scripts/collect-browser-certs.sh <pkg>…`: para cada pacote, `adb shell pm path <pkg>` (usar o `base.apk`), `adb pull` para um diretório novo e vazio sob a pasta de scratch (APK é dado não confiável: não executar nada dentro dele), `apksigner verify --print-certs -v <apk>` (de `$ANDROID_HOME/build-tools/*/apksigner`), extrair todas as linhas `certificate SHA-256 digest` dos signatários, e `adb shell dumpsys package <pkg>` para `versionName`; emitir o JSON do formato acima. Rodar para os pacotes presentes e gravar `ASSETS/browsers.json`. Nenhum hash é digitado à mão.
- [ ] **Step 3: testes que falham** (`BrowserAllowlistTest`): `parses sample json`; `trusts pkg with matching cert set`; **T3** `denies com.android.chrome with other cert`; `denies unknown pkg`; `denies subset of cert set`; `rejects non hex or uppercase sha`; `rejects 63 char sha`.
- [ ] **Step 4:** `AT/autofill/BrowserAllowlistDeviceTest` (instrumentado): para cada entrada do asset instalada no aparelho, o conjunto de SHA-256 de `getPackageInfo(pkg, GET_SIGNING_CERTIFICATES).signingInfo.apkContentsSigners` é igual ao do asset (checagem cruzada contra a extração por `apksigner`). Se falhar por visibilidade de pacote, aplicar a Ruling do S2 (`<queries>` com `browsers.json`).
- [ ] **Step 5:** `./gradlew testDebugUnitTest --tests '*BrowserAllowlistTest*'` → FAIL; implementar; → PASS. `./gradlew connectedDebugAndroidTest --tests '*BrowserAllowlistDeviceTest*'` → PASS. Gate.
- [ ] **Step 6:** Commit `feat(autofill): browser allowlist collected from the device`.

### Task 7: check-apk.sh com exceção estreita (D10, R19, R46)

**Files:**
- Create: `scripts/check-exported.awk`, `scripts/test-check-apk.sh`, `scripts/testdata/tree-v1-ok.txt`, `tree-v2-ok.txt`, `tree-service-no-permission.txt`, `tree-service-wrong-permission.txt`, `tree-service-wrong-name.txt`, `tree-extra-exported-receiver.txt`, `tree-foo-mainactivity.txt`, `tree-auth-activity-exported.txt`, `tree-wrong-type-same-name.txt`, `perms-internet.txt`
- Modify: `scripts/check-apk.sh`, `.github/workflows/ci.yml` (passo `scripts/test-check-apk.sh` antes do build)
- Test: `scripts/test-check-apk.sh`

**Interfaces:** `scripts/check-exported.awk` lê o `aapt2 dump xmltree` no stdin e imprime uma linha `<tipo> <nome>` por componente exportado não permitido. Permitidos (nome completo, tipo e, no service, permissão): `activity io.github.eliaxzen.cofre.MainActivity`; `receiver androidx.profileinstaller.ProfileInstallReceiver`; `service io.github.eliaxzen.cofre.autofill.CofreAutofillService` com `:permission` = `android.permission.BIND_AUTOFILL_SERVICE`. O regex antigo `(^|\.)MainActivity$` sai (minor T13).

- [ ] **Step 1:** Gerar a base dos fixtures com o APK atual: `./gradlew assembleRelease` e `aapt2 dump xmltree --file AndroidManifest.xml app/build/outputs/apk/release/app-release-unsigned.apk > scripts/testdata/tree-v1-ok.txt`. Conferir se os nomes saem completos (`io.github…MainActivity`) ou relativos; se relativos, registrar Ruling e aceitar a forma que o `aapt2` realmente emite (nunca um sufixo solto). Derivar os demais fixtures por edição de texto de `tree-v1-ok.txt` (inserir o elemento `service` com `:name`, `:exported(…)=true`, `:permission(…)`; variantes de nome/tipo/permissão; `foo.MainActivity`; Activity `…autofill.AutofillAuthActivity` exportada; `receiver` com o nome do service).
- [ ] **Step 2: testes que falham:** `scripts/test-check-apk.sh` roda o awk em cada fixture e confere: `tree-v1-ok` e `tree-v2-ok` → vazio (OK); todos os outros → saída não vazia citando o componente; `perms-internet.txt` (linha `uses-permission: name='android.permission.INTERNET'`) → falha. Sai com 1 se qualquer expectativa falhar. `bash scripts/test-check-apk.sh` → FAIL (awk ainda não existe).
- [ ] **Step 3:** Implementar `check-exported.awk` (captura `elemento`, `:name(`, `:exported(` e `:permission(` no mesmo estado, como o awk atual) e fazer `check-apk.sh` chamá-lo (`awk -f "$(dirname "$0")/check-exported.awk"`); atualizar o cabeçalho do script (exceção estreita e checagem de `permission`).
- [ ] **Step 4:** `bash scripts/test-check-apk.sh` → PASS; `scripts/check-apk.sh app/build/outputs/apk/release/app-release-unsigned.apk` → `check-apk OK:` (APK v1, sem service ainda). Adicionar o passo no `ci.yml`. Gate.
- [ ] **Step 5:** Commit `ci: narrow exported-component allowlist for the autofill service`.

### Task 8: LockScreen reutilizável e SecurityState em cache (R50, minor T13)

**Files:**
- Modify: `M/ui/screens/LockScreen.kt`, `M/security/BiometricUnlocker.kt` (título do prompt), `M/AppGraph.kt`
- Test: `T/ui/LockLogicTest.kt`

**Interfaces:**
- Produces:
  - `LockScreen(graph: AppGraph, unlocker: BiometricUnlocker, bioTitle: String = "Desbloquear o Cofre")` (assinatura atual + parâmetro com default; `AppNav` não muda).
  - `BiometricUnlocker.unlock(title: String = "Desbloquear o Cofre")` (o `BioVault.unlock` continua com seu título fixo para a v1; o parâmetro só chega ao `BiometricPrompt.PromptInfo`).
  - `internal fun bioAllowed(biometricEnabled: Boolean, available: Boolean, passwordRequired: Boolean): Boolean` e `internal sealed interface LockUi { Success; Error(retryInMs: Long); Wait(retryInMs: Long); Quiet; Damaged }` com `internal fun mapUnlock(r: UnlockResult): LockUi` (`Wrong(0)` → `Quiet`), extraídos do comportamento atual de `LockScreen` sem alterá-lo.
  - `AppGraph.securitySnapshot(): SecurityState` (cópia em memória, lida em IO no `init` e por `suspend fun refreshSecurity()`); `LockScreen` deixa de chamar `security.read()` na main.

- [ ] **Step 1: testes que falham** (`LockLogicTest`): `bioAllowed` (8 combinações; só `true,true,false` → true); `mapUnlock(Ok)`→Success; `mapUnlock(Wrong(0))`→Quiet; `mapUnlock(Wrong(5000))`→Error(5000); `Wait(30000)`→Wait; `Damaged`→Damaged.
- [ ] **Step 2:** `./gradlew testDebugUnitTest --tests '*LockLogicTest*'` → FAIL; **Step 3:** extrair as funções do `LockScreen` atual (`bioAllowed` em `:74-77`, tratamento do resultado do `unlock`) preservando o comportamento; trocar `security.read()` por `graph.securitySnapshot()` e chamar `refreshSecurity()` em `LaunchedEffect` fora da main; **Step 4:** PASS; Gate.
- [ ] **Step 5:** Verificação no aparelho (agente): fluxo da v1 intacto: bloquear, desbloquear por senha e por digital ([DONO] toca na digital).
- [ ] **Step 6:** Commit `refactor(ui): reusable lock screen and cached security state`.

### Task 9: Serviço de preenchimento (R1–R4, R6, R7, R10–R11, R17, R23–R24, R26, R28, R31, R44–R46)

**Files:**
- Create: `M/autofill/CofreAutofillService.kt`, `StructureAdapter.kt`, `RequesterResolver.kt`, `CertDigest.kt`, `FillEngine.kt`, `ResponseBuilder.kt`, `AccessibilityProbe.kt`, `AuthExtras.kt`, `AutofillAuthActivity.kt` (esqueleto: lê extras, `setResult(RESULT_CANCELED, Intent())`, `finish()`), `app/src/main/res/xml/autofill_service.xml`, `res/layout/autofill_item.xml`, `res/layout/autofill_unlock.xml`
- Modify: `app/src/main/AndroidManifest.xml`, `M/AppGraph.kt` (PSL e allowlist carregadas uma vez, `lazy` em `Dispatchers.Default`), `app/src/main/res/values/strings.xml`
- Test: `T/autofill/FillEngineTest.kt`, `AccessibilityProbeTest.kt`, `CertDigestTest.kt`; `AT/autofill/FillResponseInspectTest.kt`, `AT/autofill/FillLatencyTest.kt`

**Interfaces:**
- Consumes: Tasks 2–6, 8; `VaultState`, `Clocks.passwordRequired`.
- Produces:
  - `sealed interface FillPlan { data object Nothing; data object RequireUnlock; data object ManualPicker; data class Datasets(val entries: List<FillEntry>) }`; `data class FillEntry(val item: VaultItem, val authReason: AuthReason?)`; `enum class AuthReason { PASSWORD_REQUIRED, WEB_IN_APP, OTHER_HOST, INSECURE, ACCESSIBILITY }`.
  - `class FillEngine(private val matcher: ItemMatcher) { fun plan(state: VaultState, identity: Identity, form: ParsedForm?, manual: Boolean, passwordRequired: Boolean, a11yThirdParty: Boolean): FillPlan }`. Ordem: `identity is Denied` ou `form == null` → `Nothing`; `NoVault` → `Nothing`; `Locked` → `RequireUnlock` (independente do pedido/itens); `Unlocked`: sem matches → `ManualPicker` se `manual` senão `Nothing`; com matches → até 10 entradas, `authReason` = `PASSWORD_REQUIRED` se `passwordRequired`, senão `WEB_IN_APP` se `identity is App && form.origin != null` (campo web dentro de app que não é navegador: AutoSpill, R11), senão `OTHER_HOST`/`INSECURE` se `weak`, senão `ACCESSIBILITY` se `a11yThirdParty`, senão `null` (valor direto).
  - `object CertDigest { fun sha256Hex(bytes: ByteArray): String; fun canonicalSet(signers: List<ByteArray>): Set<String> }` (hex minúsculo, 64).
  - `class RequesterResolver(private val pm: PackageManager) { fun read(pkg: String): Requester? }`, `data class Requester(val certs: Set<String>, val isInstantApp: Boolean)`: `getPackageInfo(pkg, GET_SIGNING_CERTIFICATES)`, `signingInfo.apkContentsSigners` (todos; nunca `signingCertificateHistory`), `pm.isInstantApp(pkg)`; `NameNotFoundException` → `null`.
  - `data class A11yService(val pkg: String, val label: String, val isSystemApp: Boolean)`; `object AccessibilityProbe { fun firstThirdParty(services: List<A11yService>): A11yService? }` + adaptador sobre `AccessibilityManager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)` (sistema = `ApplicationInfo.FLAG_SYSTEM`).
  - `object AuthExtras { const val MODE = "mode"; const val ITEM_ID = "itemId"; const val REASON = "reason"; const val SAVE_TOKEN = "saveToken" }` e `enum class AuthMode { UNLOCK, PICK, REAUTH }` (nenhum extra carrega segredo).
  - `class StructureAdapter { fun fields(structure: AssistStructure): List<FieldInfo>; fun idOf(index: Int): AutofillId; fun componentPackage(structure: AssistStructure): String? ; fun webInfoOf(index: Int): Pair<String?, String?> }`: percorre `windowNodeCount` → `rootViewNode` → filhos; `origin` = `webDomain` do nó ou do ancestral mais próximo; `editable` por `className`/`inputType`/`htmlInfo`; `focused` por `isFocused`; usa só o último `FillContext`; não guarda `AssistStructure` nem `ViewNode` depois do callback.
  - `ResponseBuilder`: `fun locked(ctx: Context, form: ParsedForm, ids: …, sender: IntentSender): FillResponse` (autenticação com `autofill_unlock.xml`, texto **"Desbloquear o Cofre"**, idêntico sempre); `fun datasets(plan: FillPlan.Datasets, …): FillResponse?` (um `Dataset` por entrada; com `authReason` = `setAuthentication(sender REAUTH)` e **sem valores**; sem motivo = `setValue` de usuário e senha com `filter = null` na senha; apresentação só título + usuário em `autofill_item.xml` com cores `?android:attr/…`). Nunca devolve `FillResponse` vazio (retorna `null`).
- Manifesto (valores exatos):
  ```xml
  <service android:name=".autofill.CofreAutofillService" android:label="@string/app_name"
      android:exported="true" android:permission="android.permission.BIND_AUTOFILL_SERVICE">
    <intent-filter><action android:name="android.service.autofill.AutofillService" /></intent-filter>
    <meta-data android:name="android.autofill" android:resource="@xml/autofill_service" />
  </service>
  <activity android:name=".autofill.AutofillAuthActivity" android:exported="false"
      android:taskAffinity="" android:excludeFromRecents="true" android:noHistory="true"
      android:configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode|density" />
  ```
  `autofill_service.xml`: `<autofill-service android:settingsActivity="io.github.eliaxzen.cofre.MainActivity" />` (sem `supportsInlineSuggestions` até a Task 12; sem `compatibility-package`). `noHistory` e a flag do `PendingIntent` seguem as Rulings de S11 e S4.

- [ ] **Step 1: testes que falham** (`FillEngineTest`, com `FakeRepo`-estado simples e itens de teste):
  - **T16:** `locked plan is identical with and without matching items` (`plan(Locked, App("a",…), …) == plan(Locked, Web(…), …) == RequireUnlock`).
  - `NoVault` → `Nothing`; `Denied` → `Nothing`; `form == null` → `Nothing`.
  - **Review Focus 3:** 0 itens → `Nothing` (e `ManualPicker` com `manual=true`); 1 item → `Datasets` com 1 entrada; 11 itens → exatamente 10.
  - **T17:** `Unlocked` + `passwordRequired=true` → toda entrada com `authReason=PASSWORD_REQUIRED`; match `weak` por outro host → `OTHER_HOST`; `http` → `INSECURE`; `a11yThirdParty` → `ACCESSIBILITY`; **T4/AutoSpill:** `App` com `form.origin="evil.example"` (WebView dentro do app) e item vinculado ao pacote → `WEB_IN_APP`, e `App` com `form.origin=null` → `null`; precedência `PASSWORD_REQUIRED` > `WEB_IN_APP` > `OTHER_HOST`/`INSECURE` > `ACCESSIBILITY`; exato e limpo → `null`.
  - `AccessibilityProbeTest`: lista vazia → `null`; só TalkBack (`isSystemApp=true`) → `null`; serviço de terceiros → devolve o serviço; sistema e terceiros → devolve o de terceiros.
  - `CertDigestTest`: `sha256Hex("abc".toByteArray())` = `ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad`; `sha256Hex(ByteArray(0))` = `e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855`; `canonicalSet` ordena, deduplica e é insensível à ordem de entrada.
- [ ] **Step 2:** `./gradlew testDebugUnitTest --tests '*FillEngineTest*' --tests '*AccessibilityProbeTest*' --tests '*CertDigestTest*'` → FAIL; **Step 3:** implementar as classes puras; PASS. Commit intermediário (mesma branch, Gate parcial `./gradlew testDebugUnitTest ktlintCheck`): `feat(autofill): fill engine, cert digest and accessibility probe`.
- [ ] **Step 4:** Implementar `StructureAdapter`, `RequesterResolver`, `ResponseBuilder` e `CofreAutofillService`: scope próprio `SupervisorJob()+Dispatchers.Default`; callback chamado uma vez (`AtomicBoolean`), `CancellationSignal` cancela o job; `Trace.beginSection("cofre.fill")` nas fases; sem `Log`; `onSuccess(null)` quando `Nothing`; `FLAG_COMPATIBILITY_MODE_REQUEST` → `compat=true`; `FLAG_MANUAL_REQUEST` → `manual=true`; pacote do pedido só de `componentPackage`; nunca chama `repo.unlock` nem KDF (R45); ler `repo.state.value` e `clocks`/`securitySnapshot()` para `passwordRequired` (sem disco). Se a Ruling do S2 pedir, declarar `<queries>`/`QUERY_ALL_PACKAGES` conforme a tabela do spike. `webDomain`/`webScheme` passados a `IdentityPolicy.resolve` vêm do primeiro campo do grupo escolhido pelo `FormParser` (`StructureAdapter.webInfoOf(<índice>)`), nunca da raiz da árvore. Cada `PendingIntent` usa `requestCode` único (contador `AtomicInteger`). `passwordRequired` usa `securitySnapshot()`; snapshot ainda não carregado conta como `passwordRequired = true` (fail closed). A resposta bloqueada leva só `mode=UNLOCK` nos extras.
- [ ] **Step 5:** Instrumentados: `FillResponseInspectTest` monta uma árvore real mínima e confere que a resposta bloqueada tem `authentication` e **nenhum** dataset/valor, e que um dataset com `authReason` não traz `AutofillValue` (T16/T17); `FillLatencyTest` mede `StructureAdapter`+`FormParser`+`FillEngine` sobre 200 nós (meta: mediana ≤ 20 ms; registrar). `./gradlew connectedDebugAndroidTest --tests '*autofill*'` → PASS.
- [ ] **Step 6:** Gate (agora com o service no manifesto: `scripts/check-apk.sh` deve imprimir `check-apk OK:`; se os nomes do `aapt2` divergirem do fixture da Task 7, ajustar e registrar Ruling). Confirmar `aapt2 dump permissions … | grep -c INTERNET` = 0 e `grep -rc compatibility-package app/src/main/res` = 0.
- [ ] **Step 7:** Verificação no aparelho (agente, serviço ativado por `adb shell settings put secure autofill_service …`; **[DONO]** ativa também pelo caminho real em Configurações na Task 13): num app de login nativo, o campo mostra **"Desbloquear o Cofre"**; app Cofre próprio não recebe oferta.
- [ ] **Step 8:** Commit `feat(autofill): autofill service with locked authentication response`.

### Task 10: Activity de autenticação (R5, R9, R14–R16, R20–R21, R25, R28–R31, R49–R50)

**Files:**
- Modify: `M/autofill/AutofillAuthActivity.kt` (implementação completa), `M/MainActivity.kt` (já seta `mainActivityStarted`, Task 1)
- Create: `M/autofill/AuthContent.kt` (Compose), `AuthFlow.kt`, `EphemeralLockPolicy.kt`
- Test: `T/autofill/AuthFlowTest.kt`, `T/autofill/EphemeralLockPolicyTest.kt`, `T/autofill/FingerprintFormatTest.kt`

**Interfaces:**
- Consumes: Tasks 4, 5, 8, 9.
- Produces:
  - `sealed interface AuthStep { data object Unlock; data class Pick(val matches: List<Match>); data class Confirm(val match: Match, val reason: AuthReason); data class Associate(val candidates: List<VaultItem>); data class CertChanged(val item: VaultItem, val current: Set<String>); data object Done }`.
  - `object AuthFlow { fun next(state: VaultState, mode: AuthMode, passwordRequired: Boolean, matches: List<Match>, certChanged: List<VaultItem>, a11yThirdParty: Boolean, webInApp: Boolean, chosen: Match?): AuthStep }` (`webInApp` = identidade `App` com campo web, R11): `!Unlocked` → `Unlock`; `REAUTH` + `passwordRequired` → `Unlock` (a Activity chama `repo.lock()` antes); sem matches e `certChanged` não vazio → `CertChanged`; sem matches → `Associate`; >1 matches sem `chosen` → `Pick`; match único (ou `chosen`): `webInApp` → `Confirm(WEB_IN_APP)`; senão com `weak` → `Confirm(OTHER_HOST|INSECURE)`; senão com `a11yThirdParty` → `Confirm(ACCESSIBILITY)`; senão `Done`.
  - `object EphemeralLockPolicy { fun shouldLockOnFinish(enteredLocked: Boolean, mainActivityStarted: Boolean): Boolean }` = `enteredLocked && !mainActivityStarted`.
  - `fun fingerprintShort(hex: String): String` → `AB:CD:EF:01:…:9A:BC:DE:F0` (4 primeiros e 4 últimos bytes em maiúsculas, `…` no meio).

- [ ] **Step 1: testes que falham:** `AuthFlowTest` (tabela): Locked → `Unlock`; Unlocked + 0 matches + 0 certChanged → `Associate`; 0 matches + 1 certChanged → `CertChanged`; 1 exato → `Done`; 2 exatos → `Pick`, com `chosen` → `Done`; 1 `weak` outro host → `Confirm(OTHER_HOST)`; `http` → `Confirm(INSECURE)`; 1 exato + `a11yThirdParty` → `Confirm(ACCESSIBILITY)`; 1 exato + `webInApp=true` → `Confirm(WEB_IN_APP)` (também com `a11yThirdParty=true`); `REAUTH` + `passwordRequired` → `Unlock`. `EphemeralLockPolicyTest`: (entrou Locked, Main parada) → true; (entrou Locked, Main iniciada) → false; (entrou Unlocked) → false nos dois casos. `FingerprintFormatTest`: 64 hex → `AB:CD:EF:01:…:9A:BC:DE:F0` com os valores do exemplo; hex curto/inválido → string vazia.
- [ ] **Step 2:** `./gradlew testDebugUnitTest --tests '*AuthFlowTest*' --tests '*EphemeralLockPolicyTest*' --tests '*FingerprintFormatTest*'` → FAIL; **Step 3:** implementar as três; PASS. Commit intermediário (Gate parcial `./gradlew testDebugUnitTest ktlintCheck`): `feat(autofill): auth flow, ephemeral lock policy and fingerprint format`.
- [ ] **Step 4:** Implementar `AutofillAuthActivity : FragmentActivity` (`PlatformHardening.apply(this)` primeiro; só LÊ `AutofillManager.EXTRA_ASSIST_STRUCTURE`, `EXTRA_CLIENT_STATE` e `AuthExtras`, sem `startActivity` de intent de extra (R30); recalcula `Identity` com `StructureAdapter`+`RequesterResolver`+`IdentityPolicy` (TOCTOU, R25) e, se divergir do pedido, finaliza `RESULT_CANCELED`; `BiometricUnlocker(this, graph.biometricKey, graph.dir)`; `LockScreen(graph, unlocker, bioTitle = "Preencher com o Cofre")`; `dispatchTouchEvent` chama `graph.autoLock.onUserInteraction()`; `UnlockResult.Wrong(0)` tratado como "bloqueado, sem erro" (via `mapUnlock`); `enteredLocked` capturado no `onCreate`). Telas de `AuthContent` com os textos da spec §10: cabeçalho "Preencher em: …" (host em ASCII/punycode, R16), seletor "Escolha a conta", associação ("Nenhum item está associado a este app. Escolha o item e confirme a associação." + aviso "Associação feita por você, não verificada pelo site." + **"Associar e preencher"**; item que já tem outro app exige segunda confirmação, R21; vínculo sem cert guardado exige consentimento, R9), confirmações de outro host/HTTP/acessibilidade, a de WebView em app ("Este formulário é uma página web (<domínio em ASCII>) dentro do app <rótulo>. Preencher mesmo assim?", botões "Preencher"/"Cancelar", R29), e a de certificado ("A assinatura deste app mudou." com `fingerprintShort` salvo × atual; **"Confiar na nova assinatura"**, só após desbloqueio, R5). Botões de associar/confiar/preencher-com-aviso: `filterTouchesWhenObscured=true` e habilitados 1 000 ms após exibidos (R29). Resultado, por modo: `UNLOCK`/`PICK` (autenticação da `FillResponse`) devolvem em `EXTRA_AUTHENTICATION_RESULT` uma `FillResponse` com 1 `Dataset` com valores (`ResponseBuilder`); `REAUTH` (autenticação de `Dataset`) e o caminho S8-fallback devolvem um `Dataset` com valores, que o sistema preenche direto; sempre `setResult(RESULT_OK, intent)`; cancelar/Voltar → `setResult(RESULT_CANCELED, Intent().putExtras(Bundle.EMPTY))`. Ao terminar (`onDestroy`/`finish`): `if (EphemeralLockPolicy.shouldLockOnFinish(...)) graph.repo.lock()`. Associação grava `repo.upsert(item.copy(links = …, updatedAt = clocks.nowMs()))` com `AppLink(pkg, certs.sorted())` ou domínio normalizado (só `https`).
- [ ] **Step 5:** Manifesto: conferir os atributos da Task 9 (Rulings S11/S4). Gate.
- [ ] **Step 6:** Verificação no aparelho, **[DONO]** toca na digital quando pedido (agente dirige por adb): (a) processo frio só pelo autofill (`adb shell am force-stop …`, focar login no `target`): desbloquear, preencher, voltar → em ≤ 2 s o cofre está `Locked` (prova do D9); (b) **Review Focus 4:** Voltar, rotação, toque fora e `adb shell am kill` durante o desbloqueio → app alvo íntegro, nada gravado, cofre `Locked`; (c) `target` sem vínculo → "Associar e preencher" cria o `AppLink`; (d) `impostor` com o mesmo `label` e outro cert → nada é oferecido (T1); (e) `adb logcat -d | grep -ci "senha\|password"` sem valores.
- [ ] **Step 7:** Commit `feat(autofill): authentication activity with link, confirmation and cert-change flows`.

### Task 11: Salvar e confirmação (R33, R35, R37–R42, D6)

**Files:**
- Create: `M/autofill/SaveConfirmActivity.kt`, `PendingSaveStore.kt`, `SaveDecision.kt`, `SaveInfoPlanner.kt`, `SaveRateLimiter.kt`
- Modify: `M/autofill/FillEngine.kt` (`FillPlan.SaveOnly`), `M/autofill/CofreAutofillService.kt` (`onSaveRequest`), `ResponseBuilder.kt` (`SaveInfo`), `M/AppGraph.kt` (`pendingSaves`, limpar no `onBackground`), manifesto (`SaveConfirmActivity`, mesmos atributos da Task 9)
- Test: `T/autofill/PendingSaveStoreTest.kt`, `SaveDecisionTest.kt`, `SaveInfoPlannerTest.kt`, `SaveRateLimiterTest.kt`

**Interfaces:**
- Produces:
  - `class PendingSave(val identity: Identity, val username: CharArray?, val password: CharArray, val createdAtMs: Long) { fun wipe() }`; `class PendingSaveStore(private val clock: () -> Long, private val ttlMs: Long = 120_000L, private val rng: SecureRandom = SecureRandom()) { fun put(p: PendingSave): String; fun take(token: String): PendingSave?; fun clear() }` (token = 128 bits hex; `take` consome; vencido → `null` e zera; `put` zera o anterior).
  - `class SaveRateLimiter(private val clock: () -> Long, private val windowMs: Long = 30_000L) { fun allow(pkg: String): Boolean }` (mapa limitado a 64 pacotes).
  - `object SaveDecision { fun linksFor(identity: Identity): ItemLinks?; fun existing(items: List<VaultItem>, identity: Identity, username: String?): List<VaultItem>; fun newItem(p: PendingSave, identity: Identity, titleHint: String, id: String, nowMs: Long): VaultItem }`: `App` → `AppLink(pkg, certs.sorted())`; `Web` https → domínio; `Web` http, `Denied` → `null` (sem save); `existing` = itens com o mesmo vínculo e o mesmo usuário (não vazio).
  - `data class SavePlan(val requiredRoles: List<FieldRole>, val delaySave: Boolean)`; `object SaveInfoPlanner { fun plan(form: ParsedForm): SavePlan? }`: login ou cadastro com senha → `PASSWORD`(+`USERNAME`) obrigatório = senha (ou nova senha); só-usuário → `delaySave=true`, obrigatório = usuário; qualquer outro → `null` (R37).
- Regras: `onSaveRequest` NUNCA grava (R38): reanalisa os `FillContext`, lê com `getAutofillValue()` (R39) em `CharArray`, resolve identidade, `SaveRateLimiter.allow(pkg)` falso → `cb.onSuccess()` sem Activity, `SaveDecision.linksFor == null` → `cb.onSuccess()`; senão `PendingSaveStore.put` e `cb.onSuccess(IntentSender → SaveConfirmActivity)` com o token. `SaveInfo` com **um único** `setFlags` combinando `FLAG_DELAY_SAVE` quando aplicável (R42); `clientState` só com ids/marcador (R33; usuário digitado só se o S9 provou que não chega pelos `FillContext`, registrar Ruling). `SaveInfo` vai na resposta bloqueada se o S8 passou; se o S8 falhou, aplica-se o fallback da tabela do spike (resposta com `Dataset` genérico autenticado mais `SaveInfo`). **Cofre aberto sem match** (e `manual=false`): `FillEngine` devolve `FillPlan.SaveOnly` quando `SaveInfoPlanner.plan(form) != null`, e o `ResponseBuilder` monta uma `FillResponse` só com `SaveInfo` (nunca vazia); sem plano de save, `Nothing`. Sem isso, um site novo nunca dispararia o salvar. Nunca em `COMPAT_MODE` nem com identidade `Denied`.
- `SaveConfirmActivity`: mesmos atributos e `PlatformHardening` da Task 10; textos da spec §10 (**"Salvar no Cofre?"**, **"Salvar como novo item"** como padrão, **"Atualizar item existente…"** só se `existing` não vazio; diff "Senha atual ••••••••• (12) → nova ••••••••• (16)"; **"Atualizar senha"** exige o cofre desbloqueado; botões com atraso de 1 000 ms e `filterTouchesWhenObscured`); `LockScreen` se `Locked`; no fim, `pendingSaves.clear()` e `EphemeralLockPolicy`.

- [ ] **Step 1: testes que falham:** `PendingSaveStoreTest`: `take` devolve uma vez e depois `null`; após 120 000 ms `take` → `null` e os arrays ficam zerados; `clear` zera; `put` substitui e zera o anterior; token tem 32 hex. `SaveRateLimiterTest` (**Review Focus 5**): 1º ok, 2º em 29 999 ms negado, em 30 000 ms ok; pacotes diferentes independentes; mapa não passa de 64. `SaveDecisionTest` (**T18**): item com o mesmo `AppLink` e mesmo usuário → `existing` não vazio; usuário diferente → vazio; usuário vazio → vazio; `Web` http → `linksFor == null`; `Denied` → `null`; `newItem` usa `Category.LOGIN` e os vínculos da identidade, nunca `webDomain` de não-navegador. `SaveInfoPlannerTest` (**T19**): login → `[USERNAME?, PASSWORD]` com obrigatório = senha; cadastro → obrigatório = nova senha; só-usuário → `delaySave`; cartão/OTP/busca → `null`. `FillEngineTest` (ampliar): `Unlocked`, 0 matches, `manual=false`, formulário de login → `SaveOnly`; mesmo caso com formulário de busca → `Nothing`; `Locked` continua `RequireUnlock` (sem `SaveOnly`); `Denied` → `Nothing`.
- [ ] **Step 2:** `./gradlew testDebugUnitTest --tests '*PendingSaveStoreTest*' --tests '*SaveDecisionTest*' --tests '*SaveInfoPlannerTest*' --tests '*SaveRateLimiterTest*'` → FAIL; **Step 3:** implementar; **Step 4:** PASS; Gate.
- [ ] **Step 5:** Verificação no aparelho (agente; **[DONO]** digital): `target` com login novo → pop-up do sistema "Salvar" → `SaveConfirmActivity`; **T18:** `commit()` com credencial igual à de item existente → só aparece "Atualizar item existente…", nada muda sem confirmar; login em duas telas (e-mail depois senha) salva o usuário certo; formulário de cartão/endereço/OTP não dispara; `adb logcat -d` sem valores.
- [ ] **Step 6:** Commit `feat(autofill): save flow with confirmation activity`.

### Task 12: Sugestões inline (condicional, bônus de D1)

Pré-condição: S7 PASS (Gboard mostra sugestão inline). Se FAIL: registrar Ruling "inline cancelado", marcar os passos como `[N/A]` e seguir para a Task 13 sem o interruptor.

**Files:**
- Create: `M/autofill/InlinePresenter.kt`; `T/vault/SecurityStateInlineTest.kt`
- Modify: `gradle/libs.versions.toml`, `app/build.gradle.kts`, `gradle/verification-metadata.xml`, `app/gradle.lockfile`, `baselineprofile/gradle.lockfile`, `settings-gradle.lockfile`, `M/vault/SecurityStateStore.kt` (`inlineSuggestions: Boolean = false`), `M/autofill/ResponseBuilder.kt`, `res/xml/autofill_service.xml` (`android:supportsInlineSuggestions="true"`)

**Interfaces:** Produces: `SecurityState.inlineSuggestions` (padrão `false`, R27); `class InlinePresenter { fun presentationFor(request: InlineSuggestionsRequest, index: Int, title: String, subtitle: String, attribution: PendingIntent): InlinePresentation? }`; a resposta bloqueada ganha a `InlinePresentation` de "Desbloquear o Cofre" (obrigatória no fluxo inline) e a Activity de auth recebe o inline só quando o interruptor está ligado e `inlineSuggestionsRequest != null`; se o S7 mostrou descarte de respostas rápidas, atraso de `500 - elapsed` ms por coroutine cancelável (nunca em requisição sem inline).

- [ ] **Step 1:** Consultar Context7 para `androidx.autofill` (`InlineSuggestionUi`, `UiVersions`): versão **estável** atual, manutenção e se o artefato adiciona `INTERNET`. Se `InlineSuggestionUi` puder ser evitado sem fragilidade, registrar Ruling e **não** adicionar dependência (D11).
- [ ] **Step 2: teste que falha:** `SecurityStateInlineTest`: `default is false`; `json roundtrip keeps true`; `reads old security.json without the field as false`. `./gradlew testDebugUnitTest --tests '*SecurityStateInlineTest*'` → FAIL; implementar o campo (leitura tolerante, como os demais `opt*`); PASS.
- [ ] **Step 3:** Se for adicionar a dependência: versão exata no catálogo; `implementation(libs.…)`; regenerar com o comando do README: `./gradlew --write-locks --write-verification-metadata sha256 help assembleRelease testDebugUnitTest lint ktlintCheck assembleDebug assembleDebugAndroidTest :baselineprofile:assemble :app:assembleBenchmarkRelease :app:assembleNonMinifiedRelease :app:dependencies`; revisar o diff (só `sha256`, nenhum `trusted-artifacts`/`lenient`; conferir contra Maven Central/Google Maven os checksums de `.module`/`.pom` que o Linux pede, como no ledger); se a lib trouxer `INTERNET`, `tools:node="remove"` já cobre e o merged manifest é conferido pelo `check-apk.sh`.
- [ ] **Step 4:** Implementar `InlinePresenter` e a integração no `ResponseBuilder`; o caminho de dropdown continua o principal e funciona sem inline.
- [ ] **Step 5:** Gate. Verificação no aparelho com Gboard: sugestão inline aparece com o interruptor ligado e não aparece desligado; desempenho da resposta ≤ meta.
- [ ] **Step 6:** Commit `feat(autofill): optional inline suggestions` (ou `chore: record inline suggestions cancelled` se cancelada, só com a Ruling).

### Task 13: UI de Ajustes e vínculos (D13, R20, R27, R53)

**Files:**
- Create: `M/ui/screens/AutofillSettingsScreen.kt`, `M/ui/components/LinksEditor.kt`, `M/autofill/AutofillStatus.kt`
- Modify: `M/ui/AppNav.kt` (rota `autofill-settings`), `M/ui/screens/SettingsScreen.kt` (linha "Preenchimento automático"; persistência dentro de `NonCancellable`, minor T10), `M/ui/screens/EditScreen.kt`, `M/ui/screens/DetailScreen.kt`, `res/values/strings.xml`
- Test: `T/autofill/AutofillStatusTest.kt`, `T/ui/LinksEditingTest.kt`

**Interfaces:**
- Produces:
  - `sealed interface AutofillState { data object Active; data object Inactive; data class Other(val name: String?) }`; `object AutofillStatus { fun compute(hasEnabled: Boolean, currentServiceFlattened: String?, ownPackage: String): AutofillState }` (`hasEnabled` → `Active`; serviço atual de outro pacote → `Other(nome do pacote)`; nenhum → `Inactive`; serviço ilegível → `Other(null)`).
  - `sealed interface LinkEdit { data class Ok(val links: ItemLinks); data class Invalid(val reason: String) }`; `object LinksEditing { fun addDomain(links: ItemLinks, raw: String): LinkEdit; fun removeDomain(links: ItemLinks, host: String): ItemLinks; fun removeApp(links: ItemLinks, pkg: String, certs: List<String>): ItemLinks; fun suggestFromUrl(url: String): String? }` (`addDomain` normaliza com `HostNormalizer`, rejeita host inválido e duplicado, e rejeita host sem registrável exceto host exato; `suggestFromUrl` = `HostNormalizer.hostOfUrl`).
- Conteúdo da tela (textos de spec §10): estado "Ativo"/"Inativo"/"Outro serviço ativo: <nome>"; botão **"Ativar preenchimento automático"** (`Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:$packageName"))` por `registerForActivityResult`; `ActivityNotFoundException`/falha → diálogo com o caminho manual do S6); instrução do Chrome ("No Chrome: Configurações > Serviços de preenchimento automático > Preencher usando outro serviço, e reinicie o Chrome."); interruptor "Sugestões no teclado (experimental)" (só se a Task 12 não foi cancelada; grava `inlineSuggestions` via `security.update` em `NonCancellable`); diagnóstico: "Serviço do Cofre ativo: sim/não", "Outro serviço ativo: nenhum/<nome>", "Navegadores reconhecidos instalados: …" (de `BrowserAllowlist.packages` × `PackageManager`), data da PSL (`versionDate`). `EditScreen`/`DetailScreen`: seção "Preenchimento automático" com "Apps vinculados" (lista e remover; criar só pelos fluxos de auth/save), "Sites vinculados" (adicionar/remover), "Adicionar site", "Sugerir a partir da URL", aviso "Associação feita por você, não verificada pelo site.". Segredo nunca em rota (`itemId` só).

- [ ] **Step 1: testes que falham:** `AutofillStatusTest` (`hasEnabled=true`→Active; `false`+`null`→Inactive; `false`+`"com.google.android.gms/…"`→`Other("com.google.android.gms")`; ilegível→`Other(null)`). `LinksEditingTest`: `addDomain` normaliza `"Login.Exemplo.com"`; rejeita `"http://x"`, `"a b"`, vazio, duplicado; aceita punycode; `removeApp` remove só a identidade com os mesmos certs; `suggestFromUrl("https://x.com/p")`=`"x.com"`, lixo → `null`.
- [ ] **Step 2:** `./gradlew testDebugUnitTest --tests '*AutofillStatusTest*' --tests '*LinksEditingTest*'` → FAIL; **Step 3:** implementar lógica e telas (`CofreTextField`/`HardenedInput` nos campos; só ids em rotas); **Step 4:** PASS; Gate.
- [ ] **Step 5 [DONO]:** O dono toca em "Ativar preenchimento automático" e aceita o diálogo do sistema (HyperOS pode bloquear o toque injetado por adb); o agente confirma `AutofillStatus` = Ativo, que o fluxo falha com elegância se a intent não existir, e que o diagnóstico lista os navegadores esperados. Depois, no Chrome, **[DONO]** liga "Preencher usando outro serviço" e reinicia o Chrome (anotar o caminho exato na tela do Chrome).
- [ ] **Step 6:** Commit `feat(ui): autofill settings, diagnostics and item link editor`.

### Task 14: README e documentação (R13, R19, R48, D15)

**Files:** Modify `README.md` (única edição obrigatória); a spec v1 não é alterada.

- [ ] **Step 1:** Atualizar a tabela de ameaças e a linha "Só a Activity launcher fica exportada" (README:14): passam a ser exportados o launcher, o `ProfileInstallReceiver` e o `CofreAutofillService` (permissão `BIND_AUTOFILL_SERVICE`).
- [ ] **Step 2:** Nova seção "Preenchimento automático": como ativar (botão nos Ajustes e caminho do HyperOS do S6), Chrome ("Preencher usando outro serviço"), navegadores reconhecidos (de `browsers.json`), limites honestos (senha vai ao app de destino/sistema pelo Binder; serviço de acessibilidade de terceiros pode ler; associação "não verificada pelo site"; sem Digital Asset Links por não ter rede), bateria/autostart do HyperOS.
- [ ] **Step 3:** Seção de licenças: Public Suffix List sob Mozilla Public License 2.0 (link `https://www.mozilla.org/MPL/2.0/`), arquivo embarcado sem modificação, data da lista, e o comando `scripts/update-psl.sh` a rodar a cada release.
- [ ] **Step 4:** Seção de compatibilidade: corpo `"v":2`; v1.0.0 não abre cofre gravado pela v2 (falha fechada, nada é apagado); backups v1 abrem na v2; backups v2 não abrem na v1.
- [ ] **Step 5:** Errata da v1: os arquivos ficam em `filesDir` (não `noBackupFilesDir`) e `allowBackup=false` + `dataExtractionRules` excluem tudo; documentar o `PerfSeedReceiver` exportado só em `benchmarkRelease`/`nonMinifiedRelease` (minor T11) e o comando do `check-apk.sh`.
- [ ] **Step 6:** Verificar: `grep -n "Mozilla Public License" README.md`, `grep -n "CofreAutofillService" README.md`, `grep -n "filesDir" README.md` encontram cada um ao menos uma linha. Gate. Commit `docs: autofill, licenses and v2 format notes`.

### Task 15: Minors de biometria (D15)

**Files:** Modify `M/security/BiometricUnlocker.kt` (`BioVault`); Test: ampliar `T/security/BiometricUnlockerTest.kt` (usa `SoftKey : BioKeyOps`).

- [ ] **Step 1: testes que falham:** `unlock keeps bio.bin on transient IOException and returns null` (hoje `BioVault.unlock` desativa a biometria no `IOException`, `:77-79`); `unlock still disables on authentication failure that invalidates the key` (comportamento atual preservado); `enable recreates the key after KeyPermanentlyInvalidatedException` (o primeiro `enable` depois de digital nova não falha). Ler `BioVault` e `BioKeyOps` antes de escrever os dobros.
- [ ] **Step 2:** `./gradlew testDebugUnitTest --tests '*BiometricUnlockerTest*'` → FAIL; **Step 3:** implementar (separar falha de IO transitória de invalidação da chave; em invalidação, `enable` apaga a chave e cria outra antes de cifrar); **Step 4:** PASS; Gate.
- [ ] **Step 5:** Verificação no aparelho (agente + **[DONO]** digital): ativar biometria, bloquear, desbloquear por digital em ambos os fluxos (app e autofill).
- [ ] **Step 6:** Commit `fix(security): keep biometrics on transient IO errors and recreate key after invalidation`.

### Task 16: Revisão de segurança independente (R51, R1–R53)

**Files:** Create `docs/superpowers/research/2026-12-19-v2-autofill/08-revisao-seguranca.md`.

- [ ] **Step 1:** Rodar a skill `security-review` sobre o diff `v1.0.0..HEAD` (`git diff fe990ad..HEAD`) e registrar os achados.
- [ ] **Step 2:** Despachar um revisor independente (agente novo, sem o contexto desta implementação, modelo mais capaz) com: a spec v2, a tabela T1–T22, a lista de R1–R53 e o diff; pedir veredito por regra (cobre/não cobre) e achados por severidade. Incluir a triagem das 16 baixas de `.superpowers/sdd/2026-12-18-cofre-plan/task-13-security-review.md` e dos itens de spec §13.2 (cada um: corrigir agora ou manter com justificativa).
- [ ] **Step 3:** Verificações mecânicas (todas devem passar): `grep -rnE 'android\.util\.Log|\bLog\.[dviwe]\(|println\(|printStackTrace' app/src/main` → vazio; `grep -rn 'ClipboardGuard' app/src/main/kotlin/io/github/eliaxzen/cofre/autofill` → vazio (R34); `grep -rn 'putString\|putCharSequence' app/src/main/kotlin/io/github/eliaxzen/cofre/autofill` revisado: nenhum valor secreto (R33); `grep -rc compatibility-package app/src/main/res` = 0; `aapt2 dump permissions …release-unsigned.apk | grep -c INTERNET` = 0 e `scripts/check-apk.sh` verde; nenhum mapa pacote→domínio em `ASSETS/` (R8); existência dos testes bloqueantes: T1 (`ItemMatcherTest`), T2 (`IdentityPolicyTest`), T4 (`FormParserTest` + instrumentado), T16 (`FillEngineTest` + `FillResponseInspectTest`), T17 (idem), T18 (`SaveDecisionTest`).
- [ ] **Step 4:** Corrigir cada achado Alta/Média em commits `fix(...)` separados com teste; Baixa corrigida ou listada como "mantida" com motivo. Escrever `08-revisao-seguranca.md` (achado, regra, correção/decisão). Nenhuma Alta/Média aberta para seguir.
- [ ] **Step 5:** Gate. Commit `docs: v2 security review and fixes`.

### Task 17: QA no aparelho (lista fechada, R45, R51)

**Files:** Create `docs/superpowers/research/2026-12-19-v2-autofill/09-qa-aparelho.md`.

Executar com o subagente `qa-check`, passando exatamente esta lista; devolve só falhas. Pré: APK release assinado de teste não existe (usa o debug), apps de `cofre-qa-apps` instalados, depuração USB ligada (fazer antes de qualquer passo do checklist de revogar depuração da v1).

- [ ] **Step 0:** Montar o laboratório (agente, antes de chamar o `qa-check`; tudo em `C:\Users\Administrator\Documents\GitHub\cofre-qa-apps\`, fora do repo `cofre`, nunca enviado). Apps (Gradle próprio, instaláveis por `scripts\install-all.ps1` que o agente escreve): `target` e `impostor` da Task 0; `forger` (`setWebDomain("banco.exemplo")` em `onProvideAutofillStructure`, Q11); `hybrid` (`WebView` carregando a página local `/login` mais `EditText` nativo oculto, Q12/Q13); `twostep` (e-mail e senha em telas separadas, Q18); `cardform` (cartão, endereço e OTP, Q18); `a11y` (serviço de acessibilidade vazio, Q19); `overlay` (`SYSTEM_ALERT_WINDOW` desenhando sobre o botão, T10). Páginas: pasta `pages/` servida por `python -m http.server 8000` com `adb reverse tcp:8000 tcp:8000` (`http://localhost:8000/login.html` para Q8; `iframe.html` com um `<iframe src="http://127.0.0.1:8000/login.html">` para Q9; o item de teste é vinculado a `localhost`, e o campo dentro do iframe `127.0.0.1` não pode ser preenchido). Casos `https`: usar sites públicos reais com formulário de login, sem criar conta nem enviar credenciais reais (Q5 item vinculado a `github.com`, página `https://github.com/login`; Q6 item vinculado a `google.com`, página `https://accounts.google.com`; Q7 item vinculado a `hub.com` e `github.co`, página `https://github.com/login`, nada deve ser oferecido). Se algum fluxo continuar sem laboratório, registrar "não exercido" com o motivo em `09-qa-aparelho.md` e cobri-lo por teste JVM/instrumentado já existente (T1–T22 da tabela), sem parar.
- [ ] **Step 1 [DONO]:** serviço ativo (Task 13), Chrome com "Preencher usando outro serviço", digital cadastrada.
- [ ] **Step 2:** Fluxos Q1–Q20, cada um com PASS/FAIL e evidência curta:
  - Q1 app nativo com vínculo (pkg+cert) preenche; Q2 sem vínculo → "Associar e preencher" (D3) e depois preenche direto; Q3 **T1** `impostor` (mesmo nome, outro cert/pacote) → nada oferecido; Q4 cert trocado → tela "A assinatura deste app mudou." (T6).
  - Q5 Chrome, site https com domínio igual → preenche; Q6 subdomínio de outro host → confirmação "O item foi salvo para …" (T8); Q7 typosquat `exemplo.com.evil.com`/`evilexemplo.com` → nada (T7); Q8 `http` → aviso de HTTPS (T9); Q9 iframe de outra origem não é preenchido (T4); Q10 Firefox (e demais da allowlist instalados): preenche ou registra limitação do bug conhecido de duas telas.
  - Q11 **T2** app que declara `setWebDomain("banco.exemplo")` → nada; Q12 **T4** app com WebView do banco + `EditText` nativo oculto → o nativo nunca recebe; Q13 WebView de app de terceiros com item vinculado ao pacote → só o grupo focado.
  - Q14 **T16** cofre bloqueado: resposta idêntica em site com e sem item; Q15 **T17** `uiautomator dump`/instrumentado: nenhum valor antes de autenticar; Q16 após `adb reboot` a senha mestra é exigida no autofill (a digital sozinha não basta, regra de reboot da v1); a regra de 72 h fica coberta por `FillEngineTest`/`AuthFlowTest` com relógio falso, sem mexer no relógio do aparelho; Q17 backoff compartilhado: 4 erros pela Activity de autofill contam no mesmo contador do app.
  - Q18 salvar: novo, **T18** duplicado → "Atualizar", cartão/OTP não dispara, duas telas (e-mail → senha), 2 saves em < 30 s; Q19 **T12** serviço de acessibilidade de teste → aviso + confirmação, sem bloqueio; **T10** app com `SYSTEM_ALERT_WINDOW` sobre o botão → toque descartado; **T14** screenshot e Recentes pretos; Q20 **T13/T21** `adb logcat -d` e `adb backup` sem dados; inline no Gboard (se Task 12 ativa); Mi Browser (caso presente); desempenho: `FillLatencyTest` e tempo percebido ≤ metas da spec §11; HyperOS: serviço responde após reinício e após 30 min.
- [ ] **Step 3:** Escrever `09-qa-aparelho.md` (tabela Q1–Q20 e T1–T22 com M/J/I e resultado). Falha → correção com teste na task dona, repetir só o fluxo falho. Commit `docs: v2 device QA results`.

### Task 18: Release v2.0.0 e instalação por Obtainium (D14, R52)

**Files:** nenhum arquivo de código; commit vazio e PRs.

- [ ] **Step 1:** Rodar `scripts/update-psl.sh`, `scripts/check-psl.sh` (exit 0) e, se a lista mudou, commit `chore(autofill): update public suffix list`. Gate completo na `main` atualizada.
- [ ] **Step 2:** Commit vazio: `git commit --allow-empty -m "chore: release 2.0.0" -m "Release-As: 2.0.0"`; abrir PR; mergear com **merge commit** (não squash) para o rodapé sobreviver. Conferir que o PR `chore(main): release 2.0.0` do release-please aparece com `version.txt` = `2.0.0` e `CHANGELOG.md` listando `feat` do autofill.
- [ ] **Step 3 [DONO]:** mergear o PR do release-please (bypass de admin; ele não recebe checks por ser criado com `GITHUB_TOKEN`) e aprovar o Environment `release` pelo **Chrome do celular em modo "site para computador"** (o app GitHub não mostra "Review deployments").
- [ ] **Step 4:** Esperar os jobs `build`, `sign`, `publish`. Verificar: a Release `2.0.0` tem `cofre-2.0.0.apk` e `cofre-2.0.0.apk.sha256`; `gh release download 2.0.0 --pattern 'cofre-2.0.0.apk*' --dir <pasta nova e vazia>`; `sha256sum -c`; `apksigner verify --print-certs` com o SHA-256 do certificado igual ao de `.github/signing-cert-sha256.txt`; `scripts/check-apk.sh cofre-2.0.0.apk` → `check-apk OK:` (service exportado, sem `INTERNET`).
- [ ] **Step 5:** No aparelho (v1.0.0 instalada, via `adb`): abrir o Obtainium, atualizar o app do repo `https://github.com/EliaxZen/cofre` (filtro `^cofre-.*\.apk$`) — o agente dirige por `adb shell input`; se o HyperOS bloquear o toque no instalador, **[DONO]** toca em Instalar.
- [ ] **Step 6:** `adb shell dumpsys package io.github.eliaxzen.cofre | findstr versionName` → `versionName=2.0.0`. **[DONO]** abre o Cofre (senha ou digital) e confirma que os itens estão intactos. Agente: no APK de release real (R8, assinado pela CI; o QA da Task 17 rodou no debug), repetir só Q1, Q14, Q18 e Q20 (preencher, resposta bloqueada idêntica, salvar, `logcat` limpo) para pegar problema de minificação; confirmar que um cofre v1 foi lido e só regravado após uma edição (R48).
- [ ] **Step 7:** Registrar no ledger "T15 da v1 cumprida pelo update 1.0.0 → 2.0.0 via Obtainium" e fechar a Task 18. Só depois de tudo isso, checklist final do dono (entregar nesta ordem; o `gh` fica por último porque é o que permite ao agente corrigir algo até o fim): 1) **[DONO]** revogar as autorizações de depuração USB e desligar a depuração no POCO (o agente confirma antes que não resta fluxo de QA nem de release a rodar por adb); 2) **[DONO]** confirmar o backup cifrado da keystore fora do PC; 3) **[DONO]** aprovar releases futuras só no Chrome do celular; 4) **[DONO]** sair do GitHub no navegador do PC; 5) **[DONO]** `gh auth logout` por último.

---

## Cobertura das regras (spec §6 → tasks)

| Regra | Task(s) | Regra | Task(s) | Regra | Task(s) |
|---|---|---|---|---|---|
| R1 | 0, 9, 16 | R19 | 7, 12, 16 | R37 | 11 |
| R2 | 9, 16 | R20 | 10, 11, 13 | R38 | 11 |
| R3 | 4, 9 | R21 | 10 | R39 | 11 |
| R4 | 9, 10 | R22 | 3 | R40 | 11 |
| R5 | 10 | R23 | 9 | R41 | 11 |
| R6 | 0, 4, 9 | R24 | 9, 10 | R42 | 11 |
| R7 | 4, 9 | R25 | 10 | R43 | 5 |
| R8 | 4, 16 | R26 | 9, 16 | R44 | 9 |
| R9 | 10 | R27 | 12, 13 | R45 | 9, 17 |
| R10 | 4, 6 | R28 | 9, 10, 11 | R46 | 7, 9 |
| R11 | 4, 5 | R29 | 10, 11 | R47 | 12, 16 |
| R12 | 3 | R30 | 10, 11 | R48 | 2, 18 |
| R13 | 3, 14, 18 | R31 | 9, 10 | R49 | 1, 10 |
| R14 | 4, 9, 10 | R32 | 9, 10, 11, 16 | R50 | 8, 10 |
| R15 | 3, 4, 10 | R33 | 11, 16 | R51 | 16, 17 |
| R16 | 3, 10 | R34 | 9, 16 | R52 | 18 |
| R17 | 5, 9 | R35 | 11 | R53 | 13 |
| R18 | 4, 9, 11 | R36 | 7, 9 | | |

Ameaças T1–T22: cada uma tem teste nomeado nas tasks 3–11 (J/I) e fluxo manual Q1–Q20 na Task 17; os bloqueantes (T1, T2, T4, T16, T17, T18) são conferidos na Task 16, Step 3.
