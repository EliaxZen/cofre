package io.github.eliaxzen.cofre.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.view.autofill.AutofillManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.autofill.AutofillState
import io.github.eliaxzen.cofre.autofill.AutofillStatus
import io.github.eliaxzen.cofre.autofill.domain.PublicSuffixList
import io.github.eliaxzen.cofre.ui.components.PrimaryButton
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun readState(context: Context): AutofillState {
    val enabled = context.getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true
    // Chave não pública do Settings.Secure: se não der para ler, vira "outro serviço" sem nome.
    val current =
        try {
            Settings.Secure.getString(context.contentResolver, "autofill_service")
        } catch (_: Exception) {
            "?"
        }
    return AutofillStatus.compute(enabled, current, context.packageName)
}

private fun installedBrowsers(
    context: Context,
    packages: List<String>,
): List<String> =
    packages.filter {
        try {
            context.packageManager.getPackageInfo(it, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

@Composable
fun AutofillSettingsScreen(
    graph: AppGraph,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var state by remember { mutableStateOf(readState(context)) }
    var manual by remember { mutableStateOf(false) }
    // Android 17 devolve resultCode=0 mesmo com o Cofre escolhido (Ruling 21): ignorar o código e reler o estado.
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { state = readState(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state = readState(context) }
    val browsers = remember { installedBrowsers(context, graph.browsers.packages) }
    val pslDate by produceState<String?>(null) {
        value = withContext(Dispatchers.IO) { runCatching { PublicSuffixList.fromAssets(context).versionDate }.getOrNull() }
    }

    fun activate() {
        try {
            launcher.launch(Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:${context.packageName}")))
        } catch (_: ActivityNotFoundException) {
            manual = true
        } catch (_: SecurityException) {
            manual = true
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
            Text(
                "Preenchimento automático",
                Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
                color = CofreColors.TextPrimary,
            )
            TextButton(onClick = onBack) { Text("Voltar", color = CofreColors.Accent) }
        }
        val label =
            when (val s = state) {
                AutofillState.Active -> "Ativo"
                AutofillState.Inactive -> "Inativo"
                is AutofillState.Other -> "Outro serviço ativo: ${s.name ?: "desconhecido"}"
            }
        Text(label, style = MaterialTheme.typography.titleLarge, color = CofreColors.TextPrimary)
        if (state != AutofillState.Active) {
            Text(
                "Na tela do sistema, escolha \"Cofre\" na lista \"Serviço preferido\".",
                color = CofreColors.TextSecondary,
            )
            PrimaryButton("Ativar preenchimento automático", ::activate)
        }
        Text(
            "No Chrome: Configurações > Serviços de preenchimento automático > Preencher usando outro serviço, e reinicie o Chrome.",
            color = CofreColors.TextSecondary,
        )

        Text("Diagnóstico", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge, color = CofreColors.TextPrimary)
        val other = (state as? AutofillState.Other)?.let { it.name ?: "desconhecido" } ?: "nenhum"
        Text("Serviço do Cofre ativo: ${if (state == AutofillState.Active) "sim" else "não"}", color = CofreColors.TextSecondary)
        Text("Outro serviço ativo: $other", color = CofreColors.TextSecondary)
        Text(
            "Navegadores reconhecidos instalados: ${browsers.joinToString().ifEmpty { "nenhum" }}",
            color = CofreColors.TextSecondary,
        )
        Text("Lista de sufixos públicos: ${pslDate ?: "data desconhecida"}", color = CofreColors.TextSecondary)
    }

    if (manual) {
        AlertDialog(
            onDismissRequest = { manual = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            containerColor = CofreColors.Surface,
            title = { Text("Ative manualmente") },
            text = {
                Text(
                    "Abra os Ajustes do Android, procure por \"Preenchimento automático\" e, em \"Serviço preferido\", escolha \"Cofre\".",
                )
            },
            confirmButton = { TextButton(onClick = { manual = false }) { Text("Entendi") } },
        )
    }
}
