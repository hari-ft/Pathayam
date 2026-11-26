package com.ftapps.pathayam.ui.backup

import com.ftapps.pathayam.ui.common.DropdownField
import com.ftapps.pathayam.domain.backup.BackupSchedule
import com.ftapps.pathayam.data.onedrive.MicrosoftAccountKind
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.backup.OneDriveBackup
import com.ftapps.pathayam.data.backup.SafetyBackup
import com.ftapps.pathayam.domain.backup.BackupFormat
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.LabeledValue
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.appViewModel
import com.ftapps.pathayam.ui.items.SwitchRow
import com.ftapps.pathayam.util.Formats
import java.time.Instant

@Composable
fun BackupScreen(nav: NavHostController, session: SessionState.Ready) {
    val snackbar = remember { SnackbarHostState() }
    ScreenScaffold(
        title = stringResource(R.string.backup_title),
        onBack = { nav.popBackStack() },
        snackbarHostState = snackbar,
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HeroCard()
            if (session.isOwner) {
                OwnerContent(session, snackbar)
            } else {
                OwnerOnlyCard()
            }
        }
    }
}

@Composable
private fun OwnerContent(session: SessionState.Ready, snackbar: SnackbarHostState) {
    val viewModel = appViewModel(key = "backup_${session.hid}") { BackupViewModel(it, session.hid, session.isOwner) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val needsReconnect by viewModel.needsReconnect.collectAsStateWithLifecycle()
    val everyDays by viewModel.backupEveryDays.collectAsStateWithLifecycle()
    val backupHour by viewModel.backupHour.collectAsStateWithLifecycle()
    val keepDays by viewModel.backupKeepDays.collectAsStateWithLifecycle()
    val safetyKeep by viewModel.safetyKeep.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.backup_share_chooser)
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is BackupEvent.Message -> snackbar.showSnackbar(context.getString(event.text))
                is BackupEvent.Share -> {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType(ZIP_TYPE)
                        .putExtra(Intent.EXTRA_STREAM, event.uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    try {
                        context.startActivity(Intent.createChooser(send, shareTitle))
                    } catch (exception: ActivityNotFoundException) {
                        snackbar.showSnackbar(context.getString(R.string.backup_error_no_app))
                    }
                }
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ZIP_TYPE)) { uri ->
        if (uri != null) viewModel.saveTo(uri)
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.openFile(uri)
    }

    OneDriveCard(
        state = state,
        needsReconnect = needsReconnect,
        schedule = AutoBackupSettings(everyDays, backupHour, keepDays),
        onConnect = { kind -> context.findActivity()?.let { viewModel.connect(it, kind) } },
        onDisconnect = { confirmDisconnect = true },
        onBackupNow = viewModel::backupNow,
        onEveryDaysChange = viewModel::setBackupEveryDays,
        onHourChange = viewModel::setBackupHour,
        onKeepDaysChange = viewModel::setBackupKeepDays,
        onRefresh = viewModel::refresh,
        onRestore = viewModel::openOneDrive,
    )
    LocalCard(
        busy = state.busy,
        onSave = { saveLauncher.launch(BackupFormat.fileName(session.household.name, Instant.now())) },
        onShare = viewModel::share,
        onRestore = { openLauncher.launch(arrayOf(ZIP_TYPE, "application/octet-stream", "application/x-zip-compressed")) },
    )
    SafetyCard(
        backups = state.safetyBackups,
        safetyKeep = safetyKeep,
        onSafetyKeepChange = viewModel::setSafetyKeep,
        busy = state.busy,
        onRestore = viewModel::openSafety,
    )
    SafetyNote()

    if (confirmDisconnect) {
        ConfirmDialog(
            title = stringResource(R.string.backup_disconnect_confirm_title),
            message = stringResource(R.string.backup_disconnect_confirm_body),
            confirmLabel = stringResource(R.string.backup_disconnect),
            onConfirm = {
                confirmDisconnect = false
                viewModel.disconnect()
            },
            onDismiss = { confirmDisconnect = false },
            destructive = true,
        )
    }
    state.pending?.let { pending ->
        RestoreConfirmDialog(
            pending = pending,
            onConfirm = { viewModel.confirmRestore(session.actor) },
            onDismiss = viewModel::dismissPending,
        )
    }
    when (val restore = state.restore) {
        RestoreStatus.Idle -> Unit
        is RestoreStatus.Running -> RestoreProgressDialog(restore.progress)
        RestoreStatus.Done -> ResultDialog(
            success = true,
            title = stringResource(R.string.backup_restore_done_title),
            body = stringResource(R.string.backup_restore_done_body),
            onDismiss = viewModel::clearRestoreStatus,
        )
        is RestoreStatus.Failed -> {
            val safety = restore.safety
            val canRestoreSafety = restore.dataChanged && safety != null && state.safetyBackups.isNotEmpty()
            val note = when {
                safety == null || !restore.dataChanged -> stringResource(R.string.backup_restore_failed_unchanged)
                safety.oneDriveFolder != null ->
                    stringResource(R.string.backup_restore_failed_safety_onedrive, safety.oneDriveFolder, safety.fileName)
                else -> stringResource(R.string.backup_restore_failed_safety_phone, safety.fileName)
            }
            ResultDialog(
                success = false,
                title = stringResource(R.string.backup_restore_failed_title),
                body = stringResource(R.string.backup_restore_failed_body, stringResource(restore.message), note),
                onDismiss = viewModel::clearRestoreStatus,
                extraAction = if (canRestoreSafety) {
                    { TextButton(onClick = viewModel::restoreLatestSafety) { Text(stringResource(R.string.backup_restore_safety_action)) } }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun HeroCard() {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(listOf(scheme.primary, scheme.tertiary)),
                RoundedCornerShape(24.dp),
            )
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.2f), modifier = Modifier.size(56.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_archive), contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(30.dp))
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.backup_hero_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimary,
                )
                Text(
                    stringResource(R.string.backup_hero_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimary.copy(alpha = 0.9f),
                )
            }
        }
    }
}

