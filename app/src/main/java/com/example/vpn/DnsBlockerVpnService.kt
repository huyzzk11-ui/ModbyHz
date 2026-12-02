package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.DnsBlockedEvent
import com.example.data.GameDnsRule
import com.example.data.SettingsDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class DnsBlockerVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.example.vpn.START"
        const val ACTION_STOP = "com.example.vpn.STOP"
        private const val CHANNEL_ID = "dns_blocker_channel"
        private const val NOTIFICATION_ID = 2001

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _blockedEvents = MutableStateFlow<List<DnsBlockedEvent>>(emptyList())
        val blockedEvents: StateFlow<List<DnsBlockedEvent>> = _blockedEvents.asStateFlow()

        private val _blockedCount = MutableStateFlow(0)
        val blockedCount: StateFlow<Int> = _blockedCount.asStateFlow()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var workerJob: Job? = null

    @Volatile
    private var activeRules: List<GameDnsRule> = emptyList()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val dataStore = SettingsDataStore(applicationContext)
        scope.launch {
            dataStore.dnsRules.collect { rules ->
                activeRules = rules
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopVpn()
                return START_NOT_STICKY
            }
            else -> {
                startVpn()
                return START_STICKY
            }
        }
    }

    private fun startVpn() {
        if (vpnInterface != null) return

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

        val builder = Builder()
            .setSession("System Control DNS Blocker")
            .setMtu(1500)
            .addAddress("10.10.0.2", 32)
            // Only route the synthetic DNS server address so game traffic stays direct
            .addRoute("10.10.0.1", 32)
            .addDnsServer("10.10.0.1")

        vpnInterface = builder.establish()
        if (vpnInterface == null) {
            stopSelf()
            return
        }

        _isRunning.value = true
        workerJob = scope.launch {
            runPacketLoop()
        }
    }

    private fun runPacketLoop() {
        val pfd = vpnInterface ?: return
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val writeLock = Any()
        val buffer = ByteArray(4096)

        try {
            while (_isRunning.value) {
                val len = input.read(buffer)
                if (len <= 0) continue

                val parsed = DnsPacketParser.parseIpv4UdpDns(buffer, len) ?: continue
                val matchedBlock = findMatchingBlockRule(parsed.domainName)

                if (matchedBlock != null) {
                    val nxPayload = DnsPacketParser.buildNxDomainDnsPayload(parsed)
                    val responsePacket = DnsPacketParser.wrapIpv4UdpPacket(
                        sourceIp = parsed.destIp,
                        destIp = parsed.sourceIp,
                        sourcePort = parsed.destPort,
                        destPort = parsed.sourcePort,
                        payload = nxPayload
                    )
                    synchronized(writeLock) {
                        output.write(responsePacket)
                    }
                    recordBlocked(parsed.domainName, matchedBlock)
                } else {
                    scope.launch {
                        forwardDnsQuery(parsed, output, writeLock)
                    }
                }
            }
        } catch (_: Throwable) {
            // Stream closed on VPN shutdown
        }
    }

    private fun findMatchingBlockRule(domain: String): String? {
        val rules = activeRules
        // Whitelist always wins
        for (rule in rules) {
            for (white in rule.whitelist) {
                if (DnsPacketParser.matchesPattern(domain, white)) {
                    return null
                }
            }
        }
        for (rule in rules) {
            for (black in rule.blacklist) {
                if (DnsPacketParser.matchesPattern(domain, black)) {
                    return "${rule.gameLabel}: $black"
                }
            }
        }
        return null
    }

    private fun forwardDnsQuery(
        parsed: ParsedDnsPacket,
        output: FileOutputStream,
        writeLock: Any
    ) {
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket()
            protect(socket)
            socket.soTimeout = 3000

            val upstream = InetAddress.getByName("8.8.8.8")
            val outPacket = DatagramPacket(
                parsed.dnsPayload,
                parsed.dnsPayload.size,
                upstream,
                53
            )
            socket.send(outPacket)

            val respBuf = ByteArray(2048)
            val respPacket = DatagramPacket(respBuf, respBuf.size)
            socket.receive(respPacket)

            val dnsResponse = respBuf.copyOfRange(0, respPacket.length)
            val ipResponse = DnsPacketParser.wrapIpv4UdpPacket(
                sourceIp = parsed.destIp,
                destIp = parsed.sourceIp,
                sourcePort = parsed.destPort,
                destPort = parsed.sourcePort,
                payload = dnsResponse
            )
            synchronized(writeLock) {
                output.write(ipResponse)
            }
        } catch (_: Throwable) {
            // Upstream timeout or closed socket
        } finally {
            try {
                socket?.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun recordBlocked(domain: String, ruleLabel: String) {
        _blockedCount.value = _blockedCount.value + 1
        val event = DnsBlockedEvent(
            timestampMs = System.currentTimeMillis(),
            domain = domain,
            matchedRule = ruleLabel
        )
        _blockedEvents.value = (listOf(event) + _blockedEvents.value).take(50)
    }

    private fun stopVpn() {
        _isRunning.value = false
        workerJob?.cancel()
        workerJob = null
        try {
            vpnInterface?.close()
        } catch (_: Throwable) {
        }
        vpnInterface = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        _isRunning.value = false
        workerJob?.cancel()
        try {
            vpnInterface?.close()
        } catch (_: Throwable) {
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Game Asset DNS Blocker",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Inspects DNS queries locally to block blacklisted game asset domains"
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
            1,
            Intent(this, DnsBlockerVpnService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("DNS Asset Blocker Active")
            .setContentText("DNS-level filtering only (does not block direct IPs)")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }
}
