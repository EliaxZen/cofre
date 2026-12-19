# Cofre — design (v1)

Data: 18/12/2026. Destino final: `docs/superpowers/specs/2026-12-18-cofre-design.md` no repo `EliaxZen/cofre`.

## 1. Intenção e porquê

Em 18/12/2026 um infostealer roubou cookies e tokens do PC do dono e o Discord dele foi invadido. Ele quer um cofre de senhas próprio, só local, no celular Xiaomi, que ele controle de ponta a ponta. Uso pessoal, um usuário, um aparelho.

Aviso honesto (vai no README e no onboarding): app caseiro, sem auditoria externa como Bitwarden/KeePassDX.

## 2. Objetivos, não-objetivos, antiobjetivos

Objetivos v1:
- Criar, ver, editar, apagar e buscar itens; favoritos; categorias.
- Desbloqueio por senha mestra e por digital.
- Gerador de senhas + medidor de força.
- Backup cifrado exportar/importar.
- Visual estilo Apple em preto puro (OLED), molas, desfoque, elementos compartilhados, haptics.
- Metas medidas no aparelho: abertura a frio < 1 s, desbloqueio < 1 s, 60–120 fps sem quedas.
- Releases assinadas no GitHub; atualização via Obtainium.

Não-objetivos v1: Autofill Service (v2), sincronização, servidor, conta, nuvem, iOS, anexos, TOTP, compartilhamento, importação de outros gerenciadores, múltiplos cofres.

Antiobjetivos (falha mesmo funcionando):
- Qualquer permissão `INTERNET` ou tráfego de rede no release.
- Qualquer segredo em log, estado salvo, parâmetro de navegação, backup do Android ou captura de tela.
- Porta dos fundos ou recuperação sem senha mestra.
- Primitiva criptográfica implementada à mão.
- Atualização de código pelo ar (EAS Update ou similar).

## 3. Ameaças e mitigação

| Ameaça | Mitigação |
|---|---|
| Celular roubado/perdido | Cofre cifrado (Argon2id ≥ 64 MiB → AES-256-GCM); bloqueio ao sair do app e por inatividade; senha mestra após reboot e a cada 72 h; espera crescente a cada senha errada; chave biométrica no StrongBox/TEE; `allowBackup=false`. |
| Malware no celular | Sem dados fora do sandbox do app; arquivos em `noBackupFilesDir`; clipboard marcado sensível e limpo em 30 s; `FLAG_SECURE`; nenhum componente exportado além da Activity launcher. Root/malware com privilégio de sistema está fora do escopo (declarado no README). |
| Atualização maliciosa | Android só aceita APK com a mesma chave; keystore só no Environment `release` do GitHub (aprovação manual); actions fixadas por SHA; Dependabot; verificação de dependências do Gradle; 2FA/passkey na conta GitHub; tags protegidas; sem atualização de código pelo ar; após a v1.0.1, nenhuma sessão/token GitHub com poder de merge ou aprovação no PC (só no celular). Limite honesto: quem tomar a sessão GitHub do celular pode publicar update assinado. |
| Alguém olhando a tela | Senhas mascaradas por padrão, revelar exige toque; `FLAG_SECURE`; prévia em Recentes oculta; bloqueio por inatividade. |
| PC de desenvolvimento comprometido | Keystore de assinatura não fica no PC depois do setup (só nos secrets + backup cifrado fora do PC); build de release só na CI; dependências mínimas com hash verificado; secret scanning + push protection; CodeQL; após o setup, sem `gh`/sessão GitHub no PC e depuração USB desligada no celular (PC com adb autorizado poderia ativar acessibilidade e ler a tela). |

## 4. Abordagens consideradas

