package com.a23.bgmiframelock.service

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.a23.bgmiframelock.MainActivity
import com.a23.bgmiframelock.data.SettingsRepository
import com.a23.bgmiframelock.engine.BgmiTweakEngine
import com.a23.bgmiframelock.engine.SurfaceFlingerFpsReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

data class LiveSessionMetrics(
    val isRunning: Boolean = false,
    val fps: Float = 0f,
    val frameTimeMs: Float = 0f,
    val batteryTempC: Float = 0f,
    val freeRamMb: Long = 0L,
    val thermalState: ThermalState = ThermalState.NORMAL,
    val hudLocked: Boolean = false
)

class BgmiSessionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val fpsReader = SurfaceFlingerFpsReader()
    private lateinit var hudController: FloatingHudController
    private lateinit var settingsRepository: SettingsRepository

    private var telemetryJob: Job? = null
    private var thermalJob: Job? = null
    private var thermalGuardTriggered = false

    override fun onCreate() {
        super.onCreate()
        hudController = FloatingHudController(this)
        settingsRepository = SettingsRepository.getInstance(this)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "BGMI Telemetry & Thermal Watchdog", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_LOCK -> {
                serviceScope.launch {
                    val newLock = !hudController.isPositionLocked
                    hudController.setPositionLocked(newLock)
                    settingsRepository.setHudLocked(newLock)
                    _metrics.value = _metrics.value.copy(hudLocked = newLock)
                    updateNotification()
                }
                return START_STICKY
            }
            ACTION_STOP_RESTORE -> {
                serviceScope.launch {
                    stopLoopsAndOverlay()
                    BgmiTweakEngine.restoreStock()
                    ServiceCompat.stopForeground(this@BgmiSessionService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_STOP_ONLY -> {
                stopLoopsAndOverlay()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        startSessionLoops()
        return START_STICKY
    }

    private fun startSessionLoops() {
        telemetryJob?.cancel(); thermalJob?.cancel(); thermalGuardTriggered = false

        serviceScope.launch {
            val saved = settingsRepository.settingsFlow.first()
            hudController.setPositionLocked(saved.hudLocked)
            hudController.show()
            _metrics.value = _metrics.value.copy(isRunning = true, hudLocked = saved.hudLocked)
            updateNotification()
            fpsReader.enableTimeStats()

            telemetryJob = launch {
                while (isActive) {
                    val s = fpsReader.sample()
                    val tempC = readBatteryTempC(this@BgmiSessionService)
                    val freeRam = readFreeRamMb(this@BgmiSessionService)
                    val state = _metrics.value.thermalState
                    _metrics.value = _metrics.value.copy(
                        isRunning = true, fps = s.fps, frameTimeMs = s.frameTimeMs,
                        batteryTempC = tempC, freeRamMb = freeRam
                    )
                    hudController.update(s.fps, s.frameTimeMs, tempC, freeRam, state)
                    delay(1000L)
                }
            }

            thermalJob = launch {
                while (isActive) {
                    val tempC = readBatteryTempC(this@BgmiSessionService)
                    val state = when {
                        tempC >= 43.5f -> ThermalState.GUARD_ACTIVE
                        tempC >= 41.5f -> ThermalState.WARM
                        else -> ThermalState.NORMAL
                    }
                    if (state == ThermalState.GUARD_ACTIVE && !thermalGuardTriggered) {
                        thermalGuardTriggered = true
                        BgmiTweakEngine.appendNote("[Thermal Watchdog]", String.format(Locale.US, "Battery %.1f°C >= 43.5°C. Disabling Fixed Performance Mode.", tempC))
                        BgmiTweakEngine.applyModuleD(false)
                    } else if (tempC < 40.5f) {
                        thermalGuardTriggered = false
                    }
                    _metrics.value = _metrics.value.copy(batteryTempC = tempC, thermalState = state)
                    updateNotification()
                    delay(3000L)
                }
            }
        }
    }

    private fun stopLoopsAndOverlay() {
        telemetryJob?.cancel(); thermalJob?.cancel()
        hudController.hide(); fpsReader.resetState()
        _metrics.value = LiveSessionMetrics(isRunning = false)
    }

    private fun updateNotification() {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(this, 100, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val lockIntent = PendingIntent.getService(this, 101, Intent(this, BgmiSessionService::class.java).setAction(ACTION_TOGGLE_LOCK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stopIntent = PendingIntent.getService(this, 102, Intent(this, BgmiSessionService::class.java).setAction(ACTION_STOP_RESTORE), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val cur = _metrics.value
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("A23 BGMI FrameLock Active")
            .setContentText(String.format(Locale.US, "Temp: %.1f°C • %s • Free RAM: %dMB", cur.batteryTempC, cur.thermalState.badge, cur.freeRamMb))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(0, if (cur.hudLocked) "Unlock HUD" else "Lock Position", lockIntent)
            .addAction(0, "Stop Session", stopIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopLoopsAndOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "bgmi_session_channel"
        private const val NOTIFICATION_ID = 6023
        const val ACTION_START = "com.a23.bgmiframelock.action.START"
        const val ACTION_TOGGLE_LOCK = "com.a23.bgmiframelock.action.TOGGLE_LOCK"
        const val ACTION_STOP_RESTORE = "com.a23.bgmiframelock.action.STOP_RESTORE"
        const val ACTION_STOP_ONLY = "com.a23.bgmiframelock.action.STOP_ONLY"

        private val _metrics = MutableStateFlow(LiveSessionMetrics())
        val metrics: StateFlow<LiveSessionMetrics> = _metrics.asStateFlow()

        fun startSession(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, BgmiSessionService::class.java).setAction(ACTION_START))
        }

        fun stopSessionOnly(context: Context) {
            context.startService(Intent(context, BgmiSessionService::class.java).setAction(ACTION_STOP_ONLY))
        }

        fun readBatteryTempC(context: Context): Float =
            (context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0f

        fun readFreeRamMb(context: Context): Long {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            return info.availMem / (1024L * 1024L)
        }
    }
}
