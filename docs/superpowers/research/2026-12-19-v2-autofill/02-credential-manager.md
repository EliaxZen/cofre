# 02 - Credential Manager (lado provedor) x Autofill Framework

Data: 2026-12-19. Escopo: Cofre v2 (Kotlin/Compose, local, sem `INTERNET`, minSdk 30, targetSdk 37, POCO X7 Pro / HyperOS, Android 15/16).
Convenção: cada fato traz a URL da fonte. **INCERTO** = não confirmado em fonte primária nesta pesquisa.

---

## 1. O que é ser "credential provider" no Android 14+

- Credential Manager é um conjunto de APIs do Android 14 que cobre senha, passkey e login federado. Ao ser chamado por um app, o sistema agrega as credenciais de todos os provedores instalados. https://developer.android.com/identity/sign-in/credential-provider
- O provedor é um `<service>` que estende `CredentialProviderService` (androidx.credentials) com:
  - `android:permission="android.permission.BIND_CREDENTIAL_PROVIDER_SERVICE"` (só o sistema pode vincular);
  - `<intent-filter>` com a action `android.service.credentials.CredentialProviderService` (descoberta);
  - `<meta-data android:name="android.credentials.provider" android:resource="@xml/provider"/>`;
  - `android:exported="true"`, `tools:targetApi="upside_down_cake"`.
  Fonte: https://developer.android.com/identity/sign-in/credential-provider
- `res/xml/provider.xml` declara as capabilities: `android.credentials.TYPE_PASSWORD_CREDENTIAL` e/ou `androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL`. Dá para declarar só senha. Mesma fonte.
- Nota oficial: "O serviço de credenciais é combinado com qualquer serviço de autofill definido no mesmo pacote; se já há ícone de autofill, o sistema reaproveita na tela de Configurações." https://developer.android.com/identity/sign-in/credential-provider
- Fluxo em duas fases:
  1. Consulta: o sistema chama `onBeginGetCredentialRequest`, `onBeginCreateCredentialRequest` ou `onClearCredentialStateRequest`. O provedor devolve `BeginGetCredentialResponse` com entradas (`PasswordCredentialEntry`, `PublicKeyCredentialEntry`, `AuthenticationAction` se estiver bloqueado) ou `BeginCreateCredentialResponse` com `CreateEntry`. Toda entrada exige um `PendingIntent`.
  2. Seleção: o usuário toca na entrada, o `PendingIntent` abre uma Activity do provedor, que devolve o resultado via `PendingIntentHandler` (`retrieveProviderGetCredentialRequest`, `setGetCredentialResponse`, `retrieveProviderCreateCredentialRequest`, `setCreateCredentialResponse`).
  Fonte: https://developer.android.com/identity/sign-in/credential-provider
- Regras do `PendingIntent`: `FLAG_MUTABLE` (o sistema anexa o request), nunca `FLAG_ONE_SHOT`, request code único por entrada, Intent explícito (`setPackage`). Mesma fonte.
- Cofre bloqueado: devolver `AuthenticationAction` com `PendingIntent` para a tela de desbloqueio; depois do unlock a Activity devolve `BeginGetCredentialResponse` via `PendingIntentHandler.setBeginGetCredentialResponse`. Mesma fonte.
- Biometria: desde androidx.credentials 1.5.0-alpha02 o sistema pode embutir o `BiometricPrompt` (`BiometricPromptData` nas entradas; construtores com esse parâmetro exigem API 35). https://developer.android.com/jetpack/androidx/releases/credentials e Context7 (`/websites/developer_android_reference_kotlin_androidx`, `PasswordCredentialEntry`/`PublicKeyCredentialEntry`).
- Configuração pelo usuário: **Configurações > Senhas, passkeys e contas** (o doc fala "Passwords, passkeys, & autofill" / "Passwords & Accounts"; o nome varia por OEM). Intents úteis:
  - `android.settings.CREDENTIAL_PROVIDER` abre a tela de escolha de provedores;
  - `ACTION_REQUEST_SET_AUTOFILL_SERVICE` abre a escolha do provedor preferido (vale para autofill e credenciais);
  - `CredentialManager.createSettingsPendingIntent()` (Android 14+) abre a tela para habilitar o provedor;
  - `android:settingsActivity` e `android:settingsSubtitle` em `<credential-provider>` criam o botão "Abrir" nas configurações do provedor. O doc manda declarar `settingsActivity` no `credential-provider` mesmo que já esteja no `autofill-service`.
  Fonte: https://developer.android.com/identity/sign-in/credential-provider
