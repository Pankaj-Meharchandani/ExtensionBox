package com.extensionbox.app.widgets

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath
import com.extensionbox.app.MainActivity
import com.extensionbox.app.MonitorService
import com.extensionbox.app.Prefs
import com.extensionbox.app.R
import com.extensionbox.app.ui.ModuleRegistry
import org.json.JSONObject
import java.util.LinkedHashMap
import java.util.Locale

/** Base provider for all ExtensionBox launcher widgets. */
abstract class ModuleWidgetProvider : AppWidgetProvider() {
    protected abstract val widgetKey: String

    override fun onUpdate(context: Context, manager: AppWidgetManager, widgetIds: IntArray) {
        ensureMonitorService(context)
        widgetIds.forEach { widgetId ->
            manager.updateAppWidget(widgetId, WidgetRenderer.render(context, widgetKey, widgetId, this::class.java))
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        ensureMonitorService(context)
        manager.updateAppWidget(appWidgetId, WidgetRenderer.render(context, widgetKey, appWidgetId, this::class.java))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach {
            WidgetModeStore.remove(context, it)
            WidgetConfigStore.remove(context, it)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_TOGGLE_MODE) return
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        WidgetModeStore.toggle(context, widgetId)
        val manager = AppWidgetManager.getInstance(context)
        manager.updateAppWidget(widgetId, WidgetRenderer.render(context, widgetKey, widgetId, this::class.java))
    }

    companion object {
        const val ACTION_TOGGLE_MODE = "com.extensionbox.app.widgets.TOGGLE_MODE"
        const val EXTRA_WIDGET_ID = "widget_id"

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
                    manager.updateAppWidget(widgetId, WidgetRenderer.render(appContext, provider.key, widgetId, provider.type))
                }
            }
        }
    }

    private fun ensureMonitorService(context: Context) {
        if (Prefs.isRunning(context) && MonitorService.getInstance() == null) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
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
        STEPS to "Steps",
        SPEEDTEST to "Speed Test",
        ALL_IN_ONE to "All-in-One Status"
    )
}

private object WidgetSnapshotStore {
    private const val PREFS = "extension_box_widget_snapshots"
    private const val PREFIX = "module_"
    private const val UPDATED_PREFIX = "updated_"
    private const val SAMPLES_PREFIX = "samples_"

    fun save(context: Context, key: String, data: Map<String, String>) {
        val json = JSONObject()
        data.forEach { (name, value) -> json.put(name, value) }
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sample = sampleFor(key, data)
        val previous = prefs.getString(SAMPLES_PREFIX + key, "")
            .orEmpty().split(',').mapNotNull { it.toFloatOrNull() }
        val samples = if (sample == null) previous else (previous + sample).takeLast(36)
        prefs.edit()
            .putString(PREFIX + key, json.toString())
            .putLong(UPDATED_PREFIX + key, System.currentTimeMillis())
            .putString(SAMPLES_PREFIX + key, samples.joinToString(","))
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

    fun samples(context: Context, key: String): List<Float> = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getString(SAMPLES_PREFIX + key, "")
        .orEmpty().split(',').mapNotNull { it.toFloatOrNull() }

    private fun sampleFor(key: String, data: Map<String, String>): Float? {
        val raw = when (key) {
            WidgetKeys.BATTERY -> data["battery.level"]
            WidgetKeys.CPU -> data["cpu.usage"]
            WidgetKeys.RAM -> data["ram.percentage"]
            WidgetKeys.STORAGE -> data["storage.percentage"]
            WidgetKeys.STEPS -> data["steps.today"]
            WidgetKeys.SCREEN_TIME -> data["screen_time.total_screen_time_ms"]
                ?: data["screen_time.total_screen_time"]
            WidgetKeys.NETWORK -> data["net.download"]
            else -> null
        } ?: return null
        val number = raw.replace(Regex("[^0-9.+-]"), "").toFloatOrNull() ?: return null
        return when {
            key == WidgetKeys.SCREEN_TIME && data.containsKey("screen_time.total_screen_time_ms") -> number / 60000f
            key == WidgetKeys.SCREEN_TIME && raw.contains("h") -> {
                val hours = Regex("(\\d+)h").find(raw)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
                val minutes = Regex("(\\d+)m").find(raw)?.groupValues?.get(1)?.toFloatOrNull() ?: 0f
                hours * 60f + minutes
            }
            key == WidgetKeys.NETWORK && raw.contains("MB/s") -> number * 1024f
            key == WidgetKeys.NETWORK && raw.contains("KB/s") -> number
            key == WidgetKeys.NETWORK && raw.contains("B/s") -> number / 1024f
            else -> number
        }
    }
}

private object WidgetModeStore {
    private const val PREFS = "extension_box_widget_modes"
    private const val PREFIX = "visual_"

    fun isVisual(context: Context, widgetId: Int): Boolean = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        .getBoolean(PREFIX + widgetId, true)

    fun toggle(context: Context, widgetId: Int) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(PREFIX + widgetId, !prefs.getBoolean(PREFIX + widgetId, true)).apply()
    }

