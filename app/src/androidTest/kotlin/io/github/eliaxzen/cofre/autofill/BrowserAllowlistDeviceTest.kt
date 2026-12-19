package io.github.eliaxzen.cofre.autofill

import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest

private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

@RunWith(AndroidJUnit4::class)
class BrowserAllowlistDeviceTest {
    @Test
    fun `installed browsers match the asset cert sets`() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val list = BrowserAllowlist.fromAssets(ctx)
        var compared = 0
        for (pkg in list.packages) {
            val info =
                try {
                    ctx.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
                } catch (_: PackageManager.NameNotFoundException) {
                    continue
                }
            val certs =
                info.signingInfo!!
                    .apkContentsSigners
                    .map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).toHex() }
                    .toSet()
            assertEquals(pkg, true, list.isTrusted(pkg, certs))
            compared++
        }
        assertTrue("0 packages compared: check <queries> package visibility", compared > 0)
    }
}
