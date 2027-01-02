package com.touchmapper.alpha.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import com.touchmapper.alpha.IRustTouchService
import com.touchmapper.alpha.model.MappingProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku

/**
 * Shizuku Binder & UserService Connection Manager.
 *
 * Handles Shizuku status checks, permission requests, binder connection lifecycles,
 * and safe async IPC execution with timeouts to prevent UI thread deadlocks.
 */
class ShizukuManager private constructor(private val context: Context) {

    sealed interface ShizukuState {
        object NotInstalledOrRunning : ShizukuState
        object PermissionDenied : ShizukuState
        object PermissionGranted : ShizukuState
        object ServiceConnecting : ShizukuState
        data class ServiceConnected(val version: Int) : ShizukuState
        object ServiceDisconnected : ShizukuState
        data class Error(val message: String) : ShizukuState
    }

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val _state = MutableStateFlow<ShizukuState>(ShizukuState.NotInstalledOrRunning)
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    private var touchService: IRustTouchService? = null

    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == REQUEST_CODE_SHIZUKU_PERMISSION) {
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                Log.i(TAG, "Shizuku permission granted by user")
                _state.value = ShizukuState.PermissionGranted
                bindUserService()
            } else {
                Log.w(TAG, "Shizuku permission denied by user")
                _state.value = ShizukuState.PermissionDenied
            }
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        Log.i(TAG, "Shizuku binder received")
        checkStatus()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        Log.w(TAG, "Shizuku binder died")
        touchService = null
        _state.value = ShizukuState.NotInstalledOrRunning
    }

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(context.packageName, RustTouchUserService::class.java.name))
            .daemon(false)
            .processNameSuffix("rust_touch_service")
            .version(RustTouchUserService.SERVICE_VERSION)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            Log.i(TAG, "Shizuku UserService connected: $name")
            if (binder != null && binder.isBinderAlive) {
                touchService = IRustTouchService.Stub.asInterface(binder)
                val serviceVersion = try {
                    touchService?.version ?: 1
                } catch (e: Exception) {
                    1
                }
                _state.value = ShizukuState.ServiceConnected(serviceVersion)
            } else {
                _state.value = ShizukuState.Error("Received invalid binder from Shizuku UserService")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            Log.w(TAG, "Shizuku UserService disconnected: $name")
            touchService = null
            _state.value = ShizukuState.ServiceDisconnected
        }
    }

    init {
        try {
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
            Shizuku.addBinderReceivedListener(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to register Shizuku listeners", e)
        }
    }

    fun checkStatus() {
        try {
            if (!Shizuku.pingBinder()) {
                Log.w(TAG, "Shizuku service is not running or not installed")
                _state.value = ShizukuState.NotInstalledOrRunning
                return
            }

            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                Log.i(TAG, "Shizuku permission already granted")
                _state.value = ShizukuState.PermissionGranted
                if (touchService == null) {
                    bindUserService()
                }
            } else {
                Log.i(TAG, "Shizuku permission not granted")
                _state.value = ShizukuState.PermissionDenied
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception during Shizuku status check", e)
            _state.value = ShizukuState.NotInstalledOrRunning
        }
    }

    fun requestPermission() {
        try {
            if (Shizuku.pingBinder()) {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU_PERMISSION)
            } else {
                _state.value = ShizukuState.NotInstalledOrRunning
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to request Shizuku permission", e)
            _state.value = ShizukuState.Error("Request permission error: ${e.message}")
        }
    }

    fun bindUserService() {
        scope.launch(Dispatchers.IO) {
            try {
                _state.value = ShizukuState.ServiceConnecting
                Log.i(TAG, "Binding Shizuku UserService...")
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind Shizuku UserService", e)
                withContext(Dispatchers.Main) {
                    _state.value = ShizukuState.Error("Failed to bind service: ${e.message}")
                }
            }
        }
    }

    fun unbindUserService() {
        try {
            Shizuku.unbindUserService(userServiceArgs, serviceConnection, true)
            touchService = null
            _state.value = ShizukuState.ServiceDisconnected
        } catch (e: Exception) {
            Log.e(TAG, "Error unbinding Shizuku UserService", e)
        }
    }

    /**
     * Executes ping check to Shizuku UserService with async timeout handling.
     * Prevents deadlock or freezing on the UI thread if IPC is delayed or dead.
     */
    suspend fun pingServiceWithTimeout(timeoutMs: Long = 2000L): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val service = touchService ?: return@withContext Result.failure(
                    IllegalStateException("Shizuku UserService is not bound")
                )
                withTimeout(timeoutMs) {
                    val result = service.ping()
                    Result.success(result)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Ping service timed out or failed", e)
                Result.failure(e)
            }
        }
    }

    suspend fun updateProfile(profile: MappingProfile): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val service = touchService ?: return@withContext Result.failure(
                    IllegalStateException("Shizuku UserService is not bound")
                )
                val json = profile.toJson()
                val success = service.updateProfile(json)
                Result.success(success)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update profile via Shizuku service", e)
                Result.failure(e)
            }
        }
    }

    suspend fun startMapping(): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val service = touchService ?: return@withContext Result.failure(
                    IllegalStateException("Shizuku UserService is not bound")
                )
                val success = service.startMapping()
                Result.success(success)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start mapping via Shizuku service", e)
                Result.failure(e)
            }
        }
    }

    suspend fun stopMapping(): Result<Boolean> {
        return withContext(Dispatchers.IO) {
            try {
                val service = touchService ?: return@withContext Result.failure(
                    IllegalStateException("Shizuku UserService is not bound")
                )
                val success = service.stopMapping()
                Result.success(success)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop mapping via Shizuku service", e)
                Result.failure(e)
            }
        }
    }

    fun destroy() {
        try {
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            unbindUserService()
        } catch (e: Exception) {
            Log.e(TAG, "Error cleaning up ShizukuManager", e)
        }
    }

    companion object {
        private const val TAG = "ShizukuManager"
        const val REQUEST_CODE_SHIZUKU_PERMISSION = 7001

        @Volatile
        private var instance: ShizukuManager? = null

        fun getInstance(context: Context): ShizukuManager {
            return instance ?: synchronized(this) {
                instance ?: ShizukuManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
