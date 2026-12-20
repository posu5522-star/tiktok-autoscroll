package com.example.autoscroll

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.SharedPreferences
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent

class ScrollService : AccessibilityService() {

    // TikTokのパッケージ名（地域によって異なる）
    private val tiktokPackages = setOf(
        "com.zhiliaoapp.musically",   // TikTok（日本・グローバル）
        "com.ss.android.ugc.trill",   // TikTok（一部地域）
        "com.zhiliaoapp.musically.go" // TikTok Lite
    )

    private val handler = Handler(Looper.getMainLooper())
    private var tiktokInFront = false
    private lateinit var prefs: SharedPreferences

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        reschedule()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (isEnabled() && tiktokInFront) swipeUp()
            handler.postDelayed(this, intervalMs())
        }
    }

    override fun onServiceConnected() {
        prefs = Prefs.get(this)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        reschedule()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // キーボードやシステムUIの表示ではTikTokの状態を変えない
        if (pkg == "com.android.systemui" || pkg.contains("inputmethod")) return
        val nowTiktok = pkg in tiktokPackages
        if (nowTiktok && !tiktokInFront) {
            tiktokInFront = true
            reschedule() // TikTokを開いた瞬間から数え直す
        } else if (!nowTiktok) {
            tiktokInFront = false
        }
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacks(tick)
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

    private fun swipeUp() {
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f
        val path = Path().apply {
            moveTo(x, m.heightPixels * 0.75f)
            lineTo(x, m.heightPixels * 0.25f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0, 250)
        dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }
}
