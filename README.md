# Cofre

Cofre é um cofre de senhas para Android, 100% local. Sem conta, sem servidor, sem nuvem, sem sincronização e sem permissão de internet: os dados ficam cifrados no aparelho e só saem se você exportar um backup. Uso pessoal, um usuário, um aparelho.

## Aviso honesto

Cofre é um app caseiro e **não passou por auditoria externa**, ao contrário de Bitwarden ou KeePassDX. Se você precisa de um gerenciador de senhas com histórico público de auditorias, use um deles. O código é aberto justamente para que qualquer pessoa possa ler e conferir.

## Ameaças

| Ameaça | Coberta? | O que o app faz |
|---|---|---|
| Celular roubado ou perdido | Sim | Cofre cifrado (Argon2id com 64 MiB ou mais, depois AES-256-GCM). Bloqueio ao sair do app e por inatividade. Senha mestra após reiniciar e a cada 72 h. As 3 primeiras senhas erradas seguidas não têm espera; a partir da 4ª, espera de 30 s que dobra a cada erro, até 15 min. `allowBackup=false`. Digital opcional: a chave do cofre (aleatória, 256 bits) fica embrulhada por uma chave do Android Keystore (StrongBox quando o aparelho tem, senão TEE) que exige biometria e é invalidada se uma nova digital for cadastrada. A senha mestra continua obrigatória após reiniciar e a cada 72 h. O AES-256-GCM usa um nonce novo a cada gravação. |
| Malware no celular | Sim, sem privilégio de sistema | Dados só no sandbox do app. Área de transferência marcada como sensível e limpa em 30 s. `FLAG_SECURE`. Ficam exportados só a Activity launcher, o `ProfileInstallReceiver` (Baseline Profile) e o `CofreAutofillService` (protegido pela permissão `BIND_AUTOFILL_SERVICE`, que só o sistema tem). |
| Atualização maliciosa | Sim, com limite | O Android só aceita APK assinado com a mesma chave. A chave de assinatura fica só nos secrets do Environment `release` do GitHub, com aprovação manual. Actions fixadas por SHA, Dependabot, dependências do Gradle com hash verificado e travadas em lockfile. Sem atualização de código pelo ar. |
| Alguém olhando a tela | Sim | Senhas mascaradas por padrão (revelar exige toque). `FLAG_SECURE`. Prévia em Recentes oculta. |
| PC de desenvolvimento comprometido | Sim | Build de release só na CI. A chave de assinatura não fica no PC. Dependências mínimas, com hash verificado. Secret scanning, push protection e CodeQL. Depois da configuração inicial: sem sessão do GitHub/`gh` no PC (as releases são aprovadas só pelo celular) e depuração USB desligada no celular. |
| Root ou malware com privilégio de sistema | **Não** | Quem controla o sistema lê a memória e a tela. Fora do escopo. |
| Sessão do GitHub no celular | **Não** | Quem tomar a sessão do GitHub do celular pode publicar uma atualização assinada. Proteja a conta com 2FA ou passkey. |

## Esqueceu a senha mestra?

Regra sem exceção:

> quem esquecer a senha mestra perde os dados. Não existe porta dos fundos.

Não há recuperação, reset nem chave de emergência. Backups antigos abrem com a senha que valia quando foram feitos.

## Instalar

