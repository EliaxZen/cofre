# 03 - Navegadores Android e AutofillService de terceiros (dez/2026)

Data: 19/12/2026. Alvo: POCO X7 Pro, HyperOS. Cofre v2: AutofillService, local, sem INTERNET.

Legenda: **CONFIRMADO** = fonte citada diz isso. **INCERTO** = não confirmei em fonte primária; validar no aparelho (ver roteiro).
Aviso de método: a pesquisa foi feita por busca web resumida. Páginas de bugs do Chromium e Bugzilla individuais, código do Bitwarden/KeePassDX e o paper do AutoSpill (PDF do Black Hat >10 MB) NÃO foram lidos na íntegra. Vários itens abaixo dependem de fonte secundária (imprensa, wiki, fórum).

## 1. Resumo executivo

- Chrome 135+ (estável 01/04/2025) fala com AutofillService de terceiros nativamente, mas só depois de o usuário ativar "Autofill using another service" (Preencher usando outro serviço). Compat mode foi removido do Chrome em jul/2025. CONFIRMADO.
  - https://android-developers.googleblog.com/2025/02/chrome-3p-autofill-services-update.html
  - https://developers.googleblog.com/chrome-3p-autofill-services/
- Os demais navegadores variam muito. Não há fonte oficial única. A fonte mais útil são as listas dos gerenciadores (Bitwarden, KeePassDX), que são incompletas e mudam por versão.
- Regra de ouro para o Cofre: nunca preencher um campo de navegador sem `webDomain` confiável. Sem `webDomain`, tratar como app e usar só pacote+certificado.

## 2. Tabelas por navegador

Colunas: (1) expõe webDomain? (2) nativo ou compat? (3) config do usuário. (4) problemas.

### 2.1 Chrome (com.android.chrome, Beta com.chrome.beta)

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | Sim no modo nativo 3P (Chrome >= 135 com o toggle ligado). Chrome traduz o DOM em estrutura virtual. CONFIRMADO de forma indireta (Bitwarden/KeePassDX casam por domínio no Chrome 135+). O campo exato `webDomain` por nó no AssistStructure: INCERTO (não li o bug tracker). | https://bitwarden.com/help/auto-fill-android/ ; https://github.com/Kunzisoft/KeePassDX/wiki/AutoFill |
| Nativo/compat | Nativo desde Chrome 135 (beta 05/03/2025, estável 01/04/2025). Compat mode removido em jul/2025. A data original era Chrome 131, adiada. | https://android-developers.googleblog.com/2025/02/chrome-3p-autofill-services-update.html |
| Config usuário | Sim: Android Config > Senhas, passkeys e contas > Serviço preferencial = Cofre; depois Chrome > Configurações > Serviços de preenchimento automático > "Preencher usando outro serviço" e reiniciar Chrome. Sem a flag em Chrome >= 131. | https://developers.googleblog.com/chrome-3p-autofill-services/ |
| Google Password Manager | Com o toggle desligado, Chrome usa o gerenciador interno (padrão para novos usuários). Com o toggle ligado, o serviço de terceiro assume. O que acontece com as senhas já salvas no Google (somem da UI? ficam acessíveis?): INCERTO, o post não diz. Validar no aparelho. | https://android-developers.googleblog.com/2025/02/chrome-3p-autofill-services-update.html |
| API para o app | Apps leem o estado do toggle via ContentProvider do Chrome (declarar `<queries>` para com.android.chrome / com.chrome.beta; 0 = desligado, 1 = ligado, cursor nulo = Chromium antigo) e abrem a tela com `ACTION_APPLICATION_PREFERENCES`. O Cofre deve usar isso numa tela de onboarding. | mesma URL do Feb/2025 |
| Problemas | Passkeys/Chrome 141+ podem exigir flag `#autofill-update-context-for-web-contents` (relato da comunidade). Flags antigas de autofill podem quebrar: resetar para default. Sites HTTP: não preenche sem "Insecure origins treated as secure". | https://community.bitwarden.com/t/short-guide-tips-autofill-on-android/88941 |

