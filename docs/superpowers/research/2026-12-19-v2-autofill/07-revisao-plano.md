# Revisão independente da spec e do plano da v2 (19/12/2026)

Escopo: `specs/2026-12-19-cofre-v2-autofill-design.md` e `plans/2026-12-19-cofre-v2-autofill-plan.md` no commit 654681c. Evidência: pesquisas 01–06 (em 04 prevalece "Verificação"), spec v1 como restrição fechada, Context7 (`/websites/developer_android`), repositório (`scripts/check-apk.sh`, `AndroidManifest.xml`, `PlatformHardening.kt`, `AutoLock.kt`, `.github/workflows`) e `gh api` (rulesets). Os rulings do controller (ordem allowlist/check-apk, D8a, http com confirmação sem SaveInfo, dataset direto sem gatilho) foram tratados como dados; só avaliei a coerência.

## Veredito

**Aprovado com ajustes.** A arquitetura, a cobertura R1–R53 e T1–T22 e a ordem das tasks estão sólidas. Havia 4 lacunas Critical (uma de segurança, duas que tornariam o plano inexecutável de forma autônoma e uma que tornaria o salvar inalcançável) e 8 Important. Todos os Critical e Important foram corrigidos no mesmo commit; os Minor ficam registrados abaixo, sem edição.

Contagem: **Critical 4, Important 8, Minor 10.**

## Critical

**C1. AutoSpill por WebView dentro de app (T4 bloqueante) ficava aberto.**
Onde: spec D4/R11/T4; plano Tasks 9 e 10. Item vinculado ao PACOTE era entregue sem aviso a qualquer campo web dentro do WebView do app (página de terceiros, anúncio, login federado), que é o cenário do AutoSpill. R17 só impedia o vazamento nativo→web, não o pacote→página web. A doc oficial manda tratar app com WebView como "app pedindo credencial de domínio" e exigir confirmação.
Correção aplicada: novo `AuthReason.WEB_IN_APP` (precedência `PASSWORD_REQUIRED` > `WEB_IN_APP` > `OTHER_HOST`/`INSECURE` > `ACCESSIBILITY`); `FillEngine` marca quando `identity is App && form.origin != null`; `AuthFlow.next` ganha `webInApp` e devolve `Confirm(WEB_IN_APP)`; textos em spec §10; testes em Task 9 (`FillEngineTest`) e Task 10 (`AuthFlowTest`); D4, R11, R24, §3.3 e T4 ajustados.

**C2. "PARAR e devolver ao controller" em S1/S2 (e fallback ausente em S3, S8, S10, S11, S12).**
Onde: plano Task 0 Step 9; spec §12 S1/S2 e §15 item 1. A sessão autônoma não tem controller para responder.
Correção aplicada: seção "Decisões pré-tomadas do spike" antes da Task 0 com decisão para S1–S13 (lista de fallbacks abaixo); Step 9 e a spec apontam para ela. Único encerramento possível: caminho "v2 sem autofill" (Task 1 como v1.0.1).

**C3. O fluxo de salvar não era alcançável nos estados mais comuns.**
Onde: spec §8 e §3.4; plano Tasks 9 e 11. (a) Cofre bloqueado: se o S8 falhasse, o `SaveInfo` só viria da Activity de auth; o usuário que digita a credencial de um site novo nunca toca em "Desbloquear o Cofre", logo nunca há pop-up de salvar. (b) Cofre aberto sem match: `FillEngine` devolvia `Nothing` → `onSuccess(null)`, sem `SaveInfo`.
Correção aplicada: fallback do S8 = `FillResponse` com `Dataset` genérico autenticado mais `SaveInfo` (idêntico para qualquer pedido); novo `FillPlan.SaveOnly` (resposta só com `SaveInfo`) para cofre aberto sem match quando `SaveInfoPlanner` aceita o formulário; testes em `FillEngineTest`; spec §8 e S8 atualizados.

