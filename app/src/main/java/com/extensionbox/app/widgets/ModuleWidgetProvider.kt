package com.extensionbox.app.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.extensionbox.app.MainActivity
import com.extensionbox.app.MonitorService
import com.extensionbox.app.R
import org.json.JSONObject
import java.util.LinkedHashMap

/** Base provider for all ExtensionBox launcher widgets. */
abstract class ModuleWidgetProvider : AppWidgetProvider() {
    protected abstract val widgetKey: String

    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        widgetIds.forEach { widgetId ->
            manager.updateAppWidget(widgetId, WidgetRenderer.render(context, widgetKey, widgetId))
        }
    }

    companion object {
        private val providers = listOf(
            ProviderSpec(BatteryWidgetProvider::class.java, WidgetKeys.BATTERY),
            ProviderSpec(ThermalWidgetProvider::class.java, WidgetKeys.THERMAL),
            ProviderSpec(CpuWidgetProvider::class.java, WidgetKeys.CPU),
            ProviderSpec(RamWidgetProvider::class.java, WidgetKeys.RAM),
            ProviderSpec(ScreenWidgetProvider::class.java, WidgetKeys.SCREEN_TIME),
            ProviderSpec(SleepWidgetProvider::class.java, WidgetKeys.SLEEP),
            ProviderSpec(NetworkWidgetProvider::class.java, WidgetKeys.NETWORK),
            ProviderSpec(DataWidgetProvider::class.java, WidgetKeys.DATA),
            ProviderSpec(UnlockWidgetProvider::class.java, WidgetKeys.UNLOCK),
            ProviderSpec(StorageWidgetProvider::class.java, WidgetKeys.STORAGE),
            ProviderSpec(ConnectionWidgetProvider::class.java, WidgetKeys.CONNECTION),
            ProviderSpec(UptimeWidgetProvider::class.java, WidgetKeys.UPTIME),
            ProviderSpec(StepWidgetProvider::class.java, WidgetKeys.STEPS),
            ProviderSpec(SpeedTestWidgetProvider::class.java, WidgetKeys.SPEEDTEST),
            ProviderSpec(AllInOneWidgetProvider::class.java, WidgetKeys.ALL_IN_ONE)
        )

        /** Called by MonitorService after a monitoring tick. */
        @JvmStatic
        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext
            WidgetKeys.moduleKeys.forEach { key ->
                MonitorService.getModuleData(key)?.let { data ->
                    WidgetSnapshotStore.save(appContext, key, data)
                }
            }

            val manager = AppWidgetManager.getInstance(appContext)
            providers.forEach { provider ->
                manager.getAppWidgetIds(ComponentName(appContext, provider.type)).forEach { widgetId ->
                    manager.updateAppWidget(widgetId, WidgetRenderer.render(appContext, provider.key, widgetId))
                }
            }
        }
    }
}

class BatteryWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.BATTERY }
class ThermalWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.THERMAL }
class CpuWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.CPU }
class RamWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.RAM }
class ScreenWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.SCREEN_TIME }
class SleepWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.SLEEP }
class NetworkWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.NETWORK }
class DataWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.DATA }
class UnlockWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.UNLOCK }
class StorageWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.STORAGE }
class ConnectionWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.CONNECTION }
class UptimeWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.UPTIME }
class StepWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.STEPS }
class SpeedTestWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.SPEEDTEST }
class AllInOneWidgetProvider : ModuleWidgetProvider() { override val widgetKey = WidgetKeys.ALL_IN_ONE }

private data class ProviderSpec(
    val type: Class<out ModuleWidgetProvider>,
    val key: String
)

private object WidgetKeys {
    const val BATTERY = "battery"
    const val THERMAL = "thermal"
    const val CPU = "cpu"
    const val RAM = "ram"
    const val SCREEN_TIME = "screen_time"
    const val SLEEP = "sleep"
    const val NETWORK = "network"
    const val DATA = "data"
    const val UNLOCK = "unlock"
    const val STORAGE = "storage"
    const val CONNECTION = "connection"
    const val UPTIME = "uptime"
    const val STEPS = "steps"
    const val SPEEDTEST = "speedtest"
    const val ALL_IN_ONE = "all_in_one"

