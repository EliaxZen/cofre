# Cofre v1 — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** App Android "Cofre" — cofre de senhas offline, assinado, publicado no GitHub e atualizado via Obtainium.

**Architecture:** Um módulo Gradle `app` (Kotlin + Jetpack Compose). Pacotes `crypto/` (JVM puro), `vault/`, `security/`, `ui/`, fiação manual em `CofreApp`. Cofre = um arquivo `vault.cofre` (Argon2id → KEK embrulha VK; corpo AES-256-GCM). CI no GitHub Actions com release-please e assinatura num Environment com aprovação manual.

**Tech Stack:** Kotlin, Jetpack Compose (BOM 2026.12.00), androidx.biometric 1.4.0, BouncyCastle `bcprov-jdk18on` 1.87 (Argon2id), `javax.crypto` AES-256-GCM, `org.json` da plataforma, Haze (desfoque), JUnit 4, GitHub Actions, release-please.

**Spec:** `docs/superpowers/specs/2026-12-18-cofre-design.md` (ler inteiro antes de qualquer tarefa).

## Global Constraints

- `applicationId` `io.github.eliaxzen.cofre`; pacote raiz `io.github.eliaxzen.cofre`; debug com `applicationIdSuffix ".debug"`.
- `minSdk 30`, `compileSdk 37`, `targetSdk 37` (decisão do plano: API 30 é o piso de `setUserAuthenticationParameters`).
- Release sem `android.permission.INTERNET` no manifesto mesclado; `allowBackup="false"`; `dataExtractionRules` excluindo tudo; exportados só a Activity launcher e o `ProfileInstallReceiver`.
- Nenhum `android.util.Log`/`println` em `app/src/main`; R8 `-assumenosideeffects` para `android.util.Log`.
- Nenhum segredo em `rememberSaveable`, `SavedStateHandle`, argumento de navegação, `Bundle` ou log. Navegação só com `itemId` (UUID).
- Nenhuma primitiva criptográfica à mão. AEAD = `javax.crypto` `AES/GCM/NoPadding`, chave 256 bits, nonce 12 B novo de `SecureRandom` por gravação, tag 128 bits.
- Argon2id: `m` ≥ 64 MiB (65536 KiB), `t` ≥ 2, calibrado para 500–800 ms no aparelho; limites de leitura `m` 64–1024 MiB, `t` 1–20, `p` 1–4, arquivo ≤ 16 MiB.
- Versões fixas e exatas em `gradle/libs.versions.toml` (sem `+`, sem ranges). Antes de usar a API de qualquer lib: consultar Context7 e confirmar versão estável atual e manutenção.
- Mensagem única para senha errada e arquivo adulterado: "Senha incorreta ou arquivo danificado".
- Textos da UI em pt-BR. Tema preto puro `#000000`.
- Conventional Commits. Cada tarefa = branch `feat/tN-<nome>` → PR → merge (depois da Task 8 a `main` é protegida).
- Tarefas em paralelo rodam em worktrees separadas e nunca tocam os mesmos arquivos.
- Se um build falhar com executável bloqueado: checar eventos ASR do Defender (`Get-WinEvent -LogName 'Microsoft-Windows-Windows Defender/Operational' | ? Id -in 1121,1122`) e pedir ao dono para rodar `Add-MpPreference -AttackSurfaceReductionOnlyExclusions <pasta>`. Nunca contornar.

## Review Focus

1. **Gravação interrompida** (app morto/bateria no meio do save) → o cofre anterior continua abrindo. Teste em Task 5: `store write keeps previous file when temp write fails`.
2. **Backup forjado/corrompido importado** (parâmetros absurdos, truncado, magic errado) → erro "arquivo inválido" sem OOM e sem tocar no cofre atual. Testes em Task 3 (`rejects oversized memory param`, `rejects truncated file`) e Task 5 (`failed import leaves current vault untouched`).
3. **App vai para segundo plano durante o seletor de arquivos ou o BiometricPrompt** → não bloqueia no meio do export/import nem da biometria; bloqueia em qualquer outra saída. Verificado no QA (Task 13, fluxos 5 e 9).
4. **Digital nova cadastrada** → biometria desativada sem crash, pede senha, oferece reativar. Teste instrumentado em Task 7 + QA fluxo 6.
5. **Texto com acentos/emoji/campos vazios/1000+ itens** → ida e volta idêntica no JSON e busca sem travar. Testes em Task 5 (`json roundtrip keeps unicode and empty fields`, `filter 2000 items under 50 ms`).

---

## File Structure

Base: `app/src/main/java/io/github/eliaxzen/cofre/` = `…/`; testes JVM `app/src/test/java/io/github/eliaxzen/cofre/` = `T/`; instrumentados `app/src/androidTest/java/io/github/eliaxzen/cofre/` = `AT/`.