**C4. Task 17 dependia de apps e páginas de QA que nenhuma task cria.**
Onde: plano Task 17 (Q1–Q20, T10, T11, T12). Só `target` e `impostor` eram criados (Task 0). Faltavam `forger`, `hybrid` (WebView + `EditText` oculto), `twostep`, `cardform`, `a11y`, `overlay` e páginas web (http, iframe, https).
Correção aplicada: Task 17 Step 0 "Montar o laboratório" com a lista de apps, páginas locais (`python -m http.server` + `adb reverse`), casos https em sites públicos reais sem enviar credenciais, e regra "não exercido, coberto por teste JVM/instrumentado" em vez de parar.

## Important

**I1. Contradição sobre `itemId` em extras.** Plano Global Constraints proibia "id de item em ... extras" e `AuthExtras.ITEM_ID` o usava; spec R33 só falava de "segredo". Corrigido: lista fechada de extras permitidos (`mode`, `reason`, `itemId` UUID só com cofre aberto, `saveToken`), bloqueada leva só `mode` (Global Constraints e R33).

**I2. `PendingIntent` sem `requestCode` único.** `Intent.filterEquals` ignora extras; com `FLAG_CANCEL_CURRENT` e `requestCode` repetido, o segundo dataset REAUTH cancelava o primeiro (e uma resposta nova cancelava a anterior ainda visível). Corrigido: `requestCode` único por `AtomicInteger` (Global Constraints, Task 9 Step 4). Também: S4 já está resolvido pela doc oficial ("Do not make the provided pending intent immutable"); flag fixada em `FLAG_CANCEL_CURRENT or FLAG_MUTABLE`, e o `IntentSender` do salvar usa `FLAG_IMMUTABLE`.

**I3. Resultado da auth por modo não especificado.** Doc: resultado `Dataset` preenche direto e substitui o dataset; resultado `FillResponse` atualiza a resposta (o dropdown reaparece, possível segundo toque). Corrigido na Task 10 Step 4: `UNLOCK`/`PICK` → `FillResponse` com 1 `Dataset`; `REAUTH` e o fallback S8 → `Dataset`. O S10 registra se o segundo toque ocorre (informativo).

**I4. R15 × Task 4 sobre `webScheme` nulo.** R15 dizia "host exato só com confirmação"; Task 4 negava (`Denied`). Corrigido: spec R15 = `Denied` (decisão fechada); S12 pode abrir exceção por Ruling, com Firefox documentado como limitação se o scheme vier nulo.

**I5. Origem do `webDomain` no `IdentityPolicy`.** O plano não dizia de qual nó vinha o domínio passado. Corrigido (Task 9 Step 4): do primeiro campo do grupo escolhido pelo `FormParser`, nunca da raiz (AutoFail).

**I6. Tasks 9 e 10 grandes demais para um implementador.** Task 9 junta 9 classes, manifesto, layouts e testes instrumentados; Task 10 junta fluxo puro, Compose e Activity. Corrigido sem renumerar: commit intermediário após a parte pura de cada uma (com Gate parcial), PR único por task.

**I7. Ordem do checklist final do dono.** O plano listava `gh auth logout` primeiro e depurar por último. Corrigido (Task 18 Step 7): depuração USB, backup da keystore, aprovação só no celular, sair do GitHub no PC e `gh auth logout` por último, todos [DONO].

**I8. Release de R8 nunca era exercitado.** O QA (Task 17) roda no debug; o release minificado só nasce na Task 18. Corrigido (Task 18 Step 6): repetir Q1, Q14, Q18 e Q20 no APK real. Q16 também foi corrigido: "72 h simuladas" mexendo no relógio era ambíguo; vale `adb reboot` no aparelho e `FillEngineTest`/`AuthFlowTest` com relógio falso para as 72 h.

## Minor (sem edição)