Cofre não está em nenhuma loja. Instale e atualize com o [Obtainium](https://obtainium.imranr.dev/):

1. No Obtainium, toque em **Adicionar app**.
2. URL: `https://github.com/EliaxZen/cofre`
3. Em **Filtrar APKs por expressão regular** (filtro de asset), use: `^cofre-.*\.apk$` (com as âncoras, para não pegar também o arquivo `.apk.sha256`)
4. Instale. As próximas versões chegam pelo próprio Obtainium.

### Conferir o certificado

Primeira instalação (por exemplo via adb): baixe junto o `cofre-<tag>.apk.sha256` publicado em cada release e confira o hash do APK. No Windows: `certutil -hashfile cofre-<tag>.apk SHA256`; no Linux/macOS: `sha256sum cofre-<tag>.apk`. O resultado deve ser igual ao do arquivo `.sha256`. Isso só prova que o download não foi corrompido; quem prova a origem é o certificado.

Instalações seguintes e conferência do certificado: o Android só aceita atualização assinada pela mesma chave. Para ver o certificado no PC, com as build-tools do Android:

```
apksigner verify --print-certs cofre-X.Y.Z.apk
```

O `SHA-256 digest` impresso deve ser igual a este:

```
400a20882d89b917ba0ce6803c9dbc3f5b3d7e4d4a76c1b7c5623d9d2b66fd1d
```

Se o fingerprint mudar numa versão futura, não instale.

## Preenchimento automático

O Cofre é um serviço de preenchimento automático do Android. Tudo é local: sem rede, sem nuvem.

### Ativar

- Nos Ajustes do Cofre, toque em **Preenchimento automático**. Isso abre a tela **Serviço preferido** do sistema; escolha **Cofre**. No Android 17 / HyperOS (testado) não aparece diálogo de confirmação.
- Chrome: em Configurações → Senhas e preenchimento automático, ligue **Preencher usando outro serviço** e reinicie o Chrome.
- Em cada item, toque em **Adicionar site** (ou no botão de sugestão a partir do Endereço) para vincular o site ao preenchimento. O campo Endereço sozinho não vincula nada em itens novos. Itens que já vinham da v1 continuam vinculados pelo Endereço.

### Como funciona no dia a dia

- **Preencher**: toque no campo de login. Se o cofre estiver bloqueado, o pop-up mostra "Desbloquear o Cofre"; depois de desbloquear, o pop-up volta com o item e você toca nele (é um segundo toque, limite da API do Android).
- **Primeira vez em um app**: o Cofre mostra o pacote, o nome informado pelo app e a assinatura, e só preenche depois de você tocar em **Associar e preencher**. Se a assinatura do app mudar, avisa e pede confirmação.
- **Sites**: em itens novos, vincule o site com **Adicionar site** no editor do item. O campo Endereço sozinho não vincula. Itens que vieram da v1 continuam vinculados pelo Endereço (só `https://` ou o nome do site).
- **Salvar**: depois de um login ou cadastro em um app ou site reconhecido, o Android oferece "Salvar senha no Cofre". A tela do Cofre mostra o que será salvo e, se já existe um item igual, mostra a diferença antes de **Atualizar senha**.
- Um campo numérico mascarado (como o CVV de um cartão) pode mostrar "Desbloquear o Cofre". Isso não entrega nenhum dado nem oferece salvar.

### Navegadores reconhecidos

Só navegadores cujo certificado está na lista `app/src/main/assets/browsers.json`. Hoje é apenas o **Chrome**. Firefox, Brave, Edge, Samsung Internet, Mi Browser, o navegador AOSP e DuckDuckGo ficam fora da lista até o certificado ser coletado com `scripts/collect-browser-certs.sh`.

### Limites

- Navegadores fora da lista acima não recebem preenchimento nem oferecem salvar.

- Sem sugestão no teclado (inline): o aparelho testado não oferece isso ao Cofre. Aparece só o pop-up do sistema.
- Com o cofre bloqueado, o pop-up mostra só "Desbloquear o Cofre", sem nenhum dado.
- Apps sem ícone na tela inicial não recebem preenchimento: o Cofre só enxerga apps com launcher e navegadores (`<queries>`).
- Ao preencher, a senha passa pelo sistema (Binder) até o app de destino. Um serviço de acessibilidade de terceiros pode ler a tela e a senha preenchida; o Cofre não impede isso.
- A associação entre app e site aparece como "não verificada pelo site". Não há Digital Asset Links porque o app não tem rede.
- No HyperOS, se o serviço não responder em segundo plano, libere o Cofre da economia de bateria e ative o início automático (autostart) nas configurações do app.

## Backup e restauração

- **Exportar:** no app, escolha exportar backup. O app grava uma cópia do cofre atual em `cofre-backup-AAAA-MM-DD.cofre`, no local que você escolher. O arquivo já está cifrado com a sua senha mestra.
- **Restaurar:** escolha o arquivo, informe a senha mestra *daquele* backup, confirme. A restauração **substitui** o cofre atual, não mescla. Também funciona na primeira abertura, em um celular novo.
- Guarde backups fora do celular. Sem o backup e sem a senha, um celular perdido leva os dados junto.

## Desempenho

Metas: abertura a frio abaixo de 1 s, desbloqueio abaixo de 1 s, 60 a 120 fps sem quedas. O Argon2id é calibrado para 500 a 800 ms no aparelho.

Medido em um POCO X7 Pro (Android 17, tela de até 120 Hz), com o release assinado com a chave de debug e um cofre de 500 itens:

| Medida | Meta | Resultado |
| --- | --- | --- |
| Abertura a frio (`am start -W -S`, 5 vezes) | < 1 s | mediana 235 ms (223 a 583 ms) com o Baseline Profile compilado; 264 ms (225 a 377 ms) sem compilar |
| Desbloqueio por senha, 500 itens | < 1 s | 698 a 810 ms em 6 medições (Argon2id 667 a 740 ms, t = 13) |
| Quadros com jank na rolagem da lista (`dumpsys gfxinfo`) | < 1 % | só rolagem: mediana 0,83 % em 5 execuções (0,59; 0,76; 0,83; 1,05; 1,08 %), duas delas acima de 1 %; 99º percentil de 13 ms. A primeira medição (1,28 %) incluía abrir um item e voltar, então não é comparável |
| Taxa de atualização | máxima da tela | 120 Hz ativos com o app em primeiro plano |

Biblioteca do Argon2id: a escolha seguiu o critério do projeto (maior `t` em até 800 ms, m = 64 MiB, p = 1, mediana de 5 execuções neste aparelho). O argon2kt 1.6.0 (nativo) chega a t = 10 em 610 ms. O BouncyCastle 1.87 (Java puro) passa de 800 ms já em t = 2 (752 ms em t = 2, 1093 ms em t = 3). Por isso o app usa o argon2kt. O BouncyCastle ficou só nos testes, como referência: o vetor do RFC 9106 roda na JVM com ele, e os testes instrumentados conferem que o argon2kt dá o mesmo resultado, inclusive no vetor do `phc-winner-argon2`.

O `t` é calibrado ao criar o cofre: duas medições em t = 4, vale a mais lenta, e o alvo é 600 ms (um terço da janela de 500 a 800 ms), porque a CPU varia cerca de 30 % entre a medição e o desbloqueio. No aparelho isso deu t = 13 e uma derivação de 667 a 740 ms. O `t` fica gravado no cabeçalho. Jank: tirar o blur (Haze) da barra deu mediana 0,69 % (3 execuções: 0,69; 0,69; 1,04 %) e limitar a renderização a 60 fps deu mediana 1,63 % (0,55; 1,63; 2,25 %). A causa da variação entre execuções não foi identificada. Para repetir o benchmark: `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=io.github.eliaxzen.cofre.perf.Argon2BenchmarkTest`. O Baseline Profile fica em `app/src/release/generated/baselineProfiles`; para regerar, com o aparelho conectado e desbloqueado: `./gradlew :app:generateReleaseBaselineProfile`.

## Compilar

Requisitos: JDK 17 e Android SDK (compileSdk 37). O wrapper do Gradle baixa o Gradle certo.

```
./gradlew assembleDebug        # APK de debug
./gradlew testDebugUnitTest    # testes unitários
./gradlew ktlintCheck lint     # estilo e lint
./gradlew assembleRelease      # release (sem assinatura, a menos que COFRE_KEYSTORE_PATH exista)
```

A CI monta e testa o release sem nenhum secret e só depois assina o APK, num passo isolado com `apksigner`.

Benchmark e Baseline Profile: as variantes `benchmarkRelease` e `nonMinifiedRelease` usam o pacote `io.github.eliaxzen.cofre.perf` (sufixo `.perf`) e trazem o `PerfSeedReceiver`, que cria um cofre de teste com `pm clear` e só aceita broadcast do `adb shell` (permissão `DUMP`). **Nunca rode o benchmark nem o gerador de Baseline Profile num aparelho com o cofre real**: use um aparelho ou emulador de teste. O perfil gerado fica em `app/src/release/generated/baselineProfiles` e vale para o release real, porque os arquivos de perfil citam classes e não o id do pacote.

As dependências são verificadas: `gradle/verification-metadata.xml` guarda o SHA-256 de cada artefato e os `*.lockfile` travam as versões resolvidas. Se uma dependência não bate, o build falha. Para atualizar uma dependência, regenere os dois e revise o diff. Os PRs do Dependabot falham na verificação até que `verification-metadata.xml` e os lockfiles sejam regenerados com esse mesmo comando:

```
./gradlew --write-locks --write-verification-metadata sha256 help assembleRelease testDebugUnitTest lint ktlintCheck assembleDebug assembleDebugAndroidTest :baselineprofile:assemble :app:assembleBenchmarkRelease :app:assembleNonMinifiedRelease :app:dependencies
```

## Licenças

O app embarca a [Public Suffix List](https://publicsuffix.org/), sob a [Mozilla Public License 2.0](https://www.mozilla.org/MPL/2.0/), sem modificação (`app/src/main/assets/public_suffix_list.dat`, com o `.sha256` ao lado). Versão da lista: 2026-12-18. A cada release, rode `scripts/update-psl.sh` e confira com `scripts/check-psl.sh`; a lista não deve passar de 180 dias.

## Compatibilidade de formato

- O corpo do cofre agora é `{"v":2,"items":[…]}`. O cabeçalho `COFRE1` não mudou.
- A v1.0.0 não abre um cofre gravado pela v2: falha fechada, sem apagar nada.
- Backups da v1 abrem na v2. Backups da v2 não abrem na v1.
- **Não há volta**: o cofre é convertido para o formato v2 na primeira gravação depois da atualização (criar, editar ou apagar um item, trocar a senha ou importar). Não existe cópia automática do cofre antigo. **Exporte um backup em Ajustes antes de atualizar da v1 para a v2.**

## Errata da v1 e verificação do APK

- Os arquivos do cofre ficam em `filesDir` (não em `noBackupFilesDir`). `allowBackup=false` e `dataExtractionRules` excluem tudo do backup do sistema.
- O `PerfSeedReceiver` é exportado só nas variantes `benchmarkRelease` e `nonMinifiedRelease`, nunca no release real.
- Para conferir os componentes exportados e as permissões do APK: `scripts/check-apk.sh app/build/outputs/apk/release/app-release-unsigned.apk` (imprime `check-apk OK:`).

## Como as releases funcionam

1. Commits seguem Conventional Commits. O release-please abre e mantém um PR de release com versão e changelog.
2. Esses PRs de release **não recebem CI**. O dono os mergeia por PR, com bypass de admin.
3. O merge cria a tag e dispara o job de release. Ele só roda depois da **aprovação do dono no Environment `release`**, que guarda a chave de assinatura.
4. O job compila e assina o APK `cofre-<tag>.apk` (com o `.sha256`) e o anexa à release no GitHub, de onde o Obtainium o busca.

A `main` só aceita mudanças por PR.
