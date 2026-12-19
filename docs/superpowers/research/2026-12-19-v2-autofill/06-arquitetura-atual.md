# 06 - Arquitetura atual do Cofre (base para a v2)

Data: 19/12/2026. Código lido em `cofre-wt/v2-plan` (branch `docs/v2-autofill-plan`, igual à `main` fe990ad, v1.0.0). Ledger: `cofre/.superpowers/sdd/2026-12-18-cofre-plan/progress.md`. Caminhos de código abaixo são relativos a `app/src/main/kotlin/io/github/eliaxzen/cofre/` (`M/`), `app/src/test/kotlin/io/github/eliaxzen/cofre/` (`T/`) e `app/src/androidTest/kotlin/io/github/eliaxzen/cofre/` (`AT/`). Só leitura: nada do repo foi alterado.

Achados que mais pesam na v2 (detalhes nas seções):

1. O `AutofillService` roda no mesmo processo e no mesmo `CofreApp.graph`, mas o cofre quase sempre estará `Locked` quando ele for chamado (lock em ON_STOP). Todo preenchimento passa por uma Activity de autenticação.
2. O observer de ciclo de vida do `AutoLock` é registrado dentro de `MainActivity.onCreate` (`MainActivity.kt:42`). Numa Activity de autofill iniciada com o processo frio ele não existe, e o cofre ficaria aberto indefinidamente. Precisa subir para `CofreApp`/`AppGraph`.
3. O corpo do cofre é JSON dentro do AEAD (`ItemsJson`, `"v":1`). Os vínculos app/domínio entram no JSON como `"v":2`, sem tocar no cabeçalho `COFRE1` nem no KDF.
4. `check-apk.sh` rejeita qualquer componente exportado fora de `MainActivity` e `ProfileInstallReceiver`, e não confere `android:permission`. Precisa de exceção estreita e da checagem da permissão.
5. `vaultKeyChanged` não tem nenhum coletor hoje (só declaração).

---

## 1. Formato do arquivo `vault.cofre`

### 1.1 Layout atual (big-endian)

`crypto/VaultHeader.kt:6` (comentário) e `:15-26` (`bytes()`):

| Campo | Bytes | Fonte |
|---|---|---|
| magic `"COFRE1"` | 6 | `VaultHeader.kt:35` |
| versão u8 (= 1) | 1 | `VaultHeader.kt:36`, escrito em `:19` |
| m_KiB u32 | 4 | `VaultHeader.kt:20` |
| t u32 | 4 | `:21` |
| p u8 | 1 | `:22` |
| salt | 16 | `SALT_LEN` `:37` |
| nonceVK | 12 | `NONCE_LEN` `:38` |
| wrappedVK (VK 32 + tag 16) | 48 | `WRAPPED_VK_LEN` `:39` |
| **SIZE do cabeçalho** | 88 | `:40` |
| nonceCorpo | 12 | `VaultCodec.encrypt` `VaultCodec.kt:46` |
| corpo cifrado + tag GCM 16 | N | idem |

- A `versão` e o `"1"` do magic são redundantes: o parser checa os dois separadamente (`VaultCodec.kt:54` magic, `:55` versão).
- AAD da VK: cabeçalho até `nonceVK` inclusive (`VaultHeader.kt:29`, `bytes().copyOf(SIZE - 48)`). AAD do corpo: cabeçalho inteiro, 88 bytes (`:32`).
- KEK = Argon2id(senha UTF-8, salt, m/t/p) (`VaultCodec.kt:28`, `:70`). A VK (32 B aleatórios, `FileVaultRepository.kt:105`) é embrulhada com AES-256-GCM (`AesGcm.kt:31-43`).
- Corpo = `ItemsJson.encode(items)` cifrado com a VK, nonce novo a cada gravação (`AesGcm.seal`, `AesGcm.kt:20-28`; `VaultCodec.kt:39-47`).
- Limites de leitura antes de gastar Argon2: arquivo entre `MIN_FILE` (88+12+16, `:16`) e `MAX_FILE` 16 MiB (`:14`), `KdfParams.isReadable` m 64 a 1024 MiB, t 1 a 20, p 1 a 4 (`KdfParams.kt:12`). Falha vira `InvalidVaultException` (`VaultExceptions.kt:3`); AEAD falho vira `WrongPasswordOrCorruptException` (`VaultCodec.kt:75`, `:104`).
- Persistência: `VaultStore` com tmp + `fd.sync()` + `ATOMIC_MOVE` (`vault/VaultStore.kt:21-36`). O arquivo fica em `app.filesDir` (`AppGraph.kt:30`), não em `noBackupFilesDir` como diz o spec (§6.1 linha 79). `allowBackup=false` e `data_extraction_rules.xml` excluem tudo, então não vaza, mas spec e código divergem (anotar na v2).
- Operações sempre reescrevem o arquivo inteiro: `persist` (`FileVaultRepository.kt:235-247`) recifra a lista toda com o mesmo cabeçalho/VK/salt, só o nonce do corpo muda.
- `changePassword` gera VK nova + salt novo (`:289`, `:301`) e `import` grava os bytes do backup como estão (`:356`).

### 1.2 Onde os dados novos devem morar

Dado por item (pacotes Android `packageName` + SHA-256 do certificado, domínios web) é conteúdo do corpo, não do cabeçalho. O cabeçalho só descreve KDF e embrulho da VK. Recomendação:

- **Não mexer no cabeçalho**: `COFRE1`, versão 1, 88 bytes, AADs e `parseHeader` ficam idênticos. Todo backup e todo `vault.cofre` da v1.0.0 continuam abrindo no código novo sem migração binária, e `VaultCodecTest` (`T/crypto/VaultCodecTest.kt`, 158 linhas, inclui `rejects unknown version` `:89`) segue valendo.
- **Evoluir o JSON**: `ItemsJson.VERSION` (`vault/ItemsJson.kt:7`) passa a aceitar 1 e 2. `decode` (`:33-52`) hoje faz `require(root.getInt("v") == VERSION)` (`:35`); passa a `v in 1..2`, com campos novos opcionais (`optJSONArray`), no mesmo estilo tolerante dos `opt*` atuais (`:41-49`).
- Esquema sugerido do item v2 (aditivo):
  ```
  "links": {
    "apps":    [ { "pkg": "com.exemplo.app", "certs": ["<sha256 hex maiúsculo ou base64>", ...] } ],
    "domains": [ "exemplo.com", "login.exemplo.com" ]
  }
  ```
  `certs` é lista porque apps têm rotação de chave/vários signatários. Domínio guardado já normalizado (minúsculo, sem esquema/porta/caminho, punycode); o campo `url` atual (`VaultItem.kt:10`, texto livre digitado na tela de edição `ui/screens/EditScreen.kt:73,98,152`) permanece como está, e os domínios podem ser derivados dele na migração (a derivação é sugestão, o usuário confirma).
- `VaultItem` (`vault/VaultItem.kt:5-18`) ganha `val links: ItemLinks = ItemLinks.EMPTY` (data class com defaults, para não quebrar os construtores nos testes: `ItemsJsonTest.kt` e `FixRound1Test.kt:84` constroem `VaultItem` posicionalmente com 10 argumentos, então o campo novo deve ser o último e ter default). `toString` (`:17`) continua sem expor nada.

### 1.3 Migração COFRE1 e compatibilidade

