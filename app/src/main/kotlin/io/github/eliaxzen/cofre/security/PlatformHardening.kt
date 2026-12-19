package io.github.eliaxzen.cofre.security

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager

object PlatformHardening {
    /** Call in onCreate, after the window exists. */
    fun apply(activity: Activity) {
        val window = activity.window
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(false)
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                window.setHideOverlayWindows(true)
            } catch (_: SecurityException) {
                // R28, best effort: without the permission the other layers (filterTouchesWhenObscured, delay) still apply.
            }
        }
        val decor = window.decorView
        if (Build.VERSION.SDK_INT >= 34) decor.setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
        decor.filterTouchesWhenObscured = true
    }

    /** True if an enabled non-system accessibility service other than ours exists. */
    fun thirdPartyAccessibilityActive(context: Context): Boolean {
        val am = context.getSystemService(AccessibilityManager::class.java)
        return am
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any {
                val app = it.resolveInfo.serviceInfo.applicationInfo
                app.packageName != context.packageName && (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0
            }
    }
}
