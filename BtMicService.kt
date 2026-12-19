package com.fayad.btmic

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder

class BtMicService : Service() {

    companion object {
        @Volatile var running = false
        @Volatile var lastStatus = "متوقف"
        @Volatile var listener: ((String) -> Unit)? = null
        private const val CHANNEL = "btmic"

        fun publish(msg: String) {
            lastStatus = msg
            listener?.invoke(msg)
        }
    }

    private lateinit var am: AudioManager

    override fun onBind(intent: Intent?): IBinder? = null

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
        route()
        return START_STICKY
    }

    @Suppress("DEPRECATION")
    private fun route() {
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        if (Build.VERSION.SDK_INT >= 31) {
            val list = am.availableCommunicationDevices.filter {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
            val target = list.firstOrNull { it.productName.toString().contains("R60", true) }
                ?: list.firstOrNull()
            if (target == null) {
                publish("مش لاقي السماعة. اتأكد إنها متوصلة بالبلوتوث")
                return
            }
            val ok = am.setCommunicationDevice(target)
            publish(if (ok) "شغال: ${target.productName}" else "فشل التوجيه للسماعة")
        } else {
            am.startBluetoothSco()
            am.isBluetoothScoOn = true
            publish("شغال (Bluetooth SCO)")
        }
    }

    @Suppress("DEPRECATION")
    override fun onDestroy() {
        if (::am.isInitialized) {
            if (Build.VERSION.SDK_INT >= 31) {
                am.clearCommunicationDevice()
            } else {
                am.stopBluetoothSco()
                am.isBluetoothScoOn = false
            }
            am.mode = AudioManager.MODE_NORMAL
        }
        running = false
        publish("متوقف")
        super.onDestroy()
    }
}