    fun remove(context: Context, widgetId: Int) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(PREFIX + widgetId).apply()
    }
}

private object WidgetRenderer {
    fun render(
        context: Context,
        key: String,
        widgetId: Int,
        provider: Class<out ModuleWidgetProvider>
    ): RemoteViews {
        val visual = WidgetModeStore.isVisual(context, widgetId)
        val compact = isCompact(context, widgetId, key)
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
            val stepsDashboard = visual && key == WidgetKeys.STEPS && !compact
            setViewPadding(
                R.id.widgetRoot,
                dp(context, if (compact || stepsDashboard) 10 else 14),
                dp(context, if (compact || stepsDashboard) 10 else 14),
                dp(context, if (compact || stepsDashboard) 10 else 14),
                dp(context, if (compact || stepsDashboard) 10 else 14)
            )
            if (key == WidgetKeys.ALL_IN_ONE) {
                val background = when (WidgetConfigStore.style(context, widgetId)) {
                    "solid" -> R.drawable.widget_background_solid
                    "clear" -> R.drawable.widget_background_clear
                    else -> R.drawable.widget_background
                }
                setInt(R.id.widgetRoot, "setBackgroundResource", background)
            }
            val narrowTitle = widgetMinWidth(context, widgetId) in 1..219
            val title = when {
                narrowTitle && key == WidgetKeys.SCREEN_TIME -> "Screen time"
                narrowTitle && key == WidgetKeys.NETWORK -> "Network"
                else -> content.title
            }
            setTextViewText(R.id.widgetTitle, title)
            setTextViewText(R.id.widgetBody, content.body)
            setTextViewTextSize(
                R.id.widgetTitle,
                TypedValue.COMPLEX_UNIT_SP,
                when {
                    compact -> 14f
                    narrowTitle -> 14f
                    else -> 16f
                }
            )
            val status = statusFor(context, key)
            setTextViewText(R.id.widgetStatus, status)
            setTextColor(
                R.id.widgetStatus,
                Color.parseColor(
                    when (status) {
                        "LIVE" -> "#A6E3A1"
                        "RECENT" -> "#BAC2DE"
                        "STALE" -> "#F9E2AF"
                        else -> "#BAC2DE"
                    }
                )
            )
            setTextViewText(R.id.widgetModeToggle, if (visual) "TEXT" else "VISUAL")
            setTextViewText(R.id.widgetFooter, if (compact) "Tap for details" else footerFor(context, key))
            setViewVisibility(R.id.widgetFooter, View.VISIBLE)
            setTextViewText(R.id.widgetBody, if (compact) compactBody(content.body) else content.body)

            val visualContent = visualContent(context, key)
            val dashboardVisual = visual && key != WidgetKeys.ALL_IN_ONE
            val accent = moduleAccent(key)
            val dashboardIcon = widgetIconBitmap(context, key, 40, accent)
            if (dashboardIcon != null) {
                setImageViewBitmap(R.id.widgetDashboardIcon, dashboardIcon)
            } else {
                setImageViewResource(R.id.widgetDashboardIcon, dashboardIconRes(key))
                setInt(R.id.widgetDashboardIcon, "setColorFilter", accent)
            }
            setTextViewText(R.id.widgetDashboardPrimary, visualContent.primary)
            setTextColor(R.id.widgetDashboardPrimary, accent)
            setTextViewText(R.id.widgetDashboardSecondary, visualContent.secondary)
            val visualDetails = when (key) {
                WidgetKeys.STEPS -> ""
                WidgetKeys.SCREEN_TIME -> screenTimeDetails(context)
                else -> metricDetails(context, key, content.body)
            }
            setTextViewText(R.id.widgetDashboardDetails, if (compact) "" else visualDetails)
            if (visualContent.progress != null) {
                setProgressBar(R.id.widgetDashboardProgress, 100, visualContent.progress, false)
            }
            setViewVisibility(
                R.id.widgetDashboardProgress,
                if (!compact && dashboardVisual && visualContent.progress != null && key != WidgetKeys.STEPS && key != WidgetKeys.SCREEN_TIME) {
                    View.VISIBLE
                } else {
                    View.GONE
                }
            )
            setInt(R.id.widgetDashboardRule, "setBackgroundColor", Color.argb(150, Color.red(accent), Color.green(accent), Color.blue(accent)))
            setViewVisibility(
                R.id.widgetDashboardDetails,
                if (compact || visualDetails.isBlank()) View.GONE else View.VISIBLE
            )
            setViewVisibility(R.id.widgetDashboardPanel, if (dashboardVisual) View.VISIBLE else View.GONE)
            val dashboardChart = if (dashboardVisual && !compact) {
                sparklineBitmap(context, WidgetSnapshotStore.samples(context, key), accent)
            } else null
            val screenTimePanel = dashboardVisual && key == WidgetKeys.SCREEN_TIME && !compact
            val screenTimeShowTopApp = screenTimePanel && widgetMinWidth(context, widgetId) >= 220
            if (screenTimePanel) {
                val screenTime = WidgetSnapshotStore.load(context, WidgetKeys.SCREEN_TIME)
                setTextViewText(R.id.widgetScreenTimeTotal, value(screenTime, "screen_time.total_screen_time") ?: "—")
                setTextViewText(
                    R.id.widgetScreenTimeUnlocks,
                    value(screenTime, "screen_time.total_unlocks")?.let { "$it unlocks today" } ?: "No unlock data"
                )
                setTextViewText(R.id.widgetScreenTimeTopApp, value(screenTime, "screen_time.top_app") ?: "No app data")
                setTextViewText(R.id.widgetScreenTimeTopTime, value(screenTime, "screen_time.top_app_time") ?: "—")
                if (dashboardChart != null) setImageViewBitmap(R.id.widgetScreenTimeChart, dashboardChart)
            }
            setViewVisibility(
                R.id.widgetScreenTimeTopAppPanel,
                if (screenTimeShowTopApp) View.VISIBLE else View.GONE
            )
            setViewVisibility(R.id.widgetScreenTimePanel, if (screenTimePanel) View.VISIBLE else View.GONE)
            setViewVisibility(
                R.id.widgetScreenTimeChart,
                if (screenTimePanel && dashboardChart != null) View.VISIBLE else View.GONE
            )
            val stepsRing = if (stepsDashboard) {
                stepsRingBitmap(context, if (stepsRingLarge(context, widgetId)) 160 else 96)
            } else null
            val showLargeStepsRing = stepsRing != null && stepsRingLarge(context, widgetId)
            if (stepsRing != null) {
                setImageViewBitmap(
                    if (showLargeStepsRing) R.id.widgetDashboardRingLarge else R.id.widgetDashboardRing,
                    stepsRing
                )
            }
            setViewVisibility(
                R.id.widgetDashboardRing,
                if (stepsRing != null && !showLargeStepsRing) View.VISIBLE else View.GONE
            )
            setViewVisibility(
                R.id.widgetDashboardRingLarge,
                if (showLargeStepsRing) View.VISIBLE else View.GONE
            )
            if (dashboardChart != null) {
                setImageViewBitmap(R.id.widgetDashboardChart, dashboardChart)
            }
            setViewVisibility(
                R.id.widgetDashboardChart,
                if (dashboardChart != null && stepsRing == null && !screenTimePanel) View.VISIBLE else View.GONE
            )
            val iconVisible = !compact && stepsRing == null && !screenTimePanel
            setViewVisibility(R.id.widgetDashboardIcon, if (iconVisible) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.widgetDashboardPrimary, if (stepsRing != null || screenTimePanel) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.widgetDashboardSecondary, if (compact || stepsRing != null || screenTimePanel) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.widgetDashboardDetails, if (compact || visualDetails.isBlank() || stepsRing != null || screenTimePanel) View.GONE else View.VISIBLE)
            setViewVisibility(
                R.id.widgetDashboardRule,
                if (compact || dashboardChart != null || stepsRing != null || screenTimePanel) View.GONE else View.VISIBLE
            )
            setViewVisibility(
                R.id.widgetAllInOnePanel,
                if (visual && key == WidgetKeys.ALL_IN_ONE) View.VISIBLE else View.GONE
            )
            if (visual && key == WidgetKeys.ALL_IN_ONE) {
                renderAllInOnePanel(this, context, compact, widgetId)
            }
            setTextViewText(R.id.widgetVisualPrimary, visualContent.primary)
            setTextViewText(R.id.widgetVisualSecondary, visualContent.secondary)
            setTextViewText(R.id.widgetVisualDetails, if (compact) "" else detailsFor(content.body))
            setViewVisibility(
                R.id.widgetVisualDetails,
                if (compact || detailsFor(content.body).isBlank()) View.GONE else View.VISIBLE
            )
            setViewVisibility(R.id.widgetVisualProgress, if (visualContent.progress == null) View.GONE else View.VISIBLE)
            setViewVisibility(R.id.widgetVisualSecondary, if (compact) View.GONE else View.VISIBLE)
            if (compact) setViewVisibility(R.id.widgetVisualProgress, View.GONE)
            visualContent.progress?.let { setProgressBar(R.id.widgetVisualProgress, 100, it, false) }
            setViewVisibility(
                R.id.widgetVisualPanel,
                if (visual && !dashboardVisual && key != WidgetKeys.ALL_IN_ONE) View.VISIBLE else View.GONE
            )
            val visualChart = if (visual && !dashboardVisual && key != WidgetKeys.ALL_IN_ONE && !compact) {
                sparklineBitmap(context, WidgetSnapshotStore.samples(context, key), accent)
            } else null
            if (visualChart != null) {
                setImageViewBitmap(R.id.widgetVisualChart, visualChart)
            }
            setViewVisibility(R.id.widgetVisualChart, if (visualChart != null) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.widgetBody, if (visual) View.GONE else View.VISIBLE)
            setOnClickPendingIntent(R.id.widgetRoot, openApp(context, key, widgetId))
            setOnClickPendingIntent(R.id.widgetModeToggle, toggleMode(context, provider, widgetId))
        }
    }

    private fun isCompact(context: Context, widgetId: Int, key: String): Boolean {
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        // A square-ish Steps widget still has room for its goal ring even when its
        // width falls below the generic text-widget compact threshold.
        if (key == WidgetKeys.STEPS && width >= 100 && height >= 100) {
            val aspect = height.toFloat() / width.toFloat()
            if (aspect in 0.70f..1.60f) return false
        }
        // A 2x1 Steps placement is intentionally a compact horizontal card:
        // show the count, not a ring that would be squeezed by the short height.
        if (key == WidgetKeys.STEPS && width >= 180 && height in 1..119) return true
        // A narrow but tall card has enough vertical room for a stacked metric,
        // progress bar, and sparkline. Reserve compact mode for genuinely tiny
        // cards instead of discarding useful content just because the width is small.
        val narrowTall = width in 1..179 && height >= (width * 1.12f).toInt()
        return !narrowTall && ((width in 1..179) || (height in 1..99))
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun sparklineBitmap(context: Context, points: List<Float>, color: Int): Bitmap? {
        if (points.size < 2) return null
        val density = context.resources.displayMetrics.density
        val width = (320 * density).toInt().coerceAtLeast(120)
        val height = (24 * density).toInt().coerceAtLeast(12)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val min = points.minOrNull() ?: return null
        val max = points.maxOrNull() ?: return null
        val range = max - min
        if (range <= 0f) return null
        val path = Path()
        points.forEachIndexed { index, value ->
            val x = index * width.toFloat() / (points.size - 1)
            val y = height - ((value - min) / range * (height - 2 * density) + density)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val fillPath = Path(path).apply {
            lineTo(width.toFloat(), height.toFloat())
            lineTo(0f, height.toFloat())
            close()
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(64, Color.red(color), Color.green(color), Color.blue(color))
            style = Paint.Style.FILL
        }
        canvas.drawPath(fillPath, fillPaint)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(path, paint)
        return bitmap
    }

    private fun stepsRingLarge(context: Context, widgetId: Int): Boolean {
        return widgetMinWidth(context, widgetId) >= 180
    }

    private fun widgetMinWidth(context: Context, widgetId: Int): Int =
        AppWidgetManager.getInstance(context)
            .getAppWidgetOptions(widgetId)
            .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)

    private fun stepsRingBitmap(context: Context, sizeDp: Int): Bitmap? {
        val data = WidgetSnapshotStore.load(context, WidgetKeys.STEPS)
        val steps = data["steps.today"]?.replace(",", "")?.toLongOrNull() ?: return null
        val goal = Prefs.getInt(context, "stp_goal", 10_000).coerceAtLeast(1)
        val density = context.resources.displayMetrics.density
        val scale = sizeDp / 96f
        val size = (sizeDp * density).toInt().coerceAtLeast(88)
        val stroke = 8f * scale * density
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = RectF(stroke / 2f, stroke / 2f, size - stroke / 2f, size - stroke / 2f)
        val accent = moduleAccent(WidgetKeys.STEPS)
        val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(48, 48, 68)
            style = Paint.Style.STROKE
            strokeWidth = stroke
        }
        val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(rect, -90f, 360f, false, backgroundPaint)
        val progress = (steps.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
        canvas.drawArc(rect, -90f, progress * 360f, false, progressPaint)

        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            textSize = 20f * scale * density
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(166, 173, 200)
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            textSize = 9f * scale * density
        }
        val center = size / 2f
        canvas.drawText(String.format(Locale.US, "%,d", steps), center, center - 1f * density, valuePaint)
        val goalLabel = if (goal >= 1_000) {
            "GOAL " + if (goal % 1_000 == 0) "${goal / 1_000}K" else String.format(Locale.US, "%,d", goal)
        } else {
            "GOAL ${String.format(Locale.US, "%,d", goal)}"
        }
        canvas.drawText(goalLabel, center, center + 18f * density, labelPaint)
        return bitmap
    }

    private fun compactBody(body: String): String = body
        .lineSequence()
        .take(1)
        .joinToString("\n")

    private fun detailsFor(body: String): String = body
        .lineSequence()
        .drop(1)
        .take(3)
        .joinToString("\n")

    /** Screen Time gets a deliberate summary instead of a generic key/value dump. */
    private fun screenTimeDetails(context: Context): String {
        val data = WidgetSnapshotStore.load(context, WidgetKeys.SCREEN_TIME)
        val topApp = value(data, "screen_time.top_app")
        val topTime = value(data, "screen_time.top_app_time")
        val avgUnlock = value(data, "screen_time.avg_time_per_unlock")
        return listOfNotNull(
            topApp?.let { app -> "Top app · $app${topTime?.let { " · $it" } ?: ""}" },
            avgUnlock?.let { "Avg / unlock · $it" }
        ).joinToString("\n")
    }

    private fun metricDetails(context: Context, key: String, fallback: String): String {
        val data = WidgetSnapshotStore.load(context, key)
        return when (key) {
            WidgetKeys.BATTERY -> listOfNotNull(
                value(data, "battery.charge_current") ?: value(data, "battery.discharge_rate"),
                value(data, "battery.temp"),
                value(data, "battery.time_left")?.let { "Time left · $it" }
            ).joinToString(" · ")
            WidgetKeys.THERMAL -> listOfNotNull(
                value(data, "thermal.cpu_temp")?.let { "CPU $it" },
                value(data, "thermal.battery_temp")?.let { "Battery $it" }
            ).joinToString(" · ")
            WidgetKeys.CPU -> listOfNotNull(
                value(data, "cpu.temperature")?.let { "Temp $it" },
                value(data, "gpu.load")?.let { "GPU $it" }
            ).joinToString(" · ")
            WidgetKeys.RAM -> listOfNotNull(
                value(data, "ram.used")?.let { "Used $it" },
                value(data, "ram.available")?.let { "Free $it" }
            ).joinToString(" · ")
            WidgetKeys.STORAGE -> listOfNotNull(
                value(data, "storage.used")?.let { "Used $it" },
                value(data, "storage.free")?.let { "Free $it" }
            ).joinToString(" · ")
            WidgetKeys.NETWORK -> value(data, "net.latency")?.let { "Latency $it" }.orEmpty()
            WidgetKeys.DATA -> listOfNotNull(
                value(data, "data.today_wifi")?.let { "Wi‑Fi $it" },
                value(data, "data.today_mobile")?.let { "Mobile $it" },
                value(data, "data.month_total")?.let { "Month $it" }
            ).joinToString(" · ")
            WidgetKeys.CONNECTION -> listOfNotNull(
                value(data, "conn.speed"),
                value(data, "conn.rssi")?.let { "Signal $it" },
                value(data, "conn.vpn")?.let { "VPN $it" }
            ).joinToString(" · ")
            WidgetKeys.SLEEP -> listOfNotNull(
                value(data, "sleep.deep_time")?.let { "Deep $it" },
                value(data, "sleep.awake_time")?.let { "Awake $it" }
            ).joinToString(" · ")
            WidgetKeys.UNLOCK -> value(data, "unlock.yesterday")?.let { "Yesterday · $it" }.orEmpty()
            WidgetKeys.UPTIME -> listOfNotNull(
                value(data, "uptime.reboots")?.let { "$it reboots" },
                value(data, "uptime.boot_time")?.let { "Booted $it" }
            ).joinToString(" · ")
            WidgetKeys.SPEEDTEST -> listOfNotNull(
                value(data, "speedtest.upload")?.let { "Upload ↑ $it" },
                value(data, "speedtest.ping")?.let { "Ping $it" }
            ).joinToString(" · ")
            else -> detailsFor(fallback)
        }.let { details ->
            if (details.isNotBlank()) details
            else if (key == WidgetKeys.NETWORK) "Live traffic"
            else detailsFor(fallback)
        }
    }

    private fun dashboardIconRes(key: String): Int = when (key) {
        WidgetKeys.BATTERY -> R.drawable.ic_widget_battery
        WidgetKeys.THERMAL -> R.drawable.ic_widget_thermometer
        WidgetKeys.CPU, WidgetKeys.RAM -> R.drawable.ic_widget_memory
        WidgetKeys.SCREEN_TIME -> R.drawable.ic_widget_schedule
        WidgetKeys.SLEEP -> R.drawable.ic_widget_sleep
        WidgetKeys.NETWORK -> R.drawable.ic_widget_network
        WidgetKeys.DATA -> R.drawable.ic_widget_data
        WidgetKeys.UNLOCK -> R.drawable.ic_widget_unlock
        WidgetKeys.STORAGE -> R.drawable.ic_widget_storage
        WidgetKeys.CONNECTION -> R.drawable.ic_widget_connection
        WidgetKeys.UPTIME -> R.drawable.ic_widget_uptime
        WidgetKeys.STEPS -> R.drawable.ic_widget_steps
        WidgetKeys.SPEEDTEST -> R.drawable.ic_widget_speed
        else -> R.drawable.ic_widget_dashboard
    }

    private fun moduleAccent(key: String): Int = Color.parseColor(
        when (key) {
            WidgetKeys.BATTERY -> "#00E676"
            WidgetKeys.THERMAL -> "#FF6D00"
            WidgetKeys.CPU -> "#03A9F4"
            WidgetKeys.RAM -> "#AB47BC"
            WidgetKeys.SCREEN_TIME -> "#26A69A"
            WidgetKeys.SLEEP -> "#7E57C2"
            WidgetKeys.NETWORK -> "#00B8D4"
            WidgetKeys.DATA -> "#00C853"
            WidgetKeys.UNLOCK -> "#EC407A"
            WidgetKeys.STORAGE -> "#FFD600"
            WidgetKeys.CONNECTION -> "#9FA8DA"
            WidgetKeys.UPTIME -> "#536DFE"
            WidgetKeys.STEPS -> "#2979FF"
            WidgetKeys.SPEEDTEST -> "#00B0FF"
            else -> "#CDD6F4"
        }
    )

    private fun renderAllInOnePanel(views: RemoteViews, context: Context, compact: Boolean, widgetId: Int) {
        val battery = WidgetSnapshotStore.load(context, WidgetKeys.BATTERY)
        val connection = WidgetSnapshotStore.load(context, WidgetKeys.CONNECTION)
        val ram = WidgetSnapshotStore.load(context, WidgetKeys.RAM)
        val storage = WidgetSnapshotStore.load(context, WidgetKeys.STORAGE)
        val network = WidgetSnapshotStore.load(context, WidgetKeys.NETWORK)
        val steps = WidgetSnapshotStore.load(context, WidgetKeys.STEPS)
        val cpu = WidgetSnapshotStore.load(context, WidgetKeys.CPU)
        val data = WidgetSnapshotStore.load(context, WidgetKeys.DATA)

        val level = value(battery, "battery.level") ?: "—"
        val batterySecondary = listOfNotNull(
            value(battery, "battery.status"),
            value(battery, "battery.temp")
        ).joinToString(" · ").ifBlank { "Battery data unavailable" }
        val connectionText = compactConnection(connection).ifBlank { "No connection data" }
        val ramText = compactPair(
            value(ram, "ram.used"), value(ram, "ram.total"), value(ram, "ram.percentage")
        ).ifBlank { "No memory data" }
        val storageText = value(storage, "storage.percentage")?.let { "$it used" }
            ?: compactPair(value(storage, "storage.used"), value(storage, "storage.total"), null)
                .ifBlank { "No storage data" }
        val networkText = value(network, "net.download")?.let { "↓ $it" } ?: "No network data"
        val stepsText = value(steps, "steps.today")?.let { "$it steps" } ?: "No step data"
        val cpuText = value(cpu, "cpu.usage") ?: "No CPU data"
        val dataText = value(data, "data.today_total") ?: "No data usage"
        val expanded = !compact && isExpanded(context, widgetId)
        val selected = WidgetConfigStore.metrics(context, widgetId)

        setMetricIcon(views, context, R.id.widgetAllBatteryIcon, WidgetKeys.BATTERY, Color.parseColor("#00E676"))
        views.setTextViewText(R.id.widgetAllBatteryPrimary, level)
        views.setTextViewText(R.id.widgetAllBatterySecondary, batterySecondary)
        views.setTextColor(R.id.widgetAllBatteryPrimary, Color.parseColor("#00E676"))
        setMetricIcon(views, context, R.id.widgetAllConnectionIcon, WidgetKeys.CONNECTION, moduleAccent(WidgetKeys.CONNECTION))
        setMetricIcon(views, context, R.id.widgetAllRamIcon, WidgetKeys.RAM, moduleAccent(WidgetKeys.RAM))
        setMetricIcon(views, context, R.id.widgetAllStorageIcon, WidgetKeys.STORAGE, moduleAccent(WidgetKeys.STORAGE))
        setMetricIcon(views, context, R.id.widgetAllNetworkIcon, WidgetKeys.NETWORK, moduleAccent(WidgetKeys.NETWORK))
        views.setTextViewText(R.id.widgetAllConnection, connectionText)
        views.setTextViewText(R.id.widgetAllRam, ramText)
        views.setTextViewText(R.id.widgetAllStorage, storageText)
        views.setTextViewText(R.id.widgetAllNetwork, networkText)
        setMetricIcon(views, context, R.id.widgetAllStepsIcon, WidgetKeys.STEPS, moduleAccent(WidgetKeys.STEPS))
        views.setTextViewText(R.id.widgetAllSteps, stepsText)
        setMetricIcon(views, context, R.id.widgetAllCpuIcon, WidgetKeys.CPU, moduleAccent(WidgetKeys.CPU))
        views.setTextViewText(R.id.widgetAllCpu, cpuText)
        setMetricIcon(views, context, R.id.widgetAllDataIcon, WidgetKeys.DATA, moduleAccent(WidgetKeys.DATA))
        views.setTextViewText(R.id.widgetAllData, dataText)

        views.setViewVisibility(R.id.widgetAllBatteryIcon, View.VISIBLE)
        views.setViewVisibility(R.id.widgetAllBatterySecondary, View.VISIBLE)
        views.setViewVisibility(R.id.widgetAllBatteryCard, if (WidgetConfigStore.BATTERY in selected) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetAllConnectionCard, if (WidgetConfigStore.CONNECTION in selected) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetAllRamCard, if (WidgetConfigStore.RAM in selected) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetAllStorageCard, if (WidgetConfigStore.STORAGE in selected) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetAllNetworkCard, if (WidgetConfigStore.NETWORK in selected) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetAllStepsCard, if (WidgetConfigStore.STEPS in selected) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetAllCpuCard, if (WidgetConfigStore.CPU in selected) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetAllDataCard, if (WidgetConfigStore.DATA in selected) View.VISIBLE else View.GONE)
        views.setViewVisibility(
            R.id.widgetAllMetricsRowOne,
            if (selected.any { it == WidgetConfigStore.BATTERY || it == WidgetConfigStore.CONNECTION }) View.VISIBLE else View.GONE
        )
        views.setViewVisibility(
            R.id.widgetAllMetricsRowTwo,
            if (!compact && selected.any { it == WidgetConfigStore.RAM || it == WidgetConfigStore.STORAGE }) View.VISIBLE else View.GONE
        )
        views.setViewVisibility(
            R.id.widgetAllMetricsRowThree,
            if (!compact && selected.any { it == WidgetConfigStore.NETWORK || it == WidgetConfigStore.STEPS }) View.VISIBLE else View.GONE
        )
        views.setViewVisibility(
            R.id.widgetAllMetricsRowFour,
            if (expanded && selected.any { it == WidgetConfigStore.CPU || it == WidgetConfigStore.DATA }) View.VISIBLE else View.GONE
        )
    }

    private fun isExpanded(context: Context, widgetId: Int): Boolean {
        val height = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
            .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        return height >= 240
    }

    private fun setMetricIcon(views: RemoteViews, context: Context, viewId: Int, key: String, color: Int) {
        val bitmap = widgetIconBitmap(context, key, 24, color)
        if (bitmap != null) {
            views.setImageViewBitmap(viewId, bitmap)
        } else {
            views.setImageViewResource(viewId, dashboardIconRes(key))
            views.setInt(viewId, "setColorFilter", color)
        }
    }

    /** Renders the same rounded Material ImageVector used by the Compose dashboard. */
    private fun widgetIconBitmap(context: Context, key: String, sizeDp: Int, color: Int): Bitmap? =
        runCatching {
            val vector = ModuleRegistry.iconFor(key)
            val density = context.resources.displayMetrics.density
            val size = (sizeDp * density).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.FILL
            }
            canvas.save()
            canvas.scale(size / vector.viewportWidth, size / vector.viewportHeight)
            drawVectorGroup(canvas, vector.root, paint)
            canvas.restore()
            bitmap
        }.getOrNull()

    private fun drawVectorGroup(canvas: Canvas, group: VectorGroup, paint: Paint) {
        canvas.save()
        canvas.translate(group.translationX, group.translationY)
        canvas.translate(group.pivotX, group.pivotY)
        canvas.rotate(group.rotation)
        canvas.scale(group.scaleX, group.scaleY)
        canvas.translate(-group.pivotX, -group.pivotY)
        group.forEach { node ->
            when (node) {
                is VectorGroup -> drawVectorGroup(canvas, node, paint)
                is VectorPath -> canvas.drawPath(node.pathData.toPath().asAndroidPath(), paint)
            }
        }
        canvas.restore()
    }

    private fun compactPair(used: String?, total: String?, percentage: String?): String {
        if (used == null) return ""
        val usedParts = shortAmount(used)
        val totalParts = total?.let(::shortAmount)
        val value = if (totalParts == null || usedParts.second != totalParts.second) {
            usedParts.first + usedParts.second
        } else {
            "${usedParts.first}/${totalParts.first}${usedParts.second}"
        }
        return listOfNotNull(value, percentage).joinToString(" · ")
    }

    private fun shortAmount(raw: String): Pair<String, String> {
        val trimmed = raw.trim()
        val match = Regex("^([0-9]+(?:\\.[0-9]+)?)(.*)$").find(trimmed) ?: return trimmed to ""
        val number = match.groupValues[1].toDoubleOrNull() ?: return trimmed to ""
        val unit = match.groupValues[2].trim().let { if (it.isBlank()) "" else " $it" }
        val formatted = String.format(Locale.US, if (number >= 100) "%.1f" else "%.1f", number)
            .trimEnd('0').trimEnd('.')
        return formatted to unit
    }

    private fun toggleMode(context: Context, provider: Class<out ModuleWidgetProvider>, widgetId: Int): PendingIntent {
        val intent = Intent(context, provider).apply {
            action = ModuleWidgetProvider.ACTION_TOGGLE_MODE
            putExtra(ModuleWidgetProvider.EXTRA_WIDGET_ID, widgetId)
        }
        return PendingIntent.getBroadcast(
            context,
            widgetId + 100_000,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun visualContent(context: Context, key: String): VisualContent {
        val data = WidgetSnapshotStore.load(context, key)
        if (data.isEmpty() && key != WidgetKeys.ALL_IN_ONE) {
            return VisualContent("No data yet", "Open ExtensionBox to start monitoring", null)
        }
        return when (key) {
            WidgetKeys.BATTERY -> VisualContent(
                value(data, "battery.level") ?: "—",
                listOfNotNull(value(data, "battery.status"), value(data, "battery.temp"))
                    .joinToString(" · ").ifBlank { "Battery" },
                percent(value(data, "battery.level"))
            )
            WidgetKeys.THERMAL -> VisualContent(
                value(data, "thermal.max_temp") ?: value(data, "thermal.battery_temp") ?: "—",
                value(data, "thermal.status") ?: "Temperature",
                percent(value(data, "thermal.max_temp"), 60f)
            )
            WidgetKeys.CPU -> VisualContent(
                value(data, "cpu.usage") ?: "—",
                listOfNotNull(value(data, "cpu.temperature")?.let { "Temp $it" }, value(data, "gpu.load")?.let { "GPU $it" })
                    .joinToString(" · ").ifBlank { "CPU usage" },
                percent(value(data, "cpu.usage"))
            )
            WidgetKeys.RAM -> VisualContent(
                value(data, "ram.percentage") ?: value(data, "ram.used") ?: "—",
                listOfNotNull(value(data, "ram.used"), value(data, "ram.total"))
                    .joinToString(" / ").ifBlank { "Memory used" },
                percent(value(data, "ram.percentage"))
            )
            WidgetKeys.SCREEN_TIME -> VisualContent(
                value(data, "screen_time.total_screen_time") ?: "—",
                value(data, "screen_time.total_unlocks")?.let { "$it unlocks today" }
                    ?: "Screen time today",
                null
            )
            WidgetKeys.SLEEP -> VisualContent(
                value(data, "sleep.deep_percentage") ?: "—",
                value(data, "sleep.deep_time")?.let { "Deep sleep · $it" } ?: "Device sleep",
                percent(value(data, "sleep.deep_percentage"))
            )
            WidgetKeys.NETWORK -> VisualContent(
                value(data, "net.download") ?: "—",
                value(data, "net.upload")?.let { "Upload ↑ $it" } ?: "Download speed",
                null
            )
            WidgetKeys.DATA -> VisualContent(
                value(data, "data.today_total") ?: "—",
                value(data, "data.month_total")?.let { "This month · $it" } ?: "Data used today",
                null
            )
            WidgetKeys.UNLOCK -> VisualContent(
                value(data, "unlock.today") ?: "—",
                value(data, "unlock.yesterday")?.let { "Yesterday · $it" } ?: "Unlocks today",
                null
            )
            WidgetKeys.STORAGE -> VisualContent(
                value(data, "storage.percentage") ?: "—",
                value(data, "storage.free")?.let { "Free · $it" } ?: "Storage used",
                percent(value(data, "storage.percentage"))
            )
            WidgetKeys.CONNECTION -> VisualContent(
                value(data, "conn.type") ?: "—",
                listOfNotNull(value(data, "conn.ssid"), value(data, "conn.carrier"), value(data, "conn.rssi")?.let { "Signal $it" })
                    .joinToString(" · ").ifBlank { "Connection" },
                null
            )
            WidgetKeys.UPTIME -> VisualContent(
                value(data, "uptime.duration") ?: "—",
                value(data, "uptime.boot_time")?.let { "Booted $it" } ?: "Device uptime",
                null
            )
            WidgetKeys.STEPS -> VisualContent(
                value(data, "steps.today") ?: "—",
                stepSecondary(context, data),
                null
            )
            WidgetKeys.SPEEDTEST -> VisualContent(
                value(data, "speedtest.download") ?: "—",
                listOfNotNull(value(data, "speedtest.upload")?.let { "↑ $it" }, value(data, "speedtest.ping")?.let { "Ping $it" })
                    .joinToString(" · ").ifBlank { "Last speed test" },
                null
            )
            WidgetKeys.ALL_IN_ONE -> {
                val battery = WidgetSnapshotStore.load(context, WidgetKeys.BATTERY)
                val connection = WidgetSnapshotStore.load(context, WidgetKeys.CONNECTION)
                val ram = WidgetSnapshotStore.load(context, WidgetKeys.RAM)
                val batteryLevel = value(battery, "battery.level")
                val connectionType = value(connection, "conn.type")
                VisualContent(
                    batteryLevel ?: connectionType ?: value(ram, "ram.percentage") ?: "—",
                    listOfNotNull(
                        compactConnection(connection).ifBlank { null },
                        value(ram, "ram.percentage")?.let { "RAM $it" }
                    ).joinToString(" · ").ifBlank { "Open ExtensionBox to start monitoring" },
                    percent(batteryLevel)
                )
            }
            else -> VisualContent(data.entries.firstOrNull()?.value ?: "—", "ExtensionBox", null)
        }
    }

    private fun percent(raw: String?, scale: Float = 100f): Int? {
        val number = raw?.replace(Regex("[^0-9.+-]"), "")?.toFloatOrNull() ?: return null
        return (number / scale * 100f).toInt().coerceIn(0, 100)
    }

    private data class VisualContent(
        val primary: String,
        val secondary: String,
        val progress: Int?
    )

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

    private fun stepSecondary(context: Context, data: LinkedHashMap<String, String>): String {
        val today = value(data, "steps.today")
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val hasSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null
        val hasPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
        return when {
            !hasSensor -> "Step sensor unavailable"
            !hasPermission -> "Grant activity recognition"
            today == "0" -> "No steps recorded yet"
            else -> value(data, "steps.yesterday")?.let { "Yesterday · $it" } ?: "Steps today"
        }
    }

    private fun value(data: Map<String, String>, key: String): String? = data[key]?.let(::cleanValue)?.takeIf { it.isNotBlank() }

    private fun statusFor(context: Context, key: String): String {
        val updated = if (key == WidgetKeys.ALL_IN_ONE) {
            WidgetKeys.moduleKeys.map { WidgetSnapshotStore.updatedAt(context, it) }.maxOrNull() ?: 0L
        } else WidgetSnapshotStore.updatedAt(context, key)
        if (updated == 0L) return "READY"
        val age = System.currentTimeMillis() - updated
        return when {
            age < 120_000L -> "LIVE"
            age < 45 * 60_000L -> "RECENT"
            else -> "STALE"
        }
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
