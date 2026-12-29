package com.rusttouchmapper

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.rusttouchmapper.overlay.OverlayController
import com.rusttouchmapper.service.MapperForegroundService
import java.io.File

class MainActivity : ComponentActivity() {

    private var boundService: MapperForegroundService? = null
    private var isBound = false
    private var overlayEditMode = true
    private var overlayVisible = false

    private lateinit var statusText: TextView
    private lateinit var overlayController: OverlayController

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? MapperForegroundService.LocalBinder
            boundService = binder?.getService()
            isBound = true
            statusText.text = "Status: Service terhubung"
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundService = null
            isBound = false
            statusText.text = "Status: Service terputus"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        overlayController = OverlayController(this).apply {
            addMarker(KeyEvent.KEYCODE_W, "W", 0.20f, 0.65f, "hold")
            addMarker(KeyEvent.KEYCODE_SPACE, "JMP", 0.82f, 0.78f, "tap")
        }

        statusText = TextView(this).apply {
            text = "Status: Ready"
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(0, 0, 0, 24)
        }

        val btnStartService = Button(this).apply {
            text = "Start Foreground Service"
            setOnClickListener {
                requestRuntimePermissions()
                val intent = Intent(this@MainActivity, MapperForegroundService::class.java)
                ContextCompat.startForegroundService(this@MainActivity, intent)
                bindService(intent, connection, Context.BIND_AUTO_CREATE)
            }
        }

        val btnPing = Button(this).apply {
            text = "Ping Daemon (/data/local/tmp socket)"
            setOnClickListener {
                val svc = boundService
                if (svc == null) {
                    statusText.text = "Status: Nyalakan service dulu"
                    return@setOnClickListener
                }
                svc.pingDaemon { ok, msg ->
                    statusText.text = if (ok) "Ping OK: $msg" else "Ping GAGAL: $msg"
                }
            }
        }

        val btnToggleOverlay = Button(this).apply {
            text = "Toggle Overlay"
            setOnClickListener {
                if (!ensureOverlayPermission()) return@setOnClickListener
                if (overlayVisible) {
                    overlayController.hide()
                    overlayVisible = false
                    statusText.text = "Status: Overlay disembunyikan"
                } else {
                    overlayController.show()
                    overlayVisible = true
                    statusText.text = "Status: Overlay aktif (drag marker)"
                }
            }
        }

        val btnToggleEdit = Button(this).apply {
            text = "Toggle Edit / Play Mode"
            setOnClickListener {
                overlayEditMode = !overlayEditMode
                overlayController.setEditMode(overlayEditMode)
                statusText.text = if (overlayEditMode) {
                    "Status: Mode Edit (marker bisa di-drag)"
                } else {
                    "Status: Mode Main (sentuhan tembus ke game)"
                }
            }
        }

        val btnSaveLoad = Button(this).apply {
            text = "Save & Load Profile JSON"
            setOnClickListener {
                val profileFile = File(filesDir, "active_profile.json")
                overlayController.saveProfileToFile(profileFile, "default")
                val svc = boundService
                if (svc == null) {
                    statusText.text = "Saved: ${profileFile.absolutePath}"
                    return@setOnClickListener
                }
                svc.loadProfile(profileFile.absolutePath) { ok, msg ->
                    statusText.text = if (ok) "Load OK: $msg" else "Load GAGAL: $msg"
                }
            }
        }

        val btnTestKey = Button(this).apply {
            text = "Test KeyEvent (SPACE tap)"
            setOnClickListener {
                val svc = boundService
                if (svc == null) {
                    statusText.text = "Status: Nyalakan service dulu"
                    return@setOnClickListener
                }
                svc.sendKeyEvent(KeyEvent.KEYCODE_SPACE, true) { okDown, msgDown ->
                    if (!okDown) {
                        statusText.text = "DOWN gagal: $msgDown"
                        return@sendKeyEvent
                    }
                    svc.sendKeyEvent(KeyEvent.KEYCODE_SPACE, false) { okUp, msgUp ->
                        statusText.text = if (okUp) "SPACE tap OK" else "UP gagal: $msgUp"
                    }
                }
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(18, 20, 24))
            setPadding(40, 64, 40, 40)
            addView(statusText)
            addView(btnStartService)
            addView(btnPing)
            addView(btnToggleOverlay)
            addView(btnToggleEdit)
            addView(btnSaveLoad)
            addView(btnTestKey)
        }

        setContentView(root)
    }

    override fun onStart() {
        super.onStart()
        val intent = Intent(this, MapperForegroundService::class.java)
        bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    override fun onStop() {
        if (isBound) {
            unbindService(connection)
            isBound = false
        }
        super.onStop()
    }

    private fun ensureOverlayPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            statusText.text = "Status: Aktifkan Display over other apps dulu"
            return false
        }
        return true
    }

    private fun requestRuntimePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    1001
                )
            }
        }
    }
}
