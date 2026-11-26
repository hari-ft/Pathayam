package com.ftapps.pathayam.ui.settings

import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.MediaStore
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.getSystemService
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.AppStartup
import com.ftapps.pathayam.R
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.trackers.StatusPill
import com.ftapps.pathayam.ui.trackers.ToneBadge
import com.ftapps.pathayam.ui.trackers.TrackerTone
import com.ftapps.pathayam.work.TrackerNotifier

private enum class AccessTone { OK, INFO, MISSING }

private fun AccessTone.trackerTone(): TrackerTone = when (this) {
    AccessTone.OK -> TrackerTone.OK
    AccessTone.INFO -> TrackerTone.SOON
    AccessTone.MISSING -> TrackerTone.OVERDUE
}

private class AccessAction(val label: String, val run: () -> Unit)

private class AccessEntry(
    val key: String,
    val icon: Painter,
    val name: String,
    val reason: String,
    val status: String,
    val tone: AccessTone,
    val note: String? = null,
    val action: AccessAction? = null,
)

private enum class FingerprintState { READY, NOT_ENROLLED, UNAVAILABLE }

private class SystemSnapshot(
    val notificationsAllowed: Boolean,
    val blockedChannels: Set<String>,
    val fingerprint: FingerprintState,
    val cameraAppPresent: Boolean,
    val speechAvailable: Boolean,
    val batteryUnrestricted: Boolean,
)

private class ChannelInfo(val id: String, val name: Int, val reason: Int, val essential: Boolean)

private val channels = listOf(
    ChannelInfo(AppStartup.CHANNEL_REMINDERS, R.string.perm_channel_reminders_name, R.string.perm_channel_reminders_reason, true),
    ChannelInfo(AppStartup.CHANNEL_BUDGET, R.string.perm_channel_budget_name, R.string.perm_channel_budget_reason, true),
    ChannelInfo(AppStartup.CHANNEL_BACKUP, R.string.perm_channel_backup_name, R.string.perm_channel_backup_reason, false),
)

private const val LOCK_AUTHENTICATORS =
    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

