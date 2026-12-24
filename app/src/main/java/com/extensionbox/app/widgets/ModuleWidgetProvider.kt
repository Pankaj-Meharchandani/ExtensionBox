package com.extensionbox.app.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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

    fun save(context: Context, key: String, data: Map<String, String>) {
        val json = JSONObject()
        data.forEach { (name, value) -> json.put(name, value) }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(PREFIX + key, json.toString())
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
}

private object WidgetRenderer {
    private const val MAX_ROWS = 6
    private const val MAX_ROWS_PER_MODULE = 2

    fun render(context: Context, key: String, widgetId: Int): RemoteViews {
        val content = if (key == WidgetKeys.ALL_IN_ONE) {
            renderAllInOne(context)
        } else {
            val data = WidgetSnapshotStore.load(context, key)
            val body = if (data.isEmpty()) {
                "No data yet\nOpen ExtensionBox to start monitoring"
            } else {
                data.entries.take(MAX_ROWS).joinToString("\n") { (name, value) ->
                    "${prettyLabel(name)}: ${cleanValue(value)}"
                }
            }
            WidgetContent(WidgetKeys.names[key] ?: key, body)
        }

        return RemoteViews(context.packageName, R.layout.widget_module).apply {
            setTextViewText(R.id.widgetTitle, content.title)
            setTextViewText(R.id.widgetBody, content.body)
            setOnClickPendingIntent(R.id.widgetRoot, openApp(context, key, widgetId))
        }
    }

    private fun renderAllInOne(context: Context): WidgetContent {
        val body = StringBuilder()
        WidgetKeys.moduleKeys.forEach { key ->
            val data = WidgetSnapshotStore.load(context, key)
            if (data.isEmpty()) return@forEach
            if (body.isNotEmpty()) body.append('\n')
            body.append(WidgetKeys.names[key]).append('\n')
            data.entries.take(MAX_ROWS_PER_MODULE).forEach { (name, value) ->
                body.append("  ")
                    .append(prettyLabel(name))
                    .append(": ")
                    .append(cleanValue(value))
                    .append('\n')
            }
        }
        return WidgetContent(
            WidgetKeys.names.getValue(WidgetKeys.ALL_IN_ONE),
            body.toString().trimEnd().ifEmpty {
                "No module data yet\nOpen ExtensionBox to start monitoring"
            }
        )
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