### 2.2 Firefox / Fenix (org.mozilla.firefox, .firefox_beta, fenix, focus)

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | INCERTO. Firefox funcionou com apps de senha de terceiros em versões específicas; a wiki do KeePassDX o lista como nativo (81.1.1 a 85.1.3), sem dizer o estado atual. | https://github.com/Kunzisoft/KeePassDX/wiki/AutoFill |
| Nativo/compat | Fenix é cliente do Autofill Framework (GeckoView). Mozilla decidiu não ser provedor de autofill para o sistema. Meta bug de suporte ao Autofill Framework: bug 1352011. | https://bugzilla.mozilla.org/show_bug.cgi?id=1352011 ; https://bugzilla.mozilla.org/show_bug.cgi?id=1575401 |
| Config usuário | Provavelmente nenhuma além de escolher o serviço no Android. INCERTO. | - |
| Problemas | Bug 1934706: serviço de terceiro só preenche usuário/senha. Bug 1865019: serviço não é chamado em páginas com um único campo (login em duas etapas: e-mail, depois senha). Wiki do KeePassDX: popup pode sumir (bug). Bug 2000036: meta de bugs que exigem suporte da plataforma. | https://bugzilla.mozilla.org/show_bug.cgi?id=1934706 ; https://bugzilla.mozilla.org/show_bug.cgi?id=1865019 ; https://bugzilla.mozilla.org/show_bug.cgi?id=2000036 |

### 2.3 Brave (com.brave.browser, .beta, .nightly)

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | Como Chromium com o toggle ligado: provável sim. INCERTO (sem fonte direta). | - |
| Nativo/compat | Bitwarden trata Brave como Chrome: botão de integração + "Autofill using another service" no Brave. Wiki do KeePassDX (desatualizada) lista Brave em compat mode. Dado histórico: Brave exigia Accessibility antes do Android autofill. | https://bitwarden.com/help/auto-fill-android/ ; https://community.bitwarden.com/t/short-guide-tips-autofill-on-android/88941 ; https://1password.community/discussion/comment/504037 |
| Config usuário | Sim, mesmo toggle do Chrome. Reiniciar o navegador. | idem Bitwarden |
| Problemas | HTTP exige `brave://flags` "Insecure origins treated as secure". | https://bitwarden.com/help/auto-fill-android/ |

### 2.4 Microsoft Edge (com.microsoft.emmx)

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | INCERTO. Bitwarden usa "lógica modificada" para Edge, sem toggle. | https://bitwarden.com/help/auto-fill-android/ |
| Nativo/compat | Wiki KeePassDX (desatualizada): compat mode. Bitwarden: detecção automática. Estado atual: INCERTO. | https://github.com/Kunzisoft/KeePassDX/wiki/AutoFill |
| Config usuário | Bitwarden diz que não precisa de integração. Relatos de Edge usando MS/Google em vez do Bitwarden. | https://community.bitwarden.com/t/edge-android-not-seeing-bitwarden-defaulting-to-ms-and-google/88529 |
| Problemas | Bitwarden alerta: preencher só sites confiáveis, por causa de vulnerabilidade que pode preencher iframes ocultos/embutidos em sites maliciosos (Edge, Opera, Samsung). Relato de matching errado no Edge: https://community.bitwarden.com/t/vault-not-matching-correct-password-options-on-edge-for-android/90739 | https://bitwarden.com/help/auto-fill-android/ |

### 2.5 Opera (com.opera.browser, com.opera.mini.native)

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | INCERTO. | - |
| Nativo/compat | Bitwarden detecta automático com lógica modificada. Relato de passkeys não funcionando. Resto INCERTO. | https://bitwarden.com/help/auto-fill-android/ ; https://community.bitwarden.com/t/short-guide-tips-autofill-on-android/88941 |
| Config | INCERTO. | - |
| Problemas | Mesmo alerta de iframes ocultos do Bitwarden. | https://bitwarden.com/help/auto-fill-android/ |

