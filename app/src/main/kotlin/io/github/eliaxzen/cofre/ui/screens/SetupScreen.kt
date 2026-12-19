package io.github.eliaxzen.cofre.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.crypto.Strength
import io.github.eliaxzen.cofre.crypto.StrengthMeter
import io.github.eliaxzen.cofre.ui.components.CofreTextField
import io.github.eliaxzen.cofre.ui.components.Haptics
import io.github.eliaxzen.cofre.ui.components.PrimaryButton
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.vault.ImportResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.CharBuffer

private const val MAX_BACKUP_BYTES = 16 * 1024 * 1024

private fun readBackup(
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
                if (out.size() > MAX_BACKUP_BYTES) return null
            }
            out.toByteArray()
        }
    } catch (_: IOException) {
        null
    }

private fun replace(
    old: CharArray,
    new: String,
): CharArray {
    old.fill('\u0000')
    return new.toCharArray()
}

@Composable
fun SetupScreen(graph: AppGraph) {
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Master password lives only in CharArrays held in plain remember (never saveable) and is wiped after use.
    var pw by remember { mutableStateOf(CharArray(0)) }
    var confirm by remember { mutableStateOf(CharArray(0)) }
    var backup by remember { mutableStateOf<ByteArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            pw.fill('\u0000')
            confirm.fill('\u0000')
        }
    }

    val pending = remember { arrayOfNulls<CompletableDeferred<Uri?>>(1) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pending[0]?.complete(it) }

    DisposableEffect(Unit) { onDispose { pending[0]?.complete(null) } } // never leave suspendFor waiting

    fun pickBackup() {
        if (pending[0]?.isActive == true) return
        val result = CompletableDeferred<Uri?>()
        pending[0] = result
        error = null
        graph.autoLock.suspendFor {
            try {
                try {
                    picker.launch(arrayOf("*/*"))
                } catch (_: ActivityNotFoundException) {
                    error = "Nenhum seletor de arquivos disponível neste aparelho."
                    return@suspendFor
                }
                val uri = result.await() ?: return@suspendFor
                val bytes = withContext(Dispatchers.IO) { readBackup(context, uri) }
                if (bytes == null) error = "Não foi possível ler o arquivo." else backup = bytes
            } finally {
                result.complete(null) // a timed-out picker must not leave the button a no-op
            }
        }
    }

    val importing = backup != null
    val strength = remember(pw) { StrengthMeter.score(CharBuffer.wrap(pw)) }
    val acceptable = remember(pw) { StrengthMeter.isAcceptableMaster(CharBuffer.wrap(pw)) }
    val matches = pw.contentEquals(confirm)

    fun submit() {
        busy = true
        error = null
        val p = pw
        pw = CharArray(0) // the repository wipes the array it receives
        confirm.fill('\u0000')
        confirm = CharArray(0)
        scope.launch {
            try {
                val bytes = backup
                if (bytes == null) {
                    graph.repo.create(p)
                } else if (graph.repo.import(bytes, p) != ImportResult.Ok) {
                    error = WRONG_PASSWORD_MESSAGE
                    Haptics.reject(view)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Não foi possível concluir. Tente de novo."
                Haptics.reject(view)
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            if (importing) "Importar backup" else "Criar cofre",
            style = MaterialTheme.typography.headlineLarge,
            color = CofreColors.TextPrimary,
        )
        if (!importing) {
            Text(
                "Este é um app caseiro, sem auditoria de segurança independente. " +
                    "Se você esquecer a senha mestra, perde tudo: não existe recuperação nem porta dos fundos. " +
                    "Guarde a senha em um lugar seguro.",
                color = CofreColors.TextSecondary,
            )
        }
        CofreTextField(
            value = String(pw),
            onValueChange = {
                pw = replace(pw, it)
                error = null
            },
            label = if (importing) "Senha do backup" else "Senha mestra",
            secret = true,
        )
        if (!importing) {
            StrengthBar(strength, pw.isNotEmpty())
            CofreTextField(
                value = String(confirm),
                onValueChange = { confirm = replace(confirm, it) },
                label = "Confirmar senha",
                secret = true,
            )
            val hint =
                when {
                    pw.isNotEmpty() && !acceptable -> "Use ao menos 12 caracteres e uma senha forte, de preferência uma frase longa."
                    confirm.isNotEmpty() && !matches -> "As senhas não coincidem."
                    else -> null
                }
            if (hint != null) Text(hint, color = CofreColors.TextSecondary)
        }
        error?.let { Text(it, color = CofreColors.Danger) }
        PrimaryButton(
            if (importing) "Importar" else "Criar cofre",
            ::submit,
            Modifier.fillMaxWidth(),
            enabled = !busy && if (importing) pw.isNotEmpty() else acceptable && matches,
        )
        if (importing) {
            TextButton(onClick = { backup = null }) { Text("Cancelar importação") }
        } else {
            TextButton(onClick = ::pickBackup, enabled = !busy) { Text("Importar backup") }
        }
    }
}

@Composable
private fun StrengthBar(
    strength: Strength,
    visible: Boolean,
) {
    val (filled, color, label) =
        when (strength) {
            Strength.VERY_WEAK -> Triple(1, CofreColors.Danger, "Muito fraca")
            Strength.WEAK -> Triple(2, CofreColors.Danger, "Fraca")
            Strength.GOOD -> Triple(3, CofreColors.Favorite, "Boa")
            Strength.STRONG -> Triple(4, CofreColors.Accent, "Forte")
        }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(4) { i ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (visible && i < filled) color else CofreColors.Outline),
                )
            }
        }
        Text(if (visible) "Força: $label" else "Força da senha", color = CofreColors.TextSecondary)
    }
}
