# 04 - Segurança e anti-phishing do AutofillService (Cofre v2, offline)

Data: 19/12/2026. Escopo: Cofre Android local, sem `INTERNET`, Argon2id + AES-256-GCM, chave no Keystore, biometria com StrongBox. Modelo de ameaça paranoico (dono já sofreu infostealer).

**Aviso de método.** Esta pesquisa foi escrita sem abrir as URLs durante a sessão (sem fetch ao vivo). Os fatos vêm de conhecimento prévio das fontes primárias citadas. O que não tenho certeza está marcado **INCERTO** e deve ser conferido antes de virar código. Números de API level e nomes de métodos devem ser conferidos no Android Studio na hora de implementar.

Fontes-base:
- AutofillService: https://developer.android.com/reference/android/service/autofill/AutofillService
- Guia de autofill: https://developer.android.com/identity/autofill/autofill-services
- Dataset.Builder / FillResponse.Builder / SaveInfo: https://developer.android.com/reference/android/service/autofill/Dataset.Builder , https://developer.android.com/reference/android/service/autofill/FillResponse.Builder , https://developer.android.com/reference/android/service/autofill/SaveInfo
- SigningInfo: https://developer.android.com/reference/android/content/pm/SigningInfo
- Assinatura/rotação (APK Signature Scheme v3): https://source.android.com/docs/security/features/apksigning/v3
- OWASP MASVS: https://mas.owasp.org/MASVS/ ; MASTG: https://mas.owasp.org/MASTG/
- Aonzo et al., CCS 2018, "Phishing Attacks on Modern Android": https://dl.acm.org/doi/10.1145/3243734.3243778 (DOI **INCERTO**; título e venue certos)
- AutoSpill (Ragavan, Bhat, Gunda, Reddy; IIIT Hyderabad; Black Hat EU 2022, paper/divulgação 2023): https://autospill.github.io/ (**INCERTO** se a URL é exata; o nome do projeto é certo)
- Cloak and Dagger (Fratantonio et al., IEEE S&P 2017): https://cloak-and-dagger.org/
- Android 12 untrusted touches: https://developer.android.com/about/versions/12/behavior-changes-all#untrusted-touch-events
- Public Suffix List: https://publicsuffix.org/ ; testes: https://github.com/publicsuffix/list/blob/main/tests/test_psl.txt
- Digital Asset Links: https://developers.google.com/digital-asset-links/v1/getting-started

---

## 1. Identidade do app pedinte, offline

### 1.1 O que o sistema atesta e o que não atesta

No `onFillRequest`, a `FillRequest` traz `FillContext.getStructure()` (um `AssistStructure`).
- **Confiável (preenchido pelo sistema):** `AssistStructure.getActivityComponent()` dá o `ComponentName` da Activity real que está na tela, logo o `packageName` do pedinte.
- **NÃO confiável (preenchido pelo app):** tudo em `ViewNode`: `getWebDomain()`, `getWebScheme()`, `getIdPackage()`, `getText()`, `getHint()`, `getAutofillHints()`. Qualquer app pode chamar `ViewStructure.setWebDomain()` e declarar o domínio que quiser. Essa é a raiz do phishing de autofill.

Consequência: o domínio só vale se o pacote atestado pelo sistema for um **navegador confiável** (seção 2.5). Em qualquer outro pacote, `webDomain` é afirmação do atacante.

### 1.2 Pacote + certificado

- `PackageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)` (API 28+) devolve `packageInfo.signingInfo`.
- `SigningInfo.hasMultipleSigners()`: se `true`, usar `getApkContentsSigners()` (todos os assinantes atuais; o conjunto inteiro deve casar). Se `false`, o assinante único atual está em `getApkContentsSigners()` também; `getSigningCertificateHistory()` traz a linhagem de rotação (v3 proof-of-rotation), do mais antigo ao atual, mas só quando `hasPastSigningCertificates()` é `true`.
- Regra de ouro: para decidir "este app é o app salvo", comparar o **certificado atual** (`apkContentsSigners`) com o SHA-256 guardado. Usar `signingCertificateHistory` apenas para **migrar** um item após rotação legítima (item guardado com cert antigo, app agora assinado com cert novo e o histórico contém o antigo). Nunca aceitar cert que só aparece "no passado" do histórico como se fosse o atual (um app antigo/comprometido com chave vazada poderia ser usado).
- Hash: SHA-256 do `Signature.toByteArray()` (certificado DER inteiro), em hex minúsculo. Não usar `hashCode()` nem MD5/SHA-1.
- Visibilidade de pacotes (Android 11+): `getPackageInfo` de outro pacote pode lançar `NameNotFoundException` sem `<queries>` ou `QUERY_ALL_PACKAGES`. Se o serviço de autofill tem visibilidade automática do pacote que está pedindo: **INCERTO**. Verificar em aparelho Android 11-16. Plano B: `<queries>` com intent de LAUNCHER (cobre apps com ícone), e tratar `NameNotFoundException` como "identidade não verificável = não preencher". Evitar `QUERY_ALL_PACKAGES` (política da Play e superfície).
- Segurança da leitura: `getPackageInfo` roda no momento do pedido; um app pode ser atualizado/trocado entre pedido e entrega. Reavaliar identidade na Activity de autenticação antes de devolver o dataset (TOCTOU).

### 1.3 Apps instantâneos

- `PackageManager.isInstantApp(String packageName)` (API 26) permite checar se o pedinte é instant app. Para instant apps o `getPackageInfo` pode não refletir um APK instalado de forma comparável: **INCERTO**.
- O paper de Aonzo et al. explora, entre outras coisas, que o mapeamento "pacote -> site" feito por nome/heurística e a facilidade de publicar apps (inclusive instantâneos) com pacote escolhido permitem a um app malicioso ser tratado como o app legítimo. Os detalhes finos de qual gerenciador falhou em qual cenário: **INCERTO** (reler o paper antes de citar na spec).
- Política: **instant app nunca recebe credencial** por casamento de pacote; só por item explicitamente vinculado a ele com cert verificado, e na dúvida ir para fluxo "perguntar ao usuário". Opção paranoica adotada: recusar totalmente (`isInstantApp == true` -> sem sugestão com credencial, só mensagem genérica).

### 1.4 Guardar o par por item

Por item (cifrado dentro do cofre, não no índice):
```
bindings: [
  { kind: "app", pkg: "com.exemplo.banco", certSha256: ["<hex>", ...], confirmedAt: <epoch>, confirmedBy: "user" },
  { kind: "web", host: "login.exemplo.com", scheme: "https", matchMode: "host|etld1", confirmedAt: ... }
]
```
- `certSha256` é lista (conjunto de assinantes; ou lista de certs aceitos após rotação confirmada). Casamento: conjunto atual do app == algum conjunto guardado.
- Vínculo criado só por: (a) save confirmado pelo usuário na Activity do Cofre (seção 6); (b) edição manual; (c) "associar este app a este item" confirmado.
- **Nunca** vincular por similaridade de nome de pacote, nome de app, ícone, ou lista embutida "pacote -> domínio" sem verificação de cert.

### 1.5 Certificado mudou

Cenários:
1. Rotação legítima (v3): o app atual tem `hasPastSigningCertificates()` e o cert guardado está no `signingCertificateHistory`. Mesmo assim, **não migrar silenciosamente**: tela de confirmação na Activity do Cofre mostrando pacote, fingerprint antigo e novo (primeiros e últimos bytes agrupados), exigindo desbloqueio. Após confirmar, adiciona o novo cert e mantém o antigo marcado "legado" por N dias ou remove.
2. Cert mudou sem histórico: tratar como app diferente. Sem sugestão automática. Mostrar entrada "Pacote conhecido com assinatura DIFERENTE - possível app falso" apenas depois do desbloqueio, com botão de confirmação vermelho por padrão desabilitado (exige segunda ação). Registrar no log local de auditoria do cofre.
3. App reinstalado de outra fonte (sideload vs Play): certs podem diferir (ex.: Play App Signing com upload key vs chave de distribuição; builds de outras lojas). Caso normal do cenário 2; o usuário confirma.