- Ressalva oficial de OEM: a escolha de provedor de terceiros "pode não estar refletida em alguns aparelhos OEM". https://developers.google.com/identity/passkeys/supported-environments e https://developer.chrome.com/blog/passkeys-on-credential-manager

## 2. Relação com o Autofill Framework: precisa implementar os dois?

Resposta curta: **para cobrir tudo, sim, são dois serviços independentes no mesmo app**. Um não substitui o outro.

- `AutofillService` (API 26+) preenche *views* de qualquer app via `AssistStructure`, com `FillResponse`/`Dataset`/`SaveInfo`. Detecta salvar senha nova com `SaveInfo`. https://developer.android.com/identity/autofill/autofill-services
- `CredentialProviderService` (API 34+) só atende apps que **chamam** `CredentialManager.getCredential`/`createCredential` (botão "Entrar com senha salva", seletor bottom-sheet). Apps que não integram Credential Manager nunca falam com ele.
- Ponte oficial no sentido app -> autofill: desde androidx.credentials 1.5.0 + Android 15, o app pode ligar um `GetCredentialRequest` a uma `View` (`pendingGetCredentialRequest`), e as credenciais dos provedores aparecem em UIs de autofill (teclado inline, dropdown). Só funciona para `View` (não Compose, segundo a nota "only available for View objects"). https://developer.android.com/identity/autofill/credential-manager-autofill
- Consequência: um app que usa essa ponte mostra credenciais do Cofre **somente** se Cofre for provedor de Credential Manager; se o Cofre for só `AutofillService`, ele continua recebendo o `onFillRequest` normal do campo. Quem não usa Credential Manager depende só do Autofill.
- Cofre selecionado como "serviço preferido" vale para ambos, mas só aparece como provedor de credenciais se declarar o `CredentialProviderService`.
- **Chrome**: com o toggle "Preencher usando outro serviço" (Autofill using another service), o Chrome encaminha o autofill para o Android Autofill, para senhas, passkeys, endereços e pagamento. Compatibility mode foi abandonado pelo Chrome a partir da v137. https://developer.android.com/identity/autofill/autofill-services (seção "Enable autofill on Chrome"). Chrome 135 stable em 1/abr/2025 foi o marco inicial. https://android-developers.googleblog.com/2025/02/chrome-3p-autofill-services-update.html
- O app pode ler se o modo 3P do Chrome está ligado via ContentProvider `<pacote>.AutofillThirdPartyModeContentProvider` (exige `READ_USER_DICTIONARY` + `<queries>` do Chrome) e fazer deep-link com `ACTION_APPLICATION_PREFERENCES` + `CATEGORY_APP_BROWSER`. Mesma página de autofill-services. (O Bitwarden declara `READ_USER_DICTIONARY` por isso; `INTERNET` ali é outra coisa.)
- **Chrome x Credential Manager**: no Chrome Android 14+, passkeys passam pelo Credential Manager e provedores de terceiros aparecem no seletor. https://developer.chrome.com/blog/passkeys-on-credential-manager . O post não diz nada sobre senhas de terceiros via Credential Manager no Chrome (INCERTO se o Chrome mostra senhas do provedor via Credential Manager ou só via Autofill; o caminho documentado para senhas é o Autofill 3P).

## 3. Como os gerenciadores fazem hoje

Verificado nos manifestos (primários):

