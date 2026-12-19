package io.github.eliaxzen.cofre.perfseed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.eliaxzen.cofre.CofreApp
import io.github.eliaxzen.cofre.crypto.Argon2idKdf
import io.github.eliaxzen.cofre.crypto.VaultCodec
import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.UnlockResult
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultState
import io.github.eliaxzen.cofre.vault.VaultStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Perf-only: compiled into the nonMinifiedRelease and benchmarkRelease variants, never into debug or release.
 * SEED creates the vault and N items; UNLOCK locks, then times a password unlock and returns the ms in the result data.
 */
class PerfSeedReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val graph = (context.applicationContext as CofreApp).graph
        val repo = graph.repo
        val pw = intent.getStringExtra("pw").orEmpty()
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            val out =
                try {
                    when (intent.action) {
                        SEED -> {
                            if (repo.state.value is VaultState.NoVault) repo.create(pw.toCharArray())
                            val n = intent.getIntExtra("n", 500)
                            val now = System.currentTimeMillis()
                            for (i in 1..n) {
                                val cat = Category.entries[i % Category.entries.size]
                                repo.upsert(VaultItem("seed-$i", "Item $i", "user$i", "pw-$i", "https://site$i.example", "nota $i", cat, i % 7 == 0, now, now))
                            }
                            "seeded $n"
                        }
                        UNLOCK -> {
                            repo.lock()
                            val start = System.nanoTime()
                            val r = repo.unlock(pw.toCharArray())
                            val ms = (System.nanoTime() - start) / 1_000_000
                            val h = VaultCodec.parseHeader(VaultStore(graph.dir).read())
                            val k0 = System.nanoTime()
                            Argon2idKdf.derive(pw.toByteArray(), h.salt, h.params).fill(0)
                            val kdfMs = (System.nanoTime() - k0) / 1_000_000
                            "unlock=${if (r is UnlockResult.Ok) "ok" else "fail"} ms=$ms kdfMs=$kdfMs t=${h.params.iterations}"
                        }
                        else -> "unknown action"
                    }
                } catch (e: Exception) {
                    "error ${e::class.simpleName}"
                }
            pending.setResultData(out)
            pending.finish()
        }
    }

    companion object {
        const val SEED = "io.github.eliaxzen.cofre.perfseed.SEED"
        const val UNLOCK = "io.github.eliaxzen.cofre.perfseed.UNLOCK"
    }
}