### 2.6 Samsung Internet (com.sec.android.app.sbrowser)

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | INCERTO. | - |
| Nativo/compat | Bitwarden: detecção automática. KeePassDX wiki: compat mode em modelos antigos, "modelos novos bloqueiam autofill" (estado atual INCERTO). | https://bitwarden.com/help/auto-fill-android/ ; https://github.com/Kunzisoft/KeePassDX/wiki/AutoFill |
| Config | INCERTO. Samsung Internet tem seu próprio gerenciador (Samsung Pass). Não é o navegador do POCO; só testar se instalado. | - |
| Problemas | Alerta de iframes ocultos (Bitwarden). | https://bitwarden.com/help/auto-fill-android/ |

### 2.7 DuckDuckGo (com.duckduckgo.mobile.android)

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | INCERTO. | - |
| Nativo/compat | Wiki KeePassDX lista como nativo. Página de ajuda do Bitwarden não cita. DDG tem gerenciador próprio: pode competir. | https://github.com/Kunzisoft/KeePassDX/wiki/AutoFill |
| Config | INCERTO. | - |
| Problemas | Sem fonte. | - |

### 2.8 Vivaldi (com.vivaldi.browser)

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | Como Chromium com toggle: provável sim. INCERTO. | - |
| Nativo/compat | Wiki KeePassDX (antiga): "No autofill", não funciona nem em compat. Bitwarden 2026: Vivaldi Settings > Autofill services > "Autofill using another service"; desde Android app 2026.2.1 há toggle de integração no app. Ou seja, o estado mudou com a base Chromium nova. | https://community.bitwarden.com/t/short-guide-tips-autofill-on-android/88941 |
| Config | Sim: ligar "Autofill using another service" e reiniciar. | idem |
| Problemas | HTTP exige a flag "Insecure origins treated as secure". | idem |

### 2.9 Mi Browser / navegador Xiaomi (com.mi.globalbrowser; China: com.android.browser) - POCO X7 Pro

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | INCERTO. Nenhuma fonte encontrada para Mi Browser com AutofillService de terceiros. | - |
| Nativo/compat | INCERTO. Relato (1Password) de navegador leve em HyperOS mostrando só "Abrir 1Password", sugerindo tratamento como app comum. Não é prova sobre o Mi Browser. | https://1password.community/discussion/145306/i-cant-enable-autofill-in-hyperos |
| Config | Mi Browser tem salvar-senhas próprio (Perfil > Configurações > Privacidade e segurança). Ligar/desligar pode competir. | https://www.techbone.de/xiaomi/smartphone/mi-browser-passwoerter-merken |
| Problemas HyperOS | Relato de crash ao ativar serviço de autofill em alguns Xiaomi Android 14; contorno: Configurações adicionais > Idiomas e entrada > Serviço de preenchimento automático. Considerar também restrições de bateria/autostart do HyperOS que matam o serviço. | https://1password.community/discussion/145306/i-cant-enable-autofill-in-hyperos |

### 2.10 WebView dentro de apps

| Pergunta | Resposta | Fonte |
|---|---|---|
| webDomain | Pode ser fornecido para nós de WebView. Mas o conteúdo é controlado pelo app hospedeiro, e o Autofill Framework pode confundir o escopo (ver AutoSpill). | https://www.usenix.org/conference/usenixsecurity26/presentation/lamarca |
| Nativo/compat | Nativo (framework do Android). Sem compat mode. | - |
| Config | Nenhuma. | - |
| Problemas | AutoSpill (seção 3) e AutoFail (USENIX Security 2026): credenciais vazando para origem do atacante ou para o app hospedeiro. | seção 3 |

## 3. AutoSpill e AutoFail

### 3.1 AutoSpill (2023)

- Autores: Ankit Gangwal et al., IIIT Hyderabad. CODASPY 2023 (melhor paper) e Black Hat Europe 2023.
  - https://blogs.iiit.ac.in/?p=22769
  - https://i.blackhat.com/EU-23/Presentations/EU-23-Gangwal-AutoSpill-Zero-Effort-Credential-Stealing.pdf
