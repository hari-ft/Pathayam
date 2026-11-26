package com.ftapps.pathayam.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.log.LogLevel
import com.ftapps.pathayam.ui.common.DropdownField
import com.ftapps.pathayam.ui.common.ScreenScaffold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LogEntry(val level: LogLevel?, val text: String)

fun parseLog(lines: List<String>): List<LogEntry> {
    val entries = mutableListOf<LogEntry>()
    lines.forEach { line ->
        val code = line.getOrNull(LEVEL_POSITION)
        val level = LogLevel.entries.firstOrNull { it.code == code && line.length > LEVEL_POSITION + 1 && line[LEVEL_POSITION + 1] == ' ' && line[LEVEL_POSITION - 1] == ' ' }
        if (level != null || entries.isEmpty()) {
            entries += LogEntry(level, line)
        } else {
            val last = entries.removeAt(entries.lastIndex)
            entries += last.copy(text = last.text + "\n" + line)
        }
    }
    return entries
}

private const val LEVEL_POSITION = 31

@Composable
fun LogSortField(newestFirst: Boolean, onSelect: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    DropdownField(
        label = stringResource(R.string.sort_title),
        options = listOf(true, false),
        selected = newestFirst,
        optionLabel = { newest -> stringResource(if (newest) R.string.log_sort_newest else R.string.log_sort_oldest) },
        onSelect = onSelect,
        modifier = modifier,
    )
}

@Composable
fun AppLogScreen(nav: NavHostController) {
    var filter by rememberSaveable { mutableStateOf<LogLevel?>(null) }
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    val entries by produceState(initialValue = emptyList<LogEntry>()) {
        value = withContext(Dispatchers.IO) {
            AppLog.logFiles().flatMap { file -> parseLog(runCatching { file.readLines() }.getOrDefault(emptyList())).asReversed() }
        }
    }
    val filtered = entries.filter { entry -> filter == null || (entry.level != null && entry.level.priority >= filter!!.priority) }
    val shown = if (newestFirst) filtered else filtered.asReversed()
    ScreenScaffold(title = stringResource(R.string.more_app_log), onBack = { nav.popBackStack() }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField(
                        label = stringResource(R.string.settings_log_level),
                        options = listOf<LogLevel?>(null) + LogLevel.entries,
                        selected = filter,
                        optionLabel = { level -> stringResource(level?.labelRes() ?: R.string.filter_all) },
                        onSelect = { filter = it },
                        modifier = Modifier.weight(1f),
                    )
                    LogSortField(newestFirst = newestFirst, onSelect = { newestFirst = it }, modifier = Modifier.weight(1f))
                }
            }
            if (shown.isEmpty()) item { Text(stringResource(R.string.app_log_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(shown) { entry ->
                Text(
                    entry.text,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = when (entry.level) {
                        LogLevel.ERROR -> MaterialTheme.colorScheme.error
                        LogLevel.WARNING -> MaterialTheme.colorScheme.tertiary
                        LogLevel.DEBUG -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
    }
}