- **Migração preguiçosa**: ler v1 e v2; gravar sempre v2 na próxima gravação (`persist`, `create`, `changePassword`). Nenhuma gravação extra só para migrar (evita reescrever o cofre sem o usuário ter feito nada). Itens v1 viram `links` vazios (ou derivados do `url`).
- **Downgrade**: um app v1.0.0 abrindo um corpo v2 falha no `require` (`ItemsJson.kt:35`). No `unlock` isso é uma `IllegalArgumentException` que escapa de `finishUnlock` (`FileVaultRepository.kt:189-201`; só `WrongPasswordOrCorrupt` e `InvalidVault` são capturados em `:136-139`), então o `LockScreen` cai no tratamento de exceção genérico. Aceitável (Obtainium só sobe versão), mas documentar. Deixar o v1 ler v2 em silêncio seria pior: um app antigo regravaria o cofre e **apagaria os vínculos**. Por isso o bump de `v` é intencional.
- **Se um dia for necessário mexer no cabeçalho** (ex.: novo KDF, segundo embrulho da VK): aí sim `COFRE2` + versão 2, `parseHeader` aceita os dois magics, AAD continua sendo o cabeçalho completo do respectivo formato, e a gravação promove para o novo formato. Não é necessário para os vínculos.
- **Índice de busca sem desbloquear?** Não recomendado: para o `AutofillService` decidir se há item para um app/domínio é preciso ler os vínculos, que estão cifrados. Um índice em claro vazaria quais sites o usuário tem; um índice cifrado por chave Keystore sem autenticação enfraquece o modelo. Manter tudo dentro do corpo e exigir cofre aberto (ou auth) para responder.
- **Import/export precisa mudar?**
  - Export (`exportTo`, `FileVaultRepository.kt:326-334`) copia o arquivo cru: não muda; o backup já leva os vínculos porque estão no corpo.
  - Import (`:336-373`) abre com a senha do backup e valida via `ItemsJson.decode` (`:349`), erro vira `InvalidFile` (`:352`); com o decode aceitando v1 e v2, funciona sem mudança. Backup v2 importado por app v1 vira "arquivo inválido" (`InvalidFile`), mensagem correta o bastante.
  - Import **substitui** o cofre (`:356`): perde vínculos criados depois do backup, igual aos itens. Sem mudança de semântica.
  - Testes a adicionar: round-trip v2 com links vazios e cheios, decode de v1 legado, v desconhecido (3) rejeitado, import de backup v1 para um repo v2 (e o inverso).

---

## 2. Modelo `VaultItem`, categorias e serializer

- `enum class Category { LOGIN, CARD, NOTE, WIFI, OTHER }` (`vault/VaultItem.kt:3`). Serializado por `name` (`ItemsJson.kt:20`); nome desconhecido cai em `OTHER` (`:46`). Portanto categoria nova é compatível para frente só se o app antigo tolerar (tolera: vira `OTHER`).
- `VaultItem` (`:5-18`): `id` (UUID), `title`, `username`, `password`, `url`, `notes`, `category`, `favorite`, `createdAt`, `updatedAt`. Sem campo de domínio/pacote. `toString` esconde senha e notas (`:17`).
- `ItemsJson` (`vault/ItemsJson.kt`): `org.json` da plataforma (zero dependência); `{"v":1,"items":[...]}`; `encode` `:9-31`, `decode` `:33-52`. `id` é obrigatório (`getString`), o resto `opt*`. Em testes JVM usa `org.json:json` (`libs.versions.toml:20`, `build.gradle.kts:108`) porque o `org.json` do android.jar é stub.
- Busca: `filterItems` (`vault/ItemFilter.kt:9-25`) casa título, usuário, url e notas sem acento/caixa (`fold` `:7`). A v2 precisa de outra função, **separada**, para casar por pacote+cert e por domínio (não reaproveitar a busca textual: ela é "contém", e o autofill exige igualdade exata, ver relatórios de segurança). Sugestão: `vault/ItemMatcher.kt` (JVM puro, testável).
- Pontos de atenção para a v2: (a) `username` é texto livre, usado como valor a preencher; (b) `CARD`, `NOTE`, `WIFI` não devem ser oferecidos pelo autofill de login (filtrar por `category == LOGIN` ou por ter `password` não vazio); (c) o campo `url` não é validado, então o domínio derivado precisa de parser tolerante e rejeitar lixo.

---

## 3. `VaultRepository` / `FileVaultRepository`

### 3.1 Contrato

`vault/VaultRepository.kt`: `state: StateFlow<VaultState>` (`:41`; `NoVault | Locked | Unlocked(items)`, `:7-15`), `vaultKeyChanged: SharedFlow<Unit>` (`:44`), `create`, `unlock`, `unlockWithKey(vk)` (`:51`, lança `PasswordRequiredException` `:76`), `currentVaultKeyCopy()` (`:53`), `lock()` (`:55`), `upsert`, `delete`, `changePassword`, `exportTo`, `import`. `UnlockResult`: `Ok | Wrong(retryInMs) | Damaged | Wait(retryInMs)` (`:18-30`).

### 3.2 Concorrência e chave (`FileVaultRepository.kt`)

- `mutex` serializa **toda** operação suspend (`:40`); `lock()` nunca o toma (`:224-232`).
- `keyLock`, `vk`, `header`, `lockGen` (`:41-44`): a VK viva só é acessada sob `synchronized(keyLock)`.
- `snapshot()` (`:55-60`) devolve cópia da VK + geração + cabeçalho; quem usa zera a cópia (`persist` `:243`, `changePassword` `:313`).
- `commit(gen, newVk, h, items)` (`:63-80`) e `commitItems` (`:82-90`) só publicam se `lockGen == gen`; `lock()` incrementa `lockGen` (`:229`) para que operação em voo (unlock, upsert, import, changePassword) não "ressuscite" o cofre. `settleLocked` (`:93-95`) fecha o caso "arquivo existe mas lock ganhou".
- `unlock` (`:122-148`): checa `remainingWaitMs` (backoff, `:151-163`), roda `VaultCodec.openWithPassword` em `Dispatchers.Default` (`AppGraph.kt:34`), em falha `recordFailure` (`:166-172`); em acerto `markPasswordUnlock` zera falhas e grava `lastPwBootCount`/`lastPwElapsedMs` (`:174-186`).
- `unlockWithKey(vk)` (`:203-220`): **não** passa pelo Argon2 (usa `openWithKey`, `VaultCodec.kt:87-90`), mas rechecha a regra reboot/72 h dentro do repositório (`:207`) e lança `PasswordRequiredException`. Não conta falha nem mexe no backoff.
- `currentVaultKeyCopy()` (`:222`): cópia da VK ou `null` se bloqueado. Único consumidor no app: ativar biometria (`ui/screens/SettingsScreen.kt:175`).
- `vaultKeyChanged` (`:37-38`): `tryEmit` em `changePassword` (`:310`) e `import` (`:359`). **Nenhum coletor existe** (grep em `app/src`). A UI invalida a biometria pelo valor de retorno (`SettingsScreen.kt:158-167`, `:280`, `:325`), conforme o ledger T10. Se o autofill guardar qualquer coisa derivada da VK, esse é o gancho natural, mas hoje está morto. Minor do ledger T5: o evento pode ser emitido depois de perder a corrida do lock (consumidor precisa tratar `currentVaultKeyCopy()==null`).
- `upsert`/`delete` exigem `Unlocked` (`:262`, `:272`, `error("Vault locked")`), recifram a lista inteira. `state` só tem a lista decifrada em memória; não há leitura parcial.

