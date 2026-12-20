# Revisão de segurança da v2 (Task 16)

Escopo: `git diff v1.0.0..HEAD` com main + T11 (preenchimento, autenticação, salvar, Ajustes). Fizemos duas revisões independentes, só de leitura: a skill `security-review` e um revisor guiado pela spec (R1–R53, ameaças T1–T22, §13.2 e as 16 baixas da v1). Um terceiro revisor conferiu as correções.

## Verificações mecânicas

- Nenhum `android.util.Log`, `println` ou `printStackTrace` em `app/src/main`.
- `ClipboardGuard` não aparece em `autofill/` (R34).
- Extras de Intent do autofill: só `mode`, `itemId`, `reason`, `saveToken` e `authToken`. Nenhum segredo. O resultado da autenticação leva o `Dataset`/`FillResponse` ao sistema, como a API exige.
- Nenhum `compatibility-package` em `res/`. Nenhum mapa pacote→domínio em `assets/` (R8).
- Existem os testes bloqueantes `ItemMatcherTest`, `IdentityPolicyTest`, `FormParserTest`, `FillEngineTest`, `FillResponseInspectTest` e `SaveDecisionTest`.
- Os `uses:` dos workflows `ci`, `codeql` e `release` estão todos fixados por SHA.
- `scripts/check-apk.sh` passa: sem INTERNET, e só o launcher, o `ProfileInstallReceiver` e o `CofreAutofillService` exportados.

## Resultado

A skill `security-review` não achou nada com confiança ≥ 0,8. O revisor pela spec achou 1 Alta, 2 Médias e 13 Baixas.

| Achado | Regra | Decisão |
|---|---|---|
| A1 (Alta): a tela de autenticação confiava na `AssistStructure` do Intent, que passa pelo processo do app pedinte (`startIntentSenderForResult` no cliente). Um app malicioso podia forjar a identidade de outro app ou site e receber a credencial. | R25, T1–T4 | Corrigido. O serviço guarda a identidade atestada e o formulário num store em memória: token SecureRandom de 128 bits no Intent base, que vence o fill-in, com TTL de 120 s, zerado no bloqueio e ao sair. A tela usa só a sessão e cancela se o token faltar ou for inválido. |
| M1 (Média): navegador fora da allowlist virava app comum, e salvar ligava o item ao navegador inteiro. | R9, R37, T3 | Corrigido: os 8 navegadores conhecidos fora da allowlist são negados (Ruling 24). Salvar com origem web de quem não é navegador da allowlist não acontece (Ruling 27). Um teste mantém a lista em sincronia com `<queries>`. |
| M2 (Média): o domínio mostrado em "site dentro de app" parecia verificado. | R21, R29 | Corrigido: o texto diz que o domínio é afirmado pelo app e não foi verificado. |
| B2: `setHideOverlayWindows` sem tratar `SecurityException`. | R28 | Corrigido. |
| B3: salvar criava vínculo de app sem o aviso "não verificada pelo site". | R9, R20 | Corrigido. |
| B6: nós com tamanho zero contavam como visíveis. | — | Mantido. A correção foi revertida porque arriscava não detectar campos reais que não informam dimensões, e o efeito fica limitado à mesma origem. |
| B7: confiar numa assinatura nova apagava o vínculo gêmeo do mesmo pacote. | D/§4 | Corrigido. |
| B9: fechar a tela de salvar apagava o pendente de outro app. | — | Corrigido. |
| B13: `setConfirmationRequired(false)`, porque com o autofill qualquer app pode provocar o prompt. | R31 | Corrigido: a confirmação agora é explícita. |
| v1 nº 1: `DetailScreen` mantinha o último item depois do bloqueio. | — | Corrigido. |
| B1, B4, B5, B8, B10, B11, B12 | — | Mantidos: B1 é inerente ao autofill, B4 segue a Ruling 19, B5 é coberto pelo spike S11 e vai para a QA, B8/B10/B11 só afetam disponibilidade ou usabilidade, B12 só vale para texto digitado pelo dono. |

Triagem das 16 baixas da v1: 4 já estavam resolvidas, 2 foram corrigidas agora (nº 1 e nº 8 = B13), o README nº 13 já estava certo e as demais ficam mantidas. O motivo de cada uma está na revisão do workspace SDD. Os itens do §13.2 ficam mantidos.

Nenhuma Alta ou Média ficou aberta. Estes pontos vão para a QA no aparelho (Task 17): UNLOCK/PICK/REAUTH ainda preenchem, WebView e navegador fora da allowlist não oferecem salvar, a digital pede confirmação e a tela de salvar mostra o aviso.
