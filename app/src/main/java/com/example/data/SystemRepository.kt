package com.example.data

import android.app.ActivityManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.example.shizuku.ShellExecutor
import com.example.shizuku.ShizukuManager
import com.example.shizuku.ShizukuStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File

class SystemRepository(private val context: Context) {

    suspend fun readMetrics(): SystemMetrics = withContext(Dispatchers.IO) {
        val (ramUsed, ramTotal) = readRamMb()
        val (batteryPct, charging) = readBattery()
        val shizukuConnected = ShizukuManager.status.value == ShizukuStatus.CONNECTED
        val tempC = readTemperatureCelsius(shizukuConnected)
        val cpuLoad = if (shizukuConnected) readCpuLoadViaShizuku() else null
        val bgCount = readBackgroundAppCount(shizukuConnected)

        SystemMetrics(
            ramUsedMb = ramUsed,
            ramTotalMb = ramTotal,
            cpuLoadPercent = cpuLoad,
            tempCelsius = tempC,
            batteryPercent = batteryPct,
            isCharging = charging,
            backgroundAppCount = bgCount
        )
    }

    fun runBoost(): Flow<BoostLogLine> = flow {
        val commands = listOf(
            "am kill-all",
            "pm trim-caches 999G",
            "sync"
        )
        for (cmd in commands) {
            val result = ShellExecutor.run(cmd)
            emit(
                BoostLogLine(
                    command = cmd,
                    output = result.combinedOutput(),
                    success = result.isSuccess
                )
            )
        }
    }.flowOn(Dispatchers.IO)

    private fun readRamMb(): Pair<Long, Long> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return 0L to 0L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalMb = info.totalMem / (1024L * 1024L)
        val availMb = info.availMem / (1024L * 1024L)
        val usedMb = (totalMb - availMb).coerceAtLeast(0L)
        return usedMb to totalMb
    }

    private fun readBattery(): Pair<Int, Boolean> {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) {
            (level * 100) / scale
        } else {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.coerceIn(0, 100) ?: 0
        }
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    private suspend fun readTemperatureCelsius(shizukuConnected: Boolean): Float? {
        // Attempt direct read first
        val direct = readThermalDirect()
        if (direct != null) return direct

        // Fallback via Shizuku when SELinux blocks app access to /sys/class/thermal
        if (shizukuConnected) {
            val res = ShellExecutor.run("cat /sys/class/thermal/thermal_zone*/temp 2>/dev/null")
            if (res.isSuccess && res.stdout.isNotBlank()) {
                val parsed = parseThermalLines(res.stdout.lineSequence())
                if (parsed != null) return parsed
            }
        }

        // Battery temperature fallback from sticky battery intent (tenths of a degree C)
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        return if (tenths in 100..900) tenths / 10f else null
    }

    private fun readThermalDirect(): Float? {
        return try {
            val thermalDir = File("/sys/class/thermal")
            val zones = thermalDir.listFiles { f -> f.name.startsWith("thermal_zone") }
                ?: return null
            val readings = zones.mapNotNull { zone ->
                try {
                    File(zone, "temp").takeIf { it.canRead() }?.readText()?.trim()
                } catch (_: Throwable) {
                    null
                }
            }
            parseThermalLines(readings.asSequence())
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseThermalLines(lines: Sequence<String>): Float? {
        val temps = lines.mapNotNull { raw ->
            val v = raw.trim().toFloatOrNull() ?: return@mapNotNull null
            val c = if (v > 200f) v / 1000f else v
            if (c in 10f..105f) c else null
        }.toList()
        return temps.maxOrNull()
    }

    private suspend fun readCpuLoadViaShizuku(): Float? {
        val first = parseProcStatLine(ShellExecutor.run("head -n 1 /proc/stat").stdout) ?: return null
        delay(250L)
        val second = parseProcStatLine(ShellExecutor.run("head -n 1 /proc/stat").stdout) ?: return null
        val totalDiff = second.first - first.first
        val idleDiff = second.second - first.second
        if (totalDiff <= 0L) return null
        val usage = ((totalDiff - idleDiff).toFloat() / totalDiff.toFloat()) * 100f
        return usage.coerceIn(0f, 100f)
    }

    private fun parseProcStatLine(line: String): Pair<Long, Long>? {
        val parts = line.trim().split(Regex("\\s+"))
        if (parts.size < 5 || parts[0] != "cpu") return null
        val nums = parts.drop(1).mapNotNull { it.toLongOrNull() }
        if (nums.size < 4) return null
        val total = nums.sum()
        val idle = nums[3] + (nums.getOrNull(4) ?: 0L)
        return total to idle
    }

    private suspend fun readBackgroundAppCount(shizukuConnected: Boolean): Int? {
        if (shizukuConnected) {
            val res = ShellExecutor.run(
                "dumpsys activity processes | grep -c 'Proc #'"
            )
            val count = res.stdout.trim().toIntOrNull()
            if (count != null && count >= 0) return count
        }
        // Fallback via UsageStats if permission granted
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            now - 15 * 60 * 1000L,
            now
        )
        return if (stats.isNullOrEmpty()) null else stats.count { it.lastTimeUsed > now - 15 * 60 * 1000L }
    }
}
