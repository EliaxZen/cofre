# 05 - Referências: autofill em gerenciadores open source (lições para o Cofre v2)

Data: 19/12/2026. Alvo: Cofre (Kotlin/Compose, local, sem INTERNET) em Xiaomi POCO X7 Pro / HyperOS.

Método: li o código nos commits abaixo (HEAD no dia da pesquisa). Os links são permanentes (commit fixo). O texto abaixo descreve e resume; não copia código. Licenças: KeePassDX GPL-3.0, Bitwarden Android GPL-3.0, Proton Pass GPL-3.0, Keyguard "All Rights Reserved" (só leitura, nada pode ser reaproveitado).

Commits: KeePassDX `0d061d3c393e`, Bitwarden `ee004e17e650`, Keyguard `2b60c73c91e1`, Proton Pass `3d036c26f013`.

Limites desta pesquisa (honestidade): li os arquivos principais de cada app, não o repositório inteiro. A parte Xiaomi/HyperOS vem de uma única busca web (genérica) e do que o código do Proton Pass trata; não achei fonte confirmando passo a passo de menu no HyperOS. Itens marcados "[não verificado]" precisam de teste no POCO X7 Pro. Issues do GitHub não foram lidas uma a uma.

---

## 1. KeePassDX (offline, Java/Kotlin, GPL-3.0)

