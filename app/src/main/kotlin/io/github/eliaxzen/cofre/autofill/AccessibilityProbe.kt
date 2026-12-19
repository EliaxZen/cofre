package io.github.eliaxzen.cofre.autofill

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityManager

data class A11yService(
    val pkg: String,
    val label: String,
    val isSystemApp: Boolean,
)

object AccessibilityProbe {
    fun firstThirdParty(services: List<A11yService>): A11yService? = services.firstOrNull { !it.isSystemApp }

    fun enabled(
        am: AccessibilityManager,
        pm: PackageManager,
    ): List<A11yService> =
        am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).mapNotNull { info ->
            val si = info.resolveInfo?.serviceInfo ?: return@mapNotNull null
            A11yService(
                si.packageName,
                info.resolveInfo.loadLabel(pm).toString(),
                si.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
            )
        }
}