| App | AutofillService | CredentialProviderService | Fonte |
|---|---|---|---|
| Bitwarden | `com.x8bit.bitwarden.Autofill.AutofillService` (`BIND_AUTOFILL_SERVICE`, meta `android.autofill` -> `@xml/autofill_service_configuration`) | `com.x8bit.bitwarden.Autofill.CredentialProviderService` (`BIND_CREDENTIAL_PROVIDER_SERVICE`, meta `android.credentials.provider` -> `@xml/provider`). Também declara `INTERNET`, `USE_BIOMETRIC`, `READ_USER_DICTIONARY`. | https://raw.githubusercontent.com/bitwarden/android/main/app/src/main/AndroidManifest.xml |
| KeePassDX | `KeeAutofillService` (`@xml/dataset_service`) | `PasskeyProviderService` (`@xml/provider`). Sem `INTERNET`; usa `USE_BIOMETRIC`. | https://raw.githubusercontent.com/Kunzisoft/KeePassDX/master/app/src/main/AndroidManifest.xml |

- Padrão: **os dois serviços coexistem** em Bitwarden e KeePassDX. KeePassDX é o único modelo local/sem INTERNET e é a melhor referência de código para o Cofre.
- KeePassDX: passkeys desde a 4.2.0 (relato de comunidade, confirmar no release oficial: INCERTO) https://discuss.privacyguides.net/t/keepassdx-on-android-now-supports-passkeys/32198 . Há relato de interoperabilidade quebrada com KeePassXC por causa do flag Backup Eligibility, com workaround desligando a opção em Configurações > Form filling > Passkeys. https://p1ka.eu/posts/2026/01/07/keepassxc-keepassdx-passkey-interopability/ (blog pessoal, fonte secundária).
- 1Password: passkeys no Android exigem Android 14+ via APIs do Credential Manager (release notes 8.10.16 / beta 8.10.30-28). https://support.1password.com/android-autofill/ e https://releases.1password.com/android/stable/ . Manifesto não inspecionado (código fechado): INCERTO se há dois serviços; é provável pelo padrão do mercado, mas não confirmado.
- Proton Pass: passkeys no Android exigem Android 14+, basta torná-lo o app padrão de senhas e passkeys. https://proton.me/support/pass-use-passkeys . Manifesto não inspecionado: INCERTO.
- Problemas relatados em Xiaomi/HyperOS (fontes de comunidade, não oficiais): provedores de terceiros não aparecem no seletor de passkeys, crash ao abrir configurações de passkey em POCO, crash do 1Password ao ligar autofill em alguns Xiaomi com Android 14, passkey "Broken" na HyperOS 2.0. https://community.bitwarden.com/t/passkeys-support-for-mobile-apps/61874?page=4 , https://www.1password.community/discussions/1password/i-cant-enable-autofill-in-hyperos/44958/replies/44959 , https://xiaomi.eu/community/goto/post?id=751427 . Causa raiz **INCERTO**; versões HyperOS exatas não confirmadas. Implica: qualquer entrega de Credential Manager precisa de teste real no POCO X7 Pro antes de ser prometida.

## 4. Passkey (WebAuthn) 100 % offline em provedor local