- Ataque: app malicioso abre a página de login legítima numa WebView. O gerenciador de senhas e o Android se confundem sobre o alvo do preenchimento, e as credenciais chegam também aos campos nativos do app hospedeiro. O app lê e rouba. Funciona mesmo com injeção de JavaScript desligada em vários gerenciadores; com JS ligado, todos os testados vazaram. Testado em Android 10 a 12 (1Password, LastPass, Enpass, Keeper, KeePass2Android entre outros). Fontes secundárias:
  - https://techcrunch.com/2023/12/06/your-mobile-password-manager-might-be-exposing-your-credentials/
  - https://www.bleepingcomputer.com/news/security/autospill-attack-steals-credentials-from-android-password-managers/
  - https://darkreading.com/cyberattacks-data-breaches/android-vulnerability-leaks-credentials-from-password-managers-
- Resposta do Google: P2/S2; disse que o usuário é avisado ao digitar senha para domínio que o Google julga não pertencer ao app hospedeiro. Sem correção de plataforma que elimine o problema (INCERTO se mudou depois).
- Mitigações dos fornecedores (fontes de vendor):
  - ExpressVPN Keys: só sugere preencher WebView depois de checar o `webDomain`. https://www.expressvpn.com/news-pr/our-response-to-autospill/
  - 1Password: update que impede preencher campos nativos com credenciais destinadas ao WebView. (relato da imprensa)
  - Dashlane: alerta antes de preencher em app desconhecido/não confiável. https://dashlane.com/blog/dashlane-protects-from-autospill
  - LastPass: aviso em popup.

### 3.2 AutoFail (USENIX Security 2026) - mais recente

- "AutoFail: Breaking Web Boundaries using Android's Autofill Framework". Falhas na tradução DOM para estrutura Android (nos navegadores) e no matching/preenchimento dos gerenciadores. Impactos: vazar credenciais para origens do atacante, burlar isolamento web (ex.: iframes), inferir relação entre contas. Afeta 9 gerenciadores e 5 navegadores (não nomeados na página de resumo). Fornecedores confirmaram e estão corrigindo; paper propõe design padrão de tradução segura do DOM. https://www.usenix.org/conference/usenixsecurity26/presentation/lamarca
- Consistente com o alerta do Bitwarden sobre iframes ocultos em Edge/Opera/Samsung.
- Detalhes (quais navegadores, quais iframes) INCERTO: ler o paper.

### 3.3 O que o Cofre deve fazer

1. Match por origem verificada, nunca só por "campo parece de login".
2. Em app nativo: casar pacote + hash SHA-256 do certificado do app que está salvo na entrada. Mudou certificado: não preencher, pedir confirmação explícita.
3. Em navegador allowlisted: exigir `webDomain` presente, com esquema https, domínio registrável (eTLD+1) igual ao salvo. Sem webDomain: não preencher (mostrar item de "preencher manualmente" com autenticação).
4. Em WebView de app (pacote não-navegador): se o app tem credencial salva por pacote, só preencher se o `webDomain` do WebView estiver presente e bater com um domínio salvo na mesma entrada E o par (pacote, domínio) estiver explicitamente associado pelo usuário. Caso contrário, não preencher. Nunca preencher campos nativos do app hospedeiro com credencial cujo domínio é do WebView.
5. Considerar apenas nós dentro do mesmo "escopo de domínio" do campo focado: ignorar nós com `webDomain` diferente, filhos de iframes cross-origin ou invisíveis (importantForAutofill, tamanho zero, alpha 0).
6. Antes de entregar: autenticação (biometria/senha mestra) via `setAuthentication`; dados só no segundo passo (dataset vazio + auth).
7. Sem Digital Asset Links (sem INTERNET): usar associação manual feita pelo usuário (app <-> site) com confirmação.
8. Não usar compat mode (`compatibilityPackages`) por padrão: Chrome o removeu, e a wiki do KeePassDX diz que exige Play Services e não permite salvar. Considerar apenas se um navegador relevante realmente precisar. INCERTO se vale a pena.

## 4. Como Bitwarden e KeePassDX tratam navegadores

