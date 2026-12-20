# QA no aparelho da v2 (Task 17)

Aparelho: POCO X7 Pro, Android 17 (HyperOS). Build: `io.github.eliaxzen.cofre.debug` com as correções da revisão de segurança (main em 56d50dd). Cofre de teste, senha de teste, sem tocar no app real do dono. Laboratório de apps de teste fora deste repositório. Resultados abaixo: PASS, FAIL, ou "não exercido" com o motivo e o que cobre a lacuna.

## Fluxos Q1–Q20

| Fluxo | Resultado | Evidência / cobertura |
|---|---|---|
| Q1 app nativo vinculado preenche | PASS | App de teste "Banco Spike": depois de desbloquear, o pop-up do sistema mostra o item e o toque preenche. Exige um segundo toque no item (limite da API para autenticação de resposta, Ruling 20). |
| Q2 sem vínculo → "Associar e preencher" | PASS | A tela mostra o pacote, o nome informado pelo app e a assinatura; depois da associação preenche direto. |
| Q3 impostor (mesmo nome, outro pacote e certificado) | PASS | Mostra outro pacote e outra assinatura, nada é preenchido sem associar. Cancelado: campos vazios. |
| Q4 assinatura trocada | PASS | "A assinatura deste app mudou", com as assinaturas salva e atual e os botões Confiar/Cancelar. Cancelar não preenche. O vínculo sobrevive à reinstalação do app original. |
| Q5 Chrome, domínio igual | não exercido | O Chrome do dono estava logado em GitHub/Google (a página redireciona) e depois em uso. Coberto por `ItemMatcherTest`, `SiteMatcherTest`, `IdentityPolicyTest`, pelo teste instrumentado da allowlist com o Chrome real (T6) e pelo spike S12 (Chrome preenche). |
| Q6 outro host do mesmo site → confirmação | não exercido | Mesmo motivo; coberto por `ItemMatcherTest` (match SAME_SITE com confirmação). |
| Q7 typosquat (`exemplo.com.evil.com`, `evilexemplo.com`) | não exercido | Mesmo motivo; coberto por `SiteMatcherTest` e `ItemMatcherTest`. |
| Q8 `http` | não exercido | Em `localhost` o Cofre recusa de vez (R15: host sem domínio registrável nunca recebe credencial) e mostra "Esta página não usa HTTPS e não pode ser associada a um item". Um host real em `http` não foi exercido no aparelho; coberto por `ItemMatcherTest`. |
| Q9 iframe de outra origem | parcial | O campo em `127.0.0.1` não recebeu o item de `localhost`, mas por causa da regra de HTTPS, então não prova a separação de origem. A separação é coberta por `FormParserTest` e pelo spike S11 (iframe chega como grupo à parte). |
| Q10 Firefox e demais navegadores | não exercido | Firefox ausente no aparelho. Navegadores fora da allowlist não recebem preenchimento nem salvam (Ruling 24), listado no README. |
| Q11 app que declara `setWebDomain("banco.exemplo")` | PASS | Só "Desbloquear o Cofre"; depois de desbloquear, nada é oferecido nem preenchido. |
| Q12 WebView + campo nativo oculto | PASS (parcial) | O EditText nativo oculto não recebeu nada. O WebView de app comum chega como app nativo, sem domínio: só oferece "Associar". O app de teste tinha um defeito de layout, já corrigido. |
| Q13 WebView de terceiros com item vinculado ao pacote | não exercido | Coberto por `FormParserTest` (só o grupo focado). |
| Q14 bloqueado: resposta idêntica | PASS | O mesmo "Desbloquear o Cofre" em páginas com e sem item. |
| Q15 nenhum valor antes de autenticar | PASS | `uiautomator dump` e `dumpsys autofill` sem valores; `FillResponseInspectTest`. |
| Q16 reboot exige a senha mestra | não exercido | Exigiria desbloquear o celular depois de reiniciar; coberto por `FillEngineTest` e `AuthFlowTest` com relógio falso. |
| Q17 backoff compartilhado | PASS | Erros na tela do autofill: "Muitas tentativas. Aguarde 28 s"; o app mostra a mesma espera ("Aguarde 13 s"). A senha certa zera o contador. |
| Q18 salvar | PASS | Duas telas (e-mail e depois senha): "Salvar senha no Cofre", confirmação com aviso "não verificada pelo site" e novo item. Item igual: "Atualizar item existente" mostra a diferença e "Atualizar senha". Cartão e OTP: nenhum pop-up de salvar. Obs. (Ruling 31): o campo de CVV (`numberPassword`) mostra "Desbloquear o Cofre", mas não oferece dado nem salva. |
| Q19 acessibilidade | PASS | Aviso "Um serviço de acessibilidade de terceiros está ativo e pode ler a tela". |
| Q19 sobreposição (tapjacking) | não exercido | O HyperOS não deixa o adb conceder `SYSTEM_ALERT_WINDOW`; exigiria o dono nas Configurações. Coberto por revisão de código (`filterTouchesWhenObscured` e `setHideOverlayWindows`). |
| Q19 captura de tela e Recentes | não exercido | `FLAG_SECURE` observado em todas as capturas do Cofre (saem pretas). |
| Q20 log | PASS | `logcat -d` sem valores do app. |
| Digital (T8/T15) | PASS depois de correção | Ver "Achados". |

## Achados e correções

- **Digital derrubava a biometria**: depois de cancelar o prompt com HOME e reabrir, o botão "Usar biometria" não abria mais o prompt, e uma falha desconhecida apagava a biometria. Corrigido no PR #27 (`43c5434`): o prompt é liberado quando a Activity para, e a biometria só é desligada em erro definitivo. Reverificado no aparelho (app e preenchimento automático) com a digital do dono.
- **Segundo toque depois do desbloqueio**: o pop-up de dataset volta e pede um toque no item (Ruling 20). É limite da API de autenticação de resposta.
- **"Endereço" não vincula**: no v2 o campo Endereço não cria vínculo de site sozinho; o vínculo vem de "Adicionar site" (R20). Itens migrados da v1 continuam vinculados pelo endereço.

## Limites do QA

Não foi possível, sem o dono, exercer: o Chrome em sites https reais (o Chrome dele tem sessões reais), a sobreposição de tela e o reinício do aparelho. Os três têm cobertura por teste JVM ou instrumentado e pelo spike (`07-spike-resultados.md`).
