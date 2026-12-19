package io.github.eliaxzen.cofre.ui.screens

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.BuildConfig
import io.github.eliaxzen.cofre.crypto.StrengthMeter
import io.github.eliaxzen.cofre.security.BiometricUnlocker
import io.github.eliaxzen.cofre.ui.components.CategoryChips
import io.github.eliaxzen.cofre.ui.components.CofreTextField
import io.github.eliaxzen.cofre.ui.components.Haptics
import io.github.eliaxzen.cofre.ui.components.PrimaryButton
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.vault.ImportResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.CharBuffer
import java.time.LocalDate

private const val MAX_BACKUP_SIZE = 16 * 1024 * 1024

private val LOCK_OPTIONS = listOf("30 s" to 30_000L, "1 min" to 60_000L, "2 min" to 120_000L, "5 min" to 300_000L)

private fun readBackupFile(
    context: Context,
    uri: Uri,
): ByteArray? =
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                if (out.size() > MAX_BACKUP_SIZE) return null
            }
            out.toByteArray()
        }
    } catch (_: IOException) {
        null
    }

/** A failed export must not leave an empty or truncated file that looks like a backup. */
private suspend fun discardExport(
    context: Context,
    uri: Uri,
) = withContext(Dispatchers.IO + NonCancellable) {
    try {
        DocumentsContract.deleteDocument(context.contentResolver, uri)
    } catch (_: Exception) {
        // best effort: the provider may not support delete
    }
}

private fun swap(
    old: CharArray,
    new: String,
): CharArray {
    old.fill('\u0000')
    return new.toCharArray()
}

