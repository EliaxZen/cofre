package io.github.eliaxzen.cofre.crypto

import com.lambdapioneer.argon2kt.Argon2Exception
import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import java.nio.ByteBuffer

/** The native KDF could not run (library missing for this ABI, load failure, native error). Callers fail closed. */
class KdfUnavailableException(
    cause: Throwable,
) : Exception("KDF indisponivel", cause)

/**
 * Argon2id v1.3 via the native argon2kt library (about 5x faster than the pure-Java BouncyCastle on the target
 * device, see the README benchmark). Needs the JNI library, so JVM tests use the BouncyCastle reference in src/test.
 */
object Argon2idKdf : Kdf {
    private val argon2 by lazy { Argon2Kt() }

    // shortcut: the native side keeps its own copy of the 64 MiB working memory and the library offers no way to
    // zero it; upgrade only if argon2kt exposes it. Everything the API hands to us is zeroed below.
    override fun derive(
        password: ByteArray,
        salt: ByteArray,
        params: KdfParams,
    ): ByteArray =
        try {
            // The ByteArray overload copies into direct buffers and wipes them itself.
            val result =
                argon2.hash(
                    Argon2Mode.ARGON2_ID,
                    password,
                    salt,
                    tCostInIterations = params.iterations,
                    mCostInKibibyte = params.memoryKiB,
                    parallelism = params.parallelism,
                    hashLengthInBytes = 32,
                )
            try {
                result.rawHashAsByteArray()
            } finally {
                // The encoded string (base64 of the hash) is never read, so no immutable String copy is made.
                result.rawHash.zero()
                result.encodedOutput.zero()
            }
        } catch (e: LinkageError) {
            throw KdfUnavailableException(e)
        } catch (e: Argon2Exception) {
            throw KdfUnavailableException(e)
        }

    private fun ByteBuffer.zero() {
        if (isReadOnly) return
        for (i in 0 until capacity()) put(i, 0)
    }
}
