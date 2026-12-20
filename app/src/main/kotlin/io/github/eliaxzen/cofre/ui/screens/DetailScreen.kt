package io.github.eliaxzen.cofre.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.ui.components.Haptics
import io.github.eliaxzen.cofre.ui.components.LinksEditor
import io.github.eliaxzen.cofre.ui.components.PrimaryButton
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MASK = "••••••••" // fixed length: never reveals the real length

@Composable
fun DetailScreen(
    graph: AppGraph,
    itemId: String,
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    shared: SharedTransitionScope,
    visibility: AnimatedVisibilityScope,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val vm = listViewModel(graph)
    val state by graph.repo.state.collectAsStateWithLifecycle()
    val current = (state as? VaultState.Unlocked)?.items?.firstOrNull { it.id == itemId }
    // Keep the last value so the exit animation after delete does not flash an empty screen.
    var last by remember { mutableStateOf<VaultItem?>(null) }
    if (current != null) {
        last = current
    } else if (state !is VaultState.Unlocked) {
        last = null // v1#1: a lock must not leave the secrets in memory behind the screen
    }
    val item = last
    val vmError by vm.error.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    // Gone while still unlocked (deleted): leave once. A lock is handled by AppNav, not here.
    LaunchedEffect(current == null, state is VaultState.Unlocked) { if (current == null && state is VaultState.Unlocked) onBack() }
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(3_000)
            notice = null
        }
    }
    if (item == null) return

    fun copy(
        label: String,
        text: String,
    ) {
        graph.clipboard.copySecret(label, text)
        Haptics.confirm(view)
        notice = "Copiado. Limpa em 30 s."
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TextButton(onClick = onBack) { Text("Voltar", color = CofreColors.Accent) }
            Row(
                Modifier.fillMaxWidth().sharedItem(shared, visibility, "bounds-${item.id}", bounds = true),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ItemIcon(item.title, Modifier.sharedItem(shared, visibility, "icon-${item.id}"), size = 56.dp)
                Column {
                    Text(item.title, style = MaterialTheme.typography.headlineMedium, color = CofreColors.TextPrimary)
                    Text(item.category.label(), color = CofreColors.TextSecondary)
                }
            }
            if (item.username.isNotEmpty()) {
                FieldRow("Usuário", item.username, "Copiar usuário") { copy("Usuário", item.username) }
            }
            if (item.password.isNotEmpty()) {
                SecretRow("Senha", item.password, "senha oculta", "Copiar senha") { copy("Senha", item.password) }
            }
            if (item.url.isNotEmpty()) FieldRow("Endereço", item.url, null, null)
            if (item.notes.isNotEmpty()) SecretRow("Notas", item.notes, "notas ocultas", null, null)
            LinksEditor(item.links, item.url) { links ->
                scope.launch {
                    try {
                        graph.repo.upsert(item.copy(links = links, updatedAt = System.currentTimeMillis()))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        Haptics.reject(view)
                        notice = "Não foi possível salvar. Tente de novo."
                    }
                }
            }
            vmError?.let { Text(it, color = CofreColors.Danger) }
            PrimaryButton(if (item.favorite) "Remover dos favoritos" else "Favoritar", { vm.toggleFavorite(item) })
            PrimaryButton("Editar", { onEdit(item.id) })
            TextButton(onClick = { confirmDelete = true }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Apagar", color = CofreColors.Danger)
            }
        }
        notice?.let {
            Text(
                it,
                Modifier
                    .align(Alignment.BottomCenter)
                    .systemBarsPadding()
                    .padding(24.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                color = CofreColors.TextPrimary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            containerColor = CofreColors.Surface,
            title = { Text("Apagar este item?") },
            text = { Text("Esta ação não pode ser desfeita.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try {
                            graph.repo.delete(item.id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            Haptics.reject(view)
                            notice = "Não foi possível apagar. Tente de novo."
                        }
                    }
                }) { Text("Apagar", color = CofreColors.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun CopyButton(
    description: String,
    onCopy: () -> Unit,
) = TextButton(onClick = onCopy, modifier = Modifier.semantics { contentDescription = description }) {
    Text("Copiar", color = CofreColors.Accent)
}

@Composable
private fun FieldRow(
    label: String,
    value: String,
    copyLabel: String?,
    onCopy: (() -> Unit)?,
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = CofreColors.TextSecondary)
            Text(value, style = MaterialTheme.typography.bodyLarge, color = CofreColors.TextPrimary)
        }
        if (copyLabel != null && onCopy != null) CopyButton(copyLabel, onCopy)
    }
}

/** Masked until tapped. While masked the value is never composed, and the semantics only say it is hidden. */
@Composable
private fun SecretRow(
    label: String,
    value: String,
    hiddenDescription: String,
    copyLabel: String?,
    onCopy: (() -> Unit)?,
) {
    var revealed by remember { mutableStateOf(false) } // plain remember: never saved
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier
                .weight(1f)
                .clickable(onClickLabel = if (revealed) "Ocultar" else "Revelar", role = Role.Button) { revealed = !revealed }
                .semantics(mergeDescendants = true) { if (!revealed) contentDescription = hiddenDescription },
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = CofreColors.TextSecondary)
            if (revealed) {
                Text(value, style = MaterialTheme.typography.bodyLarge, color = CofreColors.TextPrimary)
            } else {
                Text(MASK, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.bodyLarge, color = CofreColors.TextPrimary)
            }
        }
        if (copyLabel != null && onCopy != null) CopyButton(copyLabel, onCopy)
    }
}
