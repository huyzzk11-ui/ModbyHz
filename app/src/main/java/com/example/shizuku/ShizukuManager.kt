package com.example.shizuku

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import com.example.BuildConfig
import com.example.IShellService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    NOT_RUNNING,
    PERMISSION_REQUIRED,
    CONNECTING,
    CONNECTED
}

object ShizukuManager {
    private const val REQUEST_CODE_SHIZUKU = 1001
    private const val DEFAULT_TIMEOUT_MS = 5_000L

    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val _disconnectedAlert = MutableStateFlow(false)
    val disconnectedAlert: StateFlow<Boolean> = _disconnectedAlert.asStateFlow()

    val logBuffer = CommandLogBuffer()

    @Volatile
    private var shellService: IShellService? = null

    @Volatile
    private var bindDeferred: CompletableDeferred<IShellService?>? = null

    @Volatile
    private var initialized = false

    private val bindMutex = Mutex()
    private var wasConnectedBefore = false

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(BuildConfig.APPLICATION_ID, ShellUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val stub = service?.let { IShellService.Stub.asInterface(it) }
            shellService = stub
            if (stub != null) {
                wasConnectedBefore = true
                _status.value = ShizukuStatus.CONNECTED
                _disconnectedAlert.value = false
            }
            bindDeferred?.complete(stub)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            shellService = null
            if (wasConnectedBefore) {
                _disconnectedAlert.value = true
            }
            refreshStatus()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshStatus()
        if (_status.value == ShizukuStatus.CONNECTING || hasPermissionSafe()) {
            tryBindAsync()
        }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        shellService = null
        if (wasConnectedBefore) {
            _disconnectedAlert.value = true
        }
        _status.value = ShizukuStatus.NOT_RUNNING
    }

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    refreshStatus()
                    tryBindAsync()
                } else {
                    _status.value = ShizukuStatus.PERMISSION_REQUIRED
                }
            }
        }

    fun init() {
        if (initialized) return
        initialized = true
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
            refreshStatus()
        } catch (_: Throwable) {
            _status.value = ShizukuStatus.NOT_RUNNING
        }
    }

    fun refreshStatus() {
        val alive = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
        if (!alive) {
            shellService = null
            _status.value = ShizukuStatus.NOT_RUNNING
            return
        }
        if (!hasPermissionSafe()) {
            _status.value = ShizukuStatus.PERMISSION_REQUIRED
            return
        }
        _status.value = if (shellService != null) {
            ShizukuStatus.CONNECTED
        } else {
            ShizukuStatus.CONNECTING
        }
    }

    fun requestPermission() {
        try {
            if (!Shizuku.pingBinder()) {
                _status.value = ShizukuStatus.NOT_RUNNING
                return
            }
            if (hasPermissionSafe()) {
                tryBindAsync()
            } else {
                Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            }
        } catch (_: Throwable) {
            _status.value = ShizukuStatus.NOT_RUNNING
        }
    }

    fun dismissDisconnectedAlert() {
        _disconnectedAlert.value = false
    }

    suspend fun reconnect(): Boolean {
        _disconnectedAlert.value = false
        refreshStatus()
        return ensureBound() != null
    }

    private fun tryBindAsync() {
        try {
            if (shellService == null && Shizuku.pingBinder() && hasPermissionSafe()) {
                _status.value = ShizukuStatus.CONNECTING
                val deferred = CompletableDeferred<IShellService?>()
                bindDeferred = deferred
                Shizuku.bindUserService(userServiceArgs, serviceConnection)
            }
        } catch (_: Throwable) {
            refreshStatus()
        }
    }

    private suspend fun ensureBound(): IShellService? {
        shellService?.let { existing ->
            if (existing.asBinder().isBinderAlive) return existing
            shellService = null
        }
        return bindMutex.withLock {
            shellService?.let { existing ->
                if (existing.asBinder().isBinderAlive) return@withLock existing
                shellService = null
            }
            val alive = try {
                Shizuku.pingBinder()
            } catch (_: Throwable) {
                false
            }
            if (!alive || !hasPermissionSafe()) {
                refreshStatus()
                return@withLock null
            }
            val deferred = CompletableDeferred<IShellService?>()
            bindDeferred = deferred
            withContext(Dispatchers.Main) {
                try {
                    _status.value = ShizukuStatus.CONNECTING
                    Shizuku.bindUserService(userServiceArgs, serviceConnection)
                } catch (_: Throwable) {
                    deferred.complete(null)
                }
            }
            val bound = withTimeoutOrNull(4_000L) { deferred.await() }
            if (bound == null) {
                refreshStatus()
            }
            bound
        }
    }

    suspend fun runCommand(
        cmd: String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ): Result<ShellResult> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            val service = ensureBound()
                ?: return@withContext Result.failure(
                    IllegalStateException("Shizuku shell service unavailable")
                )

            val raw = withTimeoutOrNull(timeoutMs + 750L) {
                service.exec(cmd, timeoutMs)
            }
            val duration = System.currentTimeMillis() - start

            if (raw == null || raw.size < 4) {
                val timeoutResult = ShellResult(-1, "", "Command timed out", timedOut = true)
                logBuffer.append(cmd, timeoutResult, duration)
                return@withContext Result.success(timeoutResult)
            }

            val code = raw[0].toIntOrNull() ?: -1
            val stdout = raw[1]
            val stderr = raw[2]
            val timedOut = raw[3].toBoolean()
            val result = ShellResult(code, stdout, stderr, timedOut)
            logBuffer.append(cmd, result, duration)
            Result.success(result)
        } catch (dead: DeadObjectException) {
            shellService = null
            if (wasConnectedBefore) _disconnectedAlert.value = true
            refreshStatus()
            val duration = System.currentTimeMillis() - start
            val errRes = ShellResult(-1, "", "Shizuku disconnected: ${dead.message}")
            logBuffer.append(cmd, errRes, duration)
            Result.failure(dead)
        } catch (t: Throwable) {
            val duration = System.currentTimeMillis() - start
            val errRes = ShellResult(-1, "", t.message ?: "Shell error")
            logBuffer.append(cmd, errRes, duration)
            if (!isBinderAliveSafe() && wasConnectedBefore) {
                _disconnectedAlert.value = true
                refreshStatus()
            }
            Result.failure(t)
        }
    }

    private fun hasPermissionSafe(): Boolean = try {
        !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    private fun isBinderAliveSafe(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }
}