- **A — Kotlin + Jetpack Compose (escolhida pelo usuário).** Cripto da plataforma (`javax.crypto` AES-256-GCM), Argon2id nativo ou BouncyCastle, Keystore/StrongBox/BiometricPrompt sob controle total, poucas dependências, abertura a frio rápida, Autofill v2 nativo. Contra: não é a stack que o dono conhece.
- **B — Expo + react-native-quick-crypto (Argon2 nativo, v1.1.11) + módulo Kotlin próprio para StrongBox.** Fica em RN/TS. Contra: senhas em strings JS não apagáveis, centenas de pacotes npm, abertura perto de 1 s, parte crítica ainda em Kotlin.
- **Descartada — Expo puro.** `react-native-libsodium` só tem `crypto_pwhash` na web (README:76); `expo-secure-store` não usa StrongBox.

## 5. Decisões do dono

- Nome **Cofre**; repo público `EliaxZen/cofre` em `C:\Users\Administrator\Documents\GitHub\cofre`; `applicationId` `io.github.eliaxzen.cofre` (imutável).
- Stack A (Kotlin + Compose).
- Autofill na v2.
- Atualização via Obtainium acompanhando GitHub Releases. Sem EAS Update.
- Tema padrão preto puro.
- Senha mestra fraca é **bloqueada** na criação e na troca: mínimo 12 caracteres e medidor no nível "forte"; o app sugere frase-senha de 5+ palavras.
- Depois da v1.0.1: o dono desloga o `gh` e o GitHub do navegador do PC; merge e aprovação de release só pelo app GitHub no celular. O PC fica só com chave SSH com senha para push de branches.
- Depois do QA e do teste da v1.0.1: o dono revoga as autorizações de depuração USB e desliga a depuração no Xiaomi.
- Android SDK baixado do Google para `C:\Android\sdk` (autorizado).

## 6. Arquitetura

Um módulo Gradle `app` (Kotlin DSL, version catalog). Pacotes com donos distintos (para agentes em paralelo):

- `crypto/` — KDF, AEAD, formato do arquivo, gerador, medidor. JVM puro onde possível (testável sem aparelho).
- `vault/` — modelo de item, repositório em memória, persistência atômica, export/import.
- `security/` — Keystore/biometria, bloqueio automático, política de senha mestra (reboot/72 h), backoff, clipboard.
- `ui/` — tema, telas, navegação, animações.
- `MainActivity` + `CofreApp` (Application) — fiação; `FLAG_SECURE` na janela.

Contrato entre `ui/` e o resto: interfaces Kotlin definidas antes do trabalho paralelo (`VaultRepository`, `LockManager`, `BiometricUnlocker`, `ClipboardGuard`, `PasswordGenerator`, `StrengthMeter`). A UI nunca toca em chave nem em arquivo.

Sem DI framework (Hilt) — fiação manual no `Application`. Sem Room/SQLCipher — arquivo único cifrado (vault pequeno, centenas de itens, cabe em memória). JSON pelo `org.json` da plataforma (zero dependência).

### 6.1 Criptografia e formato do arquivo

- Chave do cofre (VK): 256 bits de `SecureRandom`, gerada uma vez.
- KEK = Argon2id(senha mestra UTF-8, salt 16 B aleatório, m, t, p) → 32 B.
- VK embrulhada: AES-256-GCM(KEK, nonce 12 B aleatório, VK, AAD = cabeçalho).
- Corpo: AES-256-GCM(VK, nonce 12 B novo a cada gravação, JSON dos itens, AAD = cabeçalho).
- Arquivo `vault.cofre` em `noBackupFilesDir`:
  `magic "COFRE1" | versão u8 | m_KiB u32 | t u32 | p u8 | salt 16 | nonceVK 12 | VKcifrada 32+16 | nonceCorpo 12 | corpo+tag`.
  AAD do embrulho da VK = cabeçalho até `nonceVK` inclusive. AAD do corpo = cabeçalho até `VKcifrada` inclusive. Adulterar parâmetros, salt ou chave embrulhada quebra a abertura.
