package io.github.eliaxzen.cofre.autofill

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.eliaxzen.cofre.autofill.domain.PublicSuffixList
import io.github.eliaxzen.cofre.autofill.domain.SiteMatcher
import io.github.eliaxzen.cofre.vault.ItemMatcher
import io.github.eliaxzen.cofre.vault.VaultState
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * FormParser + FillEngine over 200 nodes. StructureAdapter is not included: AssistStructure has no public
 * constructor, so it can only be timed from a real request (Trace section "cofre.fill").
 */
@RunWith(AndroidJUnit4::class)
class FillLatencyTest {
    @Test
    fun median_under_20ms() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = FillEngine(ItemMatcher(SiteMatcher(PublicSuffixList.fromAssets(ctx))))
        val fields =
            List(200) {
                FieldInfo(id = it, hint = if (it == 150) "senha" else null, inputType = if (it == 150) 0x81 else 0x1, focused = it == 150)
            }
        val identity = Identity.App("com.banco.app", setOf("a".repeat(64)))
        val times =
            List(30) {
                val t0 = System.nanoTime()
                val form = FormParser.parse(fields)
                engine.plan(VaultState.Locked, identity, form, false, false, false)
                (System.nanoTime() - t0) / 1_000_000.0
            }.sorted()
        val median = times[times.size / 2]
        Log.i("FillLatency", "median=${median}ms")
        assertTrue("median $median ms", median <= 20.0)
    }
}
