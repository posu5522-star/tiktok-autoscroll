package com.example.autoscroll

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var interval: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        toggle = findViewById(R.id.toggle)
        interval = findViewById(R.id.interval)

        val prefs = Prefs.get(this)
        interval.setText(prefs.getInt(Prefs.KEY_INTERVAL, Prefs.DEFAULT_INTERVAL).toString())

        findViewById<Button>(R.id.openSettings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        toggle.setOnClickListener {
            val sec = interval.text.toString().toIntOrNull()?.coerceAtLeast(3) ?: Prefs.DEFAULT_INTERVAL
            interval.setText(sec.toString())
            val enabled = !prefs.getBoolean(Prefs.KEY_ENABLED, false)
            prefs.edit()
                .putInt(Prefs.KEY_INTERVAL, sec)
                .putBoolean(Prefs.KEY_ENABLED, enabled)
                .apply()
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun serviceOn(): Boolean {
        val me = ComponentName(this, ScrollService::class.java).flattenToString()
        val list = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return list.split(':').any { it.equals(me, ignoreCase = true) }
    }

    private fun refresh() {
        val enabled = Prefs.get(this).getBoolean(Prefs.KEY_ENABLED, false)
        toggle.text = if (enabled) "② 自動スクロールを止める" else "② 自動スクロールを始める"
        status.text = when {
            !serviceOn() -> "ユーザー補助がまだオフです。①から「TikTok自動スクロール」をオンにしてください。"
            enabled -> "動作中：TikTokを開くと自動で次の動画へ進みます。"
            else -> "停止中"
        }
    }
}