- Antes de chamar o Argon2: validar magic, versão e limites (`m` 64–1024 MiB, `t` 1–20, `p` 1–4, tamanho do arquivo ≤ 16 MiB); fora disso → "arquivo inválido" (evita OOM/travamento com backup forjado).
- Gravação atômica com `androidx.core.util.AtomicFile` (tmp + fsync + rename).
- Troca de senha mestra: gera VK **nova**, novo salt, recifra o corpo e refaz o `bio.bin` (só reembrulhar deixaria backups antigos + senha antiga abrindo tudo que vier depois).
- Senha errada e arquivo adulterado → `AEADBadTagException` → mesma mensagem genérica "Senha incorreta ou arquivo danificado".
- Zerar `ByteArray` de KEK/VK/senha após uso (`fill(0)`). Limite honesto: senha mestra e campos dos itens passam por `String` na UI Compose enquanto o cofre está aberto (mesmo limite de Bitwarden/KeePassDX); ao bloquear, o repositório em memória é descartado e a VK zerada.

**Argon2id — parâmetros:** m = 64 MiB fixo (mínimo); na criação do cofre, calibrar `t` (≥ 2) para a derivação levar 0,5–0,8 s no aparelho (deixa folga para o desbloqueio total < 1 s). Se `t=2` já passar de 0,8 s, manter `t=2`. Parâmetros gravados no cabeçalho; recalibrar só na troca de senha.

**Argon2id — biblioteca (ponto aberto para o builder):** argon2kt 1.6.0 (JNI do Argon2 de referência, release set/2024, repo ativo) vs BouncyCastle `bcprov-jdk18on` 1.87 (Java puro, mantido). Decidir por benchmark no aparelho com m = 64 MiB: escolher a que alcança maior `t` na janela de tempo; empate → BouncyCastle (mantido, testável na JVM). Ambas validadas contra vetor conhecido (RFC 9106 §5.3 se a API aceitar secret/AD; senão vetores do repositório de referência `phc-winner-argon2`).

### 6.2 Biometria

- Chave Keystore AES-256-GCM `cofre_bio`: `setUserAuthenticationRequired(true)`, `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)`, `setInvalidatedByBiometricEnrollment(true)`, `setIsStrongBoxBacked(true)` com fallback para TEE em `StrongBoxUnavailableException`.
- Ativar: BiometricPrompt com `CryptoObject(cipher ENCRYPT)` → cifra a VK → `bio.bin` em `noBackupFilesDir`.
- Desbloquear: BiometricPrompt com `CryptoObject(cipher DECRYPT, IV salvo)` → VK.
- `KeyPermanentlyInvalidatedException` (digital nova) → apaga `bio.bin` e a chave, exige senha mestra, oferece reativar.
- Senha mestra obrigatória quando: `Settings.Global.BOOT_COUNT` mudou desde o último desbloqueio por senha; ou passaram 72 h (decisão minha) medidas com `SystemClock.elapsedRealtime()` dentro do mesmo boot (mudar a hora do sistema não pula a regra). Estado em arquivo em `noBackupFilesDir`.

### 6.3 Proteções do app

- Bloqueio ao sair: `ProcessLifecycleOwner` `ON_STOP` → bloqueia (zera VK, descarta itens, navega para tela de bloqueio). Exceção explícita enquanto o seletor de arquivos (SAF) de export/import está aberto.
- Bloqueio por inatividade: 2 min sem toque (padrão, decisão minha; ajustável em Ajustes: 30 s / 1 / 2 / 5 min).
- `FLAG_SECURE` na janela inteira desde `onCreate`; `setRecentsScreenshotEnabled(false)` em API 33+.
- Clipboard: `ClipDescription.EXTRA_IS_SENSITIVE` (chave literal `android.content.extra.IS_SENSITIVE` abaixo da API 33); limpar após 30 s com `clearPrimaryClip()` (API 28+) a partir de corrotina no escopo do `Application`, independente de bloqueio. Verificar no aparelho que a limpeza funciona com o app em segundo plano.
- Sem logs: nenhum `android.util.Log` no código; R8 `-assumenosideeffects` para `Log`; CI falha se achar `Log.` em `app/src/main`.
- Estado salvo: proibido `rememberSaveable`/`SavedStateHandle` com segredo. Navegação só com ID (UUID).
- Backoff de senha errada (persistido): 1–3 erros sem espera; 4º → 30 s; depois dobra a cada erro, teto 15 min. Contador zera no acerto. Prazo medido em `elapsedRealtime` + `BOOT_COUNT`; após reboot o prazo recomeça pelo valor do contador (reiniciar não zera).
- Acessibilidade e sobreposição (malware sem root): `setHideOverlayWindows(true)` (API 31, permissão normal `HIDE_OVERLAY_WINDOWS`); `setAccessibilityDataSensitive` na raiz (API 34); `filterTouchesWhenObscured`; aviso discreto se houver serviço de acessibilidade de terceiros ativo.
- Teclado: campos de segredo com tipo senha e sem aprendizado personalizado (`IME_FLAG_NO_PERSONALIZED_LEARNING`); usuário/notas também sem aprendizado.
- Manifesto: sem `INTERNET` (com `tools:node="remove"` por segurança), `allowBackup="false"`, `dataExtractionRules` excluindo tudo; exportados só a Activity launcher e o `ProfileInstallReceiver` do Baseline Profile (protegido pela permissão `DUMP`) — o check da CI aceita exatamente esses dois.
- Variante debug com `applicationIdSuffix ".debug"`: nunca toca no cofre real.

