package io.github.eliaxzen.cofre.autofill.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PublicSuffixListTest {
    private val psl = PublicSuffixList.parse(File("src/main/assets/public_suffix_list.dat").readText())

    // test_psl.txt oficial usa Unicode e casos especiais: entrada e esperado passam por HostNormalizer
    // (IDN.toASCII + minúsculas); entrada null, vazia, ".com" ou "example..com" normaliza para null e espera null.
    @Test
    fun `official test_psl cases`() {
        val line = Regex("""checkPublicSuffix\((null|'[^']*'),\s*(null|'[^']*')\);""")
        val text =
            javaClass.classLoader!!
                .getResourceAsStream("test_psl.txt")!!
                .readBytes()
                .toString(Charsets.UTF_8)
        var n = 0
        for (m in line.findAll(text.lines().filterNot { it.startsWith("//") }.joinToString("\n"))) {
            fun arg(s: String) = if (s == "null") null else s.trim('\'')
            val input = arg(m.groupValues[1])
            val expected = arg(m.groupValues[2])?.let { HostNormalizer.normalize(it) }
            val actual = input?.let { HostNormalizer.normalize(it) }?.let { psl.registrableDomain(it) }
            assertEquals("checkPublicSuffix($input)", expected, actual)
            n++
        }
        assertTrue("only $n cases parsed", n > 50)
    }

    @Test
    fun `private section rules apply`() {
        assertEquals("a.github.io", psl.registrableDomain("a.github.io"))
        assertNotEquals(psl.registrableDomain("a.github.io"), psl.registrableDomain("b.github.io"))
    }

    @Test
    fun `second level suffix`() {
        assertEquals("exemplo.com.br", psl.registrableDomain("www.exemplo.com.br"))
    }

    @Test
    fun `no registrable domain`() {
        for (h in listOf("localhost", "192.168.0.1", "com")) assertNull(h, psl.registrableDomain(h))
    }

    @Test
    fun `asset has version date`() {
        assertNotNull(psl.versionDate)
    }
}
