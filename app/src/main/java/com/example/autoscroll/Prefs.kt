package com.example.autoscroll

import android.content.Context

object Prefs {
    private const val NAME = "autoscroll"
    const val KEY_ENABLED = "enabled"
    const val KEY_INTERVAL = "interval_sec"
    const val DEFAULT_INTERVAL = 60

    fun get(context: Context) = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
}
