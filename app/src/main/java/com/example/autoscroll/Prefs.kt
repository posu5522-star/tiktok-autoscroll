package com.example.autoscroll

import android.content.Context

object Prefs {
    private const val NAME = "autoscroll"
    const val KEY_ENABLED = "enabled"
    const val KEY_INTERVAL = "interval_sec"
    const val KEY_TEST_AT = "test_at"        // テストスワイプの要求時刻
    const val KEY_LAST_PKG = "last_pkg"      // 最後に前面に来たアプリ
    const val KEY_SWIPE_OK = "swipe_ok"
    const val KEY_SWIPE_NG = "swipe_ng"
    const val KEY_CONNECTED_AT = "connected_at"
    const val DEFAULT_INTERVAL = 60

    fun get(context: Context) = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
}
