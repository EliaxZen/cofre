package io.github.eliaxzen.cofre.security

import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

@RunWith(AndroidJUnit4::class)
class BiometricKeyTest {
    private val alias = "cofre_bio_test"
    private val key = BiometricKey(alias)

    @Before
    @After
    fun clean() = key.delete()

    private fun ks() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Test
    fun `key is hardware backed and requires auth`() {
        key.createIfMissing()
        val k = ks().getKey(alias, null) as SecretKey
        val info = SecretKeyFactory.getInstance(k.algorithm, "AndroidKeyStore").getKeySpec(k, KeyInfo::class.java) as KeyInfo
        assertTrue(
            info.securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT ||
                info.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX,
        )
        assertTrue(info.isUserAuthenticationRequired)
        assertTrue(info.isInvalidatedByBiometricEnrollment)
    }

    @Test
    fun `delete removes alias`() {
        key.createIfMissing()
        assertTrue(ks().containsAlias(alias))
        key.delete()
        assertFalse(ks().containsAlias(alias))
    }
}