@Composable
private fun OwnerOnlyCard() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(R.string.backup_owner_only_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    stringResource(R.string.backup_owner_only_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun CardHeader(icon: Painter, title: String, subtitle: String, accent: Color, onAccent: Color, trailing: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(14.dp), color = accent, modifier = Modifier.size(44.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = onAccent, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
private fun StatusPill(text: String, container: Color, content: Color) {
    Surface(shape = RoundedCornerShape(50), color = container) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = content,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun OneDriveCard(
    state: BackupUiState,
    needsReconnect: Boolean,
    schedule: AutoBackupSettings,
    onConnect: (MicrosoftAccountKind) -> Unit,
    onDisconnect: () -> Unit,
    onBackupNow: () -> Unit,
    onEveryDaysChange: (Int) -> Unit,
    onHourChange: (Int) -> Unit,
    onKeepDaysChange: (Int) -> Unit,
    onRefresh: () -> Unit,
    onRestore: (OneDriveBackup) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val connected = state.connected == true
    val idle = state.busy == null
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardHeader(
                icon = painterResource(R.drawable.ic_upload),
                title = stringResource(R.string.backup_onedrive_title),
                subtitle = stringResource(R.string.backup_onedrive_body),
                accent = scheme.primaryContainer,
                onAccent = scheme.onPrimaryContainer,
            ) {
                when (state.connected) {
                    null -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    true -> StatusPill(stringResource(R.string.backup_status_connected), scheme.primary, scheme.onPrimary)
                    false -> StatusPill(stringResource(R.string.backup_status_not_connected), scheme.surfaceVariant, scheme.onSurfaceVariant)
                }
            }
            if (needsReconnect) {
                ReconnectBanner(enabled = idle, onReconnect = { onConnect(MicrosoftAccountKind.ANY) })
            }
            if (state.connected == false && !needsReconnect) {
                Text(stringResource(R.string.backup_connect_note), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                Button(onClick = { onConnect(MicrosoftAccountKind.PERSONAL) }, enabled = idle, modifier = Modifier.fillMaxWidth()) {
                    BusyOr(state.busy == BackupBusy.CONNECTING) { Text(stringResource(R.string.backup_connect_personal)) }
                }
                OutlinedButton(onClick = { onConnect(MicrosoftAccountKind.WORK) }, enabled = idle, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.backup_connect_work))
                }
                Text(stringResource(R.string.backup_connect_work_note), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            if (connected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_history), contentDescription = null, tint = scheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        state.lastBackup?.let { stringResource(R.string.backup_last, Formats.dateTime(it)) }
                            ?: stringResource(R.string.backup_last_never),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Button(onClick = onBackupNow, enabled = idle, modifier = Modifier.fillMaxWidth()) {
                    BusyOr(state.busy == BackupBusy.BACKING_UP) {
                        Icon(painterResource(R.drawable.ic_upload), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_now))
                    }
                }
                Text(stringResource(R.string.backup_auto_title), style = MaterialTheme.typography.titleSmall, color = scheme.primary)
                DropdownField(
                    label = stringResource(R.string.backup_how_often),
                    options = BackupSchedule.EVERY_DAYS_OPTIONS,
                    selected = schedule.everyDays,
                    optionLabel = { everyDaysLabel(it) },
                    onSelect = onEveryDaysChange,
                    enabled = idle,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DropdownField(
                        label = stringResource(R.string.backup_time),
                        options = BackupSchedule.HOUR_OPTIONS,
                        selected = schedule.hour,
                        optionLabel = { hourLabel(it) },
                        onSelect = onHourChange,
                        enabled = idle && schedule.everyDays > BackupSchedule.OFF,
                        modifier = Modifier.weight(1f),
                    )
                    DropdownField(
                        label = stringResource(R.string.backup_keep_for),
                        options = BackupSchedule.KEEP_DAYS_OPTIONS,
                        selected = schedule.keepDays,
                        optionLabel = { keepDaysLabel(it) },
                        onSelect = onKeepDaysChange,
                        enabled = idle,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    if (schedule.everyDays > BackupSchedule.OFF) stringResource(R.string.backup_auto_note) else stringResource(R.string.backup_auto_off_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.backup_list_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onRefresh, enabled = idle && !state.filesLoading) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.backup_refresh))
                    }
                }
                when {
                    state.filesLoading && state.files.isEmpty() -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp))
                    }
                    state.files.isEmpty() && state.filesLoaded -> Text(
                        stringResource(R.string.backup_list_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.files.forEach { backup ->
                            BackupRow(backup = backup, enabled = idle, opening = state.busy == BackupBusy.OPENING, onRestore = { onRestore(backup) })
                        }
                    }
                }
                TextButton(onClick = onDisconnect, enabled = idle, colors = ButtonDefaults.textButtonColors(contentColor = scheme.error)) {
                    Text(stringResource(R.string.backup_disconnect))
                }
            }
        }
    }
}

