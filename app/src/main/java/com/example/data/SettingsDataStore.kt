package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.systemControlStore: DataStore<Preferences> by preferencesDataStore(
    name = "system_control_prefs"
)

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val DNS_BLOCKER_ENABLED = booleanPreferencesKey("dns_blocker_enabled")
        val DNS_RULES_JSON = stringPreferencesKey("dns_rules_json")
        val AUTO_RULES_JSON = stringPreferencesKey("auto_rules_json")
        val AUTO_RULE_SERVICE_ENABLED = booleanPreferencesKey("auto_rule_service_enabled")
        val GAME_WHITELIST_JSON = stringPreferencesKey("game_whitelist_json")
        val GAME_BASELINE_JSON = stringPreferencesKey("game_baseline_json")
    }

    val dnsBlockerEnabled: Flow<Boolean> = context.systemControlStore.data.map { prefs ->
        prefs[Keys.DNS_BLOCKER_ENABLED] ?: false
    }

    val dnsRules: Flow<List<GameDnsRule>> = context.systemControlStore.data.map { prefs ->
        parseDnsRules(prefs[Keys.DNS_RULES_JSON])
    }

    val autoRules: Flow<List<AutoRule>> = context.systemControlStore.data.map { prefs ->
        parseAutoRules(prefs[Keys.AUTO_RULES_JSON])
    }

    val autoRuleServiceEnabled: Flow<Boolean> = context.systemControlStore.data.map { prefs ->
        prefs[Keys.AUTO_RULE_SERVICE_ENABLED] ?: false
    }

    val gameWhitelist: Flow<Set<String>> = context.systemControlStore.data.map { prefs ->
        parseStringSet(prefs[Keys.GAME_WHITELIST_JSON])
    }

    val gameBaseline: Flow<GameBaseline?> = context.systemControlStore.data.map { prefs ->
        parseGameBaseline(prefs[Keys.GAME_BASELINE_JSON])
    }

    suspend fun setDnsBlockerEnabled(enabled: Boolean) {
        context.systemControlStore.edit { it[Keys.DNS_BLOCKER_ENABLED] = enabled }
    }

    suspend fun saveDnsRules(rules: List<GameDnsRule>) {
        val arr = JSONArray()
        rules.forEach { rule ->
            arr.put(
                JSONObject().apply {
                    put("gamePackage", rule.gamePackage)
                    put("gameLabel", rule.gameLabel)
                    put("blacklist", JSONArray(rule.blacklist))
                    put("whitelist", JSONArray(rule.whitelist))
                }
            )
        }
        context.systemControlStore.edit { it[Keys.DNS_RULES_JSON] = arr.toString() }
    }

    suspend fun saveAutoRules(rules: List<AutoRule>) {
        val arr = JSONArray()
        rules.forEach { rule ->
            val obj = JSONObject().apply {
                put("id", rule.id)
                put("name", rule.name)
                put("enabled", rule.enabled)
                put("trigger", encodeTrigger(rule.trigger))
                put("action", encodeAction(rule.action))
            }
            arr.put(obj)
        }
        context.systemControlStore.edit { it[Keys.AUTO_RULES_JSON] = arr.toString() }
    }

    suspend fun setAutoRuleServiceEnabled(enabled: Boolean) {
        context.systemControlStore.edit { it[Keys.AUTO_RULE_SERVICE_ENABLED] = enabled }
    }

    suspend fun saveGameWhitelist(packages: Set<String>) {
        context.systemControlStore.edit {
            it[Keys.GAME_WHITELIST_JSON] = JSONArray(packages.toList()).toString()
        }
    }

    suspend fun saveGameBaseline(baseline: GameBaseline?) {
        context.systemControlStore.edit { prefs ->
            if (baseline == null) {
                prefs.remove(Keys.GAME_BASELINE_JSON)
            } else {
                prefs[Keys.GAME_BASELINE_JSON] = JSONObject().apply {
                    put("activeGamePackage", baseline.activeGamePackage)
                    put("previousZenMode", baseline.previousZenMode)
                    put("previousPeakRefreshRate", baseline.previousPeakRefreshRate)
                }.toString()
            }
        }
    }

    private fun parseDnsRules(raw: String?): List<GameDnsRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        GameDnsRule(
                            gamePackage = obj.optString("gamePackage"),
                            gameLabel = obj.optString("gameLabel"),
                            blacklist = jsonArrayToList(obj.optJSONArray("blacklist")),
                            whitelist = jsonArrayToList(obj.optJSONArray("whitelist"))
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun parseAutoRules(raw: String?): List<AutoRule> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val trigger = decodeTrigger(obj.optJSONObject("trigger")) ?: continue
                    val action = decodeAction(obj.optJSONObject("action")) ?: continue
                    add(
                        AutoRule(
                            id = obj.optString("id"),
                            name = obj.optString("name"),
                            enabled = obj.optBoolean("enabled", true),
                            trigger = trigger,
                            action = action
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun encodeTrigger(trigger: RuleTrigger): JSONObject = when (trigger) {
        is RuleTrigger.AppOpened -> JSONObject().apply {
            put("type", "app_opened")
            put("packageName", trigger.packageName)
        }
        is RuleTrigger.WifiConnected -> JSONObject().apply {
            put("type", "wifi_connected")
            put("ssid", trigger.ssid)
        }
        is RuleTrigger.BatteryBelow -> JSONObject().apply {
            put("type", "battery_below")
            put("threshold", trigger.thresholdPercent)
        }
    }

    private fun decodeTrigger(obj: JSONObject?): RuleTrigger? {
        obj ?: return null
        return when (obj.optString("type")) {
            "app_opened" -> RuleTrigger.AppOpened(obj.optString("packageName"))
            "wifi_connected" -> RuleTrigger.WifiConnected(obj.optString("ssid"))
            "battery_below" -> RuleTrigger.BatteryBelow(obj.optInt("threshold", 20))
            else -> null
        }
    }

    private fun encodeAction(action: RuleAction): JSONObject = when (action) {
        is RuleAction.KillApp -> JSONObject().apply {
            put("type", "kill_app")
            put("packageName", action.packageName)
        }
        RuleAction.EnableDnd -> JSONObject().apply {
            put("type", "enable_dnd")
        }
        is RuleAction.ChangeDpi -> JSONObject().apply {
            put("type", "change_dpi")
            put("dpi", action.dpi)
        }
    }

    private fun decodeAction(obj: JSONObject?): RuleAction? {
        obj ?: return null
        return when (obj.optString("type")) {
            "kill_app" -> RuleAction.KillApp(obj.optString("packageName"))
            "enable_dnd" -> RuleAction.EnableDnd
            "change_dpi" -> RuleAction.ChangeDpi(obj.optInt("dpi", 420))
            else -> null
        }
    }

    private fun parseStringSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return try {
            jsonArrayToList(JSONArray(raw)).toSet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    private fun parseGameBaseline(raw: String?): GameBaseline? {
        if (raw.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(raw)
            GameBaseline(
                activeGamePackage = obj.optString("activeGamePackage"),
                previousZenMode = obj.optString("previousZenMode", "0"),
                previousPeakRefreshRate = obj.optString("previousPeakRefreshRate", "")
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        arr ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i)
                if (value.isNotBlank()) add(value)
            }
        }
    }
}