### 4.1 O que é viável
- Criação e assinatura de passkey **não exigem rede**. O próprio exemplo oficial gera `KeyPairGenerator("EC")`/`secp256r1`, guarda a chave privada localmente e assina com `SHA256withECDSA` (ES256, COSE -7) depois de `BiometricPrompt`. https://developer.android.com/identity/sign-in/credential-provider
- Resposta de criação: `CreatePublicKeyCredentialResponse(json)` com `AuthenticatorAttestationResponse`. Em `attestationObject`, a `fmt` `"none"` com `attStmt` vazio é o formato definido no WebAuthn para quando não se quer attestation; é o que provedores de terceiros usam. Confirmação normativa da seção 8.7 do W3C **não obtida nesta sessão** (a página veio truncada): INCERTO nesta pesquisa; checar https://www.w3.org/TR/webauthn-3/ antes de implementar.
- Flags de autenticador (`up`, `uv`, `be`, `bs`) e `signCount` fazem parte do `authenticatorData`; BE = elegível a backup, definido na criação e imutável; BS = estado atual. Para um Cofre que não sincroniza, usar `be=0, bs=0`. Isso é coerente com o relato do KeePassDX (BE ligado quebrou a interoperabilidade). https://www.w3.org/TR/webauthn-3/ (trecho lido)
- Precisa dos helpers de serialização (`AuthenticatorAttestationResponse`, `FidoPublicKeyCredential` etc. do exemplo): são classes **de exemplo**, não da lib; o Cofre precisa escrever CBOR/COSE/clientDataJSON próprio ou adicionar uma lib. Custo real.
- Armazenamento: chave privada ES256 criptografada em repouso. O doc exige: "para passkeys, as chaves privadas devem ser criptografadas". Keystore do Android pode envolver (wrap) o material.

### 4.2 O que complica offline
- **RP ID x app nativo**: para chamador nativo, o doc manda verificar Digital Asset Links (`/.well-known/assetlinks.json`, relação `delegate_permission/common.get_login_creds`, `package_name` + `sha256_cert_fingerprints` contra o histórico de assinaturas de `callingAppInfo`). Se falhar: `CreatePublicKeyCredentialDomException(SecurityError())` / `GetPublicKeyCredentialDomException(SecurityError())`. Pular a verificação "quebra a fronteira de segurança do RP ID". https://developer.android.com/identity/sign-in/credential-provider
  - Buscar `assetlinks.json` precisa de HTTPS. **Sem `INTERNET`, o Cofre não consegue.** Opções: (a) recusar passkeys de apps nativos (só aceitar origem web via browser privilegiado); (b) pedir confirmação explícita do usuário (frágil, perde a proteção anti-phishing); (c) usar a API do sistema? INCERTO se existe verificação DAL fornecida pelo framework para provedores.
- **Chamador web (navegador)**: o navegador chama Credential Manager com `origin`. O provedor obtém com `callingAppInfo.getOrigin(privilegedAllowlist)`; só retorna se `packageName` + hash SHA-256 da assinatura mais nova do app estiverem na allowlist (JSON com `apps[].info.package_name` e `signatures[].cert_fingerprint_sha256`, `build` release/userdebug). Lança `IllegalStateException` se a origem vier preenchida mas o chamador não está na lista; `IllegalArgumentException` se o JSON for inválido. https://developer.android.com/reference/androidx/credentials/provider/CallingAppInfo
  - Para chamador privilegiado validado o doc manda **pular** a comparação origin x RP ID (o browser já a faz; evita quebrar Related Origin Requests) e usar o `clientDataHash` fornecido (placeholder em `clientDataJSON`). https://developer.android.com/identity/sign-in/credential-provider
  - A allowlist pode ser embarcada no APK (asset). O Google publica uma aberta com 75 entradas, incluindo Chrome (`com.android.chrome` e variantes), Firefox, Edge, Brave, Vivaldi, Samsung Internet, Opera, DuckDuckGo, Yandex, Vanadium etc.: https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json . Baixar offline em build-time e versionar; atualizar a cada release do Cofre. Browser da Xiaomi (`com.mi.globalbrowser`/`com.android.browser` MIUI) **não está** na lista como confirmado (a lista tem `com.android.browser`; fingerprints não comparados): INCERTO.
  - Risco: lista estática envelhece; se um browser rotaciona a chave, passa a ser recusado (falha segura).
- **Detalhe de segurança do `origin`**: o `origin` só vem de app privilegiado. Se vier de app não listado, a lib lança exceção; nunca confiar em `origin` sem passar pela allowlist.