| Arquivo | Responsabilidade | Task |
|---|---|---|
| `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `app/proguard-rules.pro`, `gradle.properties`, `version.txt` | build (todas as deps da v1) | 1 (só a 11 mexe depois) |
| `app/src/main/AndroidManifest.xml`, `res/xml/data_extraction_rules.xml` | manifesto endurecido | 1 |
| `…/CofreApp.kt`, `…/MainActivity.kt` | fiação, janela | 1 (casca), 9 (fiação final) |
| `…/crypto/KdfParams.kt`, `Kdf.kt`, `Argon2idKdf.kt`, `AesGcm.kt`, `Bytes.kt` | primitivas | 2 |
| `…/crypto/VaultHeader.kt`, `VaultCodec.kt`, `VaultExceptions.kt` | formato do arquivo | 3 |
| `…/crypto/PasswordGenerator.kt`, `StrengthMeter.kt`, `Calibrator.kt` | gerador, medidor, calibração | 4 |
| `…/security/Backoff.kt`, `UnlockPolicy.kt` | regras puras | 4 |
| `…/vault/VaultItem.kt`, `ItemsJson.kt`, `ItemFilter.kt`, `VaultStore.kt`, `VaultRepository.kt`, `FileVaultRepository.kt`, `SecurityStateStore.kt` | dados | 5 |
| `…/security/BiometricKey.kt`, `BiometricUnlocker.kt`, `AutoLock.kt`, `ClipboardGuard.kt`, `PlatformHardening.kt` | plataforma | 7 |
| `.github/**`, `release-please-config.json`, `.release-please-manifest.json`, `scripts/check-apk.sh`, `scripts/check-no-log.sh` | CI/CD | 8 |
| `…/ui/theme/*`, `…/ui/components/*` | design system | 6 |
| `…/ui/AppNav.kt`, `…/ui/screens/*` | telas | 9, 10 |
| `app/src/main/baseline-prof.txt` ou módulo `:baselineprofile`, `AT/perf/*` | desempenho | 11 |
| `README.md`, `gradle/verification-metadata.xml` | docs, verificação | 12 |

Grupos paralelos: após T1 → {T2→T3→T5}, {T4}, {T6}, {T8}. Após T5 → {T7}, {T9→T10}. T11+ sequenciais.

---

### Task 1: Bootstrap do repositório e casca do app

**Files:**
- Create: arquivos de build listados acima, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/data_extraction_rules.xml`, `…/CofreApp.kt`, `…/MainActivity.kt`, `.gitignore`, `.gitattributes`, `docs/superpowers/specs/2026-12-18-cofre-design.md`, `docs/superpowers/plans/2026-12-18-cofre-plan.md` (copiados da pasta de notas)
- Test: `T/SmokeTest.kt`

**Interfaces:**
- Produces: `class CofreApp : Application()` com `lateinit var graph: AppGraph` (Task 9 preenche); `class MainActivity : FragmentActivity()` (FragmentActivity é exigida pelo BiometricPrompt).

- [ ] **Step 1:** `git init` em `C:\Users\Administrator\Documents\GitHub\cofre`; Gradle wrapper (versão estável atual, com `distributionSha256Sum`); Kotlin, AGP e Compose compiler na versão estável atual (confirmar no Google Maven/Maven Central), fixadas no catálogo.
- [ ] **Step 2:** `app/build.gradle.kts`: valores das Global Constraints; `buildTypes.release { isMinifyEnabled = true; isShrinkResources = true }`; `debug { applicationIdSuffix = ".debug" }`. Declarar **todas** as dependências da v1 já aqui (nenhuma outra task paralela mexe em arquivos de build): Compose BOM 2026.12.00 (ui, foundation, material3, animation), `activity-compose`, `navigation-compose`, `lifecycle-runtime-compose`, `lifecycle-viewmodel-compose`, `lifecycle-process`, `androidx.core:core-ktx`, `androidx.fragment`, `androidx.biometric` 1.4.0, `kotlinx-coroutines-android`, `bcprov-jdk18on` 1.87, Haze (2.2.0 ou 2.3.0, conferir no Maven Central), `androidx.profileinstaller`; teste: JUnit 4, `org.json:json` (o `org.json` do Android é stub na JVM), `kotlinx-coroutines-test`, `androidx.test.ext:junit`, `androidx.test:runner`; ktlint (plugin `org.jlleitschuh.gradle.ktlint`). Também aqui: `versionName`/`versionCode` lidos de `version.txt` (criar com `0.1.0`; `versionCode = major*10000 + minor*100 + patch`) e `signingConfig` de release lido das variáveis `COFRE_KEYSTORE_PATH`, `COFRE_KEYSTORE_PASSWORD`, `COFRE_KEY_ALIAS`, `COFRE_KEY_PASSWORD` (ausentes → release sem assinatura).
- [ ] **Step 3:** Manifesto: `<uses-permission android:name="android.permission.INTERNET" tools:node="remove"/>`, `<uses-permission android:name="android.permission.HIDE_OVERLAY_WINDOWS"/>`, `android:allowBackup="false"`, `android:dataExtractionRules="@xml/data_extraction_rules"` (exclui `root`, `file`, `database`, `sharedpref`, `external` em `cloud-backup` e `device-transfer`), `android:fullBackupContent="false"`. `proguard-rules.pro`: `-assumenosideeffects class android.util.Log { *; }`.
- [ ] **Step 4:** `MainActivity` mostra `Box(Modifier.fillMaxSize().background(Color.Black))`. `SmokeTest`: `assertEquals("io.github.eliaxzen.cofre", BuildConfig.APPLICATION_ID.removeSuffix(".debug"))`.
- [ ] **Step 5:** Run `./gradlew testDebugUnitTest assembleRelease` → BUILD SUCCESSFUL. Run `$ANDROID_HOME/build-tools/37.0.0/aapt2 dump permissions app/build/outputs/apk/release/app-release-unsigned.apk` → nenhuma linha com `INTERNET`.
- [ ] **Step 6:** `gh repo create EliaxZen/cofre --public --source . --description "Cofre de senhas Android offline"`; commit `chore: bootstrap project`; push `main`.

### Task 2: Primitivas criptográficas

**Files:**
- Create: `…/crypto/KdfParams.kt`, `Kdf.kt`, `Argon2idKdf.kt`, `AesGcm.kt`, `Bytes.kt`
- Test: `T/crypto/Argon2idKdfTest.kt`, `T/crypto/AesGcmTest.kt`

**Interfaces:**
- Produces:
  - `data class KdfParams(val memoryKiB: Int, val iterations: Int, val parallelism: Int)`; `companion object { val MIN = KdfParams(65536, 2, 1); fun isReadable(p: KdfParams): Boolean }` (limites de leitura das Global Constraints).
  - `fun interface Kdf { fun derive(password: ByteArray, salt: ByteArray, params: KdfParams): ByteArray }` (32 bytes).
  - `object Argon2idKdf : Kdf` + `internal fun raw(password: ByteArray, salt: ByteArray, params: KdfParams, secret: ByteArray?, ad: ByteArray?, outLen: Int): ByteArray` (BouncyCastle `Argon2BytesGenerator`, `ARGON2_id`, `ARGON2_VERSION_13`).
  - `class Sealed(val nonce: ByteArray, val ciphertext: ByteArray)`; `object AesGcm { fun seal(key: ByteArray, plaintext: ByteArray, aad: ByteArray, rng: SecureRandom): Sealed; fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray }` — `open` propaga `AEADBadTagException`.
  - `Bytes.kt`: `fun CharArray.toUtf8Zeroable(): ByteArray` (via `CharBuffer`/`Charsets.UTF_8.encode`, zera o buffer intermediário), `fun ByteArray.wipe()` (= `fill(0)`).

- [ ] **Step 1: testes que falham**
  - `argon2id matches RFC 9106 section 5_3`: password 32×`0x01`, salt 16×`0x02`, secret 8×`0x03`, ad 12×`0x04`, `KdfParams(32, 3, 4)`, outLen 32 → `0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659` (conferir o hex no texto da RFC 9106 §5.3 antes de fixar; citar a URL no teste).
  - `derive is deterministic and 32 bytes` com `KdfParams.MIN`.
  - `isReadable rejects memory above 1 GiB, t 0, p 5`.
  - `aes gcm matches known vector`: vetor AES-256-GCM, IV 96 bits, com AAD, copiado do Test Case 16 da especificação GCM (McGrew–Viega) ou do Wycheproof `aes_gcm_test.json`; citar a fonte.
  - `open fails with wrong key`, `open fails with flipped ciphertext bit`, `open fails with different aad` → `assertThrows(AEADBadTagException::class.java)`.
  - `seal uses fresh 12 byte nonce`: 1000 `seal` → 1000 nonces distintos, todos com 12 bytes.
- [ ] **Step 2:** `./gradlew testDebugUnitTest --tests '*crypto*'` → FAIL (símbolos não existem).
- [ ] **Step 3:** implementar.
- [ ] **Step 4:** mesmo comando → PASS.
- [ ] **Step 5:** commit `feat(crypto): argon2id kdf and aes-gcm aead`.

### Task 3: Formato do arquivo do cofre

**Files:**
- Create: `…/crypto/VaultHeader.kt`, `VaultCodec.kt`, `VaultExceptions.kt`
- Test: `T/crypto/VaultCodecTest.kt`

**Interfaces:**
- Consumes: Task 2 inteiro.
- Produces:
  - `class InvalidVaultException(msg: String) : Exception(msg)`; `class WrongPasswordOrCorruptException : Exception("Senha incorreta ou arquivo danificado")`.
  - `class VaultHeader(val params: KdfParams, val salt: ByteArray, val vkNonce: ByteArray, val wrappedVk: ByteArray) { fun bytes(): ByteArray; fun aadForVk(): ByteArray; fun aadForBody(): ByteArray }`.
  - `class Opened(val vk: ByteArray, val header: VaultHeader, val plaintext: ByteArray)`.
  - `object VaultCodec { fun newHeader(password: ByteArray, vk: ByteArray, params: KdfParams, kdf: Kdf, rng: SecureRandom): VaultHeader; fun encrypt(header: VaultHeader, vk: ByteArray, plaintext: ByteArray, rng: SecureRandom): ByteArray; fun parseHeader(file: ByteArray): VaultHeader; fun openWithPassword(file: ByteArray, password: ByteArray, kdf: Kdf): Opened; fun openWithKey(file: ByteArray, vk: ByteArray): Opened }`.
- Layout (big-endian), exatamente o do spec §6.1: `"COFRE1"`(6) | versão u8 = 1 | `m_KiB` u32 | `t` u32 | `p` u8 | salt 16 | nonceVK 12 | VKcifrada 48 | nonceCorpo 12 | corpo+tag. `aadForVk` = bytes até `nonceVK` inclusive; `aadForBody` = bytes até `VKcifrada` inclusive. KEK zerada logo após o uso.

- [ ] **Step 1: testes que falham** (use `KdfParams(65536, 2, 1)`; um `Kdf` fake rápido só nos testes que não validam o Argon2):
  - `roundtrip with password returns same plaintext and vk`.
  - `wrong password throws WrongPasswordOrCorrupt`.
  - `flipping any byte in header, wrapped vk or body throws` (laço sobre posições representativas de cada região; para `m`/`t`/`p` alterados dentro dos limites também deve lançar `WrongPasswordOrCorrupt`).
  - `rejects bad magic`, `rejects unknown version`, `rejects oversized memory param` (m = 2 GiB), `rejects truncated file`, `rejects file over 16 MiB` → `InvalidVaultException`, e o `Kdf` fake **não** é chamado (contador = 0).
  - `encrypt twice yields different body nonce`.
  - `openWithKey works with vk from openWithPassword`.
- [ ] **Step 2:** run → FAIL. **Step 3:** implementar. **Step 4:** run → PASS.
- [ ] **Step 5:** commit `feat(crypto): vault file format`.

### Task 4: Gerador, medidor, calibração e regras de bloqueio

**Files:**
- Create: `…/crypto/PasswordGenerator.kt`, `StrengthMeter.kt`, `Calibrator.kt`, `…/security/Backoff.kt`, `…/security/UnlockPolicy.kt`
- Test: `T/crypto/PasswordGeneratorTest.kt`, `StrengthMeterTest.kt`, `CalibratorTest.kt`, `T/security/BackoffTest.kt`, `UnlockPolicyTest.kt`

**Interfaces:**
- Consumes: `Kdf`, `KdfParams` (Task 2).
- Produces:
  - `enum class CharClass(val chars: String) { UPPER("ABCDEFGHIJKLMNOPQRSTUVWXYZ"), LOWER("abcdefghijklmnopqrstuvwxyz"), DIGITS("0123456789"), SYMBOLS("!@#$%^&*()-_=+[]{};:,.?/") }`; `object PasswordGenerator { fun generate(length: Int, classes: Set<CharClass>, rng: SecureRandom = SecureRandom()): CharArray }` — length 8..64 (senão `IllegalArgumentException`), ≥ 1 char de cada classe, índice via `rng.nextInt(bound)` (sem viés de módulo), embaralha com Fisher–Yates usando `rng`.
  - `enum class Strength { VERY_WEAK, WEAK, GOOD, STRONG }`; `object StrengthMeter { fun estimateBits(pw: CharSequence): Double; fun score(pw: CharSequence): Strength; fun isAcceptableMaster(pw: CharSequence): Boolean }`. Bits = `len × log2(alfabeto usado)` menos penalidade para repetições (`aaa`) e sequências (`abc`, `123`, `qwe`). Faixas: < 40 VERY_WEAK, < 60 WEAK, < 80 GOOD, ≥ 80 STRONG. `isAcceptableMaster` = `length ≥ 12 && score == STRONG`. Frase-senha de 5+ palavras separadas por espaço/hífen conta 12,9 bits por palavra (diceware) quando isso for maior que a estimativa por caracteres.
  - `object Calibrator { fun calibrate(kdf: Kdf, clock: () -> Long = System::nanoTime, targetMs: LongRange = 500L..800L): KdfParams }` — m fixo 65536, p 1; começa em t=2, mede uma derivação, sobe t enquanto o tempo previsto ≤ 800 ms; nunca abaixo de t=2.
  - `object Backoff { fun delayMs(failures: Int): Long }` — 0..3 → 0; 4 → 30 000; depois ×2 por falha; teto 900 000.
  - `object UnlockPolicy { const val MAX_AGE_MS = 72L * 3600 * 1000; fun passwordRequired(lastPwBootCount: Int?, bootCount: Int, lastPwElapsedMs: Long?, elapsedMs: Long): Boolean }` — true se não houver registro, boot diferente, ou `elapsedMs - lastPwElapsedMs ≥ MAX_AGE_MS`.
- [ ] **Step 1: testes que falham**
  - `generate respects length and has every class` (100 execuções, length 8 e 64).
  - `generate rejects length 7 and 65`.
  - `generate distribution is roughly uniform`: 20 000 chars só de DIGITS → cada dígito entre 1 700 e 2 300.
  - `score: "senha123" VERY_WEAK`, `"Tr0ub4dor&3" not STRONG`, `PasswordGenerator 20 chars all classes is STRONG`, `"correct-horse-battery-staple-orbit" acceptable master`, `"aaaaaaaaaaaaaaaa" not acceptable`.
  - `calibrator stays at t 2 when slow` (clock fake: 900 ms/derivação → t=2), `calibrator raises t when fast` (clock fake: 100 ms por t → maior t com tempo ≤ 800 ms, ou seja t=8).
  - `backoff schedule`: `delayMs(3)=0, (4)=30_000, (5)=60_000, (9)=900_000, (20)=900_000`.
  - `unlock policy`: null → true; boot diferente → true; 71 h → false; 72 h → true.
- [ ] **Step 2:** run → FAIL. **Step 3:** implementar. **Step 4:** run → PASS.
- [ ] **Step 5:** commit `feat: password generator, strength meter, kdf calibration, lock policies`.

### Task 5: Camada de dados do cofre

**Files:**
- Create: `…/vault/VaultItem.kt`, `ItemsJson.kt`, `ItemFilter.kt`, `VaultStore.kt`, `VaultRepository.kt`, `FileVaultRepository.kt`, `SecurityStateStore.kt`, `Clocks.kt`
- Test: `T/vault/ItemsJsonTest.kt`, `ItemFilterTest.kt`, `VaultStoreTest.kt`, `FileVaultRepositoryTest.kt`

**Interfaces:**
- Consumes: Tasks 2–4.
- Produces:
  - `enum class Category { LOGIN, CARD, NOTE, WIFI, OTHER }`; `data class VaultItem(val id: String, val title: String, val username: String, val password: String, val url: String, val notes: String, val category: Category, val favorite: Boolean, val createdAt: Long, val updatedAt: Long)`.
  - `object ItemsJson { fun encode(items: List<VaultItem>): ByteArray; fun decode(bytes: ByteArray): List<VaultItem> }` — `{"v":1,"items":[…]}`.
  - `fun filterItems(items: List<VaultItem>, query: String, category: Category?, favoritesOnly: Boolean): List<VaultItem>` — busca sem acento e sem caixa em título, usuário, url e notas; favoritos primeiro, depois título.
  - `class VaultStore(dir: File)` — `vault.cofre` via `androidx.core.util.AtomicFile`: `fun exists(): Boolean; fun read(): ByteArray; fun write(bytes: ByteArray); fun delete()`.
  - `class SecurityStateStore(dir: File)` — arquivo `security.json` (atômico): `failures: Int`, `lastFailureElapsedMs: Long?`, `lastFailureBootCount: Int?`, `lastPwBootCount: Int?`, `lastPwElapsedMs: Long?`, `biometricEnabled: Boolean`, `autoLockMs: Long` (padrão 120 000).
  - `sealed interface VaultState { object NoVault; object Locked; data class Unlocked(val items: List<VaultItem>) }`.
  - `sealed interface UnlockResult { object Ok; data class Wrong(val retryInMs: Long); data class Wait(val retryInMs: Long) }`.
  - `sealed interface ImportResult { object Ok; object WrongPassword; object InvalidFile }`.
  - `interface VaultRepository { val state: StateFlow<VaultState>; val vaultKeyChanged: SharedFlow<Unit>; suspend fun create(password: CharArray); suspend fun unlock(password: CharArray): UnlockResult; suspend fun unlockWithKey(vk: ByteArray); fun currentVaultKeyCopy(): ByteArray?; fun lock(); suspend fun upsert(item: VaultItem); suspend fun delete(id: String); suspend fun changePassword(old: CharArray, new: CharArray): Boolean; suspend fun exportTo(out: OutputStream); suspend fun import(bytes: ByteArray, password: CharArray): ImportResult }`.
  - `class FileVaultRepository(store: VaultStore, sec: SecurityStateStore, kdf: Kdf, clock: Clocks, rng: SecureRandom, io: CoroutineDispatcher)`; `interface Clocks { fun elapsedMs(): Long; fun bootCount(): Int; fun nowMs(): Long }` em `…/vault/Clocks.kt` (produção: `SystemClock.elapsedRealtime()`, `Settings.Global.BOOT_COUNT`, `System.currentTimeMillis()`).
- Regras: `create` exige `StrengthMeter.isAcceptableMaster`, senão `IllegalArgumentException`; calibra com `Calibrator`. `unlock` respeita `Backoff` (falha → incrementa e devolve `Wrong`; dentro do prazo → `Wait` sem chamar o KDF); acerto zera falhas e grava `lastPw*`. `lock()` zera a VK e emite `Locked`. `changePassword` gera VK nova + header novo + recifra (spec §6.1) e emite um evento para a Task 7 refazer a biometria (`val vaultKeyChanged: SharedFlow<Unit>`). `import` valida com `openWithPassword`; só grava se abrir; senha do backup passa a ser a do cofre. Senhas `CharArray`/`ByteArray` zeradas após uso.
- [ ] **Step 1: testes que falham**
  - `json roundtrip keeps unicode and empty fields` (título `"Ação 🔐"`, notas vazias, todas as categorias).
  - `filter matches without accents and case` (`"acao"` acha `"Ação"`), `filter favorites first`, `filter 2000 items under 50 ms`.
  - `store write keeps previous file when temp write fails` (diretório sem permissão de escrita ou `AtomicFile.failWrite` simulado → `read()` devolve o conteúdo antigo).
  - `create rejects weak password`.
  - `create then unlock with right password emits Unlocked`.
  - `wrong password 4 times then Wait without calling kdf` (Kdf fake com contador).
  - `upsert persists across lock and unlock`.
  - `delete removes item`.
  - `change password: old password fails, new works, vk differs, old backup still opens only with old password`.
  - `export then import into empty store restores items` e `failed import leaves current vault untouched` (arquivo inválido e senha errada).
  - `lock wipes key`: `currentVaultKeyCopy()` → null após `lock()`.
- [ ] **Step 2:** run → FAIL. **Step 3:** implementar (coroutines + `StateFlow`; `kotlinx-coroutines-test` no teste). **Step 4:** run → PASS.
- [ ] **Step 5:** commit `feat(vault): repository, storage and backup`.

### Task 6: Design system (tema OLED, movimento, componentes)

Usar as skills `frontend-design-rules` e `qualidade-senior`. Não toca em dados.

**Files:**
- Create: `…/ui/theme/Color.kt`, `Type.kt`, `Motion.kt`, `Theme.kt`, `…/ui/components/CofreTextField.kt`, `PrimaryButton.kt`, `ItemRow.kt`, `CategoryChips.kt`, `BlurTopBar.kt`, `Haptics.kt`
- Test: `T/ui/MotionTest.kt` + `@Preview` de cada componente

**Interfaces:**
- Produces: `@Composable fun CofreTheme(content: @Composable () -> Unit)` (fundo `#000000`); `object CofreMotion { val spring: SpringSpec<Float>; val springDp: SpringSpec<Dp>; val springOffset: SpringSpec<IntOffset> }` (dampingRatio 0,85; stiffness `Spring.StiffnessMediumLow` — ajustável pelo agente); `@Composable fun CofreTextField(value: String, onValueChange: (String) -> Unit, label: String, secret: Boolean, modifier: Modifier = Modifier)` — `secret` = `KeyboardType.Password`, `autoCorrectEnabled = false`, sem aprendizado personalizado (`ImeOptions`/`PlatformImeOptions` com `IME_FLAG_NO_PERSONALIZED_LEARNING`; confirmar API no Context7), máscara com botão revelar; `@Composable fun ItemRow(title: String, subtitle: String, favorite: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: @Composable () -> Unit = {})` (primitivos porque `VaultItem` só existe na Task 5; aceita modifier de shared element); `@Composable fun BlurTopBar(hazeState: HazeState, content: @Composable () -> Unit)`; `object Haptics { fun tick(view: View); fun confirm(view: View); fun reject(view: View) }`.
- [ ] **Step 1:** teste `motion specs are springs with damping between 0_7 and 1`. **Step 2:** FAIL. **Step 3:** implementar tema, componentes e previews (confirmar versão do Haze: 2.2.0 vs 2.3.0 no Maven Central). **Step 4:** PASS + `./gradlew assembleDebug`.
- [ ] **Step 5:** commit `feat(ui): oled design system`.

### Task 7: Segurança de plataforma

**Files:**
- Create: `…/security/BiometricKey.kt`, `BiometricUnlocker.kt`, `AutoLock.kt`, `ClipboardGuard.kt`, `PlatformHardening.kt`
- Test: `AT/security/BiometricKeyTest.kt`, `T/security/AutoLockTest.kt`

**Interfaces:**
- Consumes: `VaultRepository` (Task 5).
- Produces:
  - `class BiometricKey(alias: String = "cofre_bio") { fun createIfMissing(); fun encryptCipher(): Cipher; fun decryptCipher(iv: ByteArray): Cipher; fun delete(); fun isStrongBox(): Boolean }` — AES-256-GCM, parâmetros do spec §6.2; StrongBox com fallback em `StrongBoxUnavailableException`. `encryptCipher`/`decryptCipher` lançam `KeyPermanentlyInvalidatedException` para o chamador.
  - `class BiometricUnlocker(activity: FragmentActivity, key: BiometricKey, dir: File) { fun isAvailable(): Boolean; suspend fun enable(vk: ByteArray): Boolean; suspend fun unlock(): ByteArray?; fun disable() }` — guarda `bio.bin` (IV + VK cifrada) em `noBackupFilesDir`; em invalidação apaga `bio.bin` e a chave e devolve null; prompt com `BIOMETRIC_STRONG`, botão negativo "Usar senha".
  - `class AutoLock(repo: VaultRepository, timeoutMs: () -> Long, scope: CoroutineScope) { fun onUserInteraction(); fun onAppBackground(); fun suspendFor(block: suspend () -> Unit) }` — background → `repo.lock()` exceto dentro de `suspendFor` (SAF/BiometricPrompt).
  - `class ClipboardGuard(context: Context, scope: CoroutineScope) { fun copySecret(label: String, text: String, clearAfterMs: Long = 30_000) }` — `EXTRA_IS_SENSITIVE` (chave literal `"android.content.extra.IS_SENSITIVE"` abaixo da API 33), `clearPrimaryClip()` após o prazo, nova cópia reinicia o timer.
  - `object PlatformHardening { fun apply(activity: Activity); fun thirdPartyAccessibilityActive(context: Context): Boolean }` — `FLAG_SECURE`, `setRecentsScreenshotEnabled(false)` (33+), `setHideOverlayWindows(true)` (31+), `isAccessibilityDataSensitive` na `decorView` (34+), `filterTouchesWhenObscured`.
- [ ] **Step 1: testes que falham**
  - JVM `AutoLockTest`: `background locks`, `background inside suspendFor does not lock`, `inactivity timeout locks` (dispatcher de teste), `interaction resets timer`.
  - Instrumentado `BiometricKeyTest`: `key is hardware backed and requires auth` (`KeyInfo.securityLevel` ∈ {TRUSTED_ENVIRONMENT, STRONGBOX}, `isUserAuthenticationRequired`, `isInvalidatedByBiometricEnrollment`); `delete removes alias`.
- [ ] **Step 2:** FAIL. **Step 3:** implementar. **Step 4:** `./gradlew testDebugUnitTest` PASS; com aparelho: `./gradlew connectedDebugAndroidTest --tests '*BiometricKeyTest*'` PASS.
- [ ] **Step 5:** commit `feat(security): biometrics, auto-lock, clipboard and window hardening`.

### Task 8: CI/CD, release-please e proteção do repositório

Pode rodar em paralelo com Tasks 2–7 (só toca `.github/`, `scripts/`, arquivos do release-please).

**Files:**
- Create: `.github/workflows/ci.yml`, `.github/workflows/release.yml`, `.github/workflows/codeql.yml`, `.github/dependabot.yml`, `release-please-config.json`, `.release-please-manifest.json`, `scripts/check-apk.sh`, `scripts/check-no-log.sh`
- Não modifica arquivos de build (`version.txt` e `signingConfig` já vêm da Task 1).

**Interfaces:**
- Produces: check obrigatório = job `build` do workflow `ci` (confirmar a string de contexto exata com `gh api repos/EliaxZen/cofre/commits/<sha>/check-runs` após o primeiro run, e usar essa string no ruleset); asset `cofre-vX.Y.Z.apk` + `cofre-vX.Y.Z.apk.sha256`; Environment `release`.
- [ ] **Step 1:** `scripts/check-apk.sh <apk>`: falha se `aapt2 dump permissions` listar `android.permission.INTERNET`; falha se `aapt2 dump xmltree --file AndroidManifest.xml` mostrar componente `exported=true` além de `.MainActivity` e `androidx.profileinstaller.ProfileInstallReceiver`. `scripts/check-no-log.sh`: falha se `grep -rnE 'android\.util\.Log|\bLog\.[dviwe]\(|println\(' app/src/main` achar algo. Testar os dois localmente contra um APK com e sem `INTERNET` (adicionar a permissão num build descartável) → exit 1 e 0.
- [ ] **Step 2:** `ci.yml` (on `pull_request` e `push` em `main`): JDK 17, setup Android SDK, `gradle/actions/wrapper-validation`, `./gradlew lint ktlintCheck testDebugUnitTest assembleRelease`, `scripts/check-no-log.sh`, `scripts/check-apk.sh`. Todas as actions fixadas por SHA de commit completo (com comentário da tag). `permissions: contents: read`.
- [ ] **Step 3:** `release.yml` (on `push` em `main`): job `release-please` (`googleapis/release-please-action`, `release-type: simple`, `version.txt`); job `build-signed` com `needs` + `if: needs.release-please.outputs.release_created`, `environment: release`, decodifica `COFRE_KEYSTORE_B64` para arquivo temporário, roda testes + `assembleRelease` + `check-apk.sh`, `apksigner verify --print-certs`, gera `.sha256`, `gh release upload`. `permissions` só onde precisa (`contents: write` no job de upload).
- [ ] **Step 4:** `codeql.yml` (`java-kotlin`, `build-mode: manual` com `./gradlew assembleDebug`); `dependabot.yml` (`gradle` e `github-actions`, semanal).
- [ ] **Step 5:** abrir PR; CI verde.
- [ ] **Step 6:** após o merge, via `gh api`: ativar secret scanning + push protection e Dependabot alerts; criar o Environment `release` com o dono como revisor obrigatório e só a branch `main`; ruleset `main` (PR obrigatório, check `ci / build`, sem force-push e sem deleção, bypass do admin só via PR); ruleset de tags `v*` (bloqueia update e deleção). Verificar com `gh api repos/EliaxZen/cofre/rulesets`.
- [ ] **Step 7:** commit `ci: build, release, codeql and dependabot`.

### Task 9: Fiação do app e telas de entrada

**Files:**
- Create: `…/AppGraph.kt`, `…/ui/AppNav.kt`, `…/ui/screens/SetupScreen.kt`, `…/ui/screens/LockScreen.kt`
- Modify: `…/CofreApp.kt`, `…/MainActivity.kt`

**Interfaces:**
- Consumes: Tasks 5, 6, 7.
- Produces: `class AppGraph(app: Application) { val repo: VaultRepository; val clipboard: ClipboardGuard; val biometricKey: BiometricKey; val autoLock: AutoLock; val security: SecurityStateStore }`; rotas `setup`, `lock`, `list`, `item/{itemId}`, `edit/{itemId}` (`new` para criar), `settings`; o estado `VaultState` decide o grafo (`NoVault` → setup, `Locked` → lock).
- Comportamento: `MainActivity.onCreate` chama `PlatformHardening.apply` antes de `setContent`; repassa toques para `AutoLock.onUserInteraction` (`dispatchTouchEvent`); `ProcessLifecycleOwner` `ON_STOP` → `AutoLock.onAppBackground`. Setup: aviso honesto (app caseiro sem auditoria; esquecer a senha = perder tudo; sem porta dos fundos), senha + confirmação, medidor ao vivo, botão bloqueado até `isAcceptableMaster`, opção "Importar backup". Lock: biometria automática se disponível e `UnlockPolicy` permitir; campo de senha; contagem regressiva do backoff; haptic `reject` em erro; aviso se `thirdPartyAccessibilityActive`.
- [ ] **Step 1:** `./gradlew assembleDebug` e instalar o debug no aparelho. Run `adb shell am start -W -n io.github.eliaxzen.cofre.debug/io.github.eliaxzen.cofre.MainActivity` → abre; criar cofre com senha fraca é bloqueado; senha forte cria; fechar e voltar → tela de bloqueio; senha errada 4× → espera de 30 s.
- [ ] **Step 2:** commit `feat(ui): setup and lock flows`.

### Task 10: Lista, detalhe, edição, gerador e ajustes

**Files:**
- Create: `…/ui/screens/ListScreen.kt`, `DetailScreen.kt`, `EditScreen.kt`, `GeneratorSheet.kt`, `SettingsScreen.kt`, `…/ui/screens/ListViewModel.kt`
- Modify: `…/ui/AppNav.kt` (só as rotas novas)
- Test: `T/ui/ListViewModelTest.kt`

**Interfaces:**
- Consumes: `VaultRepository`, `filterItems`, `PasswordGenerator`, `StrengthMeter`, `ClipboardGuard`, `BiometricUnlocker`, `AutoLock.suspendFor`, componentes da Task 6.
- Comportamento:
  - Lista: `BlurTopBar` com busca fixa, `CategoryChips`, favoritos primeiro, `LazyColumn` com `key = item.id`, FAB "+". `SharedTransitionLayout` lista → detalhe (ícone + título).
  - Detalhe: campos mascarados; revelar com toque; copiar usuário/senha via `ClipboardGuard` + haptic `confirm` + aviso "copiado, limpa em 30 s"; favoritar; editar; apagar com confirmação.
  - Edição: todos os campos de `VaultItem`; gerador abre em sheet e preenche a senha; medidor ao vivo.
  - Ajustes: ativar/desativar biometria (`enable(repo.currentVaultKeyCopy())`, zerar a cópia); tempo de bloqueio 30 s / 1 / 2 / 5 min; exportar (`ACTION_CREATE_DOCUMENT`, nome `cofre-backup-AAAA-MM-DD.cofre`, dentro de `AutoLock.suspendFor`); importar (`ACTION_OPEN_DOCUMENT` + senha do backup + confirmação de substituição); trocar senha (bloqueia senha fraca; reativa biometria ao receber `vaultKeyChanged`); aviso permanente "esquecer a senha mestra = perder os dados"; versão do app.
- [ ] **Step 1: testes que falham** `ListViewModelTest`: `query and category filter update list`, `favorites toggle persists through repo` (repo fake).
- [ ] **Step 2:** FAIL. **Step 3:** implementar. **Step 4:** PASS + `assembleDebug`.
- [ ] **Step 5:** no aparelho: criar, ver, editar, favoritar, buscar, apagar; exportar e importar num cofre recém-criado.
- [ ] **Step 6:** commit `feat(ui): vault screens, generator and settings`.

### Task 11: Desempenho e calibração no aparelho

**Files:**
- Create: `AT/perf/Argon2BenchmarkTest.kt`, Baseline Profile (módulo `:baselineprofile` com o plugin `androidx.baselineprofile`, ou `baseline-prof.txt` gerado)
- Modify: `…/MainActivity.kt` (pedir o modo de tela de maior taxa: `window.attributes.preferredDisplayModeId` com o `Display.Mode` de maior `refreshRate` e mesma resolução)

- [ ] **Step 1:** `Argon2BenchmarkTest` (instrumentado, `androidTestImplementation` do argon2kt 1.6.0 só aqui): mede BouncyCastle e argon2kt com m=65536, p=1, t=2..10; imprime via `InstrumentationRegistry` status (não `Log`). Regra do spec §6.1: escolher a lib com maior `t` em ≤ 800 ms; empate → BouncyCastle. Se argon2kt vencer, trocar a implementação de `Argon2idKdf` mantendo o teste RFC 9106 (rodar o vetor também instrumentado).
- [ ] **Step 2:** gerar e incluir o Baseline Profile.
- [ ] **Step 3:** medir em release instalado: `adb shell am start -W -S -n io.github.eliaxzen.cofre/.MainActivity` (5 vezes) → `TotalTime` mediano < 1000 ms; desbloqueio por senha < 1000 ms (cronômetro em build de teste ou trace `adb shell atrace`/Perfetto); `adb shell dumpsys gfxinfo io.github.eliaxzen.cofre framestats` após rolar lista de 500 itens e abrir detalhes → janky frames < 1 %, e `adb shell dumpsys display | findstr mRefreshRate` mostra a taxa máxima com o app em primeiro plano.
- [ ] **Step 4:** registrar os números no PR e no README; commit `perf: baseline profile, refresh rate and kdf choice`.

### Task 12: README, verificação de dependências e assinatura

**Files:**
- Create: `README.md`, `gradle/verification-metadata.xml`

- [ ] **Step 1:** `./gradlew --write-verification-metadata sha256 help assembleRelease testDebugUnitTest lint` → commit do `verification-metadata.xml`; build limpo continua verde.
- [ ] **Step 2:** README (pt-BR): o que é; aviso honesto de não auditoria; tabela de ameaças cobertas e não cobertas (root/malware de sistema, sessão GitHub do celular); como instalar (Obtainium com URL do repo e filtro `cofre-.*\.apk`; conferir o fingerprint SHA-256 do certificado); como fazer backup e restaurar; "esquecer a senha mestra = perder os dados, sem porta dos fundos"; números de desempenho; como compilar.
- [ ] **Step 3:** keystore — com o dono presente: `keytool -genkeypair -v -keystore cofre-release.jks -alias cofre -keyalg RSA -keysize 4096 -validity 18250 -dname "CN=Cofre"` em pasta temporária; senha gerada pelo dono (nunca no chat). `gh secret set --env release` para `COFRE_KEYSTORE_B64`, `COFRE_KEYSTORE_PASSWORD`, `COFRE_KEY_ALIAS`, `COFRE_KEY_PASSWORD`. O dono cria um backup cifrado do `.jks` e guarda fora do PC (pendrive ou nuvem) junto com a senha guardada em outro lugar; confirmar com ele. Depois apagar o `.jks` local. Publicar o fingerprint do certificado no README.
- [ ] **Step 4:** commit `docs: readme and dependency verification`.

### Task 13: Revisão de segurança independente

- [ ] **Step 1:** subagente revisor que não escreveu código lê o spec e o repo inteiro; formato fixo `arquivo:linha — achado — severidade (grave/média/baixa) — correção`. Foco: formato do arquivo, KDF/AEAD, Keystore, bloqueio, clipboard, manifesto, CI/release, segredos em memória/estado/log.
- [ ] **Step 2:** rodar a skill `security-review`.
- [ ] **Step 3:** corrigir todo achado grave e médio (cada correção com teste quando couber); revisor confirma que não sobrou achado grave.

### Task 14: Release v1.0.0, instalação e QA

- [ ] **Step 1:** merge do PR de release do release-please (`1.0.0`); o dono aprova o Environment `release`; Release com `cofre-v1.0.0.apk` e `.sha256`.
- [ ] **Step 2:** baixar o APK da Release, conferir `sha256sum` contra o `.sha256` e `apksigner verify --print-certs` contra o fingerprint do README; `adb install` (no Xiaomi: depuração USB + "Instalar via USB").
- [ ] **Step 3:** `qa-check` com esta lista fechada (o dono ajuda nos passos físicos: digital, reboot):
  1. Primeiro uso: aviso aparece; senha fraca bloqueada; senha forte cria o cofre.
  2. Criar, ver, editar, favoritar, filtrar por categoria, buscar sem acento, apagar item.
  3. Copiar senha → colar em outro app funciona → após 30 s a área de transferência está vazia; prévia do teclado/clipboard não mostra o texto.
  4. Screenshot bloqueado; Recentes mostra a prévia em branco.
  5. Sair do app (Home) → ao voltar, tela de bloqueio. Ficar 2 min parado → bloqueia.
  6. Ativar digital → bloquear → desbloquear com a digital. Cadastrar nova digital no sistema → app pede senha e desativa a biometria sem crash.
  7. `adb reboot` → primeiro desbloqueio exige senha mestra.
  8. Senha errada 4× → espera de 30 s; matar o app e reabrir → a espera continua.
  9. Exportar backup → limpar dados do app (`adb shell pm clear io.github.eliaxzen.cofre`) → importar com a senha → itens de volta. Export/import não bloqueia no meio.
  10. `aapt2 dump permissions` do APK instalado sem `INTERNET`; `adb shell dumpsys package io.github.eliaxzen.cofre | findstr permission` idem.
  11. Metas: abertura a frio < 1 s, desbloqueio < 1 s, sem quedas visíveis a 120 Hz.
- [ ] **Step 4:** falhas viram correções (fix → PR) que entram na v1.0.1.

### Task 15: v1.0.1 pelo Obtainium e endurecimento final

- [ ] **Step 1:** dono instala o Obtainium do canal oficial (GitHub/IzzyOnDroid/F-Droid), adiciona `https://github.com/EliaxZen/cofre` com filtro `cofre-.*\.apk`; Obtainium reconhece a v1.0.0 instalada.
- [ ] **Step 2:** merge de uma correção (`fix:`) → PR de release `1.0.1` → merge → aprovação do Environment → Release.
- [ ] **Step 3:** Obtainium detecta e instala a v1.0.1; `adb shell dumpsys package io.github.eliaxzen.cofre | findstr versionName` → `1.0.1`; o cofre abre com os dados intactos.
- [ ] **Step 4:** checklist do dono: `gh auth logout`; sair do GitHub no navegador do PC; aprovar releases só no app GitHub do celular; chave SSH com senha no PC só para push; revogar autorizações de depuração USB e desligar a depuração no Xiaomi; confirmar backup cifrado da keystore fora do PC.