- M1. Task 16 Step 3: acrescentar `grep -rn 'getIdPackage' app/src/main` vazio (R2 não tem verificação mecânica).
- M2. Task 3: o teste com `test_psl.txt` precisa normalizar entrada e esperado (`IDN.toASCII` + minúsculas) porque o arquivo oficial usa Unicode; linhas vazias, `.com` e `example..com` esperam `null`. Registrar no teste.
- M3. R44 (callback uma vez, `CancellationSignal`) só tem implementação, sem teste. Extrair `OnceCallback` puro com teste JVM.
- M4. R21, R25 (TOCTOU) e R29 (atraso de 1 s) sem teste JVM; extrair `needsSecondConfirm` e `sameIdentity` como funções puras na Task 10.
- M5. Task 0 Step 1: o `adb shell input` no HyperOS exige "Depuração USB (Configurações de segurança)"; sem ela todo passo de toque vira [DONO]. Acrescentar como pré-requisito [DONO].
- M6. `AppGraph.securitySnapshot()` é lido fora da main (serviço em `Dispatchers.Default`): deve ser `@Volatile`/imutável. O fail-closed de snapshot não carregado foi incluído na Task 9.
- M7. `java.net.IDN` implementa IDNA2003; casos de borda de UTS 46 (ß, final sigma) ficam fora. Aceitável porque nunca há casamento aproximado, mas documentar em `HostNormalizer`.
- M8. Navegador da allowlist que rotacionar o certificado deixa de ser confiável (fail closed) até nova release; README deve dizer isso.
- M9. PR title de cada task deve ser o Conventional Commit da task, para o `CHANGELOG` do release-please listar os `feat`.
- M10. `D8a`: `url` com `www.` gera vínculo `www.exemplo.com`, e `exemplo.com` cai em SAME_SITE (confirmação). Usabilidade, não segurança; já está em §15 item 4.

## Verificações sem achado

- API Android (Context7): `FillResponse.setAuthentication` + `EXTRA_AUTHENTICATION_RESULT` (resultado `FillResponse` ou `Dataset`, `setResult(code, Intent)` com extras não nulos) confere; `SaveCallback.onSuccess(IntentSender)` roda no contexto da Activity preenchida; `FLAG_DELAY_SAVE` entrega os `FillContext` em pedidos futuros e a `clientState` mais recente prevalece; `setFlags` combinado em uma chamada correto; `HIDE_OVERLAY_WINDOWS` e `setHideOverlayWindows` (SDK ≥ 31) já existem no manifesto e em `PlatformHardening` (v1), então R28 só reutiliza; `BIND_AUTOFILL_SERVICE`, intent-filter e `<autofill-service settingsActivity>` corretos. Presentations 33+ vs RemoteViews coberto pelo S10 com fallback.
- `lifecycle-process` já está no catálogo; `AutoLock` é main-thread e o `ProcessLockObserver` roda na main.
- Ruleset de `main` permite merge commit e exige o check `build`: o `Release-As` do commit vazio sobrevive; sem linear history.
- `check-apk.sh` atual só barra `INTERNET` e exportados; `QUERY_ALL_PACKAGES` (se o S2 exigir) passa sem mudar o script.
- Formato: `COFRE1` e AADs intocados; v1.0.0 falha fechada em corpo v2; backup v1 abre na v2; verification-metadata só sha256 e lockfiles confinados à Task 12 condicional.

## Fallbacks propostos para o spike (aplicados em "Decisões pré-tomadas do spike")

| Id | Fallback |
|---|---|
| S1 | "v2 sem autofill": só a Task 1 vira v1.0.1; relatório com a evidência |
| S2 | `<queries>` de launcher + navegadores; depois `QUERY_ALL_PACKAGES`; sem launcher = `UNVERIFIABLE` |
| S3 | `ActivityOptions` com `setPendingIntentCreatorBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED)`; se falhar, "v2 sem autofill" |
| S4 | Flag fixa `FLAG_CANCEL_CURRENT or FLAG_MUTABLE` (doc oficial); se falhar, tratar como S3 |
| S5 | Metas ≤ 500 ms; se timeout < 1 s, meta = 30 % do timeout |
| S6 | Diálogo com o caminho manual; aviso de autostart e bateria "Sem restrições" nos Ajustes e README |
| S7 | Task 12 cancelada; se só a resposta rápida cai, atraso `500 - elapsed` ms |
| S8 | `Dataset` genérico autenticado mais `SaveInfo` na resposta bloqueada |
| S9 | Usuário em `clientState` (exceção de R33), apagado no fim |
| S10 | `Presentations` em SDK ≥ 33, legado abaixo |
| S11 | Tirar `noHistory`, depois `excludeFromRecents`; `finishAndRemoveTask()` no `onStop` |
| S12 | Porta descartada no `HostNormalizer`; scheme nulo mantém `Denied` e vira limitação documentada |
| S13 | Informativo |