### 4.3 Chrome no Android delega passkeys a terceiros?
- **Sim, no Android 14+**: o Chrome usa o Credential Manager e respeita o provedor escolhido pelo usuário; antes do 14, só o Google Password Manager. https://developer.chrome.com/blog/passkeys-on-credential-manager e https://developers.google.com/identity/passkeys/supported-environments
- Ressalva: "pode não aparecer em alguns OEMs" (mesmas fontes). HyperOS tem relatos de falha (seção 3). Resultado no POCO X7 Pro: **INCERTO até testar**.
- Chrome também cobre passkeys via Autofill 3P (doc de autofill cita "passwords, passkeys"), mas como isso se combina com o Credential Manager no mesmo Chrome é INCERTO.

## 5. Manifesto, permissões, metadados e versões

### 5.1 Manifesto mínimo do provedor (senha apenas)
```xml
<service android:name=".cm.CofreCredentialProviderService"
    android:enabled="true" android:exported="true"
    android:label="Cofre" android:icon="@mipmap/ic_launcher"
    android:permission="android.permission.BIND_CREDENTIAL_PROVIDER_SERVICE"
    tools:targetApi="upside_down_cake">
  <intent-filter><action android:name="android.service.credentials.CredentialProviderService"/></intent-filter>
  <meta-data android:name="android.credentials.provider" android:resource="@xml/provider"/>
</service>
```
```xml
<credential-provider xmlns:android="http://schemas.android.com/apk/res/android"
    android:settingsSubtitle="Cofre" android:settingsActivity="com.exemplo.cofre.SettingsActivity">
  <capabilities><capability name="android.credentials.TYPE_PASSWORD_CREDENTIAL"/></capabilities>
</credential-provider>
```
Fonte: https://developer.android.com/identity/sign-in/credential-provider. Declarar **só** `TYPE_PASSWORD_CREDENTIAL` evita o Cofre aparecer como provedor de passkey sem implementá-lo (inferência minha; não encontrei doc que descreva o comportamento do sistema com capability declarada e não tratada: INCERTO).

- minSdk 30 < 34: o serviço só é vinculado em Android 14+; proteger classes com `@RequiresApi(34)` / checagem `Build.VERSION.SDK_INT >= 34`, `tools:targetApi`. O Cofre roda em 30-33 normalmente, só sem o provedor.
- Permissões: nenhuma extra para o provedor além da `BIND_CREDENTIAL_PROVIDER_SERVICE` (protege o serviço, não é `uses-permission`). `USE_BIOMETRIC` para o prompt. `CREDENTIAL_MANAGER_SET_ORIGIN` é exigida de **clientes** privilegiados (browsers) para setar origin, não do provedor: https://developer.android.com/jetpack/androidx/releases/credentials (1.0.0-alpha04).
- `asset_statements`/DAL no `<application>` é configuração do **app cliente** (relying party), não do provedor. https://developer.android.com/identity/credential-manager/prerequisites

### 5.2 Versões atuais (em 2026-12-19)
- `androidx.credentials:credentials`: **1.6.0 estável** (8/abr/2026); **1.7.0-alpha03** (29/jul/2026). O doc de provedor referencia 1.7.0-alpha03. https://developer.android.com/jetpack/androidx/releases/credentials
- 1.6.0: correção de `CreatePublicKeyCredentialRequest.isConditional`; 1.6.0-rc02 corrige fallback pré-U em GMSCore não suportado; 1.6.0-alpha05 elevou o minSdk padrão de 21 para 23 (compatível com 30). Mesma página.
- 1.7.0-alpha: `GetCredentialResponse.credentials` (várias credenciais), payloads grandes. Mesma página. Recomendação: usar **1.6.0 estável**; só ir à 1.7 quando sair estável.
- `credentials-play-services-auth`: versionado junto (1.6.0 / 1.7.0-alpha03). **Não é necessário para o provedor.** É dependência do lado cliente (app que consome) e "é biblioteca opcional que permite armazenar/obter credenciais do Google Password Manager; necessária em dispositivos Android API <= 33" (1.0.0-alpha01), com mínimo de Google Play services 2023 v08.23 (1.3.0-alpha01). https://developer.android.com/jetpack/androidx/releases/credentials . Serve para chamar Google Password Manager via Play Services: **não incluir no Cofre** (puxa Play Services, risco de dependências de rede). Se o artefato adiciona `INTERNET` ao manifesto mesclado: INCERTO, mas irrelevante porque não será usado; validar o merged manifest do build de qualquer forma.
- `credentials-e2ee` foi depreciado (1.0.0-alpha03, mar/2026). Ignorar.
- `androidx.credentials:credentials` traz o pacote `androidx.credentials.provider.*` (`CredentialProviderService`, entradas, `PendingIntentHandler`, `CallingAppInfo`). https://developer.android.com/jetpack/androidx/releases/credentials ; o doc de provedor usa só `credentials:credentials`. Conferir no build se o merged manifest ficou sem `INTERNET` (**INCERTO**).

