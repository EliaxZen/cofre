package io.github.eliaxzen.cofre.autofill

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import io.github.eliaxzen.cofre.ui.components.PrimaryButton
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.vault.Match
import io.github.eliaxzen.cofre.vault.VaultItem
import kotlinx.coroutines.delay

/** R29: associate, trust and fill-with-warning buttons only enable this long after they appear. */
internal const val ENABLE_DELAY_MS = 1_000L

/** R9/R20: shown wherever the user creates an app link. */
internal const val LINK_NOT_VERIFIED = "Associação feita por você, não verificada pelo site."

/** "Preencher em: ..." plus the verified identity detail (R16: hosts are already ASCII/punycode). */
@Composable
internal fun AuthScaffold(
    target: String,
    detail: String?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val view = LocalView.current
    SideEffect { view.filterTouchesWhenObscured = true }
    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Preencher em: $target", style = MaterialTheme.typography.titleLarge, color = CofreColors.TextPrimary)
        if (detail != null) Text(detail, color = CofreColors.TextSecondary)
        content()
    }
}

@Composable
internal fun GuardedButton(
    text: String,
    key: Any,
    onClick: () -> Unit,
) {
    var enabled by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) {
        delay(ENABLE_DELAY_MS)
        enabled = true
    }
    PrimaryButton(text, onClick, Modifier.fillMaxWidth(), enabled = enabled)
}

@Composable
internal fun CancelButton(onCancel: () -> Unit) = TextButton(onClick = onCancel) { Text("Cancelar") }

@Composable
internal fun ItemRow(
    item: VaultItem,
    note: String?,
    onClick: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
    ) {
        Text(item.title, color = CofreColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
        if (item.username.isNotEmpty()) Text(item.username, color = CofreColors.TextSecondary)
        if (note != null) Text(note, color = CofreColors.Danger)
    }
}

@Composable
internal fun ColumnScope.PickContent(
    matches: List<Match>,
    onPick: (Match) -> Unit,
    onCancel: () -> Unit,
) {
    Text("Escolha a conta", color = CofreColors.TextSecondary)
    for (m in matches) ItemRow(m.item, if (m.weak) "Endereço diferente do salvo" else null) { onPick(m) }
    CancelButton(onCancel)
}

/** [canAssociate] is false for http pages: only https domains are stored (R15). */
@Composable
internal fun ColumnScope.AssociateContent(
    candidates: List<VaultItem>,
    canAssociate: Boolean,
    busy: Boolean,
    failed: Boolean,
    onAssociate: (VaultItem) -> Unit,
    onCancel: () -> Unit,
) {
    var selected by remember { mutableStateOf<VaultItem?>(null) }
    var secondOk by remember { mutableStateOf(false) }
    val item = selected
    if (failed) Text("Não foi possível salvar a associação.", color = CofreColors.Danger)
    when {
        !canAssociate -> Text("Esta página não usa HTTPS e não pode ser associada a um item.", color = CofreColors.Danger)
        item == null -> {
            Text("Nenhum item está associado a este app. Escolha o item e confirme a associação.", color = CofreColors.TextSecondary)
            if (candidates.isEmpty()) Text("Não há itens de login no Cofre.", color = CofreColors.TextSecondary)
            for (c in candidates) ItemRow(c, null) { selected = c }
        }
        item.links.apps.isNotEmpty() && !secondOk -> {
            // R21: an item that already has another app needs one more step.
            Text(item.title, color = CofreColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
            Text("Este item já está associado a outro app. Associar também a este?", color = CofreColors.Danger)
            GuardedButton("Continuar", item.id) { secondOk = true }
            TextButton(onClick = { selected = null }) { Text("Escolher outro") }
        }
        else -> {
            Text(item.title, color = CofreColors.TextPrimary, style = MaterialTheme.typography.titleMedium)
            Text(LINK_NOT_VERIFIED, color = CofreColors.Danger)
            GuardedButton("Associar e preencher", item.id) { if (!busy) onAssociate(item) }
            TextButton(onClick = {
                selected = null
                secondOk = false
            }) { Text("Escolher outro") }
        }
    }
    CancelButton(onCancel)
}

@Composable
internal fun ColumnScope.ConfirmContent(
    message: String,
    key: Any,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    Text(message, color = CofreColors.TextPrimary)
    GuardedButton("Preencher", key, onConfirm)
    CancelButton(onCancel)
}

@Composable
internal fun ColumnScope.CertChangedContent(
    title: String,
    saved: List<String>,
    current: Set<String>,
    onTrust: () -> Unit,
    onCancel: () -> Unit,
) {
    fun fp(list: Collection<String>) = list.sorted().joinToString("\n") { fingerprintShort(it) }
    Text("A assinatura deste app mudou.", color = CofreColors.Danger, style = MaterialTheme.typography.titleMedium)
    Text(title, color = CofreColors.TextPrimary)
    Text("Salva: ${fp(saved)}", color = CofreColors.TextSecondary)
    Text("Atual: ${fp(current)}", color = CofreColors.TextSecondary)
    Text("Só confirme se você atualizou o app por uma fonte confiável.", color = CofreColors.TextSecondary)
    GuardedButton("Confiar na nova assinatura", current, onTrust)
    CancelButton(onCancel)
}