### Bitwarden
- Navegadores suportados são lista fixa no código; adicionar um novo é lento (relatos de meses, via issue/PR). https://community.bitwarden.com/t/why-is-there-a-whitelist-for-browser-that-support-autofill/55595 ; https://community.bitwarden.com/t/allow-users-to-add-new-browser-to-the-autofill-whitelist/59706 ; https://community.bitwarden.com/t/allow-defining-custom-browsers-for-android-in-advanced-settings/64444
- Chrome, Chrome Beta, Brave, Vivaldi: toggle "Use autofill integration" que abre as configs do navegador para o usuário ligar "Autofill using another service". Isso desativa o autofill nativo do navegador. Edge, Opera, Samsung: detecção automática, lógica modificada, com aviso de segurança. https://bitwarden.com/help/auto-fill-android/ ; https://community.bitwarden.com/t/short-guide-tips-autofill-on-android/88941
- Compat mode: comunidade cita um "Compatibility Mode" adicionado na versão 2025.11.0 e outra thread diz que foi removido; status INCERTO. Também relato de regressão 2025.10.1 em que alguns navegadores caíram para matching por nome de pacote (exatamente o que o Cofre deve evitar).
- Matching Android limitado a "Base domain" e "Host" (sem porta/caminho); apps usam URI `androidapp://pacote`.
- Release notes citam "Update Google privileged browsers list" (a lista de navegadores privilegiados do Google, usada para passkeys/credential manager). Conteúdo: INCERTO. https://github.com/bitwarden/android/releases
- Para ler o código: repositório https://github.com/bitwarden/android (procurar `CompatBrowsers`/lista de browsers). Não li.

### KeePassDX
- Wiki: https://github.com/Kunzisoft/KeePassDX/wiki/AutoFill
- Match só por domínio web (campo URL e URL_[X]), opcional busca em subdomínios.
- Blocklist por app ID e por domínio; bloquear só a URL atual não funciona em navegadores em compat mode.
- Compat mode: usado temporariamente enquanto o navegador não implementa nativo; exige Play Services; não permite registrar (salvar) por formulário; pode deixar o aparelho lento.
- Tabela (datada, pode estar velha): nativo: Chrome 131+ (a wiki diz 131; a data oficial é 135, INCERTO a divergência), DuckDuckGo, Firefox (faixa antiga), Bromite etc.; compat: Chrome 83, Edge, Brave; sem autofill: Chromium, Vivaldi; Samsung misto.
- O mantenedor não pretende usar Accessibility Service como alternativa (relato de fórum).

## 5. Recomendações para o Cofre

### 5.1 Allowlist de navegadores (v2.0)

Tier A (suportar e testar): `com.android.chrome`, `com.chrome.beta`, `com.brave.browser`, `com.vivaldi.browser` (Chromium com toggle "Autofill using another service" ligado).
Tier B (suportar só se o teste no aparelho mostrar webDomain correto): `org.mozilla.firefox`, `org.mozilla.fenix`, `com.microsoft.emmx`, `com.duckduckgo.mobile.android`, `com.sec.android.app.sbrowser`, `com.opera.browser`, Mi Browser (`com.mi.globalbrowser`).
Tier C (fora): demais pacotes. Tratar como app comum (sem webDomain = não preencher credencial de site).

Regras:
- Lista embutida e versionada. A tabela precisa ser conferida com os pacotes reais (nomes de pacote acima vêm do conhecimento comum, não foram verificados em fonte).
- Em cada Tier, exigir `webDomain` não vazio e https. Em navegadores Tier B, mostrar aviso na primeira vez.
- Se `webDomain` ausente em navegador da allowlist: não oferecer dataset de site; oferecer só "Abrir o Cofre" com autenticação.
- Onboarding: para Chrome/Brave/Vivaldi, ler o toggle via ContentProvider e deep-link `ACTION_APPLICATION_PREFERENCES` (seção 2.1).

### 5.2 Regra para WebView (pacote não é navegador)

