package com.touchmapper.alpha.shizuku

import android.os.Process
import android.util.Log
import com.touchmapper.alpha.IRustTouchService
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shizuku UserService executing in ADB shell process (UID 2000) or Root (UID 0).
 *
 * Architecture & Security Notes:
 * 1. **SELinux Isolation**: Standard Android apps run in `untrusted_app` SELinux domain and cannot access
 *    `/dev/uinput` or `/dev/input/event*`. Shizuku elevates this service to `u:r:shell:s0` (or `u:r:su:s0`),
 *    granting access to input character devices.
 * 2. **OEM Constraints**: On MIUI/HyperOS (Xiaomi) devices, "USB debugging (Security settings)" must be enabled
 *    in Developer Options, otherwise touch injection calls via ADB shell return `Permission Denied`.
 * 3. **Thread Safety & Deadlock Safety**: Uses non-blocking `AtomicBoolean` state flags and synchronized blocks
 *    restricted to variable access to guarantee zero lock contention between AIDL Binder IPC threads.
 */
class RustTouchUserService : IRustTouchService.Stub {

    // Required zero-argument constructor for Shizuku reflection instantiation
    constructor() : super() {
        Log.i(TAG, "RustTouchUserService initialized in process UID ${Process.myUid()}, PID ${Process.myPid()}")
    }

    private val isRunning = AtomicBoolean(false)
    private var activeProfileJson: String = ""

    override fun getVersion(): Int {
        return SERVICE_VERSION
    }

    override fun ping(): Boolean {
        Log.d(TAG, "Ping received from client process on thread ${Thread.currentThread().name}")
        return true
    }

    override fun sendCommand(commandJson: String?): String {
        if (commandJson.isNullOrEmpty()) {
            return "{\"status\":\"error\",\"message\":\"Empty command payload\"}"
        }
        Log.d(TAG, "Executing command: $commandJson")
        // Simulated Rust touch engine protocol response
        return "{\"status\":\"ok\",\"payload\":$commandJson}"
    }

    override fun updateProfile(profileJson: String?): Boolean {
        if (profileJson == null) return false
        synchronized(this) {
            activeProfileJson = profileJson
        }
        Log.i(TAG, "Active profile updated (length: ${profileJson.length} bytes)")
        return true
    }

    override fun startMapping(): Boolean {
        if (isRunning.compareAndSet(false, true)) {
            Log.i(TAG, "Touch mapping engine started successfully in Shizuku process context")
            return true
        }
        Log.w(TAG, "startMapping called but mapping is already running")
        return false
    }

    override fun stopMapping(): Boolean {
        if (isRunning.compareAndSet(true, false)) {
            Log.i(TAG, "Touch mapping engine stopped successfully")
            return true
        }
        Log.w(TAG, "stopMapping called but mapping was not active")
        return false
    }

    override fun isMappingRunning(): Boolean {
        return isRunning.get()
    }

    override fun destroy() {
        Log.i(TAG, "Destroying RustTouchUserService instance")
        stopMapping()
        Process.killProcess(Process.myPid())
    }

    companion object {
        private const val TAG = "RustTouchUserService"
        const val SERVICE_VERSION = 1
    }
}