## 6. Riscos de segurança específicos

1. **Entregar credencial ao chamador errado.** `callingAppInfo.packageName` + certificado precisam casar com o que está salvo; senão app falso ("parecido com banco") recebe a senha. Regra: casar `packageName` **e** hash do certificado, nunca só nome. https://developer.android.com/identity/sign-in/credential-provider
2. **RP ID de passkey sem DAL** (item 4.2): sem rede não dá para validar app nativo; aceitar sem validar permite criar/sobrescrever passkey sob outro domínio. Doc oficial chama de "quebra da fronteira de segurança". Mesma fonte.
3. **Origem de browser**: confiar em `origin` só via `getOrigin(allowlist)`; allowlist obsoleta recusa browser legítimo (falha segura), mas lista com entrada errada abre spoof de origem.
4. **Chave privada de passkey** deve ser criptografada em repouso; exportar/backup do Cofre (se existir) precisa incluir ou excluir essas chaves de forma consciente. Doc: https://developer.android.com/identity/sign-in/credential-provider (nota de passkeys)
5. **Desbloqueio**: sempre `AuthenticationAction` + biometria/senha mestra antes de entregar qualquer segredo; `BiometricPrompt` com `BIOMETRIC_STRONG` ou `DEVICE_CREDENTIAL` como nos exemplos.
6. **`PendingIntent` mutável** (obrigatório aqui): Intent explícito (`setPackage`), `exported=false` na Activity de seleção quando possível; validar o request extraído pelo `PendingIntentHandler` (não aceitar extras arbitrários de terceiros).
7. **Superfície dupla**: dois serviços exportados (Autofill + Credential) = duas lógicas de casamento. Centralizar o matching em um módulo único para não divergir.
8. **Aparelho/OEM**: HyperOS pode se comportar diferente (seção 3). Falha típica é o provedor não aparecer, não vazar dados, mas crashes em configurações foram relatados.
9. **Fricção de UX com vários provedores**: se Cofre e Google Password Manager coexistem, o seletor mostra ambos; senha no Cofre pode "perder" para a sugestão do Google. Impacto menor para uso de um só usuário.
10. **Sem INTERNET**: não há como o Cofre "consertar" regras por atualização remota; a lista de browsers e regras de matching só mudam com novo APK.

## 7. Recomendação de escopo

Opções avaliadas, para **um único usuário** no POCO X7 Pro:

