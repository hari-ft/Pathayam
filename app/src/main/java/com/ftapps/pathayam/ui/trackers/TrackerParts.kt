package com.ftapps.pathayam.ui.trackers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ftapps.pathayam.R
import com.ftapps.pathayam.domain.reminders.DueStatus
import com.ftapps.pathayam.ui.theme.ChartCoral
import com.ftapps.pathayam.ui.theme.ChartEmerald
import com.ftapps.pathayam.ui.theme.ChartSaffron
import com.ftapps.pathayam.util.Formats
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

enum class TrackerTone { OK, SOON, DUE, OVERDUE, NEUTRAL }

fun DueStatus.Level.tone(): TrackerTone = when (this) {
    DueStatus.Level.OK -> TrackerTone.OK
    DueStatus.Level.SOON -> TrackerTone.SOON
    DueStatus.Level.DUE -> TrackerTone.DUE
    DueStatus.Level.OVERDUE -> TrackerTone.OVERDUE
}

fun TrackerTone.rank(): Int = when (this) {
    TrackerTone.OVERDUE -> 0
    TrackerTone.DUE -> 1
    TrackerTone.SOON -> 2
    TrackerTone.OK -> 3
    TrackerTone.NEUTRAL -> 4
}

fun TrackerTone.needsAttention(): Boolean = this == TrackerTone.OVERDUE || this == TrackerTone.DUE || this == TrackerTone.SOON

@Composable
fun TrackerTone.color(): Color = when (this) {
    TrackerTone.OK -> ChartEmerald
    TrackerTone.SOON -> ChartSaffron
    TrackerTone.DUE -> ChartCoral
    TrackerTone.OVERDUE -> MaterialTheme.colorScheme.error
    TrackerTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
fun TrackerTone.label(): String = when (this) {
    TrackerTone.OK -> stringResource(R.string.trackers_status_ok)
    TrackerTone.SOON -> stringResource(R.string.trackers_status_soon)
    TrackerTone.DUE -> stringResource(R.string.trackers_status_due)
    TrackerTone.OVERDUE -> stringResource(R.string.trackers_status_overdue)
    TrackerTone.NEUTRAL -> stringResource(R.string.trackers_status_returned)
}

@Composable
fun StatusPill(text: String, tone: TrackerTone, modifier: Modifier = Modifier) {
    val color = tone.color()
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun ToneBadge(icon: ImageVector, tone: TrackerTone) {
    val color = tone.color()
    Surface(shape = RoundedCornerShape(16.dp), color = color.copy(alpha = 0.18f), modifier = Modifier.size(48.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
fun relativeDays(today: LocalDate, date: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when {
        days == 0L -> stringResource(R.string.trackers_today)
        days == 1L -> stringResource(R.string.trackers_in_one_day)
        days == -1L -> stringResource(R.string.trackers_one_day_ago)
        days > 1L -> stringResource(R.string.trackers_in_days, days.toInt())
        else -> stringResource(R.string.trackers_days_ago, (-days).toInt())
    }
}

fun LocalDate.toPickerMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun Long.fromPickerMillis(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackerDatePicker(initial: LocalDate?, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = (initial ?: LocalDate.now()).toPickerMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onPick(it.fromPickerMillis()) }
                    onDismiss()
                },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        DatePicker(state = state)
    }
}

@Composable
fun DateField(label: String, date: LocalDate?, onChange: (LocalDate?) -> Unit, clearable: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    OutlinedCard(onClick = { open = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_calendar), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    date?.let(Formats::date) ?: stringResource(R.string.trackers_no_date),
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (date == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
            if (clearable && date != null) {
                IconButton(onClick = { onChange(null) }) {
                    Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.trackers_clear_date))
                }
            } else {
                Spacer(Modifier.size(12.dp))
            }
        }
    }
    if (open) TrackerDatePicker(date, onPick = { onChange(it) }, onDismiss = { open = false })
}