### 3.3 Como um `Service` de autofill enxerga o cofre

Fatos do código:

- `CofreApp.onCreate` cria `AppGraph` uma vez por processo (`CofreApp.kt:9-12`). Qualquer componente do mesmo processo (Activity, Service, Receiver) acessa `(application as CofreApp).graph` e portanto o **mesmo** `repo`, `security`, `clocks`, `autoLock`. O `ClipboardGuard.ClearReceiver` já mostra o padrão: processo frio acorda, `CofreApp` cria o grafo.
- **Não usar `android:process` separado** para o service: haveria duas instâncias de `FileVaultRepository` e dois `Mutex` sobre o mesmo `vault.cofre`/`security.json`, sem trava entre processos (`VaultStore` só é atômico por rename; `@Synchronized` de `SecurityStateStore` vale só dentro do processo, `vault/SecurityStateStore.kt:22,41,55`).
- O estado normal quando o Android chama o service é `Locked`: `AutoLock.onAppBackground` bloqueia em ON_STOP do processo (`security/AutoLock.kt:36-44`, ligado em `MainActivity.kt:34`) e por 2 min de inatividade (`:26-34`). Se o processo morreu, o grafo novo nasce `Locked` (`FileVaultRepository.kt:34`). O único cenário `Unlocked` é o Cofre visível (multi-janela/PiP) ao lado do app alvo, raro.

Desenho recomendado (a confirmar com os relatórios de API do Android):

1. `onFillRequest` roda na thread principal do processo e **não pode** abrir Argon2 nem pedir senha. Se `repo.state.value` for `Unlocked`, monta datasets só dos itens que casam (app+cert ou domínio exato). Se `Locked`, responde com autenticação de `FillResponse` (PendingIntent para a Activity de autenticação, §4); se `NoVault`, responde vazio.
2. A Activity de autenticação desbloqueia (digital ou senha), o resultado devolve o `Dataset`/`FillResponse` já filtrado. O service **nunca** guarda VK nem senha em campo próprio.
3. `onSaveRequest` (pop-up "Salvar"): para gravar é preciso `Unlocked` (`upsert` exige). Cofre quase sempre bloqueado nesse momento, então a continuação deve abrir a mesma Activity de autenticação (via `IntentSender` no callback de save, se a API permitir; confirmar no relatório de API) e só então chamar `upsert`. Alternativa descartada por padrão: guardar a credencial nova cifrada por chave Keystore sem autenticação ("caixa de entrada") para mesclar no próximo desbloqueio; reduz atrito mas põe uma senha em claro-ish fora do AEAD do cofre.
4. `unlockWithKey` já resolve o caso biometria sem Argon2; a v2 só precisa chamar a mesma lógica da `LockScreen` (§4).
5. Nova API necessária em `VaultRepository` (ou função em cima de `state`): leitura filtrada somente-leitura dos itens que casam, para o service não varrer a lista inteira em cada `FillRequest`. Pode ser apenas `(repo.state.value as? Unlocked)?.items` + `ItemMatcher`; não precisa mutar o repositório.

### 3.4 AutoLock e a Activity de autenticação sobre outro app

`security/AutoLock.kt`:

- `onUserInteraction` (`:26-34`) reinicia o timer; chamado só por `MainActivity.dispatchTouchEvent` (`MainActivity.kt:62-65`). Uma Activity nova sem esse gancho não alimenta o timer de inatividade.
- `onAppBackground` (`:36-44`) bloqueia, exceto se `suspended > 0` (aí marca `pendingLock`).
- `onAppForeground` (`:50-60`) cancela lock diferido, salvo se passou o teto `MAX_SUSPEND_MS` de 5 min (`:93`).
- `suspendFor` (`:67-90`) roda um bloco (SAF, BiometricPrompt) sem bloquear em background, com teto de 5 min.
- `AutoLock` é "main-thread only" (`:11`) e vive no `scope` de `Dispatchers.Main.immediate` do app (`AppGraph.kt:37,44`).

Problemas concretos para a v2:

1. **O observer é por Activity, não por app.** `processObserver` é registrado em `MainActivity.onCreate` (`MainActivity.kt:42`) e removido em `onDestroy` (`:58`). Com o processo iniciado só para o autofill (MainActivity nunca criada), `onAppBackground` nunca dispara: o cofre desbloqueado pela Activity de autofill ficaria aberto até o processo morrer. Correção: mover o registro do `ProcessLifecycleObserver` (e `clipboard.clearIfDue()`, `:31`) para `CofreApp.onCreate`/`AppGraph.init`, uma vez por processo, e remover de `MainActivity`.
2. **Sem timer de inatividade na Activity de autofill.** Ou ela chama `graph.autoLock.onUserInteraction()` no seu `dispatchTouchEvent`, ou (melhor) aplica política própria: `lock()` explícito ao terminar (`finish`/`onStop`) quando o cofre estava `Locked` ao ser aberta ("desbloqueio efêmero para autofill"), com teto curto (poucos segundos até a entrega do dataset).
3. **ON_STOP do processo ao trocar de app.** Ao entregar o dataset e voltar ao app alvo, o processo deixa de ter Activity visível; após o atraso do `ProcessLifecycleOwner` (~700 ms) vem ON_STOP e `onAppBackground` bloqueia sozinho, comportamento desejado. Mas a Activity de autenticação **abre sobre** o app alvo: ON_START do processo chama `onAppForeground` (`MainActivity.kt:29-32`), sem problema. O risco é o contrário: `lock()` global derrubar uma sessão legítima da `MainActivity` se ambas estiverem visíveis (multi-janela). Decidir: só chamar `lock()` no fim se o cofre estava bloqueado na entrada, e não se `MainActivity` estiver `STARTED`.
4. **BiometricPrompt dentro da Activity de autofill** deve usar `graph.autoLock.suspendFor { ... }` como a `LockScreen` (`ui/screens/LockScreen.kt:99`), para o prompt (que faz a Activity pausar) não disparar lock por background.
5. **Disputa com a `MainActivity` aberta em segundo plano**: se o usuário está no Cofre e abre o autofill de outro app em janela dividida, os dois compartilham o `repo`; um unlock numa Activity muda `state` e a `AppNav` reage (`ui/AppNav.kt:133-139`). Aceitável, mas testar.
6. Minor do ledger relacionado: `LockScreen`/`security.read()` no disco na main (T13 deferred), `ClipboardGuard.commit()` síncrono (T13 deferred). Relevante porque o `FillRequest` roda na main e tem timeout curto do sistema.

---

## 4. Reaproveitar `BiometricUnlocker`, `Clocks.passwordRequired`, 72 h/reboot, backoff e `security.json`

### 4.1 Peças existentes