---

## 2. Domínio web

### 2.1 Quando o domínio é confiável

Só quando o pacote atestado está na **lista de navegadores confiáveis** (pacote + SHA-256 do cert), embarcada no app. Navegadores não listados ou desconhecidos: tratar `webDomain` como não confiável (cai em "perguntar", seção 3). A lista inicial (Chrome, Firefox, Edge, Brave, Samsung Internet, etc.) precisa ter os SHA-256 coletados de APKs oficiais no build; **não inventar hashes** nesta pesquisa. Há também a noção do Android de navegadores confiáveis para autofill de terceiros no Chrome 135+ (informado pelo dono; a flag exata e o mecanismo por trás: **INCERTO**, conferir a doc do Chrome/Android).
Apps que se passam por navegador: um app qualquer com `webDomain` falso e pacote fora da lista é exatamente o caso AutoSpill/Aonzo; fica sem credencial.

### 2.2 Casamento por eTLD+1 com PSL offline: opções

| Critério | PSL própria (arquivo + ~60 linhas) | OkHttp `PublicSuffixDatabase` | Guava `InternetDomainName` |
|---|---|---|---|
| API | Mínima, sob controle | A classe fica em `okhttp3.internal.publicsuffix` (interna). Pública: `HttpUrl.topPrivateDomain()` (**INCERTO** quanto a estar mantida/deprecada no OkHttp 5.x) | `InternetDomainName.from(h).topPrivateDomain()` / `isUnderPublicSuffix()` (pública; já foi `@Beta`, **INCERTO** hoje) |
| Dependências | Nenhuma | OkHttp + Okio + Kotlin stdlib (stack de rede inteira só por uma tabela; sem `INTERNET` não roda, mas aumenta código e superfície) | Guava (grande; R8 encolhe, mas ainda sobra bastante) |
| Tamanho | `.dat` bruto na casa de centenas de KB; compactado/trie na casa de dezenas de KB (**medir**) | Recurso `publicsuffixes.gz` compacto (dezenas de KB, **medir**) | Padrões gerados em código (`PublicSuffixPatterns`, compactos; **medir**) |
| Licença | Dados MPL 2.0 (a lista), seu código livre | Código Apache 2.0; dados MPL 2.0 | Código Apache 2.0; dados MPL 2.0 |
| Atualização | Você controla (regerar no build, fixar SHA-256, testar) | Só ao subir versão do OkHttp (cadência **INCERTO**) | Só ao subir versão do Guava (cadência **INCERTO**) |
| Seção privada (github.io, blogspot.com) | Você escolhe incluir (DEVE incluir) | Inclui | Guava distingue `isUnderPublicSuffix`/`isUnderRegistrySuffix` (ICANN x privado); conferir qual usar |
| Auditabilidade (infostealer/supply chain) | Alta | Média | Média |

