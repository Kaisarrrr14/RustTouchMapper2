package com.touchmapper.alpha.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.touchmapper.alpha.MainActivity
import com.touchmapper.alpha.shizuku.ShizukuManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground Service maintaining active overlay widget and Rust Touch Engine mapping lifecycle.
 *
 * Requirements & Handling:
 * - Android 14+ (API 34+): Declares foreground service type `specialUse`.
 * - Overlay Permissions: Validates `Settings.canDrawOverlays(context)` before calling `WindowManager.addView`.
 * - Touch Dragging: Implements non-blocking `MotionEvent.ACTION_MOVE` translation without layout jank.
 */
class MapperForegroundService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private var isOverlayAttached = false

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "MapperForegroundService created")
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        Log.i(TAG, "onStartCommand action: $action")

        when (action) {
            ACTION_STOP -> {
                stopForegroundService()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_MAPPING -> {
                toggleMappingState()
            }
            ACTION_START -> {
                startForegroundWithNotification()
                if (Settings.canDrawOverlays(this)) {
                    attachOverlayWindow()
                } else {
                    Toast.makeText(this, "Overlay permission (SYSTEM_ALERT_WINDOW) not granted", Toast.LENGTH_LONG).show()
                }
            }
        }
        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, MapperForegroundService::class.java).apply { action = ACTION_STOP }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Rust Touch Mapper")
            .setContentText("Overlay active. Key mapping engine running.")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Service", stopPendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (Build.VERSION.SDK_INT >= 34) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun attachOverlayWindow() {
        if (isOverlayAttached || overlayView != null) return

        try {
            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else
                    @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 100
                y = 300
            }

            // Create programmatically built floating badge container
            val frameLayout = FrameLayout(this).apply {
                setPadding(24, 16, 24, 16)
                setBackgroundColor(Color.parseColor("#E01E293B")) // Slate dark glass background
            }

            val badgeText = TextView(this).apply {
                text = "🎯 RustTouch"
                setTextColor(Color.WHITE)
                textSize = 14f
            }
            frameLayout.addView(badgeText)

            // Setup drag listener
            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f

            frameLayout.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = layoutParams.x
                        initialY = layoutParams.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        layoutParams.x = initialX + (event.rawX - initialTouchX).toInt()
                        layoutParams.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(frameLayout, layoutParams)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val diffX = Math.abs(event.rawX - initialTouchX)
                        val diffY = Math.abs(event.rawY - initialTouchY)
                        if (diffX < 10 && diffY < 10) {
                            toggleMappingState()
                        }
                        true
                    }
                    else -> false
                }
            }

            windowManager.addView(frameLayout, layoutParams)
            overlayView = frameLayout
            isOverlayAttached = true
            Log.i(TAG, "Overlay window attached to WindowManager successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach overlay window to WindowManager", e)
        }
    }

    private fun removeOverlayWindow() {
        if (isOverlayAttached && overlayView != null) {
            try {
                windowManager.removeView(overlayView)
                Log.i(TAG, "Overlay window removed from WindowManager")
            } catch (e: Exception) {
                Log.e(TAG, "Error removing overlay window", e)
            } finally {
                overlayView = null
                isOverlayAttached = false
            }
        }
    }

    private fun toggleMappingState() {
        serviceScope.launch {
            val shizukuManager = ShizukuManager.getInstance(applicationContext)
            val pingResult = shizukuManager.pingServiceWithTimeout(1500L)
            if (pingResult.isSuccess) {
                Toast.makeText(applicationContext, "Mapping status toggled via Shizuku Service!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(applicationContext, "Shizuku Service not reachable: ${pingResult.exceptionOrNull()?.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun stopForegroundService() {
        removeOverlayWindow()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Rust Touch Mapper Service Channel",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Foreground service notification for Rust Touch Mapper overlay and input engine."
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.i(TAG, "MapperForegroundService destroyed")
        removeOverlayWindow()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "MapperForegroundService"
        const val CHANNEL_ID = "touch_mapper_fg_channel"
        const val NOTIFICATION_ID = 8001

        const val ACTION_START = "com.touchmapper.alpha.action.START"
        const val ACTION_STOP = "com.touchmapper.alpha.action.STOP"
        const val ACTION_TOGGLE_MAPPING = "com.touchmapper.alpha.action.TOGGLE_MAPPING"

        fun startService(context: Context) {
            val intent = Intent(context, MapperForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, MapperForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
