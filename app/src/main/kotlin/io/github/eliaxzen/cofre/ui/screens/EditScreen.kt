package io.github.eliaxzen.cofre.ui.screens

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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.crypto.Strength
import io.github.eliaxzen.cofre.crypto.StrengthMeter
import io.github.eliaxzen.cofre.ui.components.CategoryChips
import io.github.eliaxzen.cofre.ui.components.CofreTextField
import io.github.eliaxzen.cofre.ui.components.Haptics
import io.github.eliaxzen.cofre.ui.components.LinksEditor
import io.github.eliaxzen.cofre.ui.components.PrimaryButton
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.ItemLinks
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.util.UUID

const val NEW_ITEM_ID = "new"

@Composable
fun EditScreen(
    graph: AppGraph,
    itemId: String,
    onDone: () -> Unit,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val state by graph.repo.state.collectAsStateWithLifecycle()
    val creating = itemId == NEW_ITEM_ID
    // Read once: later repo emissions must not overwrite what the user is typing.
    val original = remember(itemId) { (graph.repo.state.value as? VaultState.Unlocked)?.items?.firstOrNull { it.id == itemId } }
    val unlocked = state is VaultState.Unlocked
    LaunchedEffect(unlocked) { if (unlocked && !creating && original == null) onDone() }
    if (!creating && original == null) return

    // Plain remember on purpose: the password and notes are secrets and never go through saveable state.
    var title by remember { mutableStateOf(original?.title.orEmpty()) }
    var username by remember { mutableStateOf(original?.username.orEmpty()) }
    var password by remember { mutableStateOf(original?.password.orEmpty()) }
    var url by remember { mutableStateOf(original?.url.orEmpty()) }
    var notes by remember { mutableStateOf(original?.notes.orEmpty()) }
    var category by remember { mutableStateOf(original?.category ?: Category.LOGIN) }
    var favorite by remember { mutableStateOf(original?.favorite ?: false) }
    var links by remember { mutableStateOf(original?.links ?: ItemLinks.EMPTY) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var generator by remember { mutableStateOf(false) }
    val names = remember { Category.entries.map { it.label() } }

    fun save() {
        if (busy) return
        if (title.isBlank()) {
            error = "Informe um título."
            Haptics.reject(view)
            return
        }
        busy = true
        error = null
        val now = System.currentTimeMillis()
        val item =
            VaultItem(
                id = original?.id ?: UUID.randomUUID().toString(),
                title = title.trim(),
                username = username,
                password = password,
                url = url.trim(),
                notes = notes,
                category = category,
                favorite = favorite,
                createdAt = original?.createdAt ?: now,
                updatedAt = now,
                links = links,
            )
        scope.launch {
            try {
                graph.repo.upsert(item)
                Haptics.confirm(view)
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Não foi possível salvar. Tente de novo."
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (creating) "Novo item" else "Editar item",
                Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
                color = CofreColors.TextPrimary,
            )
            TextButton(onClick = onDone) { Text("Cancelar", color = CofreColors.Accent) }
        }
        CofreTextField(
            title,
            {
                title = it
                error = null
            },
            "Título",
            secret = false,
        )
        CofreTextField(username, { username = it }, "Usuário", secret = false)
        CofreTextField(password, { password = it }, "Senha", secret = true)
        StrengthIndicator(password, visible = password.isNotEmpty())
        TextButton(onClick = { generator = true }) { Text("Gerar senha", color = CofreColors.Accent) }
        CofreTextField(url, { url = it }, "Endereço", secret = false)
        CofreTextField(notes, { notes = it }, "Notas", secret = true, singleLine = false)
        Text("Categoria", color = CofreColors.TextSecondary)
        CategoryChips(
            categories = names,
            selected = category.label(),
            onSelect = { n -> Category.entries.firstOrNull { it.label() == n }?.let { category = it } },
        )
        Row(
            Modifier.fillMaxWidth().toggleable(favorite, role = Role.Switch) { favorite = it },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Favorito", Modifier.weight(1f), color = CofreColors.TextPrimary)
            Switch(checked = favorite, onCheckedChange = null)
        }
        LinksEditor(links, url) { links = it }
        error?.let { Text(it, color = CofreColors.Danger) }
        PrimaryButton("Salvar", ::save, enabled = !busy)
    }

    if (generator) {
        GeneratorSheet(
            onUse = {
                password = it
                generator = false
            },
            onDismiss = { generator = false },
        )
    }
}

/** Live strength bar for a password being typed or generated. */
@Composable
internal fun StrengthIndicator(
    password: CharSequence,
    visible: Boolean,
) {
    val strength = remember(password.toString()) { StrengthMeter.score(password) }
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
