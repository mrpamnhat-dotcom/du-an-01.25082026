package vn.autoview.usbcamera

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.drawable.GradientDrawable

class RotationAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var bubble: LinearLayout? = null
    private var panel: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var isExpanded = false
    private var lastPackage = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ensureOverlay()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == "com.android.settings") return
        lastPackage = pkg
        val prefs = getSharedPreferences("landscape_launcher", MODE_PRIVATE)
        if (!prefs.getBoolean("force_landscape", false) || !Settings.System.canWrite(this)) return

        val reverseEnabled = prefs.getBoolean("game_reverse_rotation", true)
        val reversePackages = prefs.getStringSet("reverse_packages", emptySet()) ?: emptySet()
        val base = prefs.getInt("landscape_rotation", 1)
        val shouldReverse = reverseEnabled && (reversePackages.isEmpty() || pkg in reversePackages)
        val target = if (shouldReverse) { if (base == 1) 3 else 1 } else base
        runCatching {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, target)
        }
        ensureOverlay()
    }

    private fun ensureOverlay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) return
        if (bubble != null) return
        val wm = windowManager ?: return
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = rounded(0xE6222835.toInt(), 100f)
            elevation = dp(8).toFloat()
            setPadding(dp(7), dp(7), dp(7), dp(7))
        }
        val trigger = TextView(this).apply {
            text = "↻"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            background = rounded(0xFF455A75.toInt(), 100f)
            setOnClickListener { revealPanel() }
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        }
        root.addView(trigger)
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, dp(5), 0, 0)
        }
        addChoice(controls, "90°") { applyRotation(1) }
        addChoice(controls, "270°") { applyRotation(3) }
        addChoice(controls, "AUTO") { restoreAutoRotation() }
        addChoice(controls, "×") { collapseAndFade() }
        root.addView(controls)
        bubble = root
        panel = controls
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = dp(8)
        }
        runCatching { wm.addView(root, params) }
        collapseAndFade()
    }

    private fun addChoice(parent: LinearLayout, label: String, action: () -> Unit) {
        val item = TextView(this).apply {
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            background = rounded(0xFF344154.toInt(), 12f)
            setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(34)).apply { topMargin = dp(4) }
        }
        parent.addView(item)
    }

    private fun revealPanel() {
        ensureOverlay()
        isExpanded = true
        bubble?.alpha = 1f
        panel?.visibility = View.VISIBLE
        handler.removeCallbacksAndMessages(null)
    }

    private fun collapseAndFade() {
        isExpanded = false
        panel?.visibility = View.GONE
        bubble?.alpha = 1f
        handler.removeCallbacks(fadeRunnable)
        handler.postDelayed(fadeRunnable, 1800)
    }

    private val fadeRunnable = Runnable {
        if (!isExpanded) bubble?.animate()?.alpha(0.22f)?.setDuration(450)?.start()
    }

    private fun applyRotation(rotation: Int) {
        val prefs = getSharedPreferences("landscape_launcher", MODE_PRIVATE)
        val base = prefs.getInt("landscape_rotation", 1)
        val reverse = prefs.getBoolean("game_reverse_rotation", true) && lastPackage.isNotBlank()
        val target = if (reverse && rotation == base) { if (rotation == 1) 3 else 1 } else rotation
        runCatching {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            Settings.System.putInt(contentResolver, Settings.System.USER_ROTATION, target)
        }
        collapseAndFade()
    }

    private fun restoreAutoRotation() {
        runCatching {
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1)
        }
        collapseAndFade()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            handler.post { bubble?.alpha = 1f }
        }
        return false
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        bubble?.let { view -> runCatching { windowManager?.removeView(view) } }
        bubble = null
        super.onDestroy()
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius.toInt()).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