**Recomendação:** PSL própria. Motivo: sem rede, a atualização é por versão do app de qualquer jeito; ter o arquivo no repo com hash fixo, gerador reproduzível e `test_psl.txt` oficial como teste é mais auditável do que herdar dependência. Incluir **ICANN + PRIVATE** (para `a.github.io` e `b.github.io` serem sites distintos).
- MPL 2.0 (https://www.mozilla.org/MPL/2.0/): copyleft por arquivo. Manter o `public_suffix_list.dat` original **sem modificação** no repo, com cabeçalho de licença/origem, gerar a trie em build, citar a licença na tela "Sobre/Licenças". Se o formato derivado conta como "Modificação" para fins MPL: **INCERTO**; consultar jurídico se for distribuir comercialmente. O algoritmo é do PSL (regras `*.`, `!`, curingas) e o código é seu.
- Atualização offline: cada release do app embute a PSL do dia. Mostrar a data da PSL em Configurações; CI falha se a lista embutida tiver >180 dias no momento do release. A PSL muda pouco; o risco de ficar velha é domínios privados novos (mais permissivo do que deveria) e novos TLDs.

### 2.3 Regras de subdomínio

Três níveis, definidos **por item** (`matchMode`):
- `host` (padrão): host do pedido == host salvo, exato (case-insensitive, sem ponto final).
- `etld1`: mesmo eTLD+1 e mesmo esquema; usado quando o usuário marcar "todo o site".
- Se o item é `host` e o pedido é de outro host do mesmo eTLD+1: **não** oferecer credencial como sugestão normal. Oferecer, só pós-desbloqueio, uma entrada marcada "subdomínio diferente: login.exemplo.com vs www.exemplo.com" com toque explícito. Reduz risco de subdomain takeover / página de conteúdo de usuário num subdomínio do mesmo site.
- Nunca casar por sufixo de string (`endswith("exemplo.com")` casa `evilexemplo.com`). Comparar rótulos.
- Nunca casar por "contém".

### 2.4 http vs https

- `ViewNode.getWebScheme()` (API 28+). Credencial só para `https`.
- `http`: nunca preencher, nem com confirmação. Um item salvo de `https` não casa com pedido `http` do mesmo host. Aviso opcional "página sem HTTPS".
- Se `getWebScheme()` for nulo: tratar como não confiável.
- Portas: `getWebDomain()` provavelmente só traz host; se traz porta: **INCERTO**. Ignorar ou exigir porta padrão; decidir após teste.
- `localhost`, IPs, `.local`, `.test`, nomes sem ponto: sem eTLD+1 válido -> só `host` exato, com confirmação.

### 2.5 IDN, punycode e homógrafos

- Normalizar tudo para ASCII/punycode antes de comparar e antes de guardar. `java.net.IDN` implementa IDNA2003; preferir ICU `android.icu.text.IDNA` com UTS #46 (API 24+) (**INCERTO**: conferir comportamento transicional vs não transicional, ex.: `ß`).
- Comparação sempre em forma ASCII (A-label). `xn--` no host: exibir sempre o punycode literal na UI do Cofre ao confirmar associações, mais a forma Unicode somente se `SpoofChecker` (ICU, `android.icu.text.SpoofChecker`) não marcar suspeito (mistura de scripts, confusáveis).
- Não há casamento "aproximado" (Levenshtein, confusáveis); `раураl.com` (cirílico) != `paypal.com`. Item guardado por A-label exato.
- Remover userinfo, porta, caminho; minúsculas; sem ponto final; rejeitar rótulo vazio, comprimento >63, host >253.
- Referências: UTS #46 https://www.unicode.org/reports/tr46/ ; UTS #39 (segurança, confusáveis) https://www.unicode.org/reports/tr39/

---

## 3. Digital Asset Links offline

- DAL = arquivo `https://<domínio>/.well-known/assetlinks.json` com `relation` `delegate_permission/common.get_login_creds` e `target` `android_app` com `package_name` + `sha256_cert_fingerprints`. É a única prova **do dono do site** de que aquele app pertence a ele. Exige buscar o arquivo (ou a API `digitalassetlinks.googleapis.com`), portanto exige rede. O Cofre não tem `INTERNET` e não deve ter (invariante de segurança): **não buscar DAL**. Também não depender de cache do Google Play Services (não é API pública estável; **INCERTO**).
- O que dá para fazer offline:
  1. **Associação confirmada pelo usuário (TOFU local).** Na primeira vez que o app X pede credencial e o usuário escolhe manualmente o item Y na Activity do Cofre (pós-desbloqueio), mostrar: nome do app (label), `pkg`, fingerprint do cert e o domínio do item; botão "Associar este app ao item Y". Grava `bindings[app]`. A partir daí casamento exato pkg+cert, sem perguntar de novo.
  2. **Associação durante o save.** Quando a senha é salva a partir do app X, o item nasce com `bindings[app]` já preenchido (após confirmação).
  3. **Vínculo app->site do mesmo serviço sem rede:** o item pode ter ambos os bindings (app + web), criados cada um por confirmação separada; o Cofre nunca infere um do outro. "Mesmo serviço" é decisão do usuário, não do código.
  4. **Importar assetlinks por arquivo:** o usuário poderia colar/importar um `assetlinks.json` baixado fora do Cofre; mas o Cofre não teria como provar a origem. Valor baixo: **não implementar** na v2.
- Aviso na UI: "associação feita por você, não verificada pelo site". Fica explícito o nível de confiança (`confirmedBy: user`).
- Evolução futura opcional (fora da v2): módulo/flavor separado, com permissão `INTERNET` isolada num processo/app companheiro, que só verifica DAL e devolve booleano. Descartado por ora por quebrar a invariante offline.
- Limite do offline: o primeiro encontro pede decisão humana; um usuário enganado (app falso idêntico) pode confirmar. Mitigação: mostrar o cert/pacote, e **bloquear** a associação se o pacote for instant app, ou se um item já tiver outro app associado (exigir passo extra).

---

## 4. Ataques conhecidos e mitigações concretas

### 4.1 Aonzo et al., CCS 2018
Achado geral: gerenciadores que usam o autofill do Android mapeavam pacote -> domínio por heurística/nome/lista, e permitiam a app malicioso (inclusive instant app com pacote de sua escolha) receber credencial de outro site. Também ataques ligados a apps que embutem o fluxo de login em WebView/browser. Detalhes por gerenciador: **INCERTO**.
Mitigações: (a) identidade = pacote + SHA-256 do cert, nunca nome; (b) `webDomain` só de navegador confiável; (c) instant app sem credencial; (d) sem mapeamento embutido pacote->domínio; (e) associação só por confirmação do usuário.

### 4.2 AutoSpill (2023)
Idea: app host abre página de login (do atacante ou de terceiro) em WebView; o gerenciador preenche credenciais no WebView e o framework de autofill também preenche campos **nativos** do app host na mesma árvore, vazando a senha ao app malicioso. Afetava vários gerenciadores no Android 10-12 (lista exata: **INCERTO**).
Mitigações:
- Para pacote **não** navegador: ignorar `webDomain` por completo; só preencher se o item tem binding de app com esse pkg+cert. Se o app tem WebView de login legítimo (ex.: app do banco) o binding de app cobre.
- Mesmo com binding, preencher **só** os `AutofillId` do nó de login encontrado e, se houver `webDomain` na árvore e campos nativos concorrentes, preencher só um grupo (user+senha) de uma só origem; nunca preencher dois nós de senha de origens diferentes.
- Se a árvore mistura nós nativos e nós com `webDomain` no mesmo pedido, tratar como suspeito: exigir confirmação explícita na Activity.
- Teste: app de teste malicioso com WebView apontando para `https://banco.exemplo` e um `EditText` nativo oculto; credencial do banco NÃO pode chegar ao `EditText`.

### 4.3 Overlay e tapjacking sobre a UI de autenticação
Cloak and Dagger (S&P 2017) mostrou clickjacking com `SYSTEM_ALERT_WINDOW` + acessibilidade. Android 12 bloqueia toques "não confiáveis" atravessando overlays (opacidade acima do limite) por padrão.
Mitigações na Activity de autenticação/confirmação:
- `View.setFilterTouchesWhenObscured(true)` (ou `android:filterTouchesWhenObscured="true"`) em todos os botões de ação; checar `MotionEvent.FLAG_WINDOW_IS_OBSCURED`/`FLAG_WINDOW_IS_PARTIALLY_OBSCURED` e descartar o toque.
- Android 12+: `Window.setHideOverlayWindows(true)` (exige `HIDE_OVERLAY_WINDOWS`, permissão normal em API 31+; **INCERTO** se é "normal" ou assinatura; conferir) enquanto a tela sensível está visível.
- BiometricPrompt já é UI do sistema (resistente); a tela de **confirmar salvamento/associar** é a de maior risco; exigir BiometricPrompt também nela quando a ação grava ou revela.
- Sem botão "Permitir" de um toque para ações destrutivas: confirmar com ação em duas etapas e atraso mínimo de 1-2 s antes de habilitar.
- OWASP MASTG, teste de overlay/tapjacking em MASVS-PLATFORM: https://mas.owasp.org/MASTG/ (ID exato do teste: **INCERTO**).

### 4.4 Apps que se passam por navegador
Já tratado em 2.1: lista fechada pkg+cert de navegadores; navegador custom do usuário só por adição manual (pós-desbloqueio, com fingerprint exibido). Pacote com nome tipo `com.android.chrome` mas cert diferente: nega.

### 4.5 Acessibilidade maliciosa
Serviço de acessibilidade lê o conteúdo de campos e o que o Cofre mostra; infostealers usam isso. O autofill preenche um campo de um app alheio; a a11y vê o texto preenchido (senha mascarada: `isPassword` mas texto lido por serviços capazes). Limite estrutural, não eliminável.
Mitigações:
- Na UI do Cofre: `View.setAccessibilityDataSensitive(ACCESSIBILITY_DATA_SENSITIVE_YES)` (API 34) nos campos/telas sensíveis, que esconde conteúdo de serviços que não se declaram `isAccessibilityTool`; em API < 34 `importantForAccessibility="noHideDescendants"` nos campos de senha reveladas. Senhas reveladas só com toque e por poucos segundos.
- Detecção: ler `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` (não exige permissão). Se existir serviço fora de uma allowlist (TalkBack e equivalentes do OEM, conferidos por pkg+cert) mostrar banner vermelho; modo paranoico (opcional, ligado por padrão) **recusa preencher** enquanto houver a11y não allowlisted ("Serviço de acessibilidade desconhecido ativo: preenchimento bloqueado").
- Android 13+ "configurações restritas" para apps sideloaded dificultam o ativar; nada a fazer pelo Cofre além de avisar.
- Residual (documentar): com a11y maliciosa ativa e o usuário optando por preencher, a senha é exposta ao app/a11y. A defesa real é o aviso e o bloqueio.

### 4.6 Vazamento por logs
- Nenhum `Log.*` com `AssistStructure`, `ViewNode.getText()`, `AutofillValue`, usuário, senha, pacote do pedinte, domínio, ids de item. Em release remover logs via R8 (`-assumenosideeffects class android.util.Log`) e CI que falha se houver `Log.` ou `println` fora de módulo de debug.
- Não pôr segredo em `Bundle clientState` (passa pelo sistema), `Intent` extras, nem `Toast`.
- `Throwable` com mensagem: não incluir valores. Nenhum crash report remoto existe (sem rede); mesmo assim, stack traces locais sem dados.
- Nota: o framework de autofill tem log de depuração próprio (via `adb shell cmd autofill`), exige adb; não é controlado pelo app. O risco é de quem tem adb ligado; avisar nas configs se "Depuração USB" estiver ativa (opcional).

### 4.7 Screenshots da UI de seleção e FLAG_SECURE
- Activity de autenticação/seleção/confirmação: `getWindow().setFlags(FLAG_SECURE, FLAG_SECURE)` antes de `setContentView`. Bloqueia screenshot, gravação, captura por apps com MediaProjection e miniatura em recentes.
- `Activity.setRecentsScreenshotEnabled(false)` (API 33) para reforço. `android:excludeFromRecents="true"`.
- A lista dropdown/inline do próprio sistema não é controlada pelo Cofre; por isso na lista só título + usuário, e no estado bloqueado só texto genérico (seção 5).
- FLAG_SECURE não impede a11y, nem câmera de outro aparelho. Documentar.

### 4.8 Task hijacking / StrandHogg
A Activity de autenticação roda sobre o app alvo. Atacante que sequestra a task (affinity) pode inserir UI falsa. Mitigação: `android:taskAffinity=""`, `launchMode="singleInstance"` ou `singleTask` somente se bem testado, `android:exported="false"` quando possível (o autofill usa `IntentSender` de `PendingIntent`, então o `exported` pode ficar `false`), `noHistory="true"`. Pesquisa de referência: Promon, StrandHogg (CVE do StrandHogg 2.0: CVE-2020-0096, **INCERTO**; corrigido no Android 8-9 em patch de 2020).

### 4.9 Clipboard
- Não usar a área de transferência no fluxo de autofill (o autofill preenche direto).
- "Copiar senha" manual na UI do Cofre: `ClipDescription.EXTRA_IS_SENSITIVE` (API 33) no `PersistableBundle` do `ClipData`; limpar em 20-30 s (`clearPrimaryClip` / API 28+); aviso que apps em primeiro plano / a11y ainda leem. Em API < 33, sem a flag, a prévia do teclado/Android 13 mostra o valor; considerar desabilitar a cópia em API < 33 em modo paranoico (decisão de produto).
- Android 10+ bloqueia leitura de clipboard por apps em segundo plano (só foco ou IME padrão), o que ajuda mas não é garantia: **INCERTO** em OEMs.

### 4.10 Cofre bloqueado e credenciais em memória
- Bloqueado: o serviço não mantém chave, senha ou dataset. `onFillRequest` retorna só `FillResponse.setAuthentication` (seção 5).
- Chave do cofre (dados) fica no Keystore com `setUserAuthenticationRequired(true)`, `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` (uso por operação), `setInvalidatedByBiometricEnrollment(true)`, `setIsStrongBoxBacked(true)`.
- Após o desbloqueio, a sessão de decriptação mantém, no máximo, o conjunto de itens necessários em `CharArray`/`ByteArray` e zera (`fill(0)`) no lock, timeout (curto, ex.: 60 s sem uso) e `ACTION_SCREEN_OFF`. Strings Java imutáveis ficam no heap até GC; `AutofillValue.forText(CharSequence)` obriga uma `String`/`CharSequence` na hora do preenchimento. Limite aceito e documentado; minimizar tempo de vida e escopo. Remoção real da memória: **INCERTO**; não prometer.
- `onFillRequest` roda em thread de serviço do mesmo processo do app: considerar `android:process=":autofill"` para isolar a Activity de autenticação? Trade-off: dois processos, chave não compartilhada; **INCERTO**, decidir em protótipo.
- Backups: `android:allowBackup="false"`, `dataExtractionRules` excluindo tudo (infostealers e `adb backup`).

---

## 5. Política de exposição

### 5.1 `Dataset.setAuthentication` vs `FillResponse.setAuthentication`

- `FillResponse.Builder.setAuthentication(AutofillId[] ids, IntentSender auth, RemoteViews presentation)` (ou a variante com `Presentations`/inline, API 33/30): o sistema mostra **uma** entrada genérica ("Desbloquear Cofre"); ao tocar, lança a Activity; ela devolve um `FillResponse` real em `EXTRA_AUTHENTICATION_RESULT`. Nada é revelado antes do desbloqueio.
- `Dataset.Builder.setAuthentication(IntentSender)`: cada dataset tem apresentação própria (título/usuário já visíveis) e exige auth ao tocar; ao voltar, a Activity devolve um `Dataset` com valores reais. Os valores no dataset inicial são placeholders (`setValue(id, null, presentation)`).
- **Política do Cofre:**
  - Estado **bloqueado**: sempre `FillResponse.setAuthentication` com texto fixo e igual para qualquer pedido. Sem título, sem quantidade, sem "nenhum item encontrado" (evita oráculo: um app/a11y malicioso veria se há credencial para ele).
  - Estado **desbloqueado dentro da janela de sessão**: pode retornar datasets com **título + usuário**, mas **todo dataset** com `setAuthentication` que exige biometria por operação (BiometricPrompt com `CryptoObject` do Keystore, auth por uso). A senha só existe depois do auth, na Activity, e é entregue dentro do `Dataset` de retorno. Nenhum valor secreto vai no `FillResponse` inicial.
  - Titles/usuário aparecem para o usuário e, no caso inline (Android 11+), passam pelo IME como superfície renderizada pelo sistema (IME não deveria ler o conteúdo; **INCERTO**). Opção "sugestão inline" desligada por padrão em modo paranoico (só menu dropdown do sistema).
  - `PendingIntent` do auth: `FLAG_MUTABLE` é exigido pelo framework para anexar extras em API 31+ (**INCERTO**; conferir doc); intent explícito, `setPackage` do próprio app, sem dados sensíveis em extras; validar na Activity que os extras (`EXTRA_ASSIST_STRUCTURE`/ids) vêm do sistema e **reconsultar a identidade** do pedinte.
  - `FillResponse.setIgnoredIds`/`setFlags(FLAG_DISABLE_ACTIVITY_ONLY)`: usar para não oferecer em campos que não são de login.
  - `setSaveInfo` só com tipo `SAVE_DATA_TYPE_PASSWORD` e `requiredIds` incluindo o campo de senha (seção 6).

### 5.2 Índice não cifrado para responder rápido

Opções:
1. **Nada** (sem índice em claro): bloqueado -> resposta genérica fixa. Não precisa de índice. Custo: no estado bloqueado o Cofre aparece em **todo** campo de login, mesmo sem item para aquele site. Aceitável e é o que evita o oráculo.
2. **HMAC salgado de eTLD+1**: `HMAC-SHA256(k, etld1)` com `k` num Keystore HMAC key não exportável (sem exigência de auth do usuário; usável em estado bloqueado). Serve só para decidir "mostrar ou suprimir o prompt" mais rápido. Não revela os domínios para quem copia o arquivo (sem a chave não há dicionário; se `k` fosse só um salt gravado no disco, dicionário trivial sobre domínios populares). Um infostealer com o mesmo UID ainda pode usar a chave do Keystore como oráculo para testar candidatos. Suporte de HMAC em StrongBox: **INCERTO** (conferir `KeyProperties.KEY_ALGORITHM_HMAC_SHA256` + `setIsStrongBoxBacked`).
3. **Índice cifrado dentro do cofre**: só após desbloquear. Seguro; para o estado bloqueado volta à opção 1.

**Recomendação v2:** opção 1 como padrão (nada em claro); opção 3 para a lista desbloqueada; opção 2 apenas como otimização futura **se** medida de latência mostrar necessidade e **se** o ganho (suprimir prompt sem item) for aceitável: ela cria vazamento de 1 bit ("há item para este site") se a supressão for visível a a11y. Trade-offs: UX (prompt sempre aparece) vs privacidade (nenhum bit). Em modo paranoico, UX perde.
Também nunca guardar em claro: pacotes, domínios, títulos, usuários, contagem por domínio, data do último uso.

---

## 6. Pop-up "Salvar"

Fluxo: `FillResponse.Builder.setSaveInfo(SaveInfo)` -> sistema mostra "Salvar no Cofre?" no submit -> `onSaveRequest(SaveRequest, SaveCallback)`. O `SaveCallback.onSuccess(IntentSender)` (API 28+, conferir) permite lançar uma Activity do Cofre para confirmar.

Regras:
- **SaveInfo só quando há campo de senha:** `SAVE_DATA_TYPE_PASSWORD`, `requiredIds` = id do campo de senha (e usuário se houver). Não anunciar SaveInfo para campos de cartão, endereço, OTP, busca, e-mail solto. Ignorar hints que não são `AUTOFILL_HINT_PASSWORD` / `USERNAME` / `EMAIL_ADDRESS`. Campos `inputType` sem `TYPE_TEXT_VARIATION_PASSWORD` e sem hint de senha: ignorar.
- **`onSaveRequest` NUNCA grava.** Ele só empacota (em memória, curta duração) os valores recebidos e lança a Activity de confirmação do Cofre via `SaveCallback.onSuccess(IntentSender)`. Gravar só dentro da Activity, depois de desbloquear. Se bloqueado: pedir biometria antes de mostrar o conteúdo; os valores recebidos ficam só na memória do processo (não em disco, não em `Intent` extras persistentes).
- **Um app malicioso pode forjar um save** (preenche campos e chama `AutofillManager.commit()`; ele controla o que o serviço recebe). Logo: o `SaveRequest` é **não confiável**; a identidade (pacote do `getActivityComponent()`) é a atestada. Mostrar na Activity: nome do app, pacote, fingerprint curto, domínio (se de navegador confiável), usuário, senha mascarada, e diffs.
- **Nunca sobrescrever sem confirmação:** se já existe item para o mesmo (binding, usuário), a confirmação mostra "Atualizar senha de <item>" com botão separado de "Salvar como novo". Padrão: **salvar como novo** (nunca atualizar por padrão). Atualização exige biometria e exibe senha antiga mascarada vs nova mascarada com comprimento. Limite de taxa: máx. 1 pedido de save por pacote a cada N s; descartar pedidos repetidos silenciosamente.
- **Sem bindings falsos:** o binding criado no save é o do pedinte atestado (pkg+cert; ou domínio se navegador confiável), não o declarado no `ViewNode`. Se o pacote não é navegador confiável e há `webDomain`: ignorar o `webDomain` (não gravar).
- Botão "Nunca salvar para este app" é permitido (lista de ignorados cifrada no cofre).
- Sem autosave silencioso, sem salvar com `FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE` sem a confirmação.
- A Activity de confirmação: FLAG_SECURE, `filterTouchesWhenObscured`, `setHideOverlayWindows`, sem prévia em recentes.

---

## 7. Modelo de ameaça v2

| # | Ameaça | Mitigação | Teste |
|---|---|---|---|
| T1 | App falso com pacote/nome parecido pede credencial do banco (Aonzo) | Casamento só por pkg + SHA-256 do cert salvo; sem mapa pacote->domínio | App de teste `com.banco.app.fake` com cert diferente; deve receber só prompt genérico/nenhuma credencial |
| T2 | App malicioso declara `webDomain` falso | `webDomain` só de navegador na allowlist pkg+cert | App de teste chama `setWebDomain("banco.exemplo")`; zero sugestão para o item do banco |
| T3 | Navegador falso (nome/pacote de browser) | Allowlist com cert; nome similar sem cert = não confiável | APK de teste com pacote `com.android.chrome` assinado com outra chave; nega |
| T4 | AutoSpill: WebView do app host recebe credencial em campo nativo | Sem `webDomain` em app não navegador; preencher só o grupo de uma origem; árvore mista exige confirmação | App com WebView + `EditText` nativo oculto; senha nunca chega ao nativo |
| T5 | Instant app impostor | `isInstantApp` -> sem credencial | Instant app de teste (ou mock); nenhum dataset |
| T6 | Cert do app mudou / rotação | Sem match automático; confirmação com fingerprint antigo/novo e desbloqueio | Reassinar APK; esperar prompt de "assinatura diferente" e nada preenchido |
| T7 | Homógrafo/IDN, sufixo de string | Comparar A-label exato; rótulos, nunca sufixo; PSL com privados | `test_psl.txt` + casos `exemplo.com` vs `evilexemplo.com`, `раураl.com`, `xn--` |
| T8 | Subdomínio de conteúdo de usuário / takeover | `matchMode=host` por padrão; mesmo eTLD+1 com host diferente exige toque explícito pós-desbloqueio; PSL privada | `a.github.io` vs `b.github.io` não casam |
| T9 | `http` ou página sem scheme | Só `https`; scheme nulo = não confiável | Pedido `http://` / sem scheme -> nenhuma credencial |
| T10 | Overlay/tapjacking na Activity de auth/save | `filterTouchesWhenObscured`, `setHideOverlayWindows`, BiometricPrompt, atraso antes de habilitar botão | App de teste com `SYSTEM_ALERT_WINDOW` sobre botão "Salvar"; toque descartado |
| T11 | Task hijacking | `taskAffinity=""`, `noHistory`, intent explícito | Teste de task affinity com app que tenta empilhar atividade |
| T12 | A11y maliciosa lê a senha preenchida | Detectar serviços não allowlisted e bloquear preenchimento (modo paranoico); `setAccessibilityDataSensitive` / `noHideDescendants` na UI do Cofre | Habilitar serviço a11y de teste; preenchimento recusado, banner visível |
| T13 | Logs vazam dados | Sem `Log` em release; R8 remove; CI grep | `adb logcat` durante fluxo completo; nenhuma ocorrência de valores |
| T14 | Screenshot/gravação/recentes da UI | `FLAG_SECURE`, `setRecentsScreenshotEnabled(false)`, `excludeFromRecents` | Screenshot e miniatura de recentes devem sair pretas/bloqueadas |
| T15 | Clipboard | Autofill não usa clipboard; cópia manual com `EXTRA_IS_SENSITIVE` e limpeza em ~30 s | Ler clipboard após 30 s; vazio. Prévia mascarada |
| T16 | Cofre bloqueado entrega ou revela algo | Só `FillResponse.setAuthentication` genérico; nada em claro; sem oráculo | Bloqueado: resposta idêntica para site com/sem item; nenhum arquivo em claro com domínios |
| T17 | Dataset com senha antes de auth | Todo `Dataset` com `setAuthentication`; senha só no resultado da Activity | Inspecionar `FillResponse` em teste instrumentado: nenhum valor secreto |
| T18 | Save forjado sobrescreve item | `onSaveRequest` não grava; Activity confirma; padrão "novo"; update exige biometria e diff | App de teste chama `commit()` com credenciais iguais a item existente; nada muda sem confirmação |
| T19 | Save de campos que não são senha | SaveInfo só para PASSWORD; hints filtrados | Formulário de cartão/endereço/OTP não aciona "Salvar" |
| T20 | Dados em memória após lock | Zerar `CharArray`/`ByteArray`; timeout curto; lock em screen off | Dump de heap (debug) após lock: sem senha em arrays; strings residuais documentadas |
| T21 | Backup/ADB extrai arquivos | `allowBackup=false`, regras de extração vazias, nenhum índice em claro | `adb backup`/`bmgr` não retorna dados do cofre |
| T22 | Inline suggestion exibe título ao IME | Inline desligado por padrão; só menu do sistema | Teste com IME de teste que tenta ler apresentação inline |

---

## 8. Regras normativas para a spec

Convenção: DEVE / NÃO DEVE.

**Identidade do pedinte**
1. O serviço DEVE derivar o pacote pedinte somente de `AssistStructure.getActivityComponent()`.
2. O serviço NÃO DEVE usar `ViewNode.getIdPackage()`, texto, hint ou nome do app como identidade.
3. O serviço DEVE comparar o SHA-256 do certificado de assinatura atual (`apkContentsSigners`, conjunto completo) com o guardado no item.
4. O serviço NÃO DEVE aceitar certificado presente só em `signingCertificateHistory` como atual.
5. Mudança de certificado DEVE exigir confirmação do usuário após desbloqueio, com fingerprint antigo e novo; NÃO DEVE migrar silenciosamente.
6. O serviço NÃO DEVE preencher credencial quando `getPackageInfo` falhar ou não for verificável.
7. O serviço NÃO DEVE entregar credencial a instant app (`isInstantApp == true`).
8. O Cofre NÃO DEVE conter mapa embutido pacote->domínio nem casar por similaridade de nome.

**Domínio web**
9. `webDomain`/`webScheme` DEVEM ser considerados só quando o pacote pedinte estiver na allowlist de navegadores (pacote + SHA-256 do cert).
10. Para pacote fora da allowlist, o serviço DEVE ignorar `webDomain`.
11. O casamento DEVE comparar rótulos do host normalizado (A-label, minúsculas, sem ponto final); NÃO DEVE usar sufixo de string ou "contém".
12. O Cofre DEVE embarcar a PSL (ICANN + PRIVATE) como arquivo próprio com SHA-256 fixo, validada com `test_psl.txt`; DEVE exibir sua data; NÃO DEVE depender de OkHttp/Guava só para isso.
13. `matchMode=host` DEVE ser o padrão; host diferente no mesmo eTLD+1 DEVE exigir toque explícito pós-desbloqueio.
14. Só `https` DEVE casar; `http`, scheme nulo e hosts sem eTLD+1 válido (exceto `host` exato com confirmação) NÃO DEVEM receber credencial automática.
15. Hosts com `xn--` DEVEM ser exibidos em forma ASCII na confirmação; NÃO DEVE haver casamento aproximado ou por confusáveis.

**Associação offline**
16. O Cofre NÃO DEVE ter `INTERNET` e NÃO DEVE consultar Digital Asset Links.
17. Vínculos app<->site DEVEM ser criados só por ação explícita do usuário (save ou "associar"), com `confirmedBy:user`, e DEVEM ser exibidos como "não verificados pelo site".
18. A associação de um app a um item que já tem outro app DEVE exigir passo extra.

**Exposição**
19. Estado bloqueado: o serviço DEVE responder só com `FillResponse.setAuthentication` de texto fixo e idêntico para qualquer pedido; NÃO DEVE revelar existência ou quantidade de itens.
20. Todo `Dataset` DEVE usar `setAuthentication`; o `FillResponse` inicial NÃO DEVE conter valores secretos.
21. A Activity de autenticação DEVE usar BiometricPrompt com `CryptoObject` (auth por operação, `BIOMETRIC_STRONG`) para liberar a senha, e DEVE rechecar a identidade do pedinte antes de devolver o dataset.
22. A lista DEVE mostrar só título e usuário; sugestões inline DEVEM vir desligadas por padrão.
23. NÃO DEVE existir índice em claro (domínios, pacotes, títulos, usuários, contagens). Qualquer HMAC de domínio fica adiado e só com chave não exportável do Keystore.
24. O preenchimento DEVE cobrir apenas o grupo de campos de uma origem; árvore mista nativo+`webDomain` DEVE exigir confirmação.

**UI sensível**
25. Activities de autenticação, seleção, associação e confirmação de save DEVEM usar `FLAG_SECURE`, `setRecentsScreenshotEnabled(false)`, `excludeFromRecents`, `noHistory`, `taskAffinity=""`, `filterTouchesWhenObscured`, e `setHideOverlayWindows` quando disponível.
26. Botões de ação DEVEM descartar toques com janela obscurecida e DEVEM ter atraso mínimo antes de habilitar nas ações de salvar/associar.
27. Campos sensíveis DEVEM usar `setAccessibilityDataSensitive(YES)` (API 34+) ou `noHideDescendants`.
28. O serviço DEVE detectar serviços de acessibilidade não allowlisted e, por padrão, NÃO DEVE preencher enquanto houver algum.

**Logs, clipboard, memória**
29. Builds de release NÃO DEVEM conter chamadas de log; CI DEVE falhar se existirem.
30. Segredos NÃO DEVEM ir em `clientState`, extras de Intent persistentes, Toast ou exceções.
31. O autofill NÃO DEVE usar clipboard; cópia manual DEVE usar `EXTRA_IS_SENSITIVE` e limpar em até 30 s.
32. Material secreto DEVE ficar em `CharArray`/`ByteArray`, ser zerado no lock/timeout/screen off, e a janela de sessão DEVE ser curta e configurável; a spec NÃO DEVE prometer remoção completa de `String`.
33. `allowBackup` DEVE ser `false` e as regras de extração DEVEM excluir todos os dados.

**Salvar**
34. `SaveInfo` DEVE usar `SAVE_DATA_TYPE_PASSWORD` com campo de senha obrigatório; NÃO DEVE ser anunciado para campos que não sejam de login.
35. `onSaveRequest` NÃO DEVE gravar; DEVE só lançar a Activity de confirmação via `SaveCallback.onSuccess(IntentSender)`, e a gravação DEVE exigir desbloqueio.
36. O pedido de save DEVE ser tratado como não confiável; o binding criado DEVE usar a identidade atestada (pkg+cert ou navegador confiável + host).
37. Atualizar item existente DEVE exigir confirmação explícita e biometria; o padrão DEVE ser "salvar como novo"; NÃO DEVE existir sobrescrita silenciosa.
38. DEVE haver limite de taxa por pacote para pedidos de save e opção "nunca salvar para este app".

**Testes**
39. Cada linha da tabela de ameaças (T1-T22) DEVE ter teste automatizado (instrumentado ou unitário) antes do release; T1, T2, T4, T16, T17 e T18 DEVEM ser bloqueantes.

---

## 9. Pontos INCERTOS a fechar antes da implementação

- Visibilidade de pacote do serviço de autofill para `getPackageInfo` (Android 11+).
- Comportamento de `getPackageInfo`/`SigningInfo` para instant apps.
- Se `getWebDomain()` inclui porta; se `getWebScheme()` é sempre preenchido pelos navegadores da allowlist.
- Quais navegadores aparecem em allowlist e seus SHA-256 (coletar de APKs oficiais no build).
- Mecanismo exato de navegador confiável no Android/Chrome 135+.
- Exigência de `FLAG_MUTABLE` e permissão `HIDE_OVERLAY_WINDOWS`.
- StrongBox suporta HMAC-SHA256 (relevante só se o índice HMAC for adotado).
- Detalhes do paper Aonzo et al. e da lista de gerenciadores afetados pelo AutoSpill.
- IDs dos testes MASTG, DOI do paper, URL exata do AutoSpill, CVE do StrandHogg 2.0.
- Tamanhos reais dos três candidatos de PSL e cadência de atualização do OkHttp/Guava.
- Se o Android restringe leitura de clipboard em OEMs específicos.
- Se isolar autofill em `:autofill` traz ganho líquido.

---

## Verificação (19/12/2026)

Método: fontes abertas nesta sessão (developer.android.com, USENIX, ACM via DOI, publicsuffix.org, imprensa técnica). Onde a página não foi lida por inteiro, o status é NÃO CONFIRMADO, nunca "confirmado por memória". O aviso de método da seção inicial vale só para o texto acima desta seção; esta seção o substitui onde divergir.

| # | Item | Status | Fonte | Correção / nota |
|---|---|---|---|---|
| 1 | `AssistStructure.getActivityComponent()` existe e dá a Activity de origem | CONFIRMADO (existência) | https://developer.android.com/reference/android/app/assist/AssistStructure | API 23, "Return the activity this AssistStructure came from". A doc NÃO diz que o valor é atestado pelo sistema. O adjetivo "confiável (preenchido pelo sistema)" da seção 1.1 fica NÃO CONFIRMADO; exige teste em aparelho (app de teste tentando forjar) ou leitura do AOSP `Session.java` antes de virar premissa. |
| 2 | Verificação de pacote por certificados de assinatura | CONFIRMADO (princípio) / CORRIGIDO (API) | https://developer.android.com/reference/android/service/autofill/AutofillService (seção "Package verification") | A doc exige obter TODOS os certificados do app e só preencher se baterem com o que foi guardado no primeiro save, contra apps sideloaded com mesmo pacote. O exemplo oficial usa `GET_SIGNATURES` (legado) e SHA-256 dos certs ordenados e concatenados. O uso de `GET_SIGNING_CERTIFICATES` (API 28), `SigningInfo` e `signingCertificateHistory` das seções 1.2 e 1.5 NÃO foi relido aqui: NÃO CONFIRMADO. Também oficial: sem cert guardado, avisar que a autenticidade não pode ser confirmada e só guardar se o usuário concordar. |
| 3 | Visibilidade de pacote (Android 11+) para o serviço de autofill | NÃO CONFIRMADO | https://developer.android.com/training/package-visibility/automatic ; https://developer.android.com/reference/android/Manifest.permission | A lista de visibilidade automática (próprio app, pacotes de sistema, instalador, quem faz `startActivityForResult`, quem inicia/vincula serviço do seu app, provider, IME) NÃO inclui serviço de autofill. Logo não há base documental para visibilidade implícita; o sistema vincula o serviço, mas o app pedinte não "vincula o Cofre". `QUERY_ALL_PACKAGES`: API 30, proteção `normal` (política da Play: não verificada aqui). Decidir por teste em Android 11-16; sem visibilidade, `NameNotFoundException` = não preencher. |
| 4 | `getWebDomain()` não é confiável | CONFIRMADO | https://developer.android.com/reference/android/app/assist/AssistStructure.ViewNode | Aviso oficial: "an autofill service cannot trust the value reported by this method without verifing its authenticity". `getWebScheme()` é API 28, pode ser nulo. `getIdPackage()` é o pacote do resource id, declarado pelo app. |
| 5 | Regra oficial de "navegador confiável" | CORRIGIDO | https://developer.android.com/reference/android/service/autofill/AutofillService (seção "Web security") | Não existe mecanismo do sistema. A doc só diz: o serviço PODE manter allowlist de navegadores conhecidos e pular a verificação, desde que verifique a assinatura do navegador. Isso é exatamente a nossa allowlist pkg+cert. A pergunta "mecanismo exato de navegador confiável no Chrome 135+" (seções 2.1 e 9) se resolve: não há mecanismo, é allowlist própria. Fluxo oficial para web: `getWebDomain` -> PSL -> Digital Asset Links -> comparar cert. Sem DAL, a doc manda criar dataset com autenticação, mostrar o domínio e um aviso de que o app pode não ser dono do domínio, e só liberar se o usuário aceitar (idem na `SaveInfo.setDescription`). Isso valida nosso fluxo "perguntar". |
| 6 | Chrome 135+ e autofill de terceiros | CORRIGIDO | https://developer.android.com/identity/autofill/autofill-services | Doc oficial: o usuário precisa ativar "Autofill using another service" nas configurações do Chrome; Chrome expõe o estado por `ContentProvider` (`<authority>.AutofillThirdPartyModeContentProvider`, exige `<queries>` do pacote do Chrome e `READ_USER_DICTIONARY`) e deep link por `ACTION_APPLICATION_PREFERENCES`. Chrome PAROU de suportar o modo de compatibilidade a partir da versão 137; a doc manda declarar `<compatibility-package ... android:maxLongVersionCode="711900039">` para os canais do Chrome. O número "135" como corte NÃO foi encontrado na doc: NÃO CONFIRMADO. Quanto a como o Chrome preenche `webDomain` (porta, scheme): não documentado, teste em aparelho. |
| 7 | webDomain em apps não navegadores (AOSP) | NÃO CONFIRMADO | mesma seção "Web security" | A doc descreve só estruturas cujo nó raiz é `WebView` (`getClassName()`), inclusive IFRAME (novo contexto, `webDomain` = `src` do iframe) e manda tratar apps que carregam WebView como "app pedindo credencial de domínio": exige DAL ou confirmação do usuário. O código AOSP não foi aberto. Nossa regra "ignorar `webDomain` fora de navegador da allowlist" é política mais estrita que a doc, correta para o modelo paranoico. |
| 8 | AutoSpill: paper, autores, venue, URL | CORRIGIDO | https://i.blackhat.com/EU-23/Presentations/EU-23-Gangwal-AutoSpill-Zero-Effort-Credential-Stealing.pdf ; https://techcrunch.com/2023/12/06/your-mobile-password-manager-might-be-exposing-your-credentials/ | Autores: Ankit Gangwal, Shubham Singh, Abhijeet Srivastava (IIIT Hyderabad). NÃO são Ragavan/Bhat/Gunda/Reddy. Black Hat Europe 2023 (dez/2023), não 2022. Paper no ACM CODASPY 2024 (título exato e DOI não confirmados). `https://autospill.github.io/` devolveu 404: URL descartada. Testado em 1Password, LastPass, Enpass, Keeper, Keepass2Android, Android 10-12; vazava mesmo sem injeção de JavaScript e, com JS, todos. Mitigação do fornecedor: não preencher campos nativos com credenciais destinadas ao WebView (1Password). Google (prioridade P2/S2): serviços devem "be sensitive as to where passwords are being inputted"; Google Password Manager avisa quando o domínio pode não pertencer ao app. |
| 9 | AutoFail (2026) | CONFIRMADO (existência e escopo) | https://www.usenix.org/conference/usenixsecurity26/presentation/lamarca ; PDF https://www.usenix.org/system/files/usenixsecurity26-lamarca.pdf | "AutoFail: Breaking Web Boundaries using Android's Autofill Framework", Riccardo Lamarca, Philipp Beer, Marco Squarcina (TU Wien), USENIX Security 2026, Baltimore, pp. 2601-2620. Primeira análise sistemática do pipeline do Autofill Framework; ferramenta de teste diferencial ADAPT (tradução DOM do navegador -> matching do gerenciador -> preenchimento). Achou vulnerabilidades críticas em 9 gerenciadores e 5 navegadores: vazamento de credenciais para origens do atacante, quebra do isolamento web, inferência de relação entre contas. Mitigações do paper: "tradução segura de DOM padronizada" e "preenchimento sensível ao contexto"; detalhes só no PDF, não lido: NÃO CONFIRMADO. Relevância: o DOM traduzido pelo navegador também é entrada não confiável; casar origem do nó/iframe, não só o `webDomain` da raiz. |
| 10 | Aonzo et al., CCS 2018 | CONFIRMADO (identificação) / NÃO CONFIRMADO (texto) | https://doi.org/10.1145/3243734.3243778 (redireciona a https://dl.acm.org/doi/10.1145/3243734.3243778, 403 ao buscar) ; https://www.eurecom.fr/publication/5637/download/sec-publi-5637.pdf ; https://s3.eurecom.fr/projects/modern-android-phishing | DOI 10.1145/3243734.3243778 resolve e o título/venue batem (Toronto, 2018). Trata de gerenciadores de senha e Instant Apps, e de ataques de campos ocultos. Segundo Sophos/Duo (secundárias): LastPass, 1Password, Dashlane e Keeper sugeriam credenciais de sites arbitrários; só o Google Smart Lock resistiu. Recomendação dos autores: nova API segura por construção; Fratantonio (via Duo): Digital Asset Links como solução. A lista de recomendações do paper em si NÃO foi lida; ler o PDF do Eurecom antes de citar na spec. |
| 11 | `FillResponse.setAuthentication` vs `Dataset.setAuthentication` | CONFIRMADO | https://developer.android.com/reference/android/service/autofill/AutofillService ; https://developer.android.com/identity/autofill/autofill-services | O primeiro desbloqueia todos os dados (responde com `FillResponse`); o segundo desbloqueia um dataset (responde com `Dataset`). A Activity termina com `setResult(RESULT_OK, intent)` com `EXTRA_AUTHENTICATION_RESULT` = `FillResponse` ou `Dataset`. A doc recomenda criptografar só o sensível e deixar rótulos em claro; NOSSA regra 23 (sem índice em claro) é mais estrita de propósito. |
| 12 | A Activity de autenticação recebe a `AssistStructure` | CONFIRMADO | https://developer.android.com/identity/autofill/autofill-services | O exemplo oficial lê `intent.getParcelableExtra(EXTRA_ASSIST_STRUCTURE)` na Activity de autenticação (extras do serviço no `Intent` também chegam). Obs.: a doc nota "must not use information for purposes other than providing suggestions". |
| 13 | `PendingIntent` do auth: `FLAG_MUTABLE` | NÃO CONFIRMADO | mesma página | O exemplo oficial usa só `FLAG_CANCEL_CURRENT`, sem `FLAG_MUTABLE` nem `FLAG_IMMUTABLE`; para target 31+ o `PendingIntent` exige um dos dois e o framework precisa anexar extras: testar com target 34+; manter INCERTO. |
| 14 | Background activity launch no Android 14+ para a Activity de auth | NÃO CONFIRMADO (específico de autofill) | https://developer.android.com/guide/components/activities/background-starts | Exceção geral documentada: "started from a PendingIntent that was sent by the system". Remetente deve optar (target 34+, `setPendingIntentBackgroundActivityStartMode`) e criador (target 35+). A doc não cita autofill; o autofill é disparado pelo sistema, então a exceção deve cobrir, mas é inferência. Testar em Android 14, 15, 16 e 17. NOVO: com target SDK 37, `android:allowCrossUidActivitySwitchFromBelow="false"` (opt-in) bloqueia "Activity Sandwich" dentro da task; a doc avisa que pode quebrar integrações: testar o fluxo de auth com ele. |
| 15 | Public Suffix List: licença, tamanho, embarcar | CONFIRMADO / CORRIGIDO | https://publicsuffix.org/list/public_suffix_list.dat | Cabeçalho: Mozilla Public License 2.0. Versão lida: `2026-12-18_13-31-53_UTC`. Texto de ~352 mil caracteres (~350 KB brutos), não "centenas de KB" vagos: número agora medido. Marcador `===BEGIN ICANN DOMAINS===` visto; o de PRIVATE caiu na parte não lida: NÃO CONFIRMADO. A própria doc do `AutofillService` manda usar a PSL (exemplo com Guava `isTopPrivateDomain`), então a PSL própria é compatível. Embarcar e atualizar a cada release é permitido pela MPL 2.0 (copyleft por arquivo, manter o `.dat` inalterado com licença). Tamanho do derivado compacto: medir no build. |
| 16 | `AccessibilityManager.getEnabledAccessibilityServiceList` | CONFIRMADO (existe) / CORRIGIDO (uso) | https://developer.android.com/reference/android/view/accessibility/AccessibilityManager | API 14, `getEnabledAccessibilityServiceList(int feedbackTypeFlags)` devolve só serviços do(s) tipo(s) de feedback pedidos (usar máscara com todos os tipos); nenhuma permissão citada. `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES` não foi verificado aqui. Confiabilidade contra malware: NÃO CONFIRMADO (a doc não promete cobertura de serviços que se escondam; lista só habilitados). A doc diz de `isEnabled()`/`isTouchExplorationEnabled()`: "Avoid changing UI or app behavior based on the state of accessibility". Conflito com nossa regra 28 (bloquear preenchimento) e com usuários de TalkBack. Existe também `isRequestFromAccessibilityTool()` (API 34). |
| 17 | `Window.setHideOverlayWindows` + `HIDE_OVERLAY_WINDOWS` | CONFIRMADO (API) / NÃO CONFIRMADO (nível de proteção) | https://developer.android.com/reference/android/view/Window ; https://developer.android.com/reference/android/Manifest.permission | `setHideOverlayWindows(boolean)` API 31, "Requires Manifest.permission.HIDE_OVERLAY_WINDOWS". A permissão (API 31) é descrita como "prevent non-system-overlay windows from being drawn on top of it"; o texto buscado não trouxe o nível de proteção: pendente. |
| 18 | `FLAG_SECURE`, `filterTouchesWhenObscured`, untrusted touches Android 12 | NÃO CONFIRMADO | (não abertos nesta rodada) | Itens 4.3 e 4.7 seguem como escritos de memória. A doc de BAL cita tapjacking e "Activity Sandwich" como ameaças, mas não substitui a leitura de `WindowManager.LayoutParams.FLAG_SECURE` e de `behavior-changes-all#untrusted-touch-events`. |
| 19 | Instant apps (`isInstantApp`, `getPackageInfo`) | NÃO CONFIRMADO | (não aberto) | Mantido INCERTO. |

### Regras normativas que mudam por causa da verificação

1. Regra 1 (identidade só de `getActivityComponent()`): manter, mas reescrever a justificativa. A doc só diz "a Activity de onde veio"; não afirma atestação. DEVE existir teste instrumentado (app malicioso tentando forjar o componente) como bloqueante antes de o spec chamar isso de "atestado pelo sistema".
2. Regra 3: o hash DEVE cobrir TODOS os certificados atuais (alinhado ao texto oficial "all signing certificates"). Usar `GET_SIGNING_CERTIFICATES`, não `GET_SIGNATURES` do exemplo oficial (legado). Sem cert guardado: avisar que a autenticidade não é confirmável e só guardar com consentimento do usuário (oficial).
3. Regra 6: DEVE incluir caso de visibilidade. Se o serviço não enxergar o pacote pedinte, NÃO DEVE preencher. Decisão de produto pendente: declarar `QUERY_ALL_PACKAGES` (proteção normal, política da Play não verificada) ou aceitar limitação. Só decidir após teste em Android 11-16.
4. Regras 9 e 10: ganham base oficial (allowlist de navegador com verificação de assinatura é prática prevista na doc). Remover toda menção a "mecanismo de navegador confiável do Chrome 135+".
5. NOVA regra: requisições com `FillRequest.FLAG_COMPATIBILITY_MODE_REQUEST` NÃO DEVEM receber credencial nem gerar `SaveInfo` (webDomain vem da árvore de acessibilidade, senha tende a vir mascarada, doc oficial). O Cofre NÃO DEVE declarar `<compatibility-package>` para Chrome 137+. Mostrar ao usuário como ativar "Autofill using another service" no Chrome.
6. NOVA regra: tratar cada nó/iframe por sua própria origem (`webDomain` do contexto do IFRAME); credencial de um domínio dentro de app que não é dono dele só via dataset autenticado com o domínio no texto e aviso (doc oficial + AutoSpill + AutoFail).
7. Regra 24 (AutoSpill): citar corretamente (Gangwal, Singh, Srivastava; Black Hat EU 2023; CODASPY 2024). A mitigação "não preencher campos nativos com credencial destinada ao WebView" é a do fornecedor.
8. Regra 28 (bloquear preenchimento com a11y não allowlisted): REVISAR. Google desaconselha mudar comportamento por estado de acessibilidade, e o bloqueio por padrão pune TalkBack e afins. Proposta para decisão do dono: padrão = aviso e confirmação por toque quando houver serviço fora da allowlist; bloqueio total só no modo paranoico opt-in. Detecção DEVE usar máscara de todos os feedbacks e DEVE ser documentada como melhor esforço, não garantia.
9. Regra 25: `setHideOverlayWindows(true)` DEVE ser chamado só com `HIDE_OVERLAY_WINDOWS` declarada e protegido por `Build.VERSION.SDK_INT >= 31` e tratamento de `SecurityException`. `FLAG_SECURE` e `filterTouchesWhenObscured` permanecem DEVE, mas sem base verificada nesta rodada.
10. Regra 12 (PSL): manter; acrescentar que o `.dat` embarcado é ~350 KB, que ICANN e PRIVATE DEVEM ser confirmados por teste no gerador, e que a doc oficial do `AutofillService` já prescreve PSL.
11. Regras 20 e 21: manter; acrescentar testes do auth em Android 14-17 (BAL) e com target 37 + `allowCrossUidActivitySwitchFromBelow`, e teste do `PendingIntent` com `FLAG_MUTABLE`/`FLAG_IMMUTABLE`.
12. Seção 9: remover das pendências "mecanismo de navegador confiável", "DOI do paper" e "URL do AutoSpill"; acrescentar "ler o PDF do AutoFail e do Aonzo para as recomendações", "nível de proteção de HIDE_OVERLAY_WINDOWS" e "AOSP Session.java sobre `setActivityComponent`".
