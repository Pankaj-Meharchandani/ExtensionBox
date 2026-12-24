package com.extensionbox.app.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.RemoteViews
import com.extensionbox.app.MainActivity
import com.extensionbox.app.MonitorService
import com.extensionbox.app.Prefs
import com.extensionbox.app.R
import com.extensionbox.app.db.AppDatabase
import com.extensionbox.app.ui.ModuleRegistry
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Shared launcher widget provider. Each nested provider is a separate launcher entry,
 * while the renderer and data loading stay in one place so every widget behaves the same.
 */
open class ModuleWidgetProvider : AppWidgetProvider() {

    protected open val widgetKey: String = KEY_BATTERY

    class BatteryWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_BATTERY }
    class ThermalWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_THERMAL }
    class CpuWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_CPU }
    class RamWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_RAM }
    class ScreenWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_SCREEN_TIME }
    class SleepWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_SLEEP }
    class NetworkWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_NETWORK }
    class DataWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_DATA }
    class UnlockWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_UNLOCK }
    class StorageWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_STORAGE }
    class ConnectionWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_CONNECTION }
    class UptimeWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_UPTIME }
    class StepWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_STEPS }
    class SpeedTestWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_SPEEDTEST }
    class AllInOneWidgetProvider : ModuleWidgetProvider() { override val widgetKey = KEY_ALL_IN_ONE }

    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        // Push a valid RemoteViews immediately. Some launchers keep their white loading
        // placeholder until the first update arrives, so never make them wait on I/O.
        WidgetRenderer.showLoading(context, manager, widgetIds, widgetKey)
        val pending = goAsync()
        WidgetRenderer.update(context, manager, widgetIds, widgetKey) { pending.finish() }
    }

    companion object {
        private const val KEY_BATTERY = "battery"
        private const val KEY_THERMAL = "thermal"
        private const val KEY_CPU = "cpu"
        private const val KEY_RAM = "ram"
        private const val KEY_SCREEN_TIME = "screen_time"
        private const val KEY_SLEEP = "sleep"
        private const val KEY_NETWORK = "network"
        private const val KEY_DATA = "data"
        private const val KEY_UNLOCK = "unlock"
        private const val KEY_STORAGE = "storage"
        private const val KEY_CONNECTION = "connection"
        private const val KEY_UPTIME = "uptime"
        private const val KEY_STEPS = "steps"
        private const val KEY_SPEEDTEST = "speedtest"
        private const val KEY_ALL_IN_ONE = "all_in_one"

        private data class ProviderSpec(
            val type: Class<out ModuleWidgetProvider>,
            val key: String
        )

        private val providers = listOf(
            ProviderSpec(BatteryWidgetProvider::class.java, KEY_BATTERY),
            ProviderSpec(ThermalWidgetProvider::class.java, KEY_THERMAL),
            ProviderSpec(CpuWidgetProvider::class.java, KEY_CPU),
            ProviderSpec(RamWidgetProvider::class.java, KEY_RAM),
            ProviderSpec(ScreenWidgetProvider::class.java, KEY_SCREEN_TIME),
            ProviderSpec(SleepWidgetProvider::class.java, KEY_SLEEP),
            ProviderSpec(NetworkWidgetProvider::class.java, KEY_NETWORK),
            ProviderSpec(DataWidgetProvider::class.java, KEY_DATA),
            ProviderSpec(UnlockWidgetProvider::class.java, KEY_UNLOCK),
            ProviderSpec(StorageWidgetProvider::class.java, KEY_STORAGE),
            ProviderSpec(ConnectionWidgetProvider::class.java, KEY_CONNECTION),
            ProviderSpec(UptimeWidgetProvider::class.java, KEY_UPTIME),
            ProviderSpec(StepWidgetProvider::class.java, KEY_STEPS),
            ProviderSpec(SpeedTestWidgetProvider::class.java, KEY_SPEEDTEST),
            ProviderSpec(AllInOneWidgetProvider::class.java, KEY_ALL_IN_ONE)
        )

        /** Refreshes every placed widget. Safe to call from the monitoring service. */
        @JvmStatic
        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            providers.forEach { provider ->
                val ids = manager.getAppWidgetIds(ComponentName(appContext, provider.type))
                if (ids.isNotEmpty()) {
                    WidgetRenderer.update(appContext, manager, ids, provider.key)
                }
            }
        }
    }
}

