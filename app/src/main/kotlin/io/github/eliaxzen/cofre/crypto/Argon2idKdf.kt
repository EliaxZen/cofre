package io.github.eliaxzen.cofre.crypto

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode

/**
 * Argon2id v1.3 via the native argon2kt library (about 5x faster than the pure-Java BouncyCastle on the target
 * device, see the README benchmark). Needs the JNI library, so JVM tests use the BouncyCastle reference in src/test.
 */
object Argon2idKdf : Kdf {
    private val argon2 by lazy { Argon2Kt() }

    override fun derive(
        password: ByteArray,
        salt: ByteArray,
        params: KdfParams,
    ): ByteArray =
        argon2
            .hash(
                Argon2Mode.ARGON2_ID,
                password,
                salt,
                tCostInIterations = params.iterations,
                mCostInKibibyte = params.memoryKiB,
                parallelism = params.parallelism,
                hashLengthInBytes = 32,
            ).rawHashAsByteArray()
}