@Composable
private fun ReconnectBanner(enabled: Boolean, onReconnect: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_cloud_off), contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.backup_reconnect_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                stringResource(R.string.backup_reconnect_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Button(
                onClick = onReconnect,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(stringResource(R.string.backup_reconnect)) }
        }
    }
}

@Composable
private fun BackupRow(backup: OneDriveBackup, enabled: Boolean, opening: Boolean, onRestore: () -> Unit) {
    val context = LocalContext.current
    BackupFileRow(
        createdAt = backup.createdAt,
        size = Formatter.formatShortFileSize(context, backup.file.size),
        enabled = enabled && !opening,
        onRestore = onRestore,
    )
}

@Composable
private fun BackupFileRow(createdAt: Instant, size: String, enabled: Boolean, onRestore: () -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_archive), contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(Formats.dateTime(createdAt), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(
                    size,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(onClick = onRestore, enabled = enabled) {
                Text(stringResource(R.string.backup_restore))
            }
        }
    }
}

@Composable
private fun LocalCard(busy: BackupBusy?, onSave: () -> Unit, onShare: () -> Unit, onRestore: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val idle = busy == null
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardHeader(
                icon = painterResource(R.drawable.ic_download),
                title = stringResource(R.string.backup_local_title),
                subtitle = stringResource(R.string.backup_local_body),
                accent = scheme.tertiaryContainer,
                onAccent = scheme.onTertiaryContainer,
            )
            if (busy == BackupBusy.PREPARING || busy == BackupBusy.OPENING) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    stringResource(if (busy == BackupBusy.PREPARING) R.string.backup_preparing else R.string.backup_opening),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(onClick = onSave, enabled = idle, modifier = Modifier.weight(1f)) {
                    Icon(painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.backup_save_file))
                }
                FilledTonalButton(onClick = onShare, enabled = idle, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.backup_share_file))
                }
            }
            OutlinedButton(onClick = onRestore, enabled = idle, modifier = Modifier.fillMaxWidth()) {
                Icon(painterResource(R.drawable.ic_upload), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.backup_restore_file))
            }
        }
    }
}