Arquivos: [`KeeAutofillService.kt`](https://github.com/Kunzisoft/KeePassDX/blob/0d061d3c393ee4f67d32e36b0ca7fb219a3f725a/app/src/main/java/com/kunzisoft/keepass/credentialprovider/autofill/KeeAutofillService.kt), [`StructureParser.kt`](https://github.com/Kunzisoft/KeePassDX/blob/0d061d3c393ee4f67d32e36b0ca7fb219a3f725a/app/src/main/java/com/kunzisoft/keepass/credentialprovider/autofill/StructureParser.kt), [`AutofillHelper.kt`](https://github.com/Kunzisoft/KeePassDX/blob/0d061d3c393ee4f67d32e36b0ca7fb219a3f725a/app/src/main/java/com/kunzisoft/keepass/credentialprovider/autofill/AutofillHelper.kt), [`CompatInlineSuggestionsRequest.kt`](https://github.com/Kunzisoft/KeePassDX/blob/0d061d3c393ee4f67d32e36b0ca7fb219a3f725a/app/src/main/java/com/kunzisoft/keepass/credentialprovider/autofill/CompatInlineSuggestionsRequest.kt), [`SearchHelper.kt` (database)](https://github.com/Kunzisoft/KeePassDX/blob/0d061d3c393ee4f67d32e36b0ca7fb219a3f725a/database/src/main/java/com/kunzisoft/keepass/database/search/SearchHelper.kt).

1. Detecção de campos. Cascata por nó visível com `autofillId`: (a) se há `autofillHints`, usa só os hints; (b) senão, atributos HTML (`type`: tel/email = usuário, text = candidato a usuário, password = senha); (c) senão, `inputType` Android (variações e-mail, normal/nome de pessoa, senha). Hints reconhecidos por "contém" sem diferenciar maiúsculas: username, emailAddress, "email", "login" (usuário); phone (candidato a usuário); password; one-time-code/2FA (OTP); cartão (cc-number, cc-exp*, cc-csc etc.). Se há senha mas nenhum usuário explícito, usa como usuário o último candidato visto antes da senha. Webview detectada por nome de classe; há opção de negar webview. Não há lista de palavras por idioma (nada de "senha"/"CPF"): depende de hints, tipo HTML e `inputType`. Lição: com apps pt-BR sem hint e com `inputType` comum, o KeePassDX falha.
2. Cofre bloqueado. Resposta com dataset único de "desbloquear" (RemoteViews com ícone de segurança e domínio/pacote exibido) cuja ação é uma `PendingIntent` para `AutofillLauncherActivity`. Fica visível só o domínio ou pacote e o ícone. Se o banco está aberto e há resultados, devolve datasets; se não há resultado, mostra UI de seleção manual.
3. Salvar. `SaveInfo` com `SAVE_DATA_TYPE_USERNAME|PASSWORD` (ids obrigatórios: usuário e senha, ou só senha) ou cartão. Não vi flags (`FLAG_DELAY_SAVE` etc.) no código lido. `onSaveRequest` reparseia a estrutura (com valores) e responde `callback.onSuccess(intentSender)` abrindo uma activity de registro; só em Android 9+ (P). Configuração "perguntar para salvar" e blocklist por app e domínio.
4. Inline. Só Android 11+ e com opção ligada; reusa o `InlineSuggestionsRequest` do teclado, exige que o estilo do IME suporte UI v1 (`androidx.autofill`), apresenta item "entrar/desbloquear".
5. Casamento. Pesquisa nas entradas por domínio web (com opção de subdomínio e comparação "mesmo domínio") ou por id de app guardado em campo da entrada (`AndroidApp`); assinatura do app só entra no fluxo de passkeys (origem). Marca "chamada segura" com ícone, mas é heurística visual, não verificação de certificado. Blocklist de app e de domínio.
6. Ativação. Abre `Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE` com `package:` apontando para o nome da classe do serviço; captura exceção.
7. Quirks. Modo compatibilidade apenas logado. Compartilha o resultado com um teclado próprio (Magikeyboard) como alternativa quando o autofill nativo falha. Xiaomi/HyperOS: não verifiquei issues do repositório [não verificado].

## 2. Bitwarden Android (Kotlin, GPL-3.0)

Pasta base: [`app/src/main/kotlin/com/x8bit/bitwarden/data/autofill/`](https://github.com/bitwarden/android/tree/ee004e17e650d504d6fc01f341dcc3319dcea632/app/src/main/kotlin/com/x8bit/bitwarden/data/autofill). Arquivos-chave: `parser/AutofillParserImpl.kt`, `util/ViewNodeExtensions.kt`, `util/ViewStructureUtils.kt`, `util/HtmlInfoExtensions.kt`, `builder/SaveInfoBuilderImpl.kt`, `builder/FillResponseBuilderImpl.kt`, `util/FilledPartitionExtensions.kt`, `manager/browser/*`, `ui/autofill/util/InlinePresentationSpecExtensions.kt`.

1. Detecção. Primeiro hints oficiais (`View.AUTOFILL_HINT_*`, `HintConstants`), depois heurísticas por `idEntry`, `hint`, atributos HTML e, mais recente, `contentDescription` (usada porque alguns apps financeiros deixam id e hint vazios). Usuário: `inputType` de e-mail/usuário ou id/hint contendo "email", "phone", "username". Senha: `inputType` de senha, desde que o campo não tenha termos ignorados nem seja usuário, ou termos "password"/"pswd". Termos ignorados (campo de busca etc.): "search", "find", "recipient", "edit". As listas são só em inglês (arquivo `ViewStructureUtils.kt`): "senha", "usuário", "CPF" não são reconhecidos pela heurística; apps pt-BR só funcionam se tiverem hint ou `inputType` de senha. Há regex para cartão e heurísticas de identidade atrás de feature flag.
2. Cofre bloqueado. Datasets por item com autenticação por dataset (`setAuthentication`) mais um dataset "Cofre" (título do app, subtítulo "cofre bloqueado" ou "meu cofre") que abre o app. Nomes das contas aparecem para itens listados; a senha só sai após a autenticação.
3. Salvar. `SaveInfoBuilderImpl.kt`: pula se o usuário desativou o prompt ou não há senha; em modo compatibilidade seta `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE` (senha mascarada é pouco confiável em compat); com a flag "autofill improvements" seta essa flag para todos os apps (apps que nunca avisam fim de login ainda recebem prompt). Login em duas telas: tela só-usuário usa `FLAG_DELAY_SAVE` para o Android esperar a tela da senha e incluir o usuário. As flags são combinadas e setadas uma vez (`setFlags` substitui).
4. Inline. Respeita `InlineSuggestionsRequest` do teclado; cria apresentação por item (título, subtítulo, ícone) com `PendingIntent` imutável; item "Cofre" separado. Presentations (menu + inline) em Android 13+ (`Presentations.Builder`); caminho antigo abaixo disso.
5. Casamento. URI construída por `website` do nó web (esquema padrão https) ou `androidapp://<pacote>`; em browsers sem suporte a webDomain extrai a URL da barra de endereço por id conhecido (Edge, Samsung Internet `location_bar_edit_text`, Opera, Brave, ...). Lista de URIs nunca preenchidas (próprio app, `android`, Settings, app locker OnePlus) e lista bloqueada do usuário. Lista de browsers e de apps privilegiados (`fido2_privileged_*.json`, sincronizada por cron) para passkeys.
6. Ativação. `Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE` com `package:<applicationId>`; se a intent falha, mostra diálogo alternativo explicando o caminho manual. Para browsers: consulta um ContentProvider do Chrome/Brave/Vivaldi (`<pacote>.AutofillThirdPartyModeContentProvider`, coluna `autofill_third_party_state`) para saber se o "serviço de terceiros" está ligado, e mostra card/botão que abre as configurações do browser. Exige `<queries>` no manifest.
7. Quirks. Há modo Acessibilidade como alternativa (não recomendado ao Cofre). Ajuda oficial de Bitwarden cita otimização de bateria como causa comum de parar serviços e aponta dontkillmyapp.com.

## 3. Keyguard (AChep, Kotlin Multiplatform, "All Rights Reserved")

Só ler e descrever. Arquivos: [`KeyguardAutofillService.kt`](https://github.com/AChep/keyguard-app/blob/2b60c73c91e14402f1e5a07705ecbf480280b7de/common/src/androidMain/kotlin/com/artemchep/keyguard/android/autofill/KeyguardAutofillService.kt), [`AutofillSaveOffer.kt`](https://github.com/AChep/keyguard-app/blob/2b60c73c91e14402f1e5a07705ecbf480280b7de/common/src/androidMain/kotlin/com/artemchep/keyguard/android/autofill/AutofillSaveOffer.kt), [`AutofillTargets.kt`](https://github.com/AChep/keyguard-app/blob/2b60c73c91e14402f1e5a07705ecbf480280b7de/common/src/androidMain/kotlin/com/artemchep/keyguard/android/autofill/AutofillTargets.kt), [`FieldSignals.kt`](https://github.com/AChep/keyguard-app/blob/2b60c73c91e14402f1e5a07705ecbf480280b7de/androidLibAutofill/src/main/kotlin/com/artemchep/keyguard/android/autofill/v2/util/FieldSignals.kt), pasta [`autofill/v2`](https://github.com/AChep/keyguard-app/tree/2b60c73c91e14402f1e5a07705ecbf480280b7de/androidLibAutofill/src/main/kotlin/com/artemchep/keyguard/android/autofill/v2).

1. Detecção. A mais sofisticada e a única multilíngue, incluindo pt-BR. Pipeline v2: extrator de estrutura, agrupamento em clusters (formulário), analisadores por sinal (atributo `autocomplete`, tipo HTML, `inputType`, texto/palavras, árvore treinada), classificador de formulário (login, cadastro, busca, comentário, reset), políticas que suprimem ou reforçam (ex.: suprimir senha em formulário que não é de autenticação) e resolvedor final. Sinais juntam rótulo, name, id, placeholder, hint, contentDescription e texto. Listas por idioma em `FieldSignals.kt`: senha ("senha", "contrase", "passwort", "mot de passe", chinês, russo, japonês...), usuário (inclui "cpf", "usuario"), e-mail, telefone, botões de login ("entrar", "fazer login"), recuperação ("esqueci minha senha"), busca, OTP, cadastro etc. Casa por Aho-Corasick e regex tolerante a acentos.
2. Cofre bloqueado. Autenticação no nível da resposta (`AuthenticationType.UNLOCK`), sem nenhum dataset: nada do cofre fica visível. Sem match com cofre aberto: tela de seleção manual (`SELECT`). Esconde a seleção manual no próprio app.
3. Salvar. Só oferece se: preferência ligada, não é o próprio app, não bloqueado por regra de URL e o formulário tem usuário (usuário, e-mail, telefone) e senha. `SaveInfo` com tipos combinados e ids de usuário e senha; sem flags no trecho lido. `onSaveRequest` responde `callback.onSuccess(intentSender)` (Android 9+) abrindo a tela de salvar; abaixo disso inicia activity direto.
4. Inline. Respeita preferência e `inlineSuggestionsRequest`; descontando 1 slot para "seleção manual". Detalhe valioso: atraso mínimo de 500 ms na resposta, porque o Gboard 15.1 no Android 16 descartava cerca de 1 em 20 respostas inline que chegavam logo após o pedido, e nenhuma depois de meio segundo.
5. Casamento. Alvo = pacote Android e/ou URL (esquema padrão https) do web domain; máximo 10 sugestões; regras de bloqueio por URL funcionam mesmo com cofre bloqueado.
6. Ativação. Não li a tela de ativação.
7. Quirks. Criou "probe" interno e testes unitários dos casamentos; aborta com exceção quando é o próprio app.

## 4. Proton Pass Android (Kotlin, GPL-3.0; o repositório é `protonpass/android-pass`)

Pasta: [`pass/autofill/impl`](https://github.com/protonpass/android-pass/tree/3d036c26f0134d2ff1e662e77e3708a621a770f1/pass/autofill/impl/src/main/kotlin/proton/android/pass/autofill). Arquivos: `ProtonPassAutofillService.kt`, `AutoFillHandler.kt`, `AutoSaveHandler.kt`, `extensions/FillResponseExt.kt`, `extensions/MultiStepUtils.kt`, `heuristics/FieldKeywords.kt`, `BrowserList.kt`, `BrowserSigningCertificateAllowlist.kt`, `ThirdPartyModeProvider.kt`, `RequestFlags.kt`, `autofillhealth/**`.

1. Detecção. `NodeExtractor` + clusters por proximidade na árvore (menor número de saltos entre ancestrais) + `FieldKeywords` com palavras permitidas e negadas. Idiomas: inglês, espanhol, francês (sem português). Detalhe útil: cada tipo tem lista de negação (ex.: "line2" não é endereço principal).
2. Cofre bloqueado. Autenticação por dataset (`setAuthentication` com `PendingIntent`), com apresentação em menu ou inline. Sem usuário logado, não oferece.
3. Salvar. Três tipos de sessão: UsernameAndPassword, Username, Password. Duas etapas: ao ver a tela do usuário, guarda no `clientState` do `FillResponse` o `autofillId` do campo e o id da sessão (fill context); na tela da senha, `onSaveRequest` lê o `clientState` e acha o nó do usuário no `fillContext` correspondente. Esse é o desenho mais claro para "tela de e-mail, depois tela de senha".
4. Inline. Exige `inlineSuggestionsRequest` com `maxSuggestionCount > 0` e specs não vazias; desliga inline em display que não seja o padrão (telas externas/multi-janela); preferência do usuário "inline ou menu". Presentations em Android 13+.
5. Casamento. URL do `AssistInfo` + pacote. Segurança forte: `verifyBrowser` compara a assinatura (fingerprint do certificado) do pacote com uma allowlist (`BrowserSigningCertificateAllowlist`). Se a URL vem de um app não verificado, marca o autofill como `isDangerousAutofill` (ex.: app falso que se diz browser e informa URL falsa). Lista de browsers (`BrowserList.kt`, ~40 pacotes) e checagem de "modo de terceiros" do browser via ContentProvider.
6. Ativação. Tela de solução de problemas (`AutofillTroubleshootingState`): status do serviço (ativo, não padrão, não suportado), browsers instalados, suporte a inline e se está ligado, serviço concorrente (nome do outro serviço ativo), uso de bateria (Irrestrito, Otimizado, Restrito) e economia de bateria ligada. Há ainda monitor de saúde (eventos created/connected/disconnected, oferecido, nada oferecido, erro) e lista das últimas 10 tentativas por app e domínio. Muito adequado para o Cofre diagnosticar HyperOS.
7. Quirks. Registra `RequestFlags` do pedido (manual, compatibilidade, tipo senha, view não focada, suporta fill dialog, IME visível). Registra qual browser já funcionou (`AutofillWorkingBrowsersStore`).

---

## 5. Xiaomi / HyperOS e Gboard

Fontes: uma busca web genérica (Bitwarden Help "Troubleshoot Android Autofill", comunidade 1Password, guia alemão techbone.de) e o código do Proton Pass. Nada confirma menus exatos de HyperOS 2/3; testar no aparelho.

- Onde habilitar: caminho AOSP (Configurações > Sistema/Senhas e contas > Preenchimento automático / "Serviço de preenchimento automático") e `ACTION_REQUEST_SET_AUTOFILL_SERVICE`. Em HyperOS o texto e a posição variam [não verificado]. Tratar falha da intent com tela de passo a passo.
- Serviço concorrente: Xiaomi pode ter serviço próprio (Mi/Google). Dois serviços ativos causam sobreposição; só um fica selecionado. Proton detecta e mostra o nome do serviço atual: copiar a ideia.
- Bateria/autostart: o autofill é serviço vinculado pelo sistema, mas a documentação do Bitwarden (para o modo Acessibilidade) e o dontkillmyapp indicam que otimização de bateria e "forçar parada" derrubam serviços. No HyperOS há "Economia de bateria do app" (Sem restrições/Econômica/Restrita) e "Inicialização automática" [não verificado qual afeta `AutofillService`]. Recomendação: guiar o usuário a "Sem restrições" + Autostart ligado e ter plano B se o serviço não vincular; Proton mostra o status de bateria.
- Reporte 1Password: em alguns Xiaomi com Android 14 o toggle de autofill chegou a crashar o app de configurações (1Password reconheceu). Tratar exceções ao abrir configurações.
- Gboard: inline depende do Gboard pedir; Keyguard mede que respostas muito rápidas podem ser descartadas (Gboard 15.1, Android 16) e atrasa até 500 ms. O teclado Xiaomi/Sogou e outros podem não suportar inline [não verificado]; o fallback é o menu (dropdown) que sempre existe.
- Browsers: Chrome 135+ exige habilitar "usar outro serviço" por ContentProvider (Bitwarden e Proton consultam o provider); Samsung Internet, Brave etc. precisam estar na lista de browsers; Mi Browser: [não verificado].
- Apps com `FLAG_SECURE`, bancos que bloqueiam autofill (`importantForAutofill=no`) e campos sem hints: nenhum dos quatro "resolve"; fallback é entrada manual (copiar/colar via notificação, teclado próprio do KeePassDX) ou heurística de texto (Keyguard). Samsung: autofill próprio da Samsung compete; mesmo princípio de serviço único.

---

## 6. Tabela comparativa

| Aspecto | KeePassDX | Bitwarden | Keyguard | Proton Pass |
|---|---|---|---|---|
| Licença | GPL-3.0 | GPL-3.0 | All Rights Reserved | GPL-3.0 |
| Hints oficiais | sim, "contém" | sim | sim | sim |
| `inputType`/HTML | sim | sim | sim | sim |
| Palavras (idiomas) | quase nenhuma | só inglês (poucas) | muitas, inclui pt-BR | en, es, fr |
| Termos negativos | não | sim (search, find, recipient, edit) | sim (políticas e classes de formulário) | sim (denied) |
| Cofre bloqueado | dataset de desbloqueio | dataset por item + item "Cofre" | auth na resposta, nada exposto | auth por dataset |
| SaveInfo | usuário+senha / cartão | + compat flag + `DELAY_SAVE` | usuário+senha, só login completo | usuário e senha, `clientState` em 2 etapas |
| Inline | Android 11+, opcional | sim, + Presentations 13+ | sim, delay 500 ms | sim, não em display secundário |
| Casamento | domínio, appId em campo | URI + barra de endereço do browser | pacote + URL | URL + pacote + assinatura de browser |
| Lista de browsers | blocklist apenas | sim (+ apps privilegiados) | não vi | sim (~40 + allowlist de certificados) |
| Ativação | intent com classe | intent com pacote + fallback + card do Chrome | não li | tela de troubleshooting completa |
| Diagnóstico | log | ajuda externa | probe interno | monitor de saúde + últimas tentativas |

---

## 7. O que o Cofre deve copiar (ideias, não código)

1. Detecção em cascata com pesos: hint oficial, depois `inputType`/HTML, depois texto. Lista de palavras própria multilíngue com pt-BR ("senha", "usuário", "e-mail", "CPF", "login", "entrar", "esqueci minha senha"), sem acento e com acento, como o Keyguard faz; mais lista de negação (busca, comentário, "repita a senha"/confirmação, cupom).
2. Detectar o par usuário+senha por proximidade na árvore (Proton) e usar o último candidato antes da senha (KeePassDX); tratar telas só-usuário e só-senha.
3. Bloqueado = autenticação no nível da resposta, sem expor nomes de contas (Keyguard). Mostrar só app/domínio. Biometria ou senha mestra antes de entregar a senha.
4. Salvar em duas etapas via `clientState` + id do fill context (Proton) e `FLAG_DELAY_SAVE` (Bitwarden). Ofertar salvar só se há usuário e senha (Keyguard). `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE` para apps que não sinalizam fim de login (ideia do Bitwarden, avaliar). Setar flags combinadas numa única chamada. Ofertar salvar no `onSaveRequest` abrindo uma activity de confirmação com `IntentSender`.
5. Inline: atraso mínimo ~500 ms (Keyguard) e fallback ao menu; não inline em display secundário (Proton); reservar um item para "abrir o Cofre".
6. Casamento estrito: pacote + hash do certificado do app, ou domínio web exato. Lista de browsers conhecidos e verificação por assinatura do browser antes de confiar em `webDomain` (Proton). Sem Digital Asset Links (sem internet): pedir confirmação ao usuário quando não há casamento exato.
7. Ativação guiada: intent `ACTION_REQUEST_SET_AUTOFILL_SERVICE` com `package:`, fallback textual se falhar (Bitwarden); card de Chrome 135+ (consulta ao ContentProvider requer `<queries>`, não requer INTERNET).
8. Tela de diagnóstico no app (Proton): serviço ativo?, outro serviço ativo?, bateria irrestrita?, inline suportado?, browsers instalados, últimas 10 tentativas (oferecido, nada, erro). Contagem só local.
9. Bloqueios: próprio app, apps de sistema/Configurações, lista de bloqueio do usuário por app e domínio.

## 8. O que evitar

- Copiar listas ou trechos do KeePassDX, Bitwarden e Proton (GPL) ou qualquer coisa do Keyguard (All Rights Reserved) para o código do Cofre. Só ideias; as listas de palavras devem ser reescritas por nós.
- Heurística só em inglês (Bitwarden) ou sem palavras (KeePassDX): falha em apps pt-BR.
- Casamento por "contém" ou sufixo de string de domínio: permite `banco.com.evil.com`. Exigir domínio exato ou subdomínio legítimo por lista pública de sufixos (que precisa ser embarcada, sem rede).
- Confiar em `webDomain` de qualquer pacote: apps falsos podem fingir ser browser (Proton trata).
- Mostrar nomes ou usuários de contas com cofre bloqueado.
- Modo Acessibilidade (Bitwarden): permissão sensível, exigências do Google Play e risco; fora do escopo.
- Salvar senhas de campos mascarados em modo compatibilidade sem validar (Bitwarden avisa que não são confiáveis).
- Responder inline instantaneamente; devolver `FillResponse` vazio (crasha, retornar null); setar flags do `SaveInfo` em chamadas separadas (a última substitui as anteriores).
- Adivinhar quando há ambiguidade: perguntar ao usuário.
- Depender de serviço em segundo plano persistente: o `AutofillService` é vinculado pelo sistema, mas no HyperOS tratar economia de bateria e autostart como risco e orientar o usuário.
- Preencher no próprio app do Cofre e em telas de Configurações.