- `security/BiometricUnlocker.kt:101-155`: recebe `FragmentActivity` (`:102`), `BiometricKey`, `dir`. `isAvailable()` (`:108-110`, `BIOMETRIC_STRONG`), `enable(vk)` toma posse e zera a VK (`:113`), `unlock()` devolve a VK ou `null` (`:116`), `disable()` (`:118`), `prompt` roda na Main com `BiometricPrompt` + `CryptoObject` (`:120-154`). Título `"Desbloquear o Cofre"` fixo em `BioVault.unlock` (`:73`).
- `BioVault` (`:38-91`): lógica sem UI, `auth` injetável; `bio.bin` = `[versão 1][ivLen][iv][ct+tag]` (`BioBlob`, `:20-35`). Qualquer falha de decifrar desativa a biometria (`disableAndNull` `:88`, minor T7: IOException em `unlock` desativa).
- `BiometricKey` (`security/BiometricKey.kt:44-60`): chave AES-GCM no Keystore, `setUserAuthenticationRequired(true)`, `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` (autenticação **por uso**, com `CryptoObject`), `setInvalidatedByBiometricEnrollment(true)`, StrongBox com fallback TEE. Funciona em qualquer `FragmentActivity` do app.
- `vault/Clocks.kt:28-29`: `Clocks.passwordRequired(s)` = `bootCount() < 0 || UnlockPolicy.passwordRequired(...)`. Regra pura em `security/UnlockPolicy.kt:4-15` (`MAX_AGE_MS` 72 h; falha fechado se `lastPw*` nulos, boot diferente, relógio andou para trás ou >= 72 h). É o único caminho válido (comentário `Clocks.kt:27`).
- Backoff: `security/Backoff.kt:6` (0 até 3 falhas, 30 s no 4º erro, dobra, teto 900 s), estado em `SecurityState` (`vault/SecurityStateStore.kt:6-14`; arquivo corrompido = `FAIL_CLOSED` com `failures=4`, `:60`).
- Lógica de UI a copiar/reusar em `ui/screens/LockScreen.kt`: `bioAllowed()` (`:74-77`: `biometricEnabled && unlocker.isAvailable() && !passwordRequired`), `unlockWithBiometrics()` (`:94-117`, `suspendFor` + `unlockWithKey` + trata `PasswordRequiredException`), `backoffEnd` (`:49-55`), disparo automático da digital (`:119`). `LockScreen(graph, unlocker)` só depende de `AppGraph` e `BiometricUnlocker`, então pode ser **composto direto** dentro de uma Activity de autofill (não depende de `AppNav`).

### 4.2 Estratégia para a Activity de autenticação do autofill

- Nova classe `autofill/AutofillAuthActivity : FragmentActivity`, **não exportada** (o sistema a inicia por `PendingIntent` do próprio app), `taskAffinity` próprio/`excludeFromRecents` a decidir pelo relatório de API.
- No `onCreate`: `PlatformHardening.apply(this)` (`security/PlatformHardening.kt:14-22`: `FLAG_SECURE`, `setRecentsScreenshotEnabled(false)` em API 33+, `setHideOverlayWindows(true)` em API 31+, `setAccessibilityDataSensitive` em API 34+, `filterTouchesWhenObscured`). Isto é especialmente importante aqui: a janela aparece sobre outro app e pede a senha mestra. Reaproveitar o mesmo `CofreTheme` e `LockScreen`, mantendo `CofreTextField`/`HardenedInput` (`ui/components/CofreTextField.kt:122-144`: `IME_FLAG_NO_PERSONALIZED_LEARNING`, `TYPE_TEXT_FLAG_NO_SUGGESTIONS` em campos secretos).
- Observar `graph.repo.state`; ao virar `Unlocked`, montar o resultado do autofill e `finish()`. Cancelamento/Voltar devolve `RESULT_CANCELED` e, se o cofre estava bloqueado na entrada, `repo.lock()`.
- Backoff e regra 72 h/reboot **valem sem mudança**: tudo está dentro do repositório (`remainingWaitMs`, `unlockWithKey`), e `security.json` é compartilhado, então tentativas pelo autofill contam no mesmo contador. Não criar contador paralelo.
- Cuidados: (a) a senha mestra digitada numa janela sobreposta é alvo de overlay/tapjacking, daí `filterTouchesWhenObscured` e `HIDE_OVERLAY_WINDOWS` (já no manifesto `AndroidManifest.xml:6`); (b) `FillResponse` autenticado não deve conter dados sensíveis na apresentação (rótulo genérico, sem usuário), porque a lista aparece no app alvo; (c) a resposta de dataset leva a senha em memória do processo do alvo/sistema: limitação do modelo de autofill, documentar no README; (d) `FLAG_SECURE` não esconde a UI do autofill do sistema.
- Preferir o dataset de um item só quando houver exatamente um casamento exato; vários casamentos exigem seletor dentro da Activity (já autenticada), nunca na lista do app alvo.
- Verificação de pacote/domínio (regras no relatório de segurança): o service recebe `packageName` do app e, para web, `webDomain` do `AssistStructure`; compara com `links` do item por igualdade, nunca por `contains`. Sem casamento exato, a Activity pergunta ao usuário (decisão já prevista no briefing do dono), e só grava o vínculo depois de confirmação.

---

## 5. `AppGraph`/DI, `MainActivity` e navegação

- **DI manual**: `AppGraph(app)` (`AppGraph.kt:27-53`), uma por processo, criada em `CofreApp.onCreate` (`CofreApp.kt:9-12`) e acessada por `(application as CofreApp).graph` (`MainActivity.kt:24`). Campos: `dir = app.filesDir` (`:30`), `clocks` (`:31`), `security` (`:32`), `repo = FileVaultRepository(VaultStore(dir), security, Argon2idKdf, clocks, SecureRandom(), Dispatchers.Default)` (`:33-34`), `scope` Main.immediate (`:37`), `clipboard` (`:38`), `biometricKey` (`:39`), `autoLock` (`:44`), `autoLockMs` em cache lido de `security.json` num `launch(IO)` (`:42-48`), `setAutoLockMs` (`:51-52`, retorna false em `IOException`, `saveAutoLock` `:56-70`).
- `BiometricUnlocker` **não** está no grafo porque exige Activity (comentário `:26`), é criado em `MainActivity.onCreate` (`MainActivity.kt:43`). A Activity de autofill faz o mesmo.
- `MainActivity : FragmentActivity` (`:23`): `PlatformHardening.apply` (`:39`), 120 Hz (`:40`, `:51-55`), edge-to-edge, observer de processo (`:26-35`, registrado em `:42`), `setContent { CofreTheme { Box { AppNav(graph, unlocker) } } }` (`:44-48`), `dispatchTouchEvent` alimenta o auto-lock (`:62-65`). Manifesto: `MainActivity` `exported=true` com intent-filter MAIN/LAUNCHER (`AndroidManifest.xml:17-24`); `ClipboardGuard$ClearReceiver` `exported=false` (`:26-28`); `INTERNET` removido por `tools:node="remove"` (`:5`); `HIDE_OVERLAY_WINDOWS` (`:6`); `allowBackup=false`, `fullBackupContent=false`, `dataExtractionRules` (`:10-12`). O `ProfileInstallReceiver` exportado entra pelo merge da lib `profileinstaller`.
- **Navegação**: `ui/AppNav.kt`. Rotas `setup`, `lock`, `list`, `item/{itemId}`, `edit/{itemId}`, `settings` (`:34-41`); `VaultState` mapeia para rota raiz (`:43-48`); só IDs trafegam em rota (comentário `:106`); `LaunchedEffect` força a pilha ao estado do cofre e limpa tudo ao bloquear (`:133-139`); `back()` guardado (`:81-86`, `canPop` `:53-56`, minor T10 deferred: descarta pops programáticos fora de RESUMED).
- **Para a v2**:
  - Tela de Ajustes ganha "Preenchimento automático": estado (serviço ativo?) via `AutofillManager.hasEnabledAutofillServices`/`isAutofillSupported` (confirmar API), atalho para `Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE`, lista dos vínculos. Hoje `SettingsScreen.kt` tem 466 linhas, então melhor uma tela/rota nova (`autofill-settings`) do que inchar mais.
  - `EditScreen` (210 linhas) ganha editor de vínculos (apps e domínios) por item; `DetailScreen` os exibe.
  - Fluxo "vincular ao salvar": o pop-up Salvar do sistema leva à Activity de autenticação, que abre um `EditScreen` mínimo/diálogo reaproveitando `CofreTextField`; navegação por ID continua (segredo nunca em rota).
  - A `AppNav` não precisa conhecer o autofill: a Activity dele é separada e usa o mesmo `graph`.

