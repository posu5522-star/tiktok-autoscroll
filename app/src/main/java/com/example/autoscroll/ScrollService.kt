package com.example.autoscroll

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.SharedPreferences
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class ScrollService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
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

    private val testSwipe = Runnable {
        try { next(showToast = true) } catch (t: Throwable) { saveError(t); toast("エラー: ${t.javaClass.simpleName}") }
    }

    private val tick = object : Runnable {
        override fun run() {
            // 先に次回を予約しておく（途中でエラーが起きても止まらないように）
            handler.postDelayed(this, intervalMs())
            try {
                prefs.edit().putInt(Prefs.KEY_TICKS, prefs.getInt(Prefs.KEY_TICKS, 0) + 1).apply()
                if (!isEnabled()) { action("停止中なので何もしない"); return }
                if (prefs.getBoolean(Prefs.KEY_FORCE, true)) {
                    // テストと同じ動き。ただしこのアプリの画面が出ているときはスワイプしない
                    val rootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
                    if (rootPkg == packageName) { action("このアプリの画面なので何もしない"); return }
                } else if (!tiktokOnScreen()) {
                    action("TikTokと判定できず何もしない（$lastCheck）"); return
                }
                next(showToast = false)
            } catch (t: Throwable) {
                saveError(t)
            }
        }
    }

    override fun onServiceConnected() {
        prefs = Prefs.get(this)
        // アプリが落ちたときに原因を残す
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, e ->
            try {
                prefs.edit().putString(Prefs.KEY_LAST_ERROR, "異常終了: " + e.stackTraceToString().take(600)).commit()
            } catch (_: Throwable) {}
            previous?.uncaughtException(th, e)
        }
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        prefs.edit().putLong(Prefs.KEY_CONNECTED_AT, System.currentTimeMillis()).apply()
        reschedule()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 診断用に、最後に前面に来たアプリだけ記録する（自分のトーストやキーボードは無視）
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || pkg == "com.android.systemui" ||
            pkg.contains("inputmethod") || pkg.contains("keyboard")) return
        lastFrontPkg = pkg
        if (!::prefs.isInitialized) return
        prefs.edit().putString(Prefs.KEY_LAST_PKG, pkg).apply()
    }

    // 画面切り替えの通知で最後に前面に来たアプリ（自分・システム・キーボードは除く）
    @Volatile private var lastFrontPkg: String? = null

    /** スワイプする直前に、いま画面に出ているのがTikTokかを確かめる（3通りのどれかで判定できればOK） */
    private fun tiktokOnScreen(): Boolean {
        val rootPkg = try { rootInActiveWindow?.packageName?.toString() } catch (_: Throwable) { null }
        if (rootPkg != null && isTiktok(rootPkg)) return true
        val inWindows = try {
            windows?.any { w ->
                w.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION &&
                    w.root?.packageName?.toString()?.let { isTiktok(it) } == true
            } ?: false
        } catch (_: Throwable) { false }
        if (inWindows) return true
        val last = lastFrontPkg
        if (last != null && isTiktok(last)) return true
        lastCheck = "画面=${rootPkg ?: "不明"} / 最後=${last ?: "不明"}"
        return false
    }

    private var lastCheck = ""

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

    /** 次の動画へ進む。まずスクロール操作を直接呼び、だめならスワイプ。 */
    private fun next(showToast: Boolean) {
        val byNode = try { scrollByNode() } catch (t: Throwable) { saveError(t); false }
        if (byNode) {
            count(Prefs.KEY_SWIPE_OK)
            action("スクロール操作で次へ")
            if (showToast) toast("成功：スクロール操作で次へ進めました")
            return
        }
        swipeUp(showToast)
    }

    /** 縦に下へスクロールできる一番大きい部分（動画フィード）に「下へ」を送る。横向きの画面は対象外 */
    private fun scrollByNode(): Boolean {
        val roots = buildList {
            rootInActiveWindow?.let { add(it) }
            windows?.forEach { w -> w.root?.let { add(it) } }
        }
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0L
        val rect = android.graphics.Rect()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 40) return
            val pkg = n.packageName?.toString() ?: ""
            val canScrollDown = n.actionList.any {
                it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
            }
            if (n.isScrollable && canScrollDown && isTiktok(pkg)) {
                n.getBoundsInScreen(rect)
                val area = rect.width().toLong() * rect.height()
                if (area > bestArea) { bestArea = area; best = n }
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        roots.forEach { walk(it, 0) }
        val target = best ?: return false
        val h = resources.displayMetrics.heightPixels
        if (bestArea < (resources.displayMetrics.widthPixels.toLong() * h) / 3) return false
        return target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id)
    }

    private fun swipeUp(showToast: Boolean) {
        val m = resources.displayMetrics
        val x = m.widthPixels / 2f
        val path = Path().apply {
            moveTo(x, m.heightPixels * 0.70f)
            lineTo(x, m.heightPixels * 0.25f)
        }
        val stroke = GestureDescription.StrokeDescription(path, 50, 200)
        val ok = dispatchGesture(
            GestureDescription.Builder().addStroke(stroke).build(),
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) {
                    count(Prefs.KEY_SWIPE_OK)
                    action("スワイプ完了")
                    if (showToast) toast("スワイプ完了（スクロール部分が見つからなかったのでスワイプを使用）")
                }
                override fun onCancelled(d: GestureDescription?) {
                    count(Prefs.KEY_SWIPE_NG)
                    action("スワイプ取り消し")
                    if (showToast) toast("スワイプが取り消されました")
                }
            },
            null
        )
        if (!ok) {
            count(Prefs.KEY_SWIPE_NG)
            if (showToast) toast("スワイプできませんでした")
        }
    }

    private fun action(msg: String) {
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.JAPAN).format(java.util.Date())
        prefs.edit().putString(Prefs.KEY_LAST_ACTION, "$t $msg").apply()
    }

    private fun saveError(t: Throwable) {
        prefs.edit().putString(Prefs.KEY_LAST_ERROR, t.stackTraceToString().take(600)).apply()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private fun count(key: String) {
        prefs.edit().putInt(key, prefs.getInt(key, 0) + 1).apply()
    }
}
