package com.rusttouchmapper.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

class MapperForegroundService : Service() {
    inner class LocalBinder : Binder() {
        fun getService(): MapperForegroundService = this@MapperForegroundService
    }

    private val binder = LocalBinder()
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    fun pingDaemon(cb: (Boolean, String) -> Unit) {
        executor.execute {
            val sock = File("/data/local/tmp/rust_touch_mapper.sock")
            val msg = if (sock.exists()) {
                "Socket ada (shell_data_file:s0), akses langsung APK diblokir SELinux"
            } else {
                "Socket /data/local/tmp/rust_touch_mapper.sock tidak ditemukan"
            }
            mainHandler.post { cb(false, msg) }
        }
    }

    fun loadProfile(path: String, cb: (Boolean, String) -> Unit) {
        cb(false, "Load belum tersedia: $path")
    }

    fun sendKeyEvent(keyCode: Int, isDown: Boolean, cb: (Boolean, String) -> Unit) {
        cb(false, "KeyEvent belum tersedia ($keyCode, $isDown)")
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                "RustTouchMapper Service",
                NotificationManager.IMPORTANCE_LOW
            )
            mgr?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("RustTouchMapper2")
            .setContentText("Foreground service aktif")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "rust_touch_mapper_fg"
        private const val NOTIFICATION_ID = 1001
    }
}