### 6.4 Gerador e medidor

- Gerador: `SecureRandom`, comprimento 8–64 (padrão 20), classes maiúsculas/minúsculas/dígitos/símbolos, garante ≥ 1 de cada classe ativa, amostragem sem viés de módulo.
- Medidor (decisão minha): entropia estimada por tamanho do alfabeto usado × comprimento, com penalidade para repetições e sequências; 4 níveis. Sem dicionário na v1.

### 6.5 Backup

- Exportar = cópia do `vault.cofre` atual via SAF (`ACTION_CREATE_DOCUMENT`), nome `cofre-backup-AAAA-MM-DD.cofre`. Já é cifrado com a senha mestra.
- Importar (decisão minha: substituir, não mesclar): escolher arquivo → pedir a senha daquele backup → validar → confirmar substituição → grava como cofre atual. Disponível também no primeiro uso (cenário celular perdido).
- Aviso no app e no README: esquecer a senha mestra = perder os dados; backups antigos abrem com a senha antiga.

### 6.6 Item

`id` (UUID), `title`, `username`, `password`, `url`, `notes`, `category`, `favorite`, `createdAt`, `updatedAt`. Categorias fixas na v1 (decisão minha): Login, Cartão, Nota, Wi-Fi, Outro.

## 7. UI e animação

- Preto `#000000` de fundo; superfícies em cinzas muito escuros; texto branco/cinza; um acento. Tipografia limpa. Detalhes ficam para o agente de UI seguindo `frontend-design-rules`.
- Telas: Boas-vindas/criar senha (com aviso de não-recuperação), Bloqueio, Lista (busca fixa com desfoque, chips de categoria, seção de favoritos), Detalhe, Criar/Editar, Gerador (sheet), Ajustes (biometria, tempo de bloqueio, exportar/importar, trocar senha, versão).
- Molas (`spring`) em todas as transições; `SharedTransitionLayout` lista → detalhe; predictive back; haptics em ações (copiar, favoritar, apagar, erro de senha).
- Desfoque: Haze (`dev.chrisbanes.haze`, confirmar versão 2.2.0 vs 2.3.0).
- 120 Hz: pedir o modo de maior taxa (`preferredDisplayModeId`) e verificar no Xiaomi.
- Desempenho: Baseline Profile; R8 full mode; medir com `adb shell am start -W -S` e `dumpsys gfxinfo framestats`.

## 8. Repositório, CI e releases