---

## 6. Testes existentes e padrão

Total: 130 `@Test` em `app/src/test` + `app/src/androidTest` (contagem por grep).

**JVM (`T/`, JUnit 4, sem Robolectric nem Mockito; fakes escritos à mão):**

| Área | Arquivos | Padrão |
|---|---|---|
| crypto | `AesGcmTest` (123 l.), `Argon2idKdfTest`, `Argon2idKdfUnavailableTest`, `BytesTest`, `CalibratorTest`, `PasswordGeneratorTest`, `StrengthMeterTest`, `VaultCodecTest` (158), `ReferenceArgon2idKdf` (helper com BouncyCastle) | KDF falso rápido (SHA-256) em `VaultCodecTest:21`; `bcprov` só em `testImplementation` (`build.gradle.kts:107`) como referência |
| vault | `FileVaultRepositoryTest` (439 l., 22 testes), `ItemFilterTest`, `ItemsJsonTest`, `VaultStoreTest` | `TemporaryFolder`, `Kdf` fake com `CountDownLatch` para provocar corridas (`FileVaultRepositoryTest.kt:33-41`), `FakeClock` (`:43-52`), `SecureRandom` com gate (`:56-65`), `runTest` + `Dispatchers` de teste, testes de mutação para lock durante upsert/import/changePassword (`:345-400`) |
| security | `AutoLockTest` (234 l., `FakeRepo : VaultRepository` `:124`), `BackoffTest`, `BiometricUnlockerTest` (`SoftKey : BioKeyOps` `:165`, só `BioVault`/`BioBlob`), `ClipboardExpiryTest`, `UnlockPolicyTest` | lógica pura extraída de classes Android; a parte Android fica fina e sem teste JVM |
| ui | `ListViewModelTest`, `DisplayModesTest`, `MotionTest`, `HardenedInputTest` | só funções puras (`hardenedInputType`, `canPop`) |
| raiz | `SmokeTest`, `FixRound1Test` (`canPop`, `saveAutoLock`, notas multilinha) | |

**Instrumentados (`AT/`, só no aparelho; CI não os roda):** `security/BiometricKeyTest` (propriedades da chave Keystore, nível TEE/StrongBox), `perf/Argon2BenchmarkTest`, `perf/Argon2idKdfInstrumentedTest`, `perf/BcArgon2`. Deps: `androidx.test.ext:junit`, `androidx.test:runner`, `bouncycastle` (`build.gradle.kts:111-113`). Não há Espresso/UiAutomator no módulo `app`; o módulo `baselineprofile` usa UiAutomator/benchmark-macro (`baselineprofile/build.gradle.kts:27-28`).

**Consequências para a v2:**

- Classes `android.service.autofill.*` e `android.view.autofill.*` não existem na JVM de teste (android.jar é stub, só `org.json` ganhou artefato real). Seguir o padrão do projeto: lógica em objetos puros (`ItemMatcher`, normalização de domínio, validador de vínculo, política "lock após fill") com testes JVM; adaptador `AssistStructure`/`FillResponse` fino, validado no aparelho (instrumentado ou `qa-check` com lista fechada).
- Fakes: `FakeRepo` de `AutoLockTest` já implementa `VaultRepository`; se a interface ganhar métodos, **todo fake precisa mudar** (hoje há ao menos o de `AutoLockTest.kt:124-` e o de `ListViewModelTest`). Preferir não ampliar a interface, e sim funções de extensão sobre `state`.
- Reaproveitar `FakeClock`/`Kdf` fake de `FileVaultRepositoryTest` para testar "desbloqueio efêmero" (lock após fill) e o interplay `unlockWithKey` + 72 h.
- Testes novos mínimos: `ItemsJsonTest` v1/v2, import cruzado, `ItemMatcher` (igualdade exata, subdomínio, phishing `exemplo.com.evil.com`, punycode, cert diferente), AutoLock registrado no processo (observer movido) e `check-apk.sh` com manifesto de exemplo (não existe teste automatizado do script hoje).

---

## 7. CI

### 7.1 `scripts/check-apk.sh`

- Falha se `aapt2 dump permissions` listar `android.permission.INTERNET` (`:14-17`).
- Lê `aapt2 dump xmltree --file AndroidManifest.xml` (`:19`) e roda um `awk` (`:21-26`): para cada elemento `activity|activity-alias|service|receiver|provider` (`:23`) captura `:name(` (`:24`) e `:exported(` (`:25`, trata `=true` e `=(type 0x12)0xffffffff`); `flush` imprime o componente se `exported=true` e o nome **não** casa `(^|\.)MainActivity$` nem é exatamente `androidx.profileinstaller.ProfileInstallReceiver` (`:22`). Qualquer impresso vira `FAIL: unexpected exported components` (`:27-29`).
- Roda em `ci.yml:34` (APK sem assinatura), em `release.yml:55` (build) e `:108` (APK assinado, job `sign`).
- Lacunas relevantes: (a) **não olha `android:permission`**; (b) sem `exported` explícito + intent-filter o AGP/aapt2 já marca exportado (tratado como `true` no `:25` só para o valor `0xffffffff`, o caso "ausente" não é visto); (c) minor T13 deferred: regex `MainActivity$` larga (`(^|\.)MainActivity$` casaria `foo.MainActivity`); (d) `PerfSeedReceiver` exportado com `DUMP` só existe em `benchmarkRelease`/`nonMinifiedRelease` (`app/src/benchmarkRelease/AndroidManifest.xml`), nunca no release real.

**O que muda na v2**: o `AutofillService` precisa de `android:exported="true"` + `android:permission="android.permission.BIND_AUTOFILL_SERVICE"` + intent-filter `android.service.autofill.AutofillService` + `<meta-data android:name="android.autofill" android:resource="@xml/autofill_service">`. Um `CredentialProviderService` (API 34+) seria idem com `BIND_CREDENTIAL_PROVIDER_SERVICE`. A Activity de autenticação e qualquer tela de configuração do serviço ficam `exported=false`. Proposta de exceção **estreita**, não um afrouxamento geral:

1. Allowlist de pares nome+permissão no `awk`: o componente só passa se `exported=true` **e** `name` casa exatamente `(^|\.)autofill\.CofreAutofillService$` **e** `:permission(` == `android.permission.BIND_AUTOFILL_SERVICE` (idem para o provedor de credenciais). Capturar `:permission(` no mesmo estado do `awk` (`perm=...`).
2. `type` do componente = `service` (não deixar `receiver`/`provider` com esse nome passar).
3. Apertar também o regex de `MainActivity` para o nome completo `io.github.eliaxzen.cofre.MainActivity` ou `.MainActivity` (resolve o minor T13).
4. Atualizar o cabeçalho do script (`:2-3`), `README.md:14` ("Só a Activity launcher fica exportada") e `spec §6.3` linha 111, e os requisitos do plano.
5. Testar o script contra manifestos de exemplo (com e sem a permissão, com nome errado), como o plano T8 step 1 fazia manualmente.

