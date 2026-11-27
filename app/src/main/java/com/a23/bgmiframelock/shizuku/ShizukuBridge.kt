package com.a23.bgmiframelock.shizuku

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import com.a23.bgmiframelock.BuildConfig
import com.a23.bgmiframelock.IShellService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

enum class ShizukuStatus { NOT_RUNNING, PERMISSION_REQUIRED, BINDING, READY }
data class ShellResult(val command: String, val exitCode: Int, val output: String) {
    val isSuccess: Boolean get() = exitCode == 0
}

object ShizukuBridge {
    private const val PERMISSION_REQUEST_CODE = 23060
    private val _status = MutableStateFlow(ShizukuStatus.NOT_RUNNING)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()
    private val _uidInfo = MutableStateFlow<String?>(null)
    val uidInfo: StateFlow<String?> = _uidInfo.asStateFlow()

    @Volatile private var shellService: IShellService? = null
    @Volatile private var listenersRegistered = false
    private val execMutex = Mutex()

    private val userServiceArgs: Shizuku.UserServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(BuildConfig.APPLICATION_ID, ShellUserService::class.java.name))
            .daemon(false).processNameSuffix("shell_service")
            .debuggable(BuildConfig.DEBUG).version(BuildConfig.VERSION_CODE)
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                shellService = IShellService.Stub.asInterface(binder)
                _status.value = ShizukuStatus.READY
            } else {
                shellService = null
                _status.value = ShizukuStatus.NOT_RUNNING
            }
        }
        override fun onServiceDisconnected(name: ComponentName?) { shellService = null; refreshStatus() }
    }

    private val binderReceived = Shizuku.OnBinderReceivedListener {
        refreshStatus()
        if (_status.value == ShizukuStatus.BINDING) bindService()
    }
    private val binderDead = Shizuku.OnBinderDeadListener {
        shellService = null; _uidInfo.value = null; _status.value = ShizukuStatus.NOT_RUNNING
    }
    private val permResult = Shizuku.OnRequestPermissionResultListener { code, res ->
        if (code == PERMISSION_REQUEST_CODE) {
            if (res == PackageManager.PERMISSION_GRANTED) bindService()
            else _status.value = ShizukuStatus.PERMISSION_REQUIRED
        }
    }

    fun initialize() {
        if (!listenersRegistered) {
            Shizuku.addBinderReceivedListenerSticky(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
            Shizuku.addRequestPermissionResultListener(permResult)
            listenersRegistered = true
        }
        refreshStatus()
        if (_status.value == ShizukuStatus.BINDING) bindService()
    }

    fun refreshStatus() {
        if (!Shizuku.pingBinder() || Shizuku.isPreV11()) {
            shellService = null; _status.value = ShizukuStatus.NOT_RUNNING; return
        }
        val granted = runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        if (!granted) { _status.value = ShizukuStatus.PERMISSION_REQUIRED; return }
        _status.value = if (shellService?.asBinder()?.isBinderAlive == true) ShizukuStatus.READY else ShizukuStatus.BINDING
    }

    fun requestPermission() {
        if (!Shizuku.pingBinder() || Shizuku.isPreV11()) { _status.value = ShizukuStatus.NOT_RUNNING; return }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) bindService()
        else Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
    }

    fun bindService() {
        if (!Shizuku.pingBinder()) { _status.value = ShizukuStatus.NOT_RUNNING; return }
        if (shellService?.asBinder()?.isBinderAlive == true) { _status.value = ShizukuStatus.READY; return }
        _status.value = ShizukuStatus.BINDING
        runCatching { Shizuku.bindUserService(userServiceArgs, serviceConnection) }
            .onFailure { _status.value = ShizukuStatus.NOT_RUNNING }
    }

    suspend fun runCommand(command: String): ShellResult = withContext(Dispatchers.IO) {
        execMutex.withLock {
            val svc = shellService
            if (svc == null || !svc.asBinder().isBinderAlive) {
                refreshStatus()
                return@withContext ShellResult(command, -2, "Shizuku UserService is not connected.")
            }
            return@withContext try {
                val raw = svc.runCommand(command) ?: "EXIT_CODE=-1\nEmpty response"
                val idx = raw.indexOf('\n')
                val code = (if (idx >= 0) raw.substring(0, idx) else raw).removePrefix("EXIT_CODE=").trim().toIntOrNull() ?: -1
                val body = if (idx >= 0) raw.substring(idx + 1).trim() else ""
                ShellResult(command, code, body)
            } catch (_: DeadObjectException) {
                shellService = null; refreshStatus()
                ShellResult(command, -3, "Shizuku service died (DeadObjectException).")
            } catch (e: RemoteException) {
                refreshStatus(); ShellResult(command, -4, "Shizuku IPC error: ${e.message}")
            } catch (t: Throwable) {
                ShellResult(command, -5, "Unexpected error: ${t.message}")
            }
        }
    }

    suspend fun verifyIdentity(): String {
        val res = runCommand("id")
        if (res.isSuccess) _uidInfo.value = res.output.trim()
        return res.output.trim()
    }
}
