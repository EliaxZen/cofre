package io.github.eliaxzen.cofre.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.ui.components.BlurTopBar
import io.github.eliaxzen.cofre.ui.components.CategoryChips
import io.github.eliaxzen.cofre.ui.components.CofreTextField
import io.github.eliaxzen.cofre.ui.components.ItemRow
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.VaultItem

internal fun Category.label(): String =
    when (this) {
        Category.LOGIN -> "Login"
        Category.CARD -> "Cartão"
        Category.NOTE -> "Nota"
        Category.WIFI -> "Wi-Fi"
        Category.OTHER -> "Outro"
    }

@Composable
internal fun listViewModel(graph: AppGraph): ListViewModel =
    viewModel(
        factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(
                    modelClass: Class<T>,
                    extras: CreationExtras,
                ): T = ListViewModel(graph.repo) as T
            },
    )

/** Round monogram that is the shared element between list and detail. */
@Composable
internal fun ItemIcon(
    title: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(CofreColors.SurfaceRaised)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            title.trim().firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleLarge,
            color = CofreColors.Accent,
        )
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Modifier.sharedItem(
    scope: SharedTransitionScope,
    visibility: AnimatedVisibilityScope,
    key: String,
    bounds: Boolean = false,
): Modifier =
    with(scope) {
        val state = rememberSharedContentState(key)
        if (bounds) sharedBounds(state, visibility) else sharedElement(state, visibility)
    }

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = CofreColors.TextSecondary,
    )
}

@Composable
private fun ItemEntry(
    item: VaultItem,
    onOpen: (String) -> Unit,
    shared: SharedTransitionScope,
    visibility: AnimatedVisibilityScope,
) {
    ItemRow(
        title = item.title,
        subtitle = item.username,
        favorite = item.favorite,
        onClick = { onOpen(item.id) },
        modifier = Modifier.sharedItem(shared, visibility, "bounds-${item.id}", bounds = true),
        leading = { ItemIcon(item.title, Modifier.sharedItem(shared, visibility, "icon-${item.id}")) },
    )
}

@Composable
fun ListScreen(
    graph: AppGraph,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onSettings: () -> Unit,
    shared: SharedTransitionScope,
    visibility: AnimatedVisibilityScope,
) {
    val vm = listViewModel(graph)
    val items by vm.items.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val category by vm.category.collectAsStateWithLifecycle()
    val hazeState = rememberHazeState()
    val density = LocalDensity.current
    var barHeight by remember { mutableStateOf(0.dp) }
    val names = remember { Category.entries.map { it.label() } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().hazeSource(hazeState),
            contentPadding = PaddingValues(top = barHeight, bottom = 96.dp),
        ) {
            // The list is already sorted favorites first, so each section is a contiguous run.
            val (favorites, others) = items.partition { it.favorite }
            if (favorites.isNotEmpty()) item(key = "header-favorites") { SectionHeader("Favoritos") }
            items(favorites, key = { it.id }) { ItemEntry(it, onOpen, shared, visibility) }
            if (favorites.isNotEmpty() && others.isNotEmpty()) item(key = "header-others") { SectionHeader("Todos os itens") }
            items(others, key = { it.id }) { ItemEntry(it, onOpen, shared, visibility) }
        }
        if (items.isEmpty()) {
            Text(
                if (query.isEmpty() && category == null) "Seu cofre está vazio. Toque em + para adicionar." else "Nada encontrado.",
                Modifier.align(Alignment.Center).padding(32.dp),
                color = CofreColors.TextSecondary,
            )
        }
        Box(Modifier.onSizeChanged { barHeight = with(density) { it.height.toDp() } }) {
            BlurTopBar(hazeState) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Cofre",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.headlineMedium,
                            color = CofreColors.TextPrimary,
                        )
                        TextButton(onClick = onSettings) { Text("Ajustes", color = CofreColors.Accent) }
                    }
                    CofreTextField(
                        value = query,
                        onValueChange = vm::setQuery,
                        label = "Buscar",
                        secret = false,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    CategoryChips(
                        categories = names,
                        selected = category?.label(),
                        onSelect = { n -> vm.setCategory(Category.entries.firstOrNull { it.label() == n }) },
                    )
                }
            }
        }
        FloatingActionButton(
            onClick = onNew,
            modifier =
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(24.dp)
                    .semantics { contentDescription = "Novo item" },
            containerColor = CofreColors.Accent,
            contentColor = CofreColors.OnAccent,
        ) { Text("+", style = MaterialTheme.typography.headlineMedium) }
    }
}