### 7.2 `scripts/check-no-log.sh`

`grep -rnE 'android\.util\.Log|\bLog\.[dviwe]\(|println\(' app/src/main` (`:6`), falha-aberta corrigida (checa se o diretório existe, `:5`). Vale para todo o código novo do autofill: nada de `Log`/`println`, inclusive em tratamento de erro do `AssistStructure`. R8 também remove `Log` (`app/proguard-rules.pro`). Armadilha: `println(` casaria `*.println(` de qualquer `PrintWriter` e nomes de função; não usar `dump()` do service para imprimir. Não cobre `Timber`/`Throwable.printStackTrace()`: revisar manualmente.

### 7.3 Dependências, verificação e lockfiles

- Catálogo `gradle/libs.versions.toml` (58 linhas) + `app/build.gradle.kts:83-113`. Hoje não há dependência de `androidx.autofill` nem de `androidx.credentials`.
- Trava: raiz `build.gradle.kts:10-14` (`dependencyLocking { lockAllConfigurations() }`), lockfiles `app/gradle.lockfile` (354 linhas), `baselineprofile/gradle.lockfile`, `settings-gradle.lockfile`; `gradle/verification-metadata.xml` com `verify-metadata=true`, `verify-signatures=false`, SHA-256 por artefato (481 componentes na T12a, ledger).
- Para adicionar dependência: (1) versão e lib no catálogo; (2) `implementation(libs.x)` em `app/build.gradle.kts`; (3) regenerar os dois com o comando do `README.md:97`:
  `./gradlew --write-locks --write-verification-metadata sha256 help assembleRelease testDebugUnitTest lint ktlintCheck assembleDebug assembleDebugAndroidTest :baselineprofile:assemble :app:assembleBenchmarkRelease :app:assembleNonMinifiedRelease :app:dependencies`;
  (4) revisar o diff. Ledger (linhas 155-157): no Windows e no Linux o Gradle pede artefatos diferentes (`.module` vs `.pom`, `aapt2` linux jar), e o CI Linux falhou 3 vezes até os checksums serem acrescentados à mão e **conferidos no Maven Central/Google Maven**. Dependabot (`.github/dependabot.yml`) abre PRs que falham na verificação até regenerar (README:94).
- **Recomendação**: evitar dependência nova. `AutofillService`, `FillResponse`, `Dataset`, `SaveInfo` são plataforma; `CredentialProviderService` é plataforma em API 34 (com `Build.VERSION.SDK_INT` guard, `minSdk` é 30). `androidx.autofill:autofill` só traz helpers de inline suggestions (UI no teclado); avaliar se vale o custo de supply chain (o projeto trata dependências mínimas como controle de segurança, README linha 17). `androidx.credentials` (e `credentials-play-services-auth`, que puxa Play Services e contraria o "sem rede") **não** adotar sem decisão explícita.
- Kotlin está fixado em 2.4.21 por causa do CodeQL (ledger Ruling 18; `dependabot.yml` ignora >= 2.5.0).

### 7.4 `release.yml` (build, assina, publica)

- Dispara em `push` na `main` (`:3-5`), `permissions: {}` global (`:7`).
- `release-please` (`:10-25`): abre/mantém o PR de release (`release-type: simple`, `version.txt`, `release-please-config.json`); PR criado com `GITHUB_TOKEN` não recebe CI e o dono mergeia com bypass de admin (comentário `:20`; Ruling 24).
- `build` (`:29-61`, `contents: read`, sem secrets): checkout da tag, `wrapper-validation`, JDK 17, SDK, `./gradlew testDebugUnitTest assembleRelease`, `check-no-log.sh` e `check-apk.sh` sobre o APK sem assinatura, sobe `apk-unsigned` (retenção 1 dia).
- `sign` (`:63-124`, **Environment `release`** com aprovação manual do dono): sem Gradle; decodifica `COFRE_KEYSTORE_B64` para arquivo temporário (`umask 077`, `trap` apaga), `apksigner sign`, `check-apk.sh signed.apk`, compara o certificado com `.github/signing-cert-sha256.txt` (`:109-114`, fingerprint `400a2088...fd1d`; falha fechado se não for hex de 64), copia para `dist/cofre-X.Y.Z.apk` + `.sha256`.
- `publish` (`:126-146`, `contents: write`, sem secrets): `sha256sum -c` e `gh release upload "$TAG"`.
- `versionCode = major*10000 + minor*100 + patch` (`app/build.gradle.kts:30`), `versionName` de `version.txt` (hoje `1.0.0`). Tag sem `v` no nome do asset (`:117`).
- Impactos da v2: nova feature = `feat:` → minor 1.1.0 ou major 2.0.0 (decidir em `release-please`; `include-component-in-tag: false`); o `check-apk.sh` alterado roda em três lugares sem mudar o workflow; **o `applicationId` e o certificado não podem mudar** (Obtainium só atualiza com a mesma assinatura); o Autofill ativo depende do pacote assinado, e o cert SHA-256 do próprio Cofre pode ser útil para Digital Asset Links futuros. CI não roda testes instrumentados nem o lint de manifesto do serviço; `lint` roda em `ci.yml:32` e pode apontar regras novas de manifesto (`ExportedService`), tratar como esperado.
- Minors do ledger sobre release (T8/T13): build+upload no mesmo job (resolvido em T13 com 3 jobs), release publicada antes do APK anexado (Obtainium pode ver release sem APK por instantes), integridade do APK entre `build` e `sign` depende só da aprovação do Environment, `publish` não confere o nome esperado do `.apk` antes do upload.

---

## 8. Minors diferidos do ledger, por área

Legenda: **[V2]** a v2 deve resolver por tocar a mesma área; **[opcional]** vale aproveitar se já estiver editando; **[manter]** continua deferido.

### Cofre / repositório / crypto
- T5: `import` não zera a VK se `store.write` lançar (`FileVaultRepository.kt:356`, a VK do `Opened` só é zerada nos caminhos de decode inválido `:351`) **[V2]** (mexemos em unlock/save/lock e a fronteira com a Activity de autofill passa por aí).
- T5: `vaultKeyChanged` pode emitir depois de perder a corrida do lock; consumidor deve tratar `currentVaultKeyCopy()==null` **[V2]** (se o autofill passar a coletar o evento; hoje sem coletor).
- T5: `unlock` devolve `Wrong(0)` quando `lock()` ganha (`:133`); UI trata como "bloqueado, sem erro" **[V2]** (a Activity de autofill precisa tratar o mesmo).
- T9: arquivo danificado = tratado (Ruling 28, já resolvido com `UnlockResult.Damaged`).
- T11: `KdfUnavailableException` mostra mensagem genérica **[manter]**.
- T11: folga do calibrador 7,5 % (667-740 ms vs 800) **[manter]** (a v2 não mexe no KDF).
- T11: jank ruidoso, perfil de baseline antigo, 11 linhas de `PerfSeedReceiver` no baseline-prof, `Argon2BenchmarkTest` varre t até 10 em debug, variantes/manifestos de perf duplicados (`build.gradle.kts:63-76`), `PerfSeedReceiver` exportado sem aviso no README **[opcional]**: a v2 vai mexer no manifesto e em `check-apk.sh`, então vale conferir a documentação do receptor de perf. Gerar baseline profile novo é desejável porque o grafo de classes muda **[opcional]**.

