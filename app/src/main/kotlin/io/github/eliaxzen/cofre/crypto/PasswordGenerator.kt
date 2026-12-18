package io.github.eliaxzen.cofre.crypto

import java.security.SecureRandom

enum class CharClass(
    val chars: String,
) {
    UPPER("ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
    LOWER("abcdefghijklmnopqrstuvwxyz"),
    DIGITS("0123456789"),
    SYMBOLS("!@#$%^&*()-_=+[]{};:,.?/"),
}

object PasswordGenerator {
    fun generate(
        length: Int,
        classes: Set<CharClass>,
        rng: SecureRandom = SecureRandom(),
    ): CharArray {
        require(length in 8..64) { "length must be 8..64" }
        require(classes.isNotEmpty()) { "at least one class" }
        val pool = classes.joinToString("") { it.chars }
        // One guaranteed char per class, rest from the pool; nextInt(bound) is unbiased.
        val ordered = classes.toList()
        val out =
            CharArray(length) { i ->
                val src = if (i < ordered.size) ordered[i].chars else pool
                src[rng.nextInt(src.length)]
            }
        for (i in out.size - 1 downTo 1) {
            val j = rng.nextInt(i + 1)
            val t = out[i]
            out[i] = out[j]
            out[j] = t
        }
        return out
    }
}
