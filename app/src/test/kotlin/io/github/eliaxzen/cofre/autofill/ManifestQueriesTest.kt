package io.github.eliaxzen.cofre.autofill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ManifestQueriesTest {
    private val manifest = File("src/main/AndroidManifest.xml").readText()

    @Test
    fun `queries lets the service read launcher apps without QUERY_ALL_PACKAGES`() {
        val queries = manifest.substringAfter("<queries>").substringBefore("</queries>")
        assertTrue(queries.contains("android.intent.action.MAIN") && queries.contains("android.intent.category.LAUNCHER"))
        assertTrue(queries.contains("""<package android:name="com.android.chrome" />"""))
        assertFalse(manifest.contains("QUERY_ALL_PACKAGES"))
    }

    @Test
    fun `Ruling 24 browser candidates are exactly the queries packages`() {
        val queries = manifest.substringAfter("<queries>").substringBefore("</queries>")
        val declared = Regex("<package\\s+android:name=\"([^\"]+)\"").findAll(queries).map { it.groupValues[1] }.toSet()
        assertEquals(declared, IdentityPolicy.BROWSER_CANDIDATES)
    }
}