### Segurança de plataforma / biometria / auto-lock / clipboard
- T7: `enable()` não recria a chave após `KeyPermanentlyInvalidatedException` (1º enable após nova digital falha) **[V2]** (o autofill reforça o uso da biometria; usuário que reativa no meio de um fluxo vai tropeçar).
- T7: `IOException` em `unlock` desativa a biometria (`BioVault.unlock` `:77-79`) **[V2]** (uma falha de IO transitória dentro de uma janela de autofill apagaria a digital do usuário).
- T7: Home com seletor SAF aberto deixa o cofre aberto até o bloco terminar: resolvido pelo teto de 5 min (Rulings 27/35); a Activity de autofill herda o mesmo teto **[manter, verificar]**.
- T13: alarme inexato do clipboard pode passar de 30 s em Doze **[manter]** (autofill reduz o uso de clipboard, mas não elimina).
- T13: `ClipboardGuard.commit()` síncrono na main **[opcional]** (o `FillRequest` roda na main; evitar chamar o guard no caminho do autofill).
- T13: `LockScreen`/`security.read()` lê disco na main a cada ON_RESUME/toque (`LockScreen.kt:74-77,81`; `AppGraph.kt:41` já cacheia só `autoLockMs`) **[V2]**: a Activity de autofill reutiliza `bioAllowed()`, e o `FillRequest` tem timeout curto. Cachear `SecurityState` em memória ou ler em IO.
- T13: SAF aberto + tela apagada deixa a VK em memória até o próximo ON_START **[manter]** (comportamento do spec).
- T9: `setAutoLockMs` com leitura-modificação-escrita não sincronizada do `security.json` (o `SecurityStateStore.update` é `@Synchronized`, `:55-56`; o minor era de antes da correção) **[manter]**.

### UI / navegação
- T9: rotação perde a senha digitada e cancela create/unlock em curso (sem `configChanges`) **[V2]** para a Activity de autofill: rotação com o formulário de senha mestra aberto sobre outro app perderia o foco/estado; declarar `configChanges` ou travar orientação nela.
- T9: `CofreTextField` baseado em `String` deixa strings transitórias da senha **[manter]** (limite honesto do design, vale também no autofill).
- T9: após o teto de 5 min o deferred do seletor continua ativo e a guarda bloqueia o seletor até a tela sair da composição **[manter]**.
- T10: `back()` guardado descarta pops programáticos fora de RESUMED (`AppNav.kt:81-86`) **[opcional]** (a v2 adiciona rotas e fluxos "salvar e voltar").
- T10: `SettingsScreen` pode ser cancelado antes do bloco `NonCancellable` **[V2]** se mexermos em Ajustes (persistência do flag do autofill).
- T6: `contentDescription` do campo secreto pode esconder o estado mascarado **[opcional]**, verificar em acessibilidade da Activity de autofill.

### CI / release / documentação
- T8: build/upload no mesmo job e release antes do APK anexado: o primeiro foi resolvido (3 jobs); o segundo permanece **[manter]**.
- T8: `ignore` de Kotlin no Dependabot não cobre KSP (projeto não usa KSP; se a v2 introduzir KSP/kapt, revisar) **[manter]**.
- T12a: README diz espera após 3 erros, `Backoff` dá a primeira espera no 4º (corrigido na T12 passo 3, ledger 185/149) **[feito]**.
- T13: `check-apk.sh` com regex `MainActivity$` larga **[V2]** (vamos reescrever essa regra).
- T13: integridade do APK entre `build` e `sign` depende só da aprovação do Environment; `publish` não confere o nome esperado do `.apk` **[opcional]**: com um componente exportado novo o valor de conferir o manifesto do APK **assinado** (já feito em `release.yml:108`) sobe; manter e documentar.
- Divergência spec x código: arquivos em `filesDir` (spec diz `noBackupFilesDir`) **[V2]**, decidir e corrigir um dos lados.

---

## 9. Pendências fora do código

### 9.1 Task 15 (plano `docs/superpowers/plans/2026-12-18-cofre-plan.md`, T15)

Estado no ledger: T14 publicada (v1.0.0, APK `77f33f60...`, cert `400a2088...` conferido, instalado por `adb`); QA parcial (passou 1, 8, 10; parciais 2, 4, 5, 13; em aberto 2, 3, 4, 5, 6, 7, 9, 11, 13, 14; ledger 216-219). O dono disse depois que o QA está bom e que já sabem que funciona, então os itens abertos viram **dívida de QA conhecida**, não bloqueio.

T15 ainda não executada:
1. Dono instala o Obtainium (GitHub/IzzyOnDroid/F-Droid), adiciona `https://github.com/EliaxZen/cofre` com filtro `^cofre-.*\.apk$` (README:35, Ruling 31) e confirma que ele reconhece a v1.0.0 instalada.
2. Merge de uma correção `fix:` → release-please abre PR `1.0.1` → dono mergeia (bypass) → aprova o Environment `release` (pelo Chrome do celular; o app GitHub não mostra "Review deployments", ledger 214) → Release.
3. Obtainium detecta e instala a 1.0.1; `adb shell dumpsys package io.github.eliaxzen.cofre | findstr versionName` = `1.0.1`; cofre abre com dados intactos.
4. **Checklist do dono**: `gh auth logout`; sair do GitHub no navegador do PC; aprovar releases só no app GitHub do celular; chave SSH com senha no PC só para `push`; revogar autorizações de depuração USB e desligar a depuração no Xiaomi; confirmar o backup cifrado da keystore fora do PC (único cópia hoje: `/sdcard/Documents/Cofre-chave/cofre-release.jks`, ledger 189).

Ligações com a v2: (a) o **primeiro update real pelo Obtainium** valida que a v2 chegará sem reinstalar (mesma assinatura); sem T15 feita, a v2 seria o primeiro teste. Recomendo fazer a v1.0.1 antes, usando como `fix:` algo pequeno e já conhecido (ex.: o minor do README, ou `import` zerar VK); (b) depurar a v2 em aparelho exige depuração USB, que o checklist manda desligar (conflito de ordem: fazer o QA do autofill **antes** do passo de revogar a depuração, ou planejar a religação consciente); (c) o cofre de teste continua no aparelho (`pm clear` negado, ledger 219).

### 9.2 Revisão final do plano v1

A skill `superpowers:subagent-driven-development` tem `references/final-review.md` (revisão final da implementação inteira, depois da última task). Não consegui abrir o arquivo (a busca no disco excedeu o tempo; não verifiquei o conteúdo) e **não há registro de revisão final no ledger**: o ledger mostra revisão por task, T13 (revisão de segurança independente + `security-review`) e T14, mas nenhuma entrada "final review". As "16 baixas" da T13 foram explicitamente adiadas "para a revisão final" (ledger 183: "16 baixas → final review") e os minors diferidos da seção 8 também. Ação: tratar como pendência aberta; rodar a revisão final (revisor independente sobre `main` fe990ad contra spec e plano) **antes** de fixar o escopo da v2, ou incorporá-la como Task 0 do plano v2, porque os 16 achados baixos do `task-13-security-review.md` (arquivo citado no ledger, não lido aqui) tocam as mesmas áreas (clipboard, manifesto, CI, memória de segredo).

---

## Pontos de integração da v2

### Arquivos a criar

