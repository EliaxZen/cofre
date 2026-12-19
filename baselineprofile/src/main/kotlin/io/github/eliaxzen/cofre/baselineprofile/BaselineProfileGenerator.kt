package io.github.eliaxzen.cofre.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Collects the startup, unlock, list scroll and detail paths. Runs against the nonMinifiedRelease variant, whose perf-only
 * receiver seeds a throwaway vault (throwaway test password, never a real one).
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        rule.collect(PACKAGE, includeInStartupProfile = true) {
            if (iteration == 1 || iteration == null) seed()
            pressHome()
            startActivityAndWait()
            val pw = device.wait(Until.findObject(By.desc("Senha mestra")), TIMEOUT)
            pw.click()
            device.executeShellCommand("input text $testPassword") // the Compose field is not an editable node for setText
            device.findObject(By.text("Desbloquear")).click()
            device.wait(Until.hasObject(By.desc("Novo item")), TIMEOUT)
            val x = device.displayWidth / 2
            val h = device.displayHeight
            repeat(3) {
                device.swipe(x, h * 3 / 4, x, h / 4, 20)
                device.waitForIdle()
            }
            device.swipe(x, h / 4, x, h * 3 / 4, 20)
            device.waitForIdle()
            device.wait(Until.findObject(By.textStartsWith("Item ")), TIMEOUT).click()
            device.wait(Until.hasObject(By.text("Copiar")), TIMEOUT)
            device.waitForIdle()
            device.pressBack()
            device.waitForIdle()
        }
    }

    private fun androidx.benchmark.macro.MacrobenchmarkScope.seed() {
        device.executeShellCommand("pm clear $PACKAGE")
        device.executeShellCommand(
            "am broadcast -W -a io.github.eliaxzen.cofre.perfseed.SEED -n $PACKAGE/io.github.eliaxzen.cofre.perfseed.PerfSeedReceiver --es pw $testPassword --ei n 60",
        )
        killProcess()
    }

    // Random per run: the throwaway vault never shares a password with anything, and none lives in the repo.
    private val testPassword = List(24) { ('a'..'z') + ('A'..'Z') + ('0'..'9') }.joinToString("") { it.random().toString() }

    private companion object {
        // Perf variants only (applicationIdSuffix .perf): never the real app id, because the seed runs `pm clear`.
        const val PACKAGE = "io.github.eliaxzen.cofre.perf"
        const val TIMEOUT = 15_000L
    }
}
