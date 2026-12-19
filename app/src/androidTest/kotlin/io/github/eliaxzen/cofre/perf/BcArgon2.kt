package io.github.eliaxzen.cofre.perf

import io.github.eliaxzen.cofre.crypto.KdfParams
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/** BouncyCastle Argon2id (the RFC 9106 reference path), kept in androidTest only to cross-check the native lib. */
object BcArgon2 {
    fun derive(
        password: ByteArray,
        salt: ByteArray,
        params: KdfParams,
        secret: ByteArray? = null,
        ad: ByteArray? = null,
        outLen: Int = 32,
    ): ByteArray {
        val b =
            Argon2Parameters
                .Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withMemoryAsKB(params.memoryKiB)
                .withIterations(params.iterations)
                .withParallelism(params.parallelism)
                .withSalt(salt)
        if (secret != null) b.withSecret(secret)
        if (ad != null) b.withAdditional(ad)
        val out = ByteArray(outLen)
        Argon2BytesGenerator().apply { init(b.build()) }.generateBytes(password, out)
        return out
    }
}
