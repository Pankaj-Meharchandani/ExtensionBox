package com.extensionbox.app.widgets

import android.content.Context

/** Per-widget configuration for the customizable All-in-One launcher widget. */
object WidgetConfigStore {
    const val BATTERY = "battery"
    const val CONNECTION = "connection"
    const val RAM = "ram"
    const val STORAGE = "storage"
    const val NETWORK = "network"
    const val STEPS = "steps"
    const val CPU = "cpu"
    const val DATA = "data"

    val metricOrder = listOf(BATTERY, CONNECTION, RAM, STORAGE, NETWORK, STEPS, CPU, DATA)
    val metricLabels = mapOf(
        BATTERY to "Battery",
        CONNECTION to "Connection",
        RAM to "Memory",
        STORAGE to "Storage",
        NETWORK to "Network speed",
        STEPS to "Steps",
        CPU to "CPU",
        DATA to "Data usage"
    )

    private const val PREFS = "extension_box_widget_config"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun metrics(context: Context, widgetId: Int): Set<String> = prefs(context)
        .getString("metrics_$widgetId", null)
        ?.split(',')
        ?.filter { it in metricOrder }
        ?.toSet()
        ?.takeIf { it.isNotEmpty() }
        ?: setOf(BATTERY, CONNECTION, RAM, STORAGE, NETWORK, STEPS)

    fun style(context: Context, widgetId: Int): String =
        prefs(context).getString("style_$widgetId", "semi") ?: "semi"

    fun save(context: Context, widgetId: Int, metrics: Set<String>, style: String) {
        prefs(context).edit()
            .putString("metrics_$widgetId", metricOrder.filter { it in metrics }.joinToString(","))
            .putString("style_$widgetId", style)
            .apply()
    }

    fun remove(context: Context, widgetId: Int) {
        prefs(context).edit()
            .remove("metrics_$widgetId")
            .remove("style_$widgetId")
            .apply()
    }
}
