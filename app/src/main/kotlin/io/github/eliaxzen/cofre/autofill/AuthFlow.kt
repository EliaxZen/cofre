package io.github.eliaxzen.cofre.autofill

import io.github.eliaxzen.cofre.vault.Category
import io.github.eliaxzen.cofre.vault.Match
import io.github.eliaxzen.cofre.vault.VaultItem
import io.github.eliaxzen.cofre.vault.VaultState
import java.util.Locale

sealed interface AuthStep {
    data object Unlock : AuthStep

    data class Pick(
        val matches: List<Match>,
    ) : AuthStep

    data class Confirm(
        val match: Match,
        val reasons: List<AuthReason>,
    ) : AuthStep

    data class Associate(
        val candidates: List<VaultItem>,
    ) : AuthStep

    data class CertChanged(
        val item: VaultItem,
        val current: Set<String>,
    ) : AuthStep

    data object Done : AuthStep
}

/** Pure: every input is recomputed by the Activity from the structure and the vault, never read from the Intent extras. */
object AuthFlow {
    @Suppress("LongParameterList")
    fun next(
        state: VaultState,
        mode: AuthMode,
        passwordRequired: Boolean,
        matches: List<Match>,
        certChanged: List<VaultItem>,
        a11yThirdParty: Boolean,
        webInApp: Boolean,
        chosen: Match?,
        insecure: Boolean = false,
        currentCerts: Set<String> = emptySet(),
    ): AuthStep {
        if (state !is VaultState.Unlocked) return AuthStep.Unlock
        // The Activity locks the vault first, so only the master password can get past this step.
        if (mode == AuthMode.REAUTH && passwordRequired) return AuthStep.Unlock
        if (matches.isEmpty()) {
            return if (certChanged.isNotEmpty()) {
                AuthStep.CertChanged(certChanged.first(), currentCerts)
            } else {
                AuthStep.Associate(candidates(state.items))
            }
        }
        val m = chosen ?: matches.singleOrNull() ?: return AuthStep.Pick(matches)
        val reasons = reasonsFor(m, webInApp, a11yThirdParty, insecure)
        return if (reasons.isEmpty()) AuthStep.Done else AuthStep.Confirm(m, reasons)
    }

    /** R31: every applicable warning is shown, so a third-party accessibility service is never hidden by another one. */
    fun reasonsFor(
        m: Match,
        webInApp: Boolean,
        a11yThirdParty: Boolean,
        insecure: Boolean,
    ): List<AuthReason> =
        listOfNotNull(
            AuthReason.WEB_IN_APP.takeIf { webInApp },
            (if (insecure) AuthReason.INSECURE else AuthReason.OTHER_HOST).takeIf { m.weak },
            AuthReason.ACCESSIBILITY.takeIf { a11yThirdParty },
        )

    private fun candidates(items: List<VaultItem>) =
        items
            .filter { it.category == Category.LOGIN && it.password.isNotEmpty() }
            .sortedWith(compareBy<VaultItem> { !it.favorite }.thenBy { it.title.lowercase(Locale.ROOT) })
}

/** `AB:CD:EF:01:…:9A:BC:DE:F0` from 64 hex chars (first and last 4 bytes); empty when [hex] is not a SHA-256 digest. */
fun fingerprintShort(hex: String): String {
    if (hex.length != SHA256_HEX || !hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return ""
    val bytes = hex.uppercase(Locale.ROOT).chunked(2)
    return (bytes.take(4) + "…" + bytes.takeLast(4)).joinToString(":")
}

private const val SHA256_HEX = 64

private val BIDI = setOf('\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D', '\u202E', '\u2066', '\u2067', '\u2068', '\u2069')
private const val LABEL_MAX = 40

/** The app label is chosen by the (possibly hostile) app: no control, format or bidi characters, at most 40 chars. */
fun sanitizeLabel(raw: String): String {
    val clean =
        raw
            .filter {
                val t = Character.getType(it)
                !Character.isISOControl(it) &&
                    t != Character.FORMAT.toInt() &&
                    t != Character.LINE_SEPARATOR.toInt() &&
                    t != Character.PARAGRAPH_SEPARATOR.toInt() &&
                    it !in BIDI
            }.trim()
    if (clean.length <= LABEL_MAX) return clean
    val cut = clean.take(LABEL_MAX)
    return (if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut) + "\u2026"
}
