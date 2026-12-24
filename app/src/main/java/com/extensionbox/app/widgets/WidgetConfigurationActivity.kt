package com.extensionbox.app.widgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.extensionbox.app.ui.theme.ExtensionBoxTheme

/** Optional setup screen shown by the launcher when adding an All-in-One widget. */
@OptIn(ExperimentalMaterial3Api::class)
class WidgetConfigurationActivity : ComponentActivity() {
    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        setResult(Activity.RESULT_CANCELED)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        setContent {
            ExtensionBoxTheme {
                var selected by remember { mutableStateOf(WidgetConfigStore.metrics(this@WidgetConfigurationActivity, widgetId)) }
                var style by remember { mutableStateOf(WidgetConfigStore.style(this@WidgetConfigurationActivity, widgetId)) }

                Scaffold(
                    topBar = { TopAppBar(title = { Text("Customize All-in-One") }) }
                ) { padding ->
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Spacer(Modifier.height(8.dp))
                            Text("Choose what you want to see", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "The default selection is ready to use. You can change it any time by reconfiguring the widget.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        items(WidgetConfigStore.metricOrder) { metric ->
                            val checked = metric in selected
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        WidgetConfigStore.metricLabels.getValue(metric),
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    FilterChip(
                                        selected = checked,
                                        onClick = {
                                            selected = if (checked) selected - metric else selected + metric
                                        },
                                        label = { Text(if (checked) "Shown" else "Hidden") },
                                        leadingIcon = if (checked) {
                                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                        } else null
                                    )
                                }
                            }
                        }
                        item {
                            Spacer(Modifier.height(8.dp))
                            Text("Background", style = MaterialTheme.typography.titleMedium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("semi" to "Semi", "solid" to "Solid", "clear" to "Clear").forEach { (value, label) ->
                                    FilterChip(
                                        selected = style == value,
                                        onClick = { style = value },
                                        label = { Text(label) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = selected.isNotEmpty(),
                                onClick = { saveAndFinish(selected, style) }
                            ) { Text("Add widget") }
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { saveAndFinish(WidgetConfigStore.metrics(this@WidgetConfigurationActivity, widgetId), WidgetConfigStore.style(this@WidgetConfigurationActivity, widgetId)) }
                            ) { Text("Use defaults") }
                            Spacer(Modifier.height(20.dp))
                        }
                    }
                }
            }
        }
    }

    private fun saveAndFinish(metrics: Set<String>, style: String) {
        WidgetConfigStore.save(this, widgetId, metrics, style)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(Activity.RESULT_OK, result)
        sendBroadcast(Intent(this, AllInOneWidgetProvider::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(widgetId))
        })
        finish()
    }
}