- Gradle Kotlin DSL; versões exatas no `libs.versions.toml`; Gradle dependency verification (`verification-metadata.xml` com SHA-256) e dependency locking como "lockfile"; validação do Gradle wrapper.
- Conventional Commits; SemVer; release-please (googleapis/release-please-action) gera CHANGELOG, PR de release e tag `vX.Y.Z`. `versionCode = major*10000 + minor*100 + patch`.
- Workflows (actions fixadas por SHA, `permissions` mínimas):
  - `ci.yml` (PR e push em main): Android Lint, ktlint, testes JVM, build release sem assinatura, checagem do manifesto mesclado do APK (falha se houver `android.permission.INTERNET` ou componente exportado fora da lista), checagem de `Log.`.
  - `release.yml` (push em main): job release-please; se `release_created`, três jobs em runners separados: `build` (testes e `assembleRelease` sem secrets nem Environment, sobe o APK não assinado como artefato), `sign` (Environment `release` com aprovação manual, sem Gradle e sem `contents: write`; assina com `apksigner`, v2+v3, a keystore dos secrets vira arquivo temporário apagado no fim do passo; confere o pin do certificado) e `publish` (sem secrets, `contents: write`) que anexa `cofre-X.Y.Z.apk` e `cofre-X.Y.Z.apk.sha256` à Release. Tudo no mesmo workflow porque tag/PR criados com `GITHUB_TOKEN` não disparam outros workflows. Sem PAT.
  - CodeQL (java-kotlin), Dependabot (gradle + github-actions), secret scanning + push protection.
- Ruleset em `main`: PR obrigatório, checks obrigatórios, sem force-push nem deleção; o admin pode dar bypass só via PR (necessário para o PR de release do release-please, que não recebe checks por ser criado com `GITHUB_TOKEN`) — decisão minha. Ruleset em tags `v*`: bloqueia atualizar e apagar (criação liberada para o release-please).
- Keystore: gerada uma vez no PC com `keytool` (RSA 4096, validade 50 anos); vai para secrets do Environment `release`; backup cifrado (arquivo cifrado com senha forte) guardado pelo dono fora do PC; cópia local apagada depois. Senha da keystore guardada pelo dono fora deste app.

## 9. Instalação e atualização

- Primeira instalação: APK assinado da CI v1.0.0 via `adb install`, com SHA-256 conferido contra o `.sha256` da Release (nunca um debug assinado com outra chave). No Xiaomi: depuração USB + "Instalar via USB". README publica o fingerprint SHA-256 do certificado de assinatura.
- Obtainium (oficial: GitHub/IzzyOnDroid/F-Droid) acompanhando `https://github.com/EliaxZen/cofre`, filtro de asset `cofre-.*\.apk`. Repo público, sem token.
- Teste de atualização: publicar v1.0.1 e confirmar que chega e instala pelo Obtainium.

## 10. Testes

- JVM: ida e volta do formato; senha errada; byte adulterado no cabeçalho, na VK embrulhada e no corpo; arquivo truncado; nonce diferente a cada gravação; vetor conhecido AES-256-GCM (NIST/Wycheproof) contra o provider; vetor Argon2id; gerador (comprimento, classes, sem viés grosseiro); backoff; busca; export→import ida e volta.
- Instrumentado no aparelho: Argon2 se for JNI; propriedades da chave Keystore (nível de segurança).
- `qa-check` (lista fechada): fluxos v1; biometria (incl. digital nova invalida); bloqueio ao sair e por inatividade; senha após reboot; `FLAG_SECURE` e Recentes; clipboard limpo em 30 s; backoff; exportar → limpar dados → importar; sem `INTERNET` no APK; metas de desempenho.
- `security-review` antes de cada release; revisor de segurança independente antes da v1.0.0.

## 11. Pré-requisitos do dono

- Instalar Android SDK em `C:\Android\sdk` (download do Google, com OK do dono).
- Celular conectado por USB com depuração USB e "Instalar via USB".
- Conta GitHub com 2FA/passkey.
- Guardar fora do PC: backup cifrado da keystore e a senha dela.
- Se a regra ASR `01443614` bloquear o build: o dono roda `Add-MpPreference -AttackSurfaceReductionOnlyExclusions` para a pasta indicada.

## 12. Fica para o builder

Escolha da lib Argon2 por benchmark; `p` do Argon2 (padrão 1); cor de acento e fonte; detalhes de layout e curvas de mola; detalhes do medidor; estrutura interna de cada pacote.
