package com.example.autoscroll

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.SharedPreferences
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class ScrollService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var tiktokInFront = false
    private lateinit var prefs: SharedPreferences

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            Prefs.KEY_ENABLED, Prefs.KEY_INTERVAL -> reschedule()
            Prefs.KEY_TEST_AT -> {
                // 5秒後に、どのアプリが前面でも1回だけスワイプする
                handler.removeCallbacks(testSwipe)
                handler.postDelayed(testSwipe, 5000)
            }
        }
    }

    private val testSwipe = Runnable { swipeUp(showToast = true) }

    private val tick = object : Runnable {
        override fun run() {
            if (isEnabled() && tiktokInFront) swipeUp(showToast = false)
            handler.postDelayed(this, intervalMs())
        }
    }

    override fun onServiceConnected() {
        prefs = Prefs.get(this)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        prefs.edit().putLong(Prefs.KEY_CONNECTED_AT, System.currentTimeMillis()).apply()
        reschedule()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui" || pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        if (!::prefs.isInitialized) return
        prefs.edit().putString(Prefs.KEY_LAST_PKG, pkg).apply()

        val nowTiktok = isTiktok(pkg)
        if (nowTiktok && !tiktokInFront) {
            tiktokInFront = true
            reschedule()
        } else if (!nowTiktok && pkg != packageName) {
            tiktokInFront = false
        } else if (pkg == packageName) {
            tiktokInFront = false
        }
    }

    private fun isTiktok(pkg: String): Boolean =
        pkg == "com.zhiliaoapp.musically" ||
        pkg == "com.ss.android.ugc.trill" ||
        pkg.startsWith("com.ss.android.ugc") ||
        pkg.startsWith("com.zhiliaoapp") ||
        pkg.contains("tiktok", ignoreCase = true)

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::prefs.isInitialized) prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        super.onDestroy()
    }

    private fun isEnabled() = prefs.getBoolean(Prefs.KEY_ENABLED, false)

    private fun intervalMs(): Long =
        prefs.getInt(Prefs.KEY_INTERVAL, Prefs.DEFAULT_INTERVAL).coerceAtLeast(3) * 1000L

    private fun reschedule() {
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, intervalMs())
    }

    private fun swipeUp(showToast: Boolean) {
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f
        val path = Path().apply {
            moveTo(x, m.heightPixels * 0.80f)
            lineTo(x, m.heightPixels * 0.20f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 300)
        val ok = dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            object : GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) = count(Prefs.KEY_SWIPE_OK)
                override fun onCancelled(d: GestureDescription?) = count(Prefs.KEY_SWIPE_NG)
            },
            null
        )
        if (!ok) count(Prefs.KEY_SWIPE_NG)
        if (showToast) Toast.makeText(this, if (ok) "テストスワイプしました" else "スワイプできませんでした", Toast.LENGTH_SHORT).show()
    }

    private fun count(key: String) {
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }
}
