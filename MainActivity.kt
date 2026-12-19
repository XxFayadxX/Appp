package com.fayad.btmic

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }
        toggle = Button(this).apply { setOnClickListener { onToggle() } }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            addView(status)
            addView(toggle)
        }
        setContentView(root)
        requestNeededPermissions()
    }

    override fun onResume() {
        super.onResume()
        BtMicService.listener = { msg -> ui.post { render(msg) } }
        render(BtMicService.lastStatus)
    }

    override fun onPause() {
        super.onPause()
        BtMicService.listener = null
    }

    private fun render(msg: String) {
        status.text = msg
        toggle.text = if (BtMicService.running) "إيقاف" else "تشغيل مايك السماعة"
    }

    private fun onToggle() {
        val i = Intent(this, BtMicService::class.java)
        if (BtMicService.running) {
            stopService(i)
        } else {
            if (!hasPermissions()) {
                requestNeededPermissions()
                return
            }
            startForegroundService(i)
        }
    }

    private fun needed(): List<String> {
        val p = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 31) p.add(Manifest.permission.BLUETOOTH_CONNECT)
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
        return p
    }

    private fun hasPermissions() =
        needed().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun requestNeededPermissions() {
        if (!hasPermissions()) requestPermissions(needed().toTypedArray(), 1)
    }
}