    val moduleKeys = listOf(
        BATTERY, THERMAL, CPU, RAM, SCREEN_TIME, SLEEP, NETWORK, DATA,
        UNLOCK, STORAGE, CONNECTION, UPTIME, STEPS, SPEEDTEST
    )

    val names = mapOf(
        BATTERY to "Battery & Power",
        THERMAL to "Thermals",
        CPU to "CPU",
        RAM to "RAM",
        SCREEN_TIME to "Screen Time",
        SLEEP to "Device Sleep",
        NETWORK to "Network Speed",
        DATA to "Data Usage",
        UNLOCK to "Unlock Counter",
        STORAGE to "Storage",
        CONNECTION to "Connection Info",
        UPTIME to "Uptime",
        STEPS to "Step Counter",
        SPEEDTEST to "Speed Test",
        ALL_IN_ONE to "All-in-One Status"
    )
}

private object WidgetSnapshotStore {
    private const val PREFS = "extension_box_widget_snapshots"
    private const val PREFIX = "module_"
    private const val UPDATED_PREFIX = "updated_"

    fun save(context: Context, key: String, data: Map<String, String>) {
        val json = JSONObject()
        data.forEach { (name, value) -> json.put(name, value) }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(PREFIX + key, json.toString())
            .putLong(UPDATED_PREFIX + key, System.currentTimeMillis())
            .apply()
    }

    fun load(context: Context, key: String): LinkedHashMap<String, String> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(PREFIX + key, null)
            ?: return LinkedHashMap()
        return runCatching {
            val json = JSONObject(raw)
            val result = LinkedHashMap<String, String>()
            json.keys().forEach { name -> result[name] = json.optString(name) }
            result
        }.getOrElse { LinkedHashMap() }
    }

    fun updatedAt(context: Context, key: String): Long = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getLong(UPDATED_PREFIX + key, 0L)
}

private object WidgetRenderer {
    fun render(context: Context, key: String, widgetId: Int): RemoteViews {
        val content = if (key == WidgetKeys.ALL_IN_ONE) {
            renderAllInOne(context)
        } else {
            val data = WidgetSnapshotStore.load(context, key)
            WidgetContent(
                WidgetKeys.names[key] ?: key,
                formatRows(key, data).ifEmpty { listOf("No data yet", "Open ExtensionBox to start monitoring") }
                    .joinToString("\n")
            )
        }

        return RemoteViews(context.packageName, R.layout.widget_module).apply {
            setTextViewText(R.id.widgetTitle, content.title)
            setTextViewText(R.id.widgetBody, content.body)
            val status = statusFor(context, key)
            setTextViewText(R.id.widgetStatus, status)
            setTextColor(
                R.id.widgetStatus,
                Color.parseColor(
                    when (status) {
                        "LIVE" -> "#A6E3A1"
                        "STALE" -> "#F9E2AF"
                        else -> "#BAC2DE"
                    }
                )
            )
            setTextViewText(R.id.widgetFooter, footerFor(context, key))
            setOnClickPendingIntent(R.id.widgetRoot, openApp(context, key, widgetId))
        }
    }

    private fun renderAllInOne(context: Context): WidgetContent {
        val body = listOf(
            compactBattery(WidgetSnapshotStore.load(context, WidgetKeys.BATTERY)),
            compactConnection(WidgetSnapshotStore.load(context, WidgetKeys.CONNECTION)),
            compactRam(WidgetSnapshotStore.load(context, WidgetKeys.RAM)),
            compactStorage(WidgetSnapshotStore.load(context, WidgetKeys.STORAGE)),
            compactNetwork(WidgetSnapshotStore.load(context, WidgetKeys.NETWORK))
        ).filter { it.isNotBlank() }.take(5).joinToString("\n")
        return WidgetContent(
            WidgetKeys.names.getValue(WidgetKeys.ALL_IN_ONE),
            body.ifEmpty { "No module data yet\nOpen ExtensionBox to start monitoring" }
        )
    }

