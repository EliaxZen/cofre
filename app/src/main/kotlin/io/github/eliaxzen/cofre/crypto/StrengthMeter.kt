package io.github.eliaxzen.cofre.crypto

import kotlin.math.ln

enum class Strength { VERY_WEAK, WEAK, GOOD, STRONG }

object StrengthMeter {
    private val runs = listOf("abcdefghijklmnopqrstuvwxyz", "0123456789", "qwertyuiop", "asdfghjkl", "zxcvbnm")
    private const val DICEWARE_BITS = 12.9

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
        val free = pw.indices.count { i -> i == 0 || (pw[i] != pw[i - 1] && !adjacent(pw[i - 1], pw[i])) }
        val bits = free * perChar
        val words = pw.split(' ', '-')
        val dice = if (words.size >= 5 && words.none { it.isEmpty() }) words.size * DICEWARE_BITS else 0.0
        return maxOf(bits, dice)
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
