package io.github.eliaxzen.cofre.ui

import io.github.eliaxzen.cofre.ui.screens.ListViewModel
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.ImportResult
import io.github.eliaxzen.cofre.vault.UnlockResult
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultRepository
import io.github.eliaxzen.cofre.vault.VaultState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.OutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class ListViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = kotlinx.coroutines.Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = kotlinx.coroutines.Dispatchers.resetMain()

    private class FakeRepo(
        items: List<VaultItem>,
    ) : VaultRepository {
        val mutable = MutableStateFlow<VaultState>(VaultState.Unlocked(items))
        override val state: StateFlow<VaultState> = mutable
        override val vaultKeyChanged: SharedFlow<Unit> = MutableSharedFlow()

        override suspend fun upsert(item: VaultItem) {
            val cur = (mutable.value as VaultState.Unlocked).items
            mutable.value = VaultState.Unlocked(cur.filterNot { it.id == item.id } + item)
        }

        override suspend fun create(password: CharArray) = Unit

        override suspend fun unlock(password: CharArray): UnlockResult = UnlockResult.Ok

        override suspend fun unlockWithKey(vk: ByteArray) = Unit

        override fun currentVaultKeyCopy(): ByteArray? = null

        override fun lock() {
            mutable.value = VaultState.Locked
        }

        override suspend fun delete(id: String) = Unit

        override suspend fun changePassword(
            old: CharArray,
            new: CharArray,
        ) = false

        override suspend fun exportTo(out: OutputStream) = Unit

        override suspend fun import(
            bytes: ByteArray,
            password: CharArray,
        ) = ImportResult.Ok
    }

    private fun item(
        id: String,
        title: String,
        cat: Category = Category.LOGIN,
        fav: Boolean = false,
    ) = VaultItem(id, title, "", "", "", "", cat, fav, 1L, 1L)

    private val sample =
        listOf(
            item("1", "GitHub"),
            item("2", "Gitea", Category.OTHER),
            item("3", "Banco", Category.CARD),
        )

    @Test
    fun `query and category filter update list`() =
        runTest {
            val vm = ListViewModel(FakeRepo(sample), { 5L }, dispatcher)
            backgroundScope.launch(dispatcher) { vm.items.collect {} }
            assertEquals(listOf("3", "2", "1"), vm.items.value.map { it.id }) // Banco, Gitea, GitHub
            vm.setQuery("git")
            assertEquals(listOf("2", "1"), vm.items.value.map { it.id })
            vm.setCategory(Category.OTHER)
            assertEquals(listOf("2"), vm.items.value.map { it.id })
            vm.setQuery("")
            vm.setCategory(Category.CARD)
            assertEquals(listOf("3"), vm.items.value.map { it.id })
            vm.setCategory(null)
            assertEquals(3, vm.items.value.size)
        }

    @Test
    fun `favorites toggle persists through repo`() =
        runTest {
            val repo = FakeRepo(sample)
            val vm = ListViewModel(repo, { 5L }, dispatcher)
            backgroundScope.launch(dispatcher) { vm.items.collect {} }
            vm.toggleFavorite(sample[2])
            val stored = (repo.state.value as VaultState.Unlocked).items.first { it.id == "3" }
            assertTrue(stored.favorite)
            assertEquals(5L, stored.updatedAt)
            val first = vm.items.value.first() // favorite first
            assertEquals("3", first.id)
            vm.toggleFavorite(stored)
            val again = (repo.state.value as VaultState.Unlocked).items.first { it.id == "3" }
            assertTrue(!again.favorite)
        }

    @Test
    fun `locked vault yields an empty list`() =
        runTest {
            val repo = FakeRepo(sample)
            val vm = ListViewModel(repo, { 5L }, dispatcher)
            backgroundScope.launch(dispatcher) { vm.items.collect {} }
            repo.lock()
            assertTrue(vm.items.value.isEmpty())
        }
}
