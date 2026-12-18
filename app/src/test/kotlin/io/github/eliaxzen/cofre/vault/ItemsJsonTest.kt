package io.github.eliaxzen.cofre.vault

import org.junit.Assert.assertEquals
import org.junit.Test

class ItemsJsonTest {
    @Test
    fun `json roundtrip keeps unicode and empty fields`() {
        val items =
            Category.entries.mapIndexed { i, c ->
                VaultItem("id$i", "A\u00E7\u00E3o \uD83D\uDD10", "u\"ser\n", "p\\w", "", "", c, i % 2 == 0, 1L + i, 2L + i)
            }
        assertEquals(items, ItemsJson.decode(ItemsJson.encode(items)))
    }
}