private object WidgetRenderer {
    private const val MAX_ROWS = 6
    private const val MAX_ROWS_PER_MODULE = 2
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ExtensionBox-widget-renderer").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    fun showLoading(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray,
        key: String
    ) {
        val appContext = context.applicationContext
        val views = RemoteViews(appContext.packageName, R.layout.widget_module).apply {
            setTextViewText(R.id.widgetTitle, titleFor(key))
            setTextViewText(R.id.widgetBody, "Loading…")
            setOnClickPendingIntent(R.id.widgetRoot, openAppIntent(appContext, key, widgetIds.firstOrNull() ?: 0))
        }
        manager.updateAppWidget(widgetIds, views)
    }

    fun update(
        context: Context,
        manager: AppWidgetManager,
        widgetIds: IntArray,
        key: String,
        finished: (() -> Unit)? = null
    ) {
        val appContext = context.applicationContext
        executor.execute {
            val content = try {
                loadContent(appContext, key)
            } catch (_: Exception) {
                WidgetContent(titleFor(key), "Unable to read widget data")
            }

            mainHandler.post {
                try {
                    widgetIds.forEach { id -> apply(appContext, manager, id, key, content) }
                } finally {
                    finished?.invoke()
                }
            }
        }
    }

    private fun apply(
        context: Context,
        manager: AppWidgetManager,
        widgetId: Int,
        key: String,
        content: WidgetContent
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_module).apply {
            setTextViewText(R.id.widgetTitle, content.title)
            setTextViewText(R.id.widgetBody, content.body)

            setOnClickPendingIntent(R.id.widgetRoot, openAppIntent(context, key, widgetId))
        }
        manager.updateAppWidget(widgetId, views)
    }

    private fun openAppIntent(context: Context, key: String, requestCode: Int): PendingIntent {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("widget_key", key)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun loadContent(context: Context, key: String): WidgetContent = runBlocking(Dispatchers.IO) {
        val database = runCatching { AppDatabase.getDatabase(context) }.getOrNull()
        val title = titleFor(key)

        if (key == "all_in_one") {
            val sections = StringBuilder()
            for (i in 0 until ModuleRegistry.count()) {
                val moduleKey = ModuleRegistry.keyAt(i)
                if (!Prefs.isModuleEnabled(context, moduleKey, ModuleRegistry.defAt(i))) continue
                val data = latestData(context, database, moduleKey)
                if (data.isEmpty()) continue

                if (sections.isNotEmpty()) sections.append("\n")
                sections.append(ModuleRegistry.nameFor(moduleKey)).append('\n')
                data.entries.take(MAX_ROWS_PER_MODULE).forEach { (rawKey, value) ->
                    sections.append("  ")
                        .append(prettyLabel(rawKey))
                        .append(": ")
                        .append(cleanValue(value))
                        .append('\n')
                }
            }
            return@runBlocking WidgetContent(
                title,
                sections.toString().trimEnd().ifEmpty { "No module data yet\nOpen ExtensionBox to start monitoring" }
            )
        }

        val data = latestData(context, database, key)
        val body = if (data.isEmpty()) {
            "No data yet\nOpen ExtensionBox to start monitoring"
        } else {
            data.entries.take(MAX_ROWS).joinToString("\n") { (rawKey, value) ->
                "${prettyLabel(rawKey)}: ${cleanValue(value)}"
            }
        }
        WidgetContent(title, body)
    }

    private suspend fun latestData(
        context: Context,
        database: AppDatabase?,
        key: String
    ): Map<String, String> {
        // The service cache is freshest while monitoring is active.
        MonitorService.getModuleData(key)?.let { return LinkedHashMap(it) }
        return database?.moduleDataDao()?.getLatest(key)?.data ?: emptyMap()
    }

    private fun titleFor(key: String): String =
        if (key == "all_in_one") "All-in-One Status" else ModuleRegistry.nameFor(key)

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