| Opção | Custo | Risco | Ganho real |
|---|---|---|---|
| A. v2 = só `AutofillService` (senha, `SaveInfo`, auth biométrica, matching estrito pacote+cert / domínio) | Médio, já descrito no plano de autofill; sem libs novas; sem `INTERNET` | Baixo-médio (heurística de campos; apps/Chrome com toggle) | **Alto**: cobre apps comuns, Chrome (com toggle 3P), Firefox e outros browsers; salvar senha nova via pop-up do Android |
| B. v2 = A + `CredentialProviderService` só senha | +1 serviço, +Activity de seleção/criação, `PendingIntent`s, `@RequiresApi(34)`, testes em HyperOS (relatos de falha) | Médio (OEM, duas lógicas de matching) | **Baixo-médio**: só ajuda apps que chamam `getCredential` com `GetPasswordOption`, que são poucos, e o autofill já os atende em grande parte (Chrome usa Autofill 3P). Ponte "view-linked request" só em `View` |
| C. v2 = B + passkeys | Alto: CBOR/COSE/clientDataJSON, armazenamento de chave, allowlist, DAL impossível offline p/ apps nativos | Alto (segurança de RP ID, interop BE/BS visto no KeePassDX, HyperOS) | Baixo para um usuário só, sem sincronia entre dispositivos (passkey presa ao aparelho = risco de perder acesso a contas) |

**Recomendação:**
1. **v2 = só autofill de senha (opção A).** Máximo ganho, menor risco, mantém o app sem `INTERNET`.
2. **Credential Manager só-senha (opção B) = v2.1/"v2 opcional" depois do autofill estável e testado no POCO**, reaproveitando o mesmo motor de matching e o mesmo gate biométrico. Só vale se o usuário notar apps com botão "Entrar com senha salva" que o Autofill não resolve. Se for feito, declarar apenas `TYPE_PASSWORD_CREDENTIAL`.
3. **Passkeys ficam para v3 (ou nunca)**: exigem escrever o autenticador WebAuthn, resolver RP ID sem rede e lidar com passkey não sincronizada. Se vierem, começar com **origem web via browser privilegiado + allowlist embarcada**, e recusar apps nativos.
4. Não incluir `credentials-play-services-auth`.
5. Gate de decisão para B/C: antes de qualquer trabalho, validar em 30 min no POCO X7 Pro se um provedor de terceiros (ex.: KeePassDX ou Bitwarden) aparece em Configurações e funciona no Chrome. Se não aparecer, a decisão é automática: ficar só em A.

## 8. Lista de INCERTOs

- Se `androidx.credentials:credentials` (e play-services-auth) adicionam `INTERNET` ao manifesto mesclado.
- Comportamento do sistema com capability de passkey declarada e não tratada.
- Se existe verificação DAL oferecida pelo framework a provedores, sem rede do app.
- Se o Chrome Android lista senhas de provedores via Credential Manager (além do Autofill 3P).
- Presença do navegador da Xiaomi na allowlist (e com quais fingerprints).
- Manifestos de 1Password e Proton Pass (código fechado).
- Seção 8.7 (attestation "none") e regras de `pubKeyCredParams` do WebAuthn L3: não confirmadas por truncamento da página.
- Estado do suporte a provedores de terceiros em HyperOS 2.x/3.x no POCO X7 Pro (só relatos de comunidade).
- Suporte exato de passkeys do KeePassDX (data da versão e uso do Credential Manager): só fonte secundária.

## Fontes principais
- https://developer.android.com/identity/sign-in/credential-provider
- https://developer.android.com/identity/credential-manager/prerequisites
- https://developer.android.com/identity/autofill/credential-manager-autofill
- https://developer.android.com/identity/autofill/autofill-services
- https://developer.android.com/reference/androidx/credentials/provider/CallingAppInfo
- https://developer.android.com/jetpack/androidx/releases/credentials
- https://developer.chrome.com/blog/passkeys-on-credential-manager
- https://developers.google.com/identity/passkeys/supported-environments
- https://android-developers.googleblog.com/2025/02/chrome-3p-autofill-services-update.html
- https://www.gstatic.com/gpm-passkeys-privileged-apps/apps.json
- https://raw.githubusercontent.com/bitwarden/android/main/app/src/main/AndroidManifest.xml
- https://raw.githubusercontent.com/Kunzisoft/KeePassDX/master/app/src/main/AndroidManifest.xml
- https://support.1password.com/android-autofill/ , https://proton.me/support/pass-use-passkeys
- https://www.w3.org/TR/webauthn-3/