    private fun formatRows(key: String, data: LinkedHashMap<String, String>): List<String> = when (key) {
        WidgetKeys.BATTERY -> listOfNotNull(
            value(data, "battery.level")?.let { level -> "$level · ${value(data, "battery.status") ?: "Battery"}" },
            listOfNotNull(value(data, "battery.charge_current") ?: value(data, "battery.discharge_rate"), value(data, "battery.temp"))
                .takeIf { it.isNotEmpty() }?.joinToString(" · "),
            value(data, "battery.time_left")?.let { "Time left · $it" }
        )
        WidgetKeys.THERMAL -> listOfNotNull(
            value(data, "thermal.max_temp")?.let { max -> "$max · ${value(data, "thermal.status") ?: "Temperature"}" },
            listOfNotNull(value(data, "thermal.battery_temp")?.let { "Battery $it" }, value(data, "thermal.cpu_temp")?.let { "CPU $it" })
                .takeIf { it.isNotEmpty() }?.joinToString(" · ")
        )
        WidgetKeys.CONNECTION -> listOfNotNull(
            compactConnection(data),
            listOfNotNull(value(data, "conn.speed"), value(data, "conn.rssi")?.let { "Signal $it" })
                .takeIf { it.isNotEmpty() }?.joinToString(" · "),
            value(data, "conn.vpn")?.let { "VPN · $it" }
        )
        WidgetKeys.CPU -> listOfNotNull(
            listOfNotNull(value(data, "cpu.usage")?.let { "Usage $it" }, value(data, "cpu.temperature")?.let { "Temp $it" })
                .takeIf { it.isNotEmpty() }?.joinToString(" · "),
            value(data, "gpu.load")?.let { "GPU load $it" }
        )
        WidgetKeys.RAM -> listOfNotNull(compactRam(data), value(data, "ram.available")?.let { "Available $it" })
        WidgetKeys.SCREEN_TIME -> listOfNotNull(
            value(data, "screen_time.total_screen_time")?.let { "Today · $it" },
            listOfNotNull(value(data, "screen_time.total_unlocks")?.let { "$it unlocks" }, value(data, "screen_time.top_app"))
                .takeIf { it.isNotEmpty() }?.joinToString(" · ")
        )
        WidgetKeys.SLEEP -> listOfNotNull(
            listOfNotNull(value(data, "sleep.deep_time")?.let { "Deep $it" }, value(data, "sleep.deep_percentage"))
                .takeIf { it.isNotEmpty() }?.joinToString(" · "),
            value(data, "sleep.awake_time")?.let { "Awake $it" }
        )
        WidgetKeys.NETWORK -> listOfNotNull(compactNetwork(data))
        WidgetKeys.DATA -> listOfNotNull(
            value(data, "data.today_total")?.let { "Today · $it" },
            listOfNotNull(value(data, "data.today_wifi")?.let { "Wi‑Fi $it" }, value(data, "data.today_mobile")?.let { "Mobile $it" })
                .takeIf { it.isNotEmpty() }?.joinToString(" · "),
            value(data, "data.month_total")?.let { "This month · $it" }
        )
        WidgetKeys.UNLOCK -> listOfNotNull(
            value(data, "unlock.today")?.let { "Today · $it unlocks" },
            value(data, "unlock.yesterday")?.let { "Yesterday · $it" }
        )
        WidgetKeys.STORAGE -> listOfNotNull(compactStorage(data), value(data, "storage.free")?.let { "Free $it" })
        WidgetKeys.UPTIME -> listOfNotNull(
            value(data, "uptime.duration")?.let { "Up $it" },
            value(data, "uptime.reboots")?.let { "$it reboots" },
            value(data, "uptime.boot_time")?.let { "Booted $it" }
        )
        WidgetKeys.STEPS -> listOfNotNull(
            value(data, "steps.today")?.let { "Today · $it steps" },
            value(data, "steps.yesterday")?.let { "Yesterday · $it" }
        )
        WidgetKeys.SPEEDTEST -> listOfNotNull(
            listOfNotNull(value(data, "speedtest.download")?.let { "↓ $it" }, value(data, "speedtest.upload")?.let { "↑ $it" })
                .takeIf { it.isNotEmpty() }?.joinToString(" · "),
            value(data, "speedtest.ping")?.let { "Ping $it" }
        )
        else -> data.entries.take(4).map { (name, value) -> "${prettyLabel(name)} · ${cleanValue(value)}" }
    }