@Composable
fun PermissionsScreen(nav: NavHostController) {
    val context = LocalContext.current
    val container = appContainer()
    val lockEnabled by container.prefs.biometricEnabled.collectAsStateWithLifecycle(initialValue = false)
    val notifications = rememberNotificationAccess()
    var refreshes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refreshes++
        onPauseOrDispose { }
    }
    val snapshot = remember(refreshes, notifications.allowed) { readSnapshot(context) }

    val entries = buildEntries(context, snapshot, notifications, lockEnabled)
    val missing = entries.count { it.tone == AccessTone.MISSING }
    val info = entries.count { it.tone == AccessTone.INFO }

    ScreenScaffold(title = stringResource(R.string.perm_title), onBack = { nav.popBackStack() }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SummaryCard(missing, info)
            entries.forEach { AccessCard(it) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Text(
                    stringResource(R.string.perm_never_asks),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun buildEntries(
    context: Context,
    snapshot: SystemSnapshot,
    notifications: NotificationAccess,
    lockEnabled: Boolean,
): List<AccessEntry> {
    val oldAndroid = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    val notificationIcon = rememberVectorPainter(Icons.Default.Notifications)
    val list = mutableListOf<AccessEntry>()

    list += AccessEntry(
        key = "notifications",
        icon = notificationIcon,
        name = stringResource(R.string.perm_notifications_name),
        reason = stringResource(R.string.perm_notifications_reason),
        status = when {
            snapshot.notificationsAllowed -> stringResource(R.string.perm_status_allowed)
            oldAndroid -> stringResource(R.string.perm_status_turned_off)
            else -> stringResource(R.string.perm_status_not_allowed)
        },
        tone = if (snapshot.notificationsAllowed) AccessTone.OK else AccessTone.MISSING,
        note = if (oldAndroid) stringResource(R.string.perm_notifications_old_android) else null,
        action = if (snapshot.notificationsAllowed) {
            null
        } else {
            AccessAction(
                stringResource(if (oldAndroid) R.string.perm_action_open_settings else R.string.perm_action_allow),
                notifications.request,
            )
        },
    )

    val unblock = stringResource(R.string.perm_action_unblock)
    val statusOn = stringResource(R.string.perm_status_on)
    val statusBlocked = stringResource(R.string.perm_status_blocked)
    val statusWaiting = stringResource(R.string.perm_status_waiting)
    channels.forEach { channel ->
        val blocked = channel.id in snapshot.blockedChannels
        list += AccessEntry(
            key = "channel_${channel.id}",
            icon = notificationIcon,
            name = stringResource(channel.name),
            reason = stringResource(channel.reason),
            status = when {
                blocked -> statusBlocked
                snapshot.notificationsAllowed -> statusOn
                else -> statusWaiting
            },
            tone = when {
                blocked && channel.essential -> AccessTone.MISSING
                blocked -> AccessTone.INFO
                snapshot.notificationsAllowed -> AccessTone.OK
                else -> AccessTone.INFO
            },
            action = if (blocked && snapshot.notificationsAllowed) AccessAction(unblock) { openChannelSettings(context, channel.id) } else null,
        )
    }

    val fingerprintMissing = snapshot.fingerprint != FingerprintState.READY
    list += AccessEntry(
        key = "fingerprint",
        icon = rememberVectorPainter(Icons.Default.Lock),
        name = stringResource(R.string.perm_fingerprint_name),
        reason = stringResource(R.string.perm_fingerprint_reason),
        status = stringResource(
            when (snapshot.fingerprint) {
                FingerprintState.READY -> R.string.perm_status_ready
                FingerprintState.NOT_ENROLLED -> R.string.perm_status_not_set_up
                FingerprintState.UNAVAILABLE -> R.string.perm_status_not_available
            },
        ),
        tone = when {
            !fingerprintMissing -> AccessTone.OK
            lockEnabled -> AccessTone.MISSING
            else -> AccessTone.INFO
        },
        note = if (fingerprintMissing && lockEnabled) stringResource(R.string.perm_fingerprint_lock_on) else null,
        action = if (snapshot.fingerprint == FingerprintState.NOT_ENROLLED) {
            AccessAction(stringResource(R.string.perm_action_set_up)) { openBiometricEnrol(context) }
        } else {
            null
        },
    )

    list += AccessEntry(
        key = "camera",
        icon = painterResource(R.drawable.ic_camera),
        name = stringResource(R.string.perm_camera_name),
        reason = stringResource(R.string.perm_camera_reason),
        status = stringResource(if (snapshot.cameraAppPresent) R.string.perm_status_no_permission else R.string.perm_status_no_camera_app),
        tone = if (snapshot.cameraAppPresent) AccessTone.OK else AccessTone.INFO,
    )

    list += AccessEntry(
        key = "photos",
        icon = rememberVectorPainter(Icons.Default.AccountBox),
        name = stringResource(R.string.perm_photos_name),
        reason = stringResource(R.string.perm_photos_reason),
        status = stringResource(R.string.perm_status_no_permission),
        tone = AccessTone.OK,
    )

    list += AccessEntry(
        key = "voice",
        icon = painterResource(R.drawable.ic_mic),
        name = stringResource(R.string.perm_voice_name),
        reason = stringResource(R.string.perm_voice_reason),
        status = stringResource(if (snapshot.speechAvailable) R.string.perm_status_available else R.string.perm_status_not_available),
        tone = if (snapshot.speechAvailable) AccessTone.OK else AccessTone.INFO,
    )

    list += AccessEntry(
        key = "internet",
        icon = rememberVectorPainter(Icons.Default.Refresh),
        name = stringResource(R.string.perm_internet_name),
        reason = stringResource(R.string.perm_internet_reason),
        status = stringResource(R.string.perm_status_always),
        tone = AccessTone.OK,
    )

    list += AccessEntry(
        key = "background",
        icon = rememberVectorPainter(Icons.Default.Build),
        name = stringResource(R.string.perm_background_name),
        reason = stringResource(R.string.perm_background_reason),
        status = stringResource(R.string.perm_status_always),
        tone = AccessTone.OK,
    )

    list += AccessEntry(
        key = "battery",
        icon = painterResource(R.drawable.ic_bolt),
        name = stringResource(R.string.perm_battery_name),
        reason = stringResource(R.string.perm_battery_reason),
        status = stringResource(if (snapshot.batteryUnrestricted) R.string.perm_status_unrestricted else R.string.perm_status_optimised),
        tone = if (snapshot.batteryUnrestricted) AccessTone.OK else AccessTone.INFO,
        action = if (snapshot.batteryUnrestricted) {
            null
        } else {
            AccessAction(stringResource(R.string.perm_action_open_settings)) { openBatterySettings(context) }
        },
    )

    return list
}

@Composable
private fun SummaryCard(missing: Int, info: Int) {
    val tone = if (missing == 0) TrackerTone.OK else TrackerTone.OVERDUE
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ToneBadge(if (missing == 0) Icons.Default.CheckCircle else Icons.Default.Warning, tone)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (missing == 0) stringResource(R.string.perm_summary_all_set) else pluralStringResource(R.plurals.perm_summary_attention, missing, missing),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(if (missing == 0) R.string.perm_summary_all_set_body else R.string.perm_summary_attention_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (info > 0) {
                    Text(
                        pluralStringResource(R.plurals.perm_summary_info, info, info),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccessCard(entry: AccessEntry) {
    val tone = entry.tone.trackerTone()
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(entry.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(24.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(entry.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                entry.note?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StatusPill(entry.status, tone)
                    entry.action?.let { action ->
                        FilledTonalButton(onClick = action.run) { Text(action.label) }
                    }
                }
            }
        }
    }
}

private fun readSnapshot(context: Context): SystemSnapshot {
    val manager = NotificationManagerCompat.from(context)
    val blocked = channels
        .filter { manager.getNotificationChannel(it.id)?.importance == NotificationManager.IMPORTANCE_NONE }
        .map { it.id }
        .toSet()
    val fingerprint = when (BiometricManager.from(context).canAuthenticate(LOCK_AUTHENTICATORS)) {
        BiometricManager.BIOMETRIC_SUCCESS -> FingerprintState.READY
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> FingerprintState.NOT_ENROLLED
        else -> FingerprintState.UNAVAILABLE
    }
    val cameraApp = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) &&
        Intent(MediaStore.ACTION_IMAGE_CAPTURE).resolveActivity(context.packageManager) != null
    val power = context.getSystemService<PowerManager>()
    return SystemSnapshot(
        notificationsAllowed = TrackerNotifier(context).canNotify(),
        blockedChannels = blocked,
        fingerprint = fingerprint,
        cameraAppPresent = cameraApp,
        speechAvailable = SpeechRecognizer.isRecognitionAvailable(context),
        batteryUnrestricted = power?.isIgnoringBatteryOptimizations(context.packageName) ?: true,
    )
}

private fun appDetailsIntent(context: Context): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

private fun openChannelSettings(context: Context, channelId: String) {
    val channel = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
    val app = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    startFirst(context, listOf(channel, app, appDetailsIntent(context)))
}

private fun openBiometricEnrol(context: Context) {
    val intents = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            add(
                Intent(Settings.ACTION_BIOMETRIC_ENROLL)
                    .putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, BiometricManager.Authenticators.BIOMETRIC_WEAK),
            )
        }
        add(Intent(Settings.ACTION_SECURITY_SETTINGS))
        add(Intent(Settings.ACTION_SETTINGS))
    }
    startFirst(context, intents)
}

private fun openBatterySettings(context: Context) {
    startFirst(context, listOf(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), appDetailsIntent(context)))
}

private fun startFirst(context: Context, intents: List<Intent>) {
    for (intent in intents) {
        try {
            context.startActivity(if (context is Activity) intent else intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (exception: ActivityNotFoundException) {
            AppLog.w(TAG, "Settings screen not available: ${intent.action}")
        }
    }
}

private const val TAG = "PermissionsScreen"
