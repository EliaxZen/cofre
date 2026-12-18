package io.github.eliaxzen.cofre.crypto

import java.nio.CharBuffer

fun CharArray.toUtf8Zeroable(): ByteArray {
    val bb = Charsets.UTF_8.encode(CharBuffer.wrap(this))
    val out = ByteArray(bb.remaining())
    bb.get(out)
    bb.array().fill(0)
    return out
}

fun ByteArray.wipe() = fill(0)
