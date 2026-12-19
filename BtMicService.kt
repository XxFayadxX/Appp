package com.fayad.btmic

import android.annotation.TargetApi
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock

class BtMicService : Service() {

    companion object {
        @Volatile var running = false
        @Volatile var lastStatus = "متوقف"
        @Volatile var listener: ((String) -> Unit)? = null
        private const val CHANNEL = "btmic"
        private const val CHECK_MS = 500L

        fun publish(msg: String) {
            lastStatus = msg
            listener?.invoke(msg)
        }
    }

    private lateinit var am: AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private var commListener: Any? = null
    private var scoReceiverRegistered = false
    private var scoState = -1
    private var lastScoStart = 0L
    private var scoStarts = 0

    // يراجع التوجيه كل نص ثانية ويرجّعه للسماعة لو اتغيّر
    private val watchdog = object : Runnable {
        override fun run() {
            if (!running) return
            ensureRoute()
            handler.postDelayed(this, CHECK_MS)
        }
    }

    private val scoReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!running) return
            scoState = intent?.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1) ?: -1
            ensureRoute()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        am = getSystemService(Context.AUDIO_SERVICE) as AudioManager

        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Bluetooth Mic", NotificationManager.IMPORTANCE_LOW)
        )
        val n = Notification.Builder(this, CHANNEL)
            .setContentTitle("مايك السماعة شغال")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(1, n)
        }

        running = true
        publish("جاري التوصيل...")

        if (Build.VERSION.SDK_INT >= 31) {
            registerCommListener()
        } else if (!scoReceiverRegistered) {
            val sticky = registerReceiver(
                scoReceiver,
                IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
            )
            scoReceiverRegistered = true
            scoState = sticky?.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1) ?: -1
        }

        handler.removeCallbacks(watchdog)
        handler.post(watchdog)
        return START_STICKY
    }

    private fun setStatus(msg: String) {
        if (msg != lastStatus) publish(msg)
    }

    private fun ensureRoute() {
        if (am.mode != AudioManager.MODE_IN_COMMUNICATION) {
            am.mode = AudioManager.MODE_IN_COMMUNICATION
        }
        if (Build.VERSION.SDK_INT >= 31) routeNew() else routeLegacy()
    }

    @TargetApi(31)
    private fun routeNew() {
        val list = am.availableCommunicationDevices.filter {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
        val target = list.firstOrNull { it.productName.toString().contains("R60", true) }
            ?: list.firstOrNull()
        if (target == null) {
            setStatus("مش لاقي السماعة. اتأكد إنها متوصلة بالبلوتوث")
            return
        }
        if (am.communicationDevice?.id == target.id) {
            setStatus("شغال ثابت: ${target.productName}")
            return
        }
        val ok = am.setCommunicationDevice(target)
        setStatus(if (ok) "جاري التثبيت على: ${target.productName}" else "فشل التوجيه، بحاول تاني...")
    }

    @Suppress("DEPRECATION")
    private fun routeLegacy() {
        if (scoState == AudioManager.SCO_AUDIO_STATE_CONNECTED) {
            if (!am.isBluetoothScoOn) am.isBluetoothScoOn = true
            setStatus("شغال ثابت (Bluetooth SCO)")
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastScoStart >= 3000) {
            lastScoStart = now
            am.startBluetoothSco()
            scoStarts++
            am.isBluetoothScoOn = true
        }
        setStatus("جاري التوصيل بالسماعة...")
    }

    @TargetApi(31)
    private fun registerCommListener() {
        if (commListener != null) return
        val l = AudioManager.OnCommunicationDeviceChangedListener { handler.post { ensureRoute() } }
        commListener = l
        am.addOnCommunicationDeviceChangedListener(mainExecutor, l)
    }

    @TargetApi(31)
    private fun unregisterCommListener() {
        (commListener as? AudioManager.OnCommunicationDeviceChangedListener)?.let {
            am.removeOnCommunicationDeviceChangedListener(it)
        }
        commListener = null
    }

    @Suppress("DEPRECATION")
    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        if (::am.isInitialized) {
            if (Build.VERSION.SDK_INT >= 31) {
                unregisterCommListener()
                am.clearCommunicationDevice()
            } else {
                if (scoReceiverRegistered) {
                    try {
                        unregisterReceiver(scoReceiver)
                    } catch (_: Exception) {
                    }
                    scoReceiverRegistered = false
                }
                repeat(scoStarts) { am.stopBluetoothSco() }
                scoStarts = 0
                am.isBluetoothScoOn = false
            }
            am.mode = AudioManager.MODE_NORMAL
        }
        publish("متوقف")
        super.onDestroy()
    }
}
