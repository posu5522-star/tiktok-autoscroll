package com.example.autoscroll

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var diag: TextView
    private lateinit var toggle: Button
    private lateinit var interval: EditText
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        diag = findViewById(R.id.diag)
        toggle = findViewById(R.id.toggle)
        interval = findViewById(R.id.interval)

        val prefs = Prefs.get(this)
        interval.setText(prefs.getInt(Prefs.KEY_INTERVAL, Prefs.DEFAULT_INTERVAL).toString())

        val force = findViewById<CheckBox>(R.id.force)
        force.isChecked = prefs.getBoolean(Prefs.KEY_FORCE, true)
        force.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(Prefs.KEY_FORCE, checked).apply()
        }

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

        findViewById<Button>(R.id.test).setOnClickListener {
            if (!serviceOn()) {
                Toast.makeText(this, "先にユーザー補助をオンにしてください", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            prefs.edit().putLong(Prefs.KEY_TEST_AT, System.currentTimeMillis()).apply()
            Toast.makeText(this, "5秒以内にTikTokを開いてください", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun serviceOn(): Boolean {
        val me = ComponentName(this, ScrollService::class.java)
        val list = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return list.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private fun refresh() {
        val p = Prefs.get(this)
        val enabled = p.getBoolean(Prefs.KEY_ENABLED, false)
        toggle.text = if (enabled) "② 自動スクロールを止める" else "② 自動スクロールを始める"
        status.text = when {
            !serviceOn() -> "ユーザー補助がまだオフです。①から「TikTok自動スクロール」をオンにしてください。"
            enabled -> "動作中：TikTokを開くと、設定した秒数ごとに次の動画へ進みます。"
            else -> "停止中（②を押すと始まります）"
        }
        diag.text = buildString {
            append("【診断情報】\n")
            append("ユーザー補助: ").append(if (serviceOn()) "オン" else "オフ").append('\n')
            append("サービス接続: ").append(if (p.getLong(Prefs.KEY_CONNECTED_AT, 0) > 0) "あり" else "なし").append('\n')
            append("最後に開いたアプリ: ").append(p.getString(Prefs.KEY_LAST_PKG, "（まだなし）")).append('\n')
            append("スワイプ成功: ").append(p.getInt(Prefs.KEY_SWIPE_OK, 0))
            append(" / 失敗: ").append(p.getInt(Prefs.KEY_SWIPE_NG, 0)).append('\n')
            append("タイマー回数: ").append(p.getInt(Prefs.KEY_TICKS, 0)).append('\n')
            append("最後の動作: ").append(p.getString(Prefs.KEY_LAST_ACTION, "（まだなし）")).append('\n')
            append("最後のエラー: ").append(p.getString(Prefs.KEY_LAST_ERROR, "なし"))
        }
    }
}
