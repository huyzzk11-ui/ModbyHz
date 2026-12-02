package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.AutoRule
import com.example.data.RuleAction
import com.example.data.RuleTrigger
import com.example.data.SettingsDataStore
import com.example.shizuku.ShellExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AutoRuleService : Service() {

    companion object {
        const val ACTION_STOP = "com.example.service.AUTO_RULE_STOP"
        private const val CHANNEL_ID = "auto_rule_channel"
        private const val NOTIFICATION_ID = 3001
        private const val RULE_COOLDOWN_MS = 60_000L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var rules: List<AutoRule> = emptyList()
    private val lastTriggeredMap = mutableMapOf<String, Long>()
    private var lastForegroundPkg: String? = null
    private var usageWatcherJob: Job? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level < 0 || scale <= 0) return
            val pct = (level * 100) / scale
            evaluateBatteryRules(pct)
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val ssid = readCurrentWifiSsid()
            if (!ssid.isNullOrBlank()) {
                evaluateWifiRules(ssid)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val dataStore = SettingsDataStore(applicationContext)
        scope.launch {
            dataStore.autoRules.collect { updated ->
                rules = updated
                updateUsageWatcherState()
            }
        }
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        registerWifiCallback()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        _isRunning.value = true
        updateUsageWatcherState()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        usageWatcherJob?.cancel()
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: Throwable) {
        }
        try {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm?.unregisterNetworkCallback(networkCallback)
        } catch (_: Throwable) {
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun registerWifiCallback() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        try {
            cm.registerNetworkCallback(req, networkCallback)
        } catch (_: Throwable) {
        }
    }

    private fun updateUsageWatcherState() {
        val hasAppTrigger = rules.any { it.enabled && it.trigger is RuleTrigger.AppOpened }
        if (!_isRunning.value || !hasAppTrigger) {
            usageWatcherJob?.cancel()
            usageWatcherJob = null
            return
        }
        if (usageWatcherJob?.isActive == true) return
        usageWatcherJob = scope.launch {
            val pm = getSystemService(PowerManager::class.java)
            val usm = getSystemService(UsageStatsManager::class.java)
            while (isActive) {
                if (pm?.isInteractive == true && usm != null) {
                    val fg = detectForegroundPackage(usm)
                    if (fg != null && fg != lastForegroundPkg) {
                        lastForegroundPkg = fg
                        evaluateAppOpenedRules(fg)
                    }
                }
                delay(4_000L)
            }
        }
    }

    private fun detectForegroundPackage(usm: UsageStatsManager): String? {
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - 10_000L, now)
        val event = UsageEvents.Event()
        var latestPkg: String? = null
        var latestTime = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED &&
                event.timeStamp >= latestTime
            ) {
                latestTime = event.timeStamp
                latestPkg = event.packageName
            }
        }
        return latestPkg
    }

    @Suppress("DEPRECATION")
    private fun readCurrentWifiSsid(): String? {
        return try {
            val wm = applicationContext.getSystemService(WifiManager::class.java)
            val ssid = wm?.connectionInfo?.ssid?.trim('"')
            if (ssid.isNullOrBlank() || ssid == "<unknown ssid>") null else ssid
        } catch (_: Throwable) {
            null
        }
    }

    private fun evaluateAppOpenedRules(pkg: String) {
        rules.filter {
            it.enabled && it.trigger is RuleTrigger.AppOpened &&
                it.trigger.packageName.equals(pkg, ignoreCase = true)
        }.forEach { executeWithCooldown(it) }
    }

    private fun evaluateWifiRules(ssid: String) {
        rules.filter {
            it.enabled && it.trigger is RuleTrigger.WifiConnected &&
                it.trigger.ssid.equals(ssid, ignoreCase = true)
        }.forEach { executeWithCooldown(it) }
    }

    private fun evaluateBatteryRules(batteryPct: Int) {
        rules.filter {
            it.enabled && it.trigger is RuleTrigger.BatteryBelow &&
                batteryPct < it.trigger.thresholdPercent
        }.forEach { executeWithCooldown(it) }
    }

    private fun executeWithCooldown(rule: AutoRule) {
        val now = System.currentTimeMillis()
        val last = lastTriggeredMap[rule.id] ?: 0L
        if (now - last < RULE_COOLDOWN_MS) return
        lastTriggeredMap[rule.id] = now

        scope.launch {
            when (val action = rule.action) {
                is RuleAction.KillApp -> ShellExecutor.run(
                    "am force-stop ${ShellExecutor.quote(action.packageName)}"
                )
                RuleAction.EnableDnd -> ShellExecutor.run("settings put global zen_mode 1")
                is RuleAction.ChangeDpi -> ShellExecutor.run("wm density ${action.dpi}")
            }
        }
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Auto-Rule Monitor",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Watches battery, Wi-Fi, and foreground app triggers for Auto-Rules"
        }
        mgr.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, AutoRuleService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Auto-Rule Engine Running")
            .setContentText("Monitoring configured automation triggers")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }
}
