# Cofre

Cofre é um cofre de senhas para Android, 100% local. Sem conta, sem servidor, sem nuvem, sem sincronização e sem permissão de internet: os dados ficam cifrados no aparelho e só saem se você exportar um backup. Uso pessoal, um usuário, um aparelho.

## Aviso honesto

Cofre é um app caseiro e **não passou por auditoria externa**, ao contrário de Bitwarden ou KeePassDX. Se você precisa de um gerenciador de senhas com histórico público de auditorias, use um deles. O código é aberto justamente para que qualquer pessoa possa ler e conferir.

## Ameaças

| Ameaça | Coberta? | O que o app faz |
|---|---|---|
| Celular roubado ou perdido | Sim | Cofre cifrado (Argon2id com 64 MiB ou mais, depois AES-256-GCM). Bloqueio ao sair do app e por inatividade. Senha mestra após reiniciar e a cada 72 h. Espera crescente a cada senha errada. `allowBackup=false`. |
| Malware no celular | Sim, sem privilégio de sistema | Dados só no sandbox do app. Área de transferência marcada como sensível e limpa em 30 s. `FLAG_SECURE`. Só a Activity launcher fica exportada (mais o receptor do Baseline Profile). |
| Atualização maliciosa | Sim, com limite | O Android só aceita APK assinado com a mesma chave. A chave de assinatura fica só nos secrets do Environment `release` do GitHub, com aprovação manual. Actions fixadas por SHA, Dependabot, dependências do Gradle com hash verificado e travadas em lockfile. Sem atualização de código pelo ar. |
| Alguém olhando a tela | Sim | Senhas mascaradas por padrão (revelar exige toque). `FLAG_SECURE`. Prévia em Recentes oculta. |
| PC de desenvolvimento comprometido | Sim | Build de release só na CI. A chave de assinatura não fica no PC. Dependências mínimas, com hash verificado. Secret scanning, push protection e CodeQL. |
| Root ou malware com privilégio de sistema | **Não** | Quem controla o sistema lê a memória e a tela. Fora do escopo. |
| Sessão do GitHub no celular | **Não** | Quem tomar a sessão do GitHub do celular pode publicar uma atualização assinada. Proteja a conta com 2FA ou passkey. |

## Esqueceu a senha mestra?

quem esquecer a senha mestra perde os dados. Não existe porta dos fundos.

Não há recuperação, reset nem chave de emergência. Backups antigos abrem com a senha que valia quando foram feitos.

## Instalar

Cofre não está em nenhuma loja. Instale e atualize com o [Obtainium](https://obtainium.imranr.dev/):

1. No Obtainium, toque em **Adicionar app**.
2. URL: `https://github.com/EliaxZen/cofre`
3. Em **Filtrar APKs por expressão regular** (filtro de asset), use: `cofre-.*\.apk`
4. Instale. As próximas versões chegam pelo próprio Obtainium.

### Conferir o certificado

Antes do primeiro uso, confira se o APK foi assinado pela chave do dono. No celular, o Obtainium mostra o certificado. No PC, com as build-tools do Android:

```
apksigner verify --print-certs cofre-X.Y.Z.apk
```

O `SHA-256 digest` impresso deve ser igual a este:

```
SHA-256 do certificado: a definir na Task 12, passo 3
```

> Marcador provisório: o fingerprint é publicado aqui depois que a chave de assinatura é gerada. Enquanto estiver assim, não há como conferir; não confie em um APK de origem desconhecida.

Se o fingerprint mudar numa versão futura, não instale.

## Backup e restauração

- **Exportar:** no app, escolha exportar backup. O app grava uma cópia do cofre atual em `cofre-backup-AAAA-MM-DD.cofre`, no local que você escolher. O arquivo já está cifrado com a sua senha mestra.
- **Restaurar:** escolha o arquivo, informe a senha mestra *daquele* backup, confirme. A restauração **substitui** o cofre atual, não mescla. Também funciona na primeira abertura, em um celular novo.
- Guarde backups fora do celular. Sem o backup e sem a senha, um celular perdido leva os dados junto.

## Desempenho

Metas: abertura a frio abaixo de 1 s, desbloqueio abaixo de 1 s, 60 a 120 fps sem quedas. O Argon2id é calibrado para 500 a 800 ms no aparelho.

> Números medidos: a preencher pela Task 11 (aparelho, versão do Android, abertura a frio, desbloqueio, parâmetros do Argon2id).

## Compilar

Requisitos: JDK 17 e Android SDK (compileSdk 37). O wrapper do Gradle baixa o Gradle certo.

```
./gradlew assembleDebug        # APK de debug
./gradlew testDebugUnitTest    # testes unitários
./gradlew ktlintCheck lint     # estilo e lint
./gradlew assembleRelease      # release (sem assinatura, a menos que COFRE_KEYSTORE_PATH exista)
```

As dependências são verificadas: `gradle/verification-metadata.xml` guarda o SHA-256 de cada artefato e os `*.lockfile` travam as versões resolvidas. Se uma dependência não bate, o build falha. Para atualizar uma dependência, regenere os dois e revise o diff:

```
./gradlew --write-locks --write-verification-metadata sha256 help assembleRelease testDebugUnitTest lint ktlintCheck assembleDebug assembleDebugAndroidTest :app:dependencies
```

## Como as releases funcionam

1. Commits seguem Conventional Commits. O release-please abre e mantém um PR de release com versão e changelog.
2. Esses PRs de release **não recebem CI**. O dono os mergeia por PR, com bypass de admin.
3. O merge cria a tag e dispara o job de release. Ele só roda depois da **aprovação do dono no Environment `release`**, que guarda a chave de assinatura.
4. O job compila e assina o APK `cofre-<tag>.apk` (com o `.sha256`) e o anexa à release no GitHub, de onde o Obtainium o busca.

A `main` só aceita mudanças por PR.