private suspend fun persistBiometricFlag(
    graph: AppGraph,
    on: Boolean,
): Boolean =
    withContext(Dispatchers.IO) {
        try {
            graph.security.update { it.copy(biometricEnabled = on) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

@Composable
fun SettingsScreen(
    graph: AppGraph,
    unlocker: BiometricUnlocker,
    onBack: () -> Unit,
    onAutofill: () -> Unit,
) {
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bioAvailable = remember { unlocker.isAvailable() }
    var bio by remember { mutableStateOf(graph.security.read().biometricEnabled) }
    var bioBusy by remember { mutableStateOf(false) }
    var offerBio by remember { mutableStateOf(false) }
    var autoMs by remember { mutableLongStateOf(graph.security.read().autoLockMs) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    // Secrets stay in CharArrays held in plain remember (never saveable) and are wiped after use.
    var changing by remember { mutableStateOf(false) }
    var oldPw by remember { mutableStateOf(CharArray(0)) }
    var newPw by remember { mutableStateOf(CharArray(0)) }
    var confirmPw by remember { mutableStateOf(CharArray(0)) }
    var pwBusy by remember { mutableStateOf(false) }

    var importBytes by remember { mutableStateOf<ByteArray?>(null) }
    var importPw by remember { mutableStateOf(CharArray(0)) }
    var importError by remember { mutableStateOf<String?>(null) }
    var importBusy by remember { mutableStateOf(false) }

    val slot = remember { arrayOfNulls<CompletableDeferred<Uri?>>(1) }
    val createLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { slot[0]?.complete(it) }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { slot[0]?.complete(it) }

    DisposableEffect(Unit) {
        onDispose {
            slot[0]?.complete(null) // never leave suspendFor waiting
            oldPw.fill('\u0000')
            newPw.fill('\u0000')
            confirmPw.fill('\u0000')
            importPw.fill('\u0000')
        }
    }

    fun fail(text: String) {
        error = text
        message = null
        Haptics.reject(view)
    }

    /** The vault key changed: bio.bin wraps a stale key, so remove it first and let the user re-enable it. */
    suspend fun invalidateBiometrics() {
        val was = bio
        unlocker.disable()
        // The stored flag must match bio.bin (now gone): retry once, then tell the user.
        if (!persistBiometricFlag(graph, false) && !persistBiometricFlag(graph, false)) {
            fail("Não foi possível atualizar o estado da biometria. Desative e ative de novo em Ajustes.")
        }
        bio = false
        offerBio = was && bioAvailable
    }

    fun enableBiometrics() {
        if (bioBusy) return
        bioBusy = true
        error = null
        graph.autoLock.suspendFor {
            try {
                val vk = graph.repo.currentVaultKeyCopy() // enable() takes ownership and wipes it
                val enabled = vk != null && unlocker.enable(vk)
                val saved = enabled && persistBiometricFlag(graph, true)
                if (enabled && !saved) unlocker.disable()
                bio = saved
                if (saved) offerBio = false else fail("Não foi possível ativar a biometria.")
            } finally {
                bioBusy = false
            }
        }
    }

    fun disableBiometrics() {
        unlocker.disable()
        bio = false
        scope.launch {
            // NonCancellable: leaving the screen must not leave the flag true while bio.bin is gone.
            val saved = withContext(NonCancellable) { persistBiometricFlag(graph, false) }
            if (!saved) fail("Não foi possível salvar a preferência de biometria.")
        }
    }

    fun setAutoLock(ms: Long) {
        scope.launch {
            if (graph.setAutoLockMs(ms)) autoMs = ms else fail("Não foi possível salvar o tempo de bloqueio.")
        }
    }

    fun saf(
        start: () -> Unit,
        body: suspend (Uri) -> Unit,
    ) {
        if (slot[0]?.isActive == true) return
        val result = CompletableDeferred<Uri?>()
        slot[0] = result
        error = null
        message = null
        graph.autoLock.suspendFor {
            try {
                try {
                    start()
                } catch (_: android.content.ActivityNotFoundException) {
                    fail("Nenhum seletor de arquivos disponível neste aparelho.")
                    return@suspendFor
                }
                val uri = result.await() ?: return@suspendFor
                body(uri)
            } finally {
                result.complete(null)
            }
        }
    }

    fun export() =
        saf({ createLauncher.launch("cofre-backup-${LocalDate.now()}.cofre") }) { uri ->
            try {
                // Provider I/O (possibly cloud-backed) stays off the main thread.
                // Only a write that did not finish (open/write/flush/close) may delete the document.
                val written =
                    withContext(Dispatchers.IO) {
                        var done = false
                        try {
                            val out = context.contentResolver.openOutputStream(uri, "wt")
                            if (out != null) {
                                out.use { graph.repo.exportTo(it) }
                                done = true
                            }
                        } finally {
                            if (!done) discardExport(context, uri)
                        }
                        done
                    }
                if (!written) {
                    fail("Não foi possível gravar o arquivo.")
                } else {
                    message = "Backup exportado. Ele só abre com a senha mestra atual."
                    Haptics.confirm(view)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail("Não foi possível exportar o backup.")
            }
        }

    fun pickImport() =
        saf({ openLauncher.launch(arrayOf("*/*")) }) { uri ->
            val bytes = withContext(Dispatchers.IO) { readBackupFile(context, uri) }
            if (bytes == null) fail("Não foi possível ler o arquivo (máximo de 16 MiB).") else importBytes = bytes
        }

    fun cancelImport() {
        importPw.fill('\u0000')
        importPw = CharArray(0)
        importBytes = null
        importError = null
    }

    fun confirmImport() {
        val bytes = importBytes ?: return
        if (importBusy || importPw.isEmpty()) return
        val p = importPw
        importPw = CharArray(0) // the repository wipes the array it receives
        importBusy = true
        importError = null
        scope.launch {
            try {
                // NonCancellable: once the vault key changed, bio.bin must be dropped even if this screen is gone.
                val r =
                    withContext(NonCancellable) {
                        graph.repo.import(bytes, p).also { if (it == ImportResult.Ok) invalidateBiometrics() }
                    }
                when (r) {
                    ImportResult.Ok -> {
                        importBytes = null
                        message = "Backup importado. O cofre foi substituído pelo conteúdo do backup."
                        Haptics.confirm(view)
                    }
                    ImportResult.WrongPassword -> {
                        importError = WRONG_PASSWORD_MESSAGE
                        Haptics.reject(view)
                    }
                    ImportResult.InvalidFile -> {
                        importBytes = null
                        fail("O arquivo não é um backup válido do Cofre.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                importBytes = null
                fail("Não foi possível importar. Tente de novo.")
            } finally {
                importBusy = false
            }
        }
    }

    val acceptable = remember(newPw) { StrengthMeter.isAcceptableMaster(CharBuffer.wrap(newPw)) }
    val matches = newPw.contentEquals(confirmPw)

    fun submitPassword() {
        if (pwBusy) return
        val o = oldPw
        val n = newPw
        oldPw = CharArray(0)
        newPw = CharArray(0)
        confirmPw.fill('\u0000')
        confirmPw = CharArray(0)
        pwBusy = true
        error = null
        scope.launch {
            try {
                val ok =
                    withContext(NonCancellable) {
                        graph.repo.changePassword(o, n).also { if (it) invalidateBiometrics() }
                    }
                if (ok) {
                    changing = false
                    message = "Senha mestra trocada."
                    Haptics.confirm(view)
                } else {
                    fail("Não foi possível trocar a senha. Confira a senha atual e tente de novo.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fail("Não foi possível trocar a senha. Tente de novo.")
            } finally {
                pwBusy = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Ajustes", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = CofreColors.TextPrimary)
            TextButton(onClick = onBack) { Text("Voltar", color = CofreColors.Accent) }
        }
        Text(
            "Esquecer a senha mestra = perder os dados. Não existe recuperação nem porta dos fundos.",
            color = CofreColors.Danger,
            style = MaterialTheme.typography.bodyLarge,
        )
        error?.let { Text(it, color = CofreColors.Danger) }
        message?.let { Text(it, color = CofreColors.TextPrimary) }

        Section("Biometria")
        if (bioAvailable) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(bio, enabled = !bioBusy, role = Role.Switch) { if (it) enableBiometrics() else disableBiometrics() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Desbloquear com biometria", Modifier.weight(1f), color = CofreColors.TextPrimary)
                Switch(checked = bio, onCheckedChange = null)
            }
            if (offerBio) {
                Text(
                    "A biometria foi desativada porque a chave do cofre mudou. Ative de novo para voltar a usá-la.",
                    color = CofreColors.TextSecondary,
                )
                TextButton(onClick = ::enableBiometrics, enabled = !bioBusy) { Text("Reativar biometria", color = CofreColors.Accent) }
            }
        } else {
            Text("Biometria indisponível neste aparelho.", color = CofreColors.TextSecondary)
        }

        Section("Bloqueio automático")
        Text("Bloqueia o cofre após este tempo sem uso.", color = CofreColors.TextSecondary)
        CategoryChips(
            categories = LOCK_OPTIONS.map { it.first },
            selected = LOCK_OPTIONS.firstOrNull { it.second == autoMs }?.first,
            onSelect = { n -> LOCK_OPTIONS.firstOrNull { it.first == n }?.let { setAutoLock(it.second) } },
        )
        TextButton(onClick = { graph.repo.lock() }) { Text("Bloquear agora", color = CofreColors.Accent) }

        Section("Preenchimento automático")
        TextButton(onClick = onAutofill) { Text("Preenchimento automático", color = CofreColors.Accent) }

        Section("Backup")
        Text(
            "O backup é o arquivo do cofre, cifrado com a senha mestra. Importar substitui todo o conteúdo atual.",
            color = CofreColors.TextSecondary,
        )
        PrimaryButton("Exportar backup", ::export)
        TextButton(onClick = ::pickImport) { Text("Importar backup", color = CofreColors.Accent) }

        Section("Senha mestra")
        if (!changing) {
            TextButton(onClick = { changing = true }) { Text("Trocar senha mestra", color = CofreColors.Accent) }
        } else {
            CofreTextField(String(oldPw), { oldPw = swap(oldPw, it) }, "Senha atual", secret = true)
            CofreTextField(String(newPw), { newPw = swap(newPw, it) }, "Nova senha", secret = true)
            StrengthIndicator(String(newPw), visible = newPw.isNotEmpty())
            CofreTextField(String(confirmPw), { confirmPw = swap(confirmPw, it) }, "Confirmar nova senha", secret = true)
            val hint =
                when {
                    newPw.isNotEmpty() && !acceptable -> "Use ao menos 12 caracteres e uma senha forte, de preferência uma frase longa."
                    confirmPw.isNotEmpty() && !matches -> "As senhas não coincidem."
                    else -> null
                }
            if (hint != null) Text(hint, color = CofreColors.TextSecondary)
            PrimaryButton(
                "Trocar senha",
                ::submitPassword,
                enabled = !pwBusy && oldPw.isNotEmpty() && acceptable && matches,
            )
            TextButton(onClick = {
                oldPw.fill('\u0000')
                newPw.fill('\u0000')
                confirmPw.fill('\u0000')
                oldPw = CharArray(0)
                newPw = CharArray(0)
                confirmPw = CharArray(0)
                changing = false
            }) { Text("Cancelar") }
        }

        Section("Sobre")
        Text("Cofre, versão ${BuildConfig.VERSION_NAME}", color = CofreColors.TextSecondary)
        Text("App caseiro, sem auditoria de segurança independente.", color = CofreColors.TextSecondary)
    }

    if (importBytes != null) {
        AlertDialog(
            onDismissRequest = { if (!importBusy) cancelImport() },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            containerColor = CofreColors.Surface,
            title = { Text("Substituir o cofre?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Isto apaga TODOS os itens deste cofre e usa os do backup. Não há mesclagem e não dá para desfazer.")
                    CofreTextField(String(importPw), { importPw = swap(importPw, it) }, "Senha do backup", secret = true)
                    importError?.let { Text(it, color = CofreColors.Danger) }
                }
            },
            confirmButton = {
                TextButton(onClick = ::confirmImport, enabled = !importBusy && importPw.isNotEmpty()) {
                    Text("Substituir", color = CofreColors.Danger)
                }
            },
            dismissButton = { TextButton(onClick = ::cancelImport, enabled = !importBusy) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge, color = CofreColors.TextPrimary)
}