```
se (pacote não está na allowlist de navegadores) e (nó tem webDomain):
    se existe associação explícita (pacote + domínio) criada pelo usuário e certificado confere:
        oferecer apenas campos dentro do escopo do webDomain
    senão:
        não oferecer; mostrar "Preencher manualmente" com autenticação
se (pacote não é navegador) e (sem webDomain):
    oferecer só credenciais ligadas a esse pacote + hash do certificado
nunca: preencher campos nativos fora do escopo do webDomain
```

### 5.3 SaveInfo e outros
- Salvar: só propor "Salvar no Cofre?" quando o identificador (webDomain/pacote) passar nas mesmas regras; senão criaria entradas com origem errada.
- Autofill de 2 etapas (e-mail, depois senha): esperar problemas no Firefox (bug 1865019).
- Registrar (local, sem rede) um log de decisões de recusa para depuração, sem gravar senhas.

## 6. Roteiro de teste manual no POCO X7 Pro (HyperOS)

Pré: instalar build debug do Cofre com ao menos 3 entradas: um site (ex.: https://exemplo.com), um app (pacote próprio de teste) e um site "falso" com domínio parecido. Instalar/atualizar Chrome, Firefox, Brave, Edge, Vivaldi, DuckDuckGo, Opera, Samsung Internet (se disponível) e usar o Mi Browser nativo. Anotar versões.

1. Habilitar o serviço: Configurações > Senhas e contas (ou Configurações adicionais > Idiomas e entrada > Serviço de preenchimento automático). Se crashar (relato em Xiaomi), usar o caminho alternativo. Anotar o caminho que funcionou.
2. HyperOS: conceder autostart, desativar otimização de bateria do Cofre; testar após reinício e após 30 min em segundo plano.
3. Por navegador (um por vez):
   a. Ligar o toggle do navegador (Chrome/Brave/Vivaldi: "Preencher usando outro serviço"; reiniciar o navegador).
   b. Página de login HTTPS simples: tocar no campo, a sugestão aparece? (inline no teclado e dropdown).
   c. Registrar o `webDomain` recebido (log de debug).
   d. Login em duas etapas (e-mail, depois senha).
   e. Salvar: digitar credencial nova, enviar, o pop-up "Salvar no Cofre?" aparece? A origem salva está certa?
   f. Domínio parecido (typosquat): NÃO deve oferecer a senha.
   g. Página com iframe cross-origin com campo de senha: NÃO deve preencher o iframe.
   h. HTTP (sem TLS): comportamento esperado, nada preenchido.
   i. Aba anônima/privada: preenche? salva? (decidir política).
4. Chrome especificamente: com o toggle ligado, as senhas do Google ainda aparecem? Desligar o toggle: o Cofre para de aparecer? Registrar (item INCERTO da seção 2.1). Testar também o ContentProvider do toggle (valor 0/1).
5. Mi Browser: ver se o Cofre é chamado, se há `webDomain`, se o gerenciador do Mi Browser compete.
6. WebView: criar app de teste com WebView carregando uma página de login mais campos nativos. O Cofre não pode preencher os campos nativos nem oferecer sem associação (reproduz AutoSpill). Repetir com app de terceiros que usa WebView/Custom Tabs (ex.: app de e-mail; login OAuth em Custom Tab).
7. App nativo: preencher com pacote+certificado correto; reinstalar o app de teste assinado com outra chave: NÃO deve oferecer.
8. Autenticação: biometria cancelada/falha: nada preenchido; autenticação ok: preenche.
9. Desempenho: tempo para abrir a sugestão (< 1 s), rolagem sem engasgos no Chrome.
10. Registrar resultado numa tabela navegador x teste (OK/FALHA/INCERTO) e atualizar este documento.

## 7. Lacunas a fechar (todas INCERTO acima)

- Bugs do Chromium sobre o ViewStructure e `webDomain` no modo 3P (não consultei o tracker).
- Estado atual de Opera, Samsung Internet, DuckDuckGo, Edge, Mi Browser (não há fonte oficial encontrada).
- Comportamento exato das senhas do Google quando o toggle do Chrome é ligado.
- Lista real de pacotes do Bitwarden e do KeePassDX (ler o código-fonte).
- Quais navegadores/gerenciadores o AutoFail cita; se o Android mudou algo desde o AutoSpill.
