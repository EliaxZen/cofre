package io.github.eliaxzen.cofre.crypto

import kotlin.math.ln

enum class Strength { VERY_WEAK, WEAK, GOOD, STRONG }

object StrengthMeter {
    private val runs =
        listOf("abcdefghijklmnopqrstuvwxyz", "0123456789", "qwertyuiop", "asdfghjkl", "zxcvbnm", "1234567890", "!@#\$%^&*()_+")
    private const val DICEWARE_BITS = 12.9
    private const val WORD_BITS = 10.0
    private const val YEAR_BITS = 7.0
    private val YEAR = Regex("(19|20)\\d\\d")

    // Common passwords/base words (EN + pt-BR), matched after leet normalisation.
    private val COMMON =
        (
            "password passwd senha senhas qwerty qwertyuiop asdfgh zxcvbn admin administrator root login welcome letmein " +
                "sunshine iloveyou dragon monkey master shadow superman batman football soccer baseball basketball hockey " +
                "princess starwars computer internet michael jennifer jordan hunter secret trustno1 freedom whatever " +
                "cheese summer winter spring autumn flower ginger pepper cookie banana orange purple silver golden " +
                "futebol flamengo corinthians palmeiras santos vasco gremio cruzeiro botafogo brasil brasileiro amor " +
                "amorzinho gatinho gatinha cachorro princesa mulher familia deus jesus saudade felicidade bemvindo " +
                "mudar123 abc123 123456 1234567 12345678 123456789 1234567890 654321 000000 111111 654321 estrela " +
                "carlos fernando joao maria lucas gabriel pedro rafael felipe amigos brasil2 verao"
        ).split(' ').distinct().filter { it.length >= 4 }
    private val COMMON_SET = COMMON.toSet()

    private fun log2(x: Double) = ln(x) / ln(2.0)

    private fun adjacent(
        a: Char,
        b: Char,
    ): Boolean {
        val x = a.lowercaseChar()
        val y = b.lowercaseChar()
        return runs.any { r ->
            val i = r.indexOf(x)
            i >= 0 && (r.getOrNull(i + 1) == y || r.getOrNull(i - 1) == y)
        }
    }

    fun estimateBits(pw: CharSequence): Double {
        if (pw.isEmpty()) return 0.0
        var alphabet = 0
        if (pw.any { it in CharClass.LOWER.chars }) alphabet += 26
        if (pw.any { it in CharClass.UPPER.chars }) alphabet += 26
        if (pw.any { it in CharClass.DIGITS.chars }) alphabet += 10
        if (pw.any { it in CharClass.SYMBOLS.chars }) alphabet += CharClass.SYMBOLS.chars.length
        if (pw.any { c -> CharClass.entries.none { c in it.chars } }) alphabet += 32
        val perChar = log2(alphabet.toDouble())
        // A char that repeats or sequentially follows the previous one adds no entropy.
        val cost = DoubleArray(pw.length) { i -> if (i == 0 || (pw[i] != pw[i - 1] && !adjacent(pw[i - 1], pw[i]))) perChar else 0.0 }
        var extra = 0.0
        val low = pw.toString().lowercase()
        // A substring (3+) that already appeared earlier adds nothing the second time.
        var i = 1
        while (i < low.length) {
            var best = 0
            for (j in 0 until i) {
                var l = 0
                while (i + l < low.length && j + l < i && low[j + l] == low[i + l]) l++
                if (l > best) best = l
            }
            if (best >= 3) {
                for (k in i until i + best) cost[k] = 0.0
                i += best
            } else {
                i++
            }
        }

        fun cover(
            from: Int,
            to: Int,
            bits: Double,
        ) {
            if ((from until to).any { cost[it] > 0 }) {
                for (k in from until to) cost[k] = 0.0
                extra += bits
            }
        }
        YEAR.findAll(low).forEach { cover(it.range.first, it.range.last + 1, YEAR_BITS) }
        var hasCommon = false
        // Raw text catches digit-only entries (123456); leet variants catch p4ssw0rd.
        for (norm in listOf(low) + leetVariants(low)) {
            for (w in COMMON) {
                var at = norm.indexOf(w)
                while (at >= 0) {
                    hasCommon = true
                    cover(at, at + w.length, WORD_BITS)
                    at = norm.indexOf(w, at + w.length)
                }
            }
        }
        val bits = cost.sum() + extra
        val words = pw.split(' ', '-').filter { it.length >= 3 }.toSet()
        val dice = if (words.size >= 5) words.sumOf { if (isCommon(it)) WORD_BITS else DICEWARE_BITS } else 0.0
        // A blocklisted word anywhere caps the estimate at the weaker of the two models.
        return if (hasCommon && dice > 0) minOf(bits, dice) else maxOf(bits, dice)
    }

    private fun isCommon(w: String): Boolean = (listOf(w.lowercase()) + leetVariants(w.lowercase())).any { it in COMMON_SET }

    private fun leetVariants(s: String): List<String> =
        listOf('i', 'l').map { one ->
            s
                .map { c ->
                    when (c) {
                        '0' -> 'o'
                        '1' -> one
                        '3' -> 'e'
                        '4', '@' -> 'a'
                        '5', '$' -> 's'
                        '7' -> 't'
                        else -> c
                    }
                }.joinToString("")
        }

    fun score(pw: CharSequence): Strength {
        val b = estimateBits(pw)
        return when {
            b < 40 -> Strength.VERY_WEAK
            b < 60 -> Strength.WEAK
            b < 80 -> Strength.GOOD
            else -> Strength.STRONG
        }
    }

    fun isAcceptableMaster(pw: CharSequence): Boolean = pw.length >= 12 && score(pw) == Strength.STRONG
}
