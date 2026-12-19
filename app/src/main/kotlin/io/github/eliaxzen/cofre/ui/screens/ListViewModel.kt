package io.github.eliaxzen.cofre.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultRepository
import io.github.eliaxzen.cofre.vault.VaultState
import io.github.eliaxzen.cofre.vault.filterItems
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Holds only search text and the category filter; no secret lives here. Filtering runs off the main thread. */
class ListViewModel(
    private val repo: VaultRepository,
    private val now: () -> Long = System::currentTimeMillis,
    filterDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    private val queryFlow = MutableStateFlow("")
    private val categoryFlow = MutableStateFlow<Category?>(null)
    private val errorFlow = MutableStateFlow<String?>(null)

    val query: StateFlow<String> = queryFlow
    val category: StateFlow<Category?> = categoryFlow
    val error: StateFlow<String?> = errorFlow

    val items: StateFlow<List<VaultItem>> =
        combine(repo.state, queryFlow, categoryFlow) { state, q, c ->
            if (state is VaultState.Unlocked) filterItems(state.items, q, c, false) else emptyList()
        }.flowOn(filterDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setQuery(q: String) {
        queryFlow.value = q
    }

    fun setCategory(c: Category?) {
        categoryFlow.value = c
    }

    fun clearError() {
        errorFlow.value = null
    }

    fun toggleFavorite(item: VaultItem) {
        viewModelScope.launch {
            try {
                repo.upsert(item.copy(favorite = !item.favorite, updatedAt = now()))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                errorFlow.value = "Não foi possível salvar. Tente de novo."
            }
        }
    }
}
