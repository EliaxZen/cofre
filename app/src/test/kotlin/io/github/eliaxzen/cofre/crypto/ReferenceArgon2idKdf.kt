package io.github.eliaxzen.cofre.crypto

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

object ReferenceArgon2idKdf : Kdf {
    override fun derive(
        password: ByteArray,
        salt: ByteArray,
        params: KdfParams,
    ): ByteArray = raw(password, salt, params, null, null, 32)

    internal fun raw(
        password: ByteArray,
        salt: ByteArray,
        params: KdfParams,
        secret: ByteArray?,
        ad: ByteArray?,
        outLen: Int,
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