@Composable
private fun SafetyNote() {
    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp).padding(top = 2.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.backup_privacy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun BusyOr(busy: Boolean, content: @Composable () -> Unit) {
    if (busy) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
    } else {
        content()
    }
}

@Composable
private fun RestoreConfirmDialog(pending: PendingRestore, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val manifest = pending.archive.manifest
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.backup_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        LabeledValue(stringResource(R.string.backup_info_household), manifest.householdName)
                        LabeledValue(stringResource(R.string.backup_info_date), Formats.dateTime(manifest.createdAt))
                        LabeledValue(
                            stringResource(R.string.backup_info_items),
                            pluralStringResource(R.plurals.backup_item_count, manifest.itemCount, manifest.itemCount),
                        )
                        LabeledValue(
                            stringResource(R.string.backup_info_source),
                            stringResource(
                                when (pending.source) {
                                    RestoreSource.ONEDRIVE -> R.string.backup_source_onedrive
                                    RestoreSource.FILE -> R.string.backup_source_file
                                    RestoreSource.SAFETY -> R.string.backup_source_safety
                                },
                            ),
                        )
                    }
                }
                Text(stringResource(R.string.backup_confirm_body), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.backup_confirm_action), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun RestoreProgressDialog(progress: Float) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.backup_restoring_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.backup_restoring_body), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {},
    )
}

@Composable
private fun ResultDialog(
    success: Boolean,
    title: String,
    body: String,
    onDismiss: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                if (success) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_ok)) } },
        dismissButton = extraAction,
    )
}

@Composable
private fun SafetyCard(
    backups: List<SafetyBackup>,
    safetyKeep: Int,
    onSafetyKeepChange: (Int) -> Unit,
    busy: BackupBusy?,
    onRestore: (SafetyBackup) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardHeader(
                icon = painterResource(R.drawable.ic_history),
                title = stringResource(R.string.backup_safety_title),
                subtitle = stringResource(R.string.backup_safety_body),
                accent = scheme.secondaryContainer,
                onAccent = scheme.onSecondaryContainer,
            )
            DropdownField(
                label = stringResource(R.string.backup_safety_keep),
                options = BackupSchedule.SAFETY_KEEP_OPTIONS,
                selected = safetyKeep,
                optionLabel = { pluralStringResource(R.plurals.backup_safety_keep_value, it, it) },
                onSelect = onSafetyKeepChange,
                enabled = busy == null,
            )
            if (backups.isEmpty()) {
                Text(stringResource(R.string.backup_safety_empty), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            } else {
                backups.forEach { backup ->
                    BackupFileRow(
                        createdAt = backup.createdAt,
                        size = Formatter.formatShortFileSize(context, backup.size),
                        enabled = busy == null,
                        onRestore = { onRestore(backup) },
                    )
                }
            }
        }
    }
}

private const val ZIP_TYPE = "application/zip"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private data class AutoBackupSettings(val everyDays: Int, val hour: Int, val keepDays: Int)

@Composable
private fun everyDaysLabel(days: Int): String = when (days) {
    BackupSchedule.OFF -> stringResource(R.string.backup_every_off)
    1 -> stringResource(R.string.backup_every_day)
    7 -> stringResource(R.string.backup_every_week)
    30 -> stringResource(R.string.backup_every_month)
    else -> pluralStringResource(R.plurals.backup_every_days, days, days)
}

@Composable
private fun keepDaysLabel(days: Int): String = when (days) {
    BackupSchedule.FOREVER -> stringResource(R.string.backup_keep_forever)
    7 -> stringResource(R.string.backup_keep_week)
    14 -> stringResource(R.string.backup_keep_two_weeks)
    30 -> stringResource(R.string.backup_keep_month)
    90 -> stringResource(R.string.backup_keep_three_months)
    180 -> stringResource(R.string.backup_keep_six_months)
    365 -> stringResource(R.string.backup_keep_year)
    else -> pluralStringResource(R.plurals.log_retention_days, days, days)
}

@Composable
private fun hourLabel(hour: Int): String {
    val context = LocalContext.current
    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a"
    return java.time.LocalTime.of(hour, 0).format(java.time.format.DateTimeFormatter.ofPattern(pattern, java.util.Locale.getDefault()))
}