| Arquivo | Para quê |
|---|---|
| `M/autofill/CofreAutofillService.kt` | `AutofillService`: `onFillRequest` (casar app/domínio, `Unlocked` -> datasets; `Locked` -> resposta autenticada; `NoVault` -> vazio) e `onSaveRequest` (continua via Activity de autenticação). Sem lógica pesada na main. |
| `M/autofill/AutofillAuthActivity.kt` | `FragmentActivity` não exportada, `PlatformHardening.apply`, `BiometricUnlocker`, reutiliza `LockScreen`; ao `Unlocked` devolve o resultado e aplica a política "lock ao terminar". Seletor quando houver vários casamentos; confirmação de vínculo quando não houver casamento exato. |
| `M/autofill/StructureParser.kt` (+ `FieldClassifier`) | Lê `AssistStructure`: campos usuário/senha, `packageName`, `webDomain`, flag de campo novo-senha, detecção de app que é navegador compatível. |
| `M/autofill/ItemMatcher.kt` ou `M/vault/ItemMatcher.kt` | Casamento exato pacote+cert / domínio (igualdade, não `contains`), normalização e punycode, filtro por categoria. **JVM puro**, com a maior parte dos testes novos. |
| `M/autofill/CertDigest.kt` | SHA-256 dos signatários do app alvo via `PackageManager` (`GET_SIGNING_CERTIFICATES`), para gravar/comparar `certs`. |
| `M/vault/ItemLinks.kt` | `data class ItemLinks(apps: List<AppLink>, domains: List<String>)` + `AppLink(pkg, certs)`. |
| `M/credential/CofreCredentialProviderService.kt` (opcional, API 34+ com guarda) | Provedor do Credential Manager, só senha (passkeys exigem campo de chave privada por item: fora do escopo do formato descrito aqui). Decidir depois da pesquisa dos relatórios de API. |
| `app/src/main/res/xml/autofill_service.xml` | `<autofill-service>` com `settingsActivity` apontando para a tela de Ajustes do autofill. (`credential_provider.xml` se houver provedor.) |
| `M/ui/screens/AutofillSettingsScreen.kt` | Estado do serviço, atalho para a configuração do sistema, instrução do Chrome ("preencher usando outro serviço"), lista/revogação de vínculos. |
| `M/ui/screens/LinksEditor.kt` (componente) | Edição de apps e domínios por item. |
| `T/vault/ItemMatcherTest.kt`, `T/vault/ItemsJsonV2Test.kt`, `T/autofill/*Test.kt`, `T/security/AutofillLockPolicyTest.kt` | Testes JVM (ver §6). |
| `AT/autofill/...` | Instrumentado do adaptador `AssistStructure`/`FillResponse` (se aceito) e `CertDigest`. |
| `scripts/test-check-apk.sh` + manifestos de exemplo | Teste do `check-apk.sh` novo (hoje inexistente). |

### Arquivos a modificar

| Arquivo | Mudança |
|---|---|
| `app/src/main/AndroidManifest.xml` | `<service>` do autofill (`exported=true`, `permission=BIND_AUTOFILL_SERVICE`, intent-filter, `meta-data android.autofill`), `<activity>` de autenticação (`exported=false`, tema, `configChanges`, `excludeFromRecents`/`taskAffinity` conforme API), possível `<service>` do Credential Manager; **não** adicionar `INTERNET` e **não** definir `android:process`. |
| `scripts/check-apk.sh` | Allowlist estreita nome+tipo+permissão (§7.1), regex de `MainActivity` mais estreita, cabeçalho/comentário. |
| `M/vault/VaultItem.kt` | Campo `links` (último, com default). |
| `M/vault/ItemsJson.kt` | `v` 1 e 2, `links` opcional, escrita sempre v2, mensagem de erro para `v` desconhecido. |
| `M/vault/FileVaultRepository.kt` | Zerar a VK do `import` se `store.write` falhar (minor T5); revisar `Wrong(0)`/`Damaged` para a Activity de autofill; **sem** tocar no cabeçalho/formato. |
| `M/vault/VaultRepository.kt` | Preferir não ampliar a interface (fakes em `AutoLockTest`, `ListViewModelTest`); se ampliar, atualizar todos. |
| `M/AppGraph.kt` | Mover o observer de ciclo de vida de processo para cá/`CofreApp`; expor fábrica/ponto de acesso usado pelo service; possivelmente cachear `SecurityState`. |
| `M/CofreApp.kt` | Registrar o `ProcessLifecycleOwner` observer (hoje na `MainActivity`). |
| `M/MainActivity.kt` | Remover o observer (`:26-35,42,58`), manter `dispatchTouchEvent`. |
| `M/security/AutoLock.kt` | API para "desbloqueio efêmero" (lock ao terminar o fill, teto curto) e para marcar a Activity de autofill como visível; manter `suspendFor`. |
| `M/security/BiometricUnlocker.kt` / `BioVault` | Título do prompt parametrizável ("Preencher com o Cofre"); não desativar biometria em `IOException` transitória; recriar a chave após `KeyPermanentlyInvalidatedException` (minors T7). |
| `M/ui/screens/LockScreen.kt` | Extrair `bioAllowed()`/`unlockWithBiometrics()` para reaproveitar na Activity de autofill; evitar disco na main. |
| `M/ui/screens/EditScreen.kt`, `DetailScreen.kt`, `SettingsScreen.kt`, `ui/AppNav.kt` | Editor/visualização de vínculos, entrada do menu "Preenchimento automático", rota nova. |
| `README.md` (tabela de ameaças `:14`, seções de segurança), `docs/superpowers/specs/...` (§6.3 manifesto), plano da v2 | Documentar o componente exportado novo, a superfície do autofill (senha em memória do processo alvo/sistema), o fato de o cofre não ter rede mesmo com autofill, a necessidade de ativar o serviço e a opção do Chrome. |
| `.github/workflows/ci.yml` | Passo para testar `check-apk.sh` com manifestos de exemplo (opcional); nenhuma mudança obrigatória. |
| `gradle/libs.versions.toml`, `app/build.gradle.kts`, `gradle/verification-metadata.xml`, 3 lockfiles | **Só se** houver dependência nova (recomendado evitar; §7.3). |
| `version.txt`/`.release-please-manifest.json` | Não editar à mão: release-please decide pela mensagem de commit (`feat:`). |

### Ordem sugerida

1. Revisão final da v1 + T15 (v1.0.1 pelo Obtainium) (§9).
2. Mover observer de processo e política de lock efêmero (§3.4) com testes.
3. Formato JSON v2 + `ItemLinks` + migração + testes de import/export (§1).
4. `ItemMatcher` + `CertDigest` (JVM) (§2).
5. `check-apk.sh` com exceção estreita **antes** de qualquer componente exportado entrar no manifesto (para o CI nunca ficar vermelho nem permissivo).
6. Service + Activity de autenticação + manifesto.
7. UI (vínculos, Ajustes, onboarding do Chrome).
8. `onSaveRequest`, README, spec, QA em aparelho (Chrome >= 135, Firefox, app nativo com e sem cert casando, app falso com mesmo `packageName` e cert diferente).

### Itens que dependem de outros relatórios (não decididos aqui)

Assinatura exata de `FillResponse.setAuthentication` e `PendingIntent` (mutável ou não, exigência do Android 12+), o `IntentSender` no `SaveCallback`, o comportamento de task/afinidade da Activity de autenticação sobre o app alvo, o suporte de navegadores (`webDomain`, modo de compatibilidade), Digital Asset Links offline, e a API de provedor do Credential Manager. Este documento só descreve **o que o código atual impõe** a essas escolhas.
