package vn.autoview.usbcamera

import android.accessibilityservice.AccessibilityService
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

class RotationAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        val prefs = getSharedPreferences("landscape_launcher", MODE_PRIVATE)
        if (!prefs.getBoolean("force_landscape", false) || !Settings.System.canWrite(this)) return
        if (pkg == "com.android.systemui" || pkg == "com.android.settings") return

        val reverseEnabled = prefs.getBoolean("game_reverse_rotation", true)
        val reversePackages = prefs.getStringSet("reverse_packages", emptySet()) ?: emptySet()
        val base = prefs.getInt("landscape_rotation", 1)
        val shouldReverse = reverseEnabled && (reversePackages.isEmpty() || pkg in reversePackages)
        val target = if (shouldReverse && pkg != packageName) {
            if (base == 1) 3 else 1
        } else base

        runCatching {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, target)
        }
    }

    override fun onInterrupt() = Unit
}