    private fun compactBattery(data: LinkedHashMap<String, String>): String = listOfNotNull(
        value(data, "battery.level"), value(data, "battery.status")
    ).joinToString(" · ").let { if (it.isBlank()) "" else "Battery  $it" }

    private fun compactConnection(data: LinkedHashMap<String, String>): String {
        val type = value(data, "conn.type") ?: return ""
        val detail = value(data, "conn.ssid") ?: value(data, "conn.carrier") ?: value(data, "conn.network")
        return listOfNotNull(type, detail).joinToString(" · ")
    }

    private fun compactRam(data: LinkedHashMap<String, String>): String {
        val used = value(data, "ram.used") ?: return ""
        val total = value(data, "ram.total")
        val pct = value(data, "ram.percentage")
        return "RAM  " + listOfNotNull(if (total == null) used else "$used / $total", pct).joinToString(" · ")
    }

    private fun compactStorage(data: LinkedHashMap<String, String>): String {
        val used = value(data, "storage.used") ?: return ""
        val total = value(data, "storage.total")
        val pct = value(data, "storage.percentage")
        return "Storage  " + listOfNotNull(if (total == null) used else "$used / $total", pct).joinToString(" · ")
    }

    private fun compactNetwork(data: LinkedHashMap<String, String>): String = listOfNotNull(
        value(data, "net.download")?.let { "↓ $it" }, value(data, "net.upload")?.let { "↑ $it" }
    ).joinToString(" · ").let { if (it.isBlank()) "" else "Network  $it" }

    private fun value(data: Map<String, String>, key: String): String? = data[key]?.let(::cleanValue)?.takeIf { it.isNotBlank() }

    private fun statusFor(context: Context, key: String): String {
        val updated = if (key == WidgetKeys.ALL_IN_ONE) {
            WidgetKeys.moduleKeys.map { WidgetSnapshotStore.updatedAt(context, it) }.maxOrNull() ?: 0L
        } else WidgetSnapshotStore.updatedAt(context, key)
        if (updated == 0L) return "READY"
        return if (System.currentTimeMillis() - updated < 120_000L) "LIVE" else "STALE"
    }

    private fun footerFor(context: Context, key: String): String {
        val updated = if (key == WidgetKeys.ALL_IN_ONE) {
            WidgetKeys.moduleKeys.map { WidgetSnapshotStore.updatedAt(context, it) }.maxOrNull() ?: 0L
        } else WidgetSnapshotStore.updatedAt(context, key)
        if (updated == 0L) return "Tap to open ExtensionBox"
        val ageMinutes = ((System.currentTimeMillis() - updated).coerceAtLeast(0L) / 60_000L)
        val age = when {
            ageMinutes == 0L -> "Updated just now"
            ageMinutes == 1L -> "Updated 1 min ago"
            ageMinutes < 60L -> "Updated $ageMinutes min ago"
            else -> "Updated earlier"
        }
        return "$age  ·  Tap to open"
    }

    private fun openApp(context: Context, key: String, widgetId: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("widget_key", key)
        }
        return PendingIntent.getActivity(
            context,
            widgetId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun prettyLabel(raw: String): String = raw
        .substringAfterLast('.')
        .replace('_', ' ')
        .replace(Regex("([a-z])([A-Z])"), "$1 $2")
        .replaceFirstChar { it.uppercase() }

    private fun cleanValue(value: String): String = value
        .replace('\n', ' ')
        .replace('\r', ' ')
        .trim()

    private data class WidgetContent(val title: String, val body: String)
}
