package io.github.eliaxzen.cofre.autofill

import android.content.pm.PackageManager

data class Requester(
    val certs: Set<String>,
    val isInstantApp: Boolean,
)

class RequesterResolver(
    private val pm: PackageManager,
) {
    /** Null when the package cannot be read (unknown or not visible): the requester is then unverifiable (R6). */
    @Suppress("DEPRECATION")
    fun read(pkg: String): Requester? =
        try {
            val signers = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners
            signers?.let { Requester(CertDigest.canonicalSet(it.map { s -> s.toByteArray() }), pm.isInstantApp(pkg)) }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
}
