package com.extensionbox.app.ui.screens

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.extensionbox.app.ui.components.AppCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

private enum class LogLevel(val label: String) {
    ALL("All"), ERROR("Errors"), WARNING("Warnings")
}

private enum class LogSeverity(val marker: String) {
    VERBOSE("V"), DEBUG("D"), INFO("I"), WARNING("W"), ERROR("E")
}

private fun hasLogLevel(line: String, level: Char): Boolean =
    line.contains(" $level ") || line.contains(" $level/")

private fun severityOf(line: String): LogSeverity = when {
    hasLogLevel(line, 'E') || hasLogLevel(line, 'F') -> LogSeverity.ERROR
    hasLogLevel(line, 'W') -> LogSeverity.WARNING
    hasLogLevel(line, 'I') -> LogSeverity.INFO
    hasLogLevel(line, 'D') -> LogSeverity.DEBUG
    else -> LogSeverity.VERBOSE
}

private data class LogcatResult(
    val lines: List<String>,
    val usingShizuku: Boolean,
    val error: String? = null
)

@Composable
fun LogcatScreen() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf(LogcatResult(emptyList(), false)) }
    var query by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(LogLevel.ALL) }
    var loading by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(true) }
    var followLatest by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    fun refresh() {
        if (loading) return
        loading = true
        copied = false
        scope.launch {
            result = withContext(Dispatchers.IO) { LogcatReader.read(context) }
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    LaunchedEffect(live) {
        while (live) {
            delay(2_000)
            refresh()
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (scrolling, canScrollForward) ->
                if (scrolling) followLatest = !canScrollForward
            }
    }

    val visibleLines = remember(result.lines, query, level) {
        result.lines.filter { line ->
            val matchesQuery = query.isBlank() || line.contains(query, ignoreCase = true)
            val matchesLevel = when (level) {
                LogLevel.ALL -> true
                LogLevel.ERROR -> hasLogLevel(line, 'E') || hasLogLevel(line, 'F')
                LogLevel.WARNING -> hasLogLevel(line, 'W')
            }
            matchesQuery && matchesLevel
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AppCard(containerColor = MaterialTheme.colorScheme.surface) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Logcat Reader", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (result.usingShizuku) "Full device log access via Shizuku" else "App-accessible logs • Shizuku unlocks full device logs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = ::refresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
            }

            if (!result.usingShizuku && LogcatReader.shizukuRunning()) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { LogcatReader.requestShizukuPermission() }) {
                    Text("Grant Shizuku access for full logs")
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            placeholder = { Text("Search tag, package, or message") },
            trailingIcon = if (query.isNotEmpty()) {
                { TextButton(onClick = { query = "" }) { Text("Clear") } }
            } else null
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LogLevel.entries.forEach { option ->
                FilterChip(
                    selected = level == option,
                    onClick = { level = option },
                    label = { Text(option.label) },
                    leadingIcon = if (option == LogLevel.ERROR) {
                        { Icon(Icons.Default.ErrorOutline, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else if (option == LogLevel.WARNING) {
                        { Icon(Icons.Default.WarningAmber, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors()
                )
            }
            FilterChip(
                selected = live,
                onClick = { live = !live },
                label = { Text("Live") }
            )
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(visibleLines.joinToString("\n")))
                    copied = true
                },
                enabled = visibleLines.isNotEmpty()
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = if (copied) "Copied" else "Copy logs")
            }
        }

        result.error?.let { message ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(
                    text = message,
                    modifier = Modifier.padding(14.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        if (visibleLines.isEmpty() && !loading) {
            AppCard(containerColor = MaterialTheme.colorScheme.surface) {
                Text(
                    text = if (result.lines.isEmpty()) "No log lines available. Try Refresh or grant Shizuku access." else "No lines match the current filters.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LaunchedEffect(visibleLines.size, visibleLines.lastOrNull(), followLatest) {
                if (followLatest && visibleLines.isNotEmpty()) {
                    listState.animateScrollToItem(visibleLines.lastIndex)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                state = listState,
                contentPadding = PaddingValues(bottom = 100.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(visibleLines, key = { index, _ -> index }) { _, line ->
                    val severity = severityOf(line)
                    val markerColor = when (severity) {
                        LogSeverity.ERROR -> MaterialTheme.colorScheme.error
                        LogSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
                        LogSeverity.INFO -> MaterialTheme.colorScheme.primary
                        LogSeverity.DEBUG -> MaterialTheme.colorScheme.secondary
                        LogSeverity.VERBOSE -> MaterialTheme.colorScheme.outline
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(4.dp))
                    ) {
                        Text(
                            text = severity.marker,
                            modifier = Modifier
                                .background(markerColor)
                                .padding(horizontal = 7.dp, vertical = 5.dp),
                            color = MaterialTheme.colorScheme.surface,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 14.sp
                        )
                        Text(
                            text = line,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            softWrap = false
                        )
                    }
                }
            }
            if (!followLatest) {
                TextButton(
                    onClick = {
                        followLatest = true
                        scope.launch { listState.animateScrollToItem(visibleLines.lastIndex) }
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Jump to latest")
                }
            }
        }
    }
}

private object LogcatReader {
    private const val SHIZUKU_REQUEST_CODE = 1001

    fun shizukuRunning(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Exception) {
        false
    }

    private fun shizukuGranted(): Boolean = try {
        shizukuRunning() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Exception) {
        false
    }

    fun requestShizukuPermission() {
        try {
            if (shizukuRunning() && !shizukuGranted()) Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
        } catch (_: Exception) {
        }
    }

    fun read(context: Context): LogcatResult {
        val useShizuku = shizukuGranted()
        return try {
            val command = arrayOf("logcat", "-v", "threadtime", "-d", "-t", "500")
            val process = if (useShizuku) {
                Shizuku.newProcess(command, null, null)
            } else {
                Runtime.getRuntime().exec(command)
            }
            val output = process.inputStream.bufferedReader().use { it.readLines() }
            val error = process.errorStream.bufferedReader().use { it.readText().trim() }
            process.waitFor()
            LogcatResult(
                lines = output.takeLast(500),
                usingShizuku = useShizuku,
                error = if (output.isEmpty() && error.isNotBlank()) error else null
            )
        } catch (e: Exception) {
            LogcatResult(emptyList(), useShizuku, e.message ?: "Unable to read logcat")
        }
    }
}
