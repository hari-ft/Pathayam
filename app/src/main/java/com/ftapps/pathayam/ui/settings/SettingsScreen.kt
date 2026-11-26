package com.ftapps.pathayam.ui.settings

import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.Icons
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.annotation.StringRes
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.ftapps.pathayam.PathayamApp
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.log.LogLevel
import com.ftapps.pathayam.log.LogSettings
import com.ftapps.pathayam.ui.common.DropdownField
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.SwitchRow
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.widget.BuyListWidget
import com.ftapps.pathayam.work.CleanupService
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(nav: NavHostController, session: SessionState.Ready) {
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val container = appContainer()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val biometric by container.prefs.biometricEnabled.collectAsStateWithLifecycle(initialValue = false)
    val widgetHid by container.prefs.widgetHouseholdId.collectAsStateWithLifecycle(initialValue = null)
    val households by container.session.householdList.collectAsStateWithLifecycle()
    val canLock = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
    val notifications = rememberNotificationAccess()

    ScreenScaffold(title = stringResource(R.string.settings_title), onBack = { nav.popBackStack() }) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Card(
                onClick = { nav.navigate(Routes.PERMISSIONS) { launchSingleTop = true } },
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(stringResource(R.string.perm_title), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(stringResource(R.string.settings_permissions_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            SectionHeader(R.string.settings_security)
            Column(Modifier.padding(horizontal = 16.dp)) {
                SwitchRow(stringResource(R.string.settings_fingerprint), biometric && canLock) { enabled ->
                    scope.launch { container.prefs.setBiometric(enabled && canLock) }
                }
                Text(
                    stringResource(if (canLock) R.string.settings_fingerprint_note else R.string.settings_fingerprint_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionHeader(R.string.settings_widget)
            Text(
                stringResource(R.string.settings_widget_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            if (households.isNotEmpty()) {
                val householdNames = households.associate { it.id to it.name }
                DropdownField(
                    label = stringResource(R.string.household_title),
                    options = households.map { it.id },
                    selected = widgetHid?.takeIf { it in householdNames } ?: session.hid,
                    optionLabel = { id -> householdNames[id].orEmpty() },
                    onSelect = { id ->
                        scope.launch {
                            container.prefs.setWidgetHousehold(id)
                            BuyListWidget.refreshAll(context)
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (!notifications.allowed) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionHeader(R.string.settings_notifications)
                OutlinedButton(
                    onClick = notifications.request,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) { Text(stringResource(R.string.settings_allow_notifications)) }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionHeader(R.string.settings_app_log_header)
            Text(
                text = stringResource(R.string.settings_app_log_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            DropdownField(
                label = stringResource(R.string.settings_log_level),
                options = LogLevel.entries,
                selected = settings.level,
                optionLabel = { level -> stringResource(level.labelRes()) },
                onSelect = { viewModel.setLevel(it) },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
            DropdownField(
                label = stringResource(R.string.settings_log_retention),
                options = LogSettings.RETENTION_OPTIONS,
                selected = settings.retentionDays,
                optionLabel = { days -> pluralStringResource(R.plurals.log_retention_days, days, days) },
                onSelect = { days ->
                    viewModel.setRetentionDays(days)
                    if (session.isOwner) {
                        val hid = session.hid
                        (context.applicationContext as PathayamApp).appScope.launch {
                            CleanupService.runActivityNow(hid, days, isOwner = true)
                        }
                    }
                },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
            if (!session.isOwner) {
                Text(
                    text = stringResource(R.string.settings_activity_log_owner_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp),
                )
            }
            OutlinedButton(onClick = { nav.navigate(Routes.APP_LOG) { launchSingleTop = true } }, modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.more_app_log))
            }
        }
    }
}

@StringRes
fun LogLevel.labelRes(): Int = when (this) {
    LogLevel.ERROR -> R.string.log_level_error
    LogLevel.WARNING -> R.string.log_level_warning
    LogLevel.INFO -> R.string.log_level_info
    LogLevel.DEBUG -> R.string.log_level_debug
}

@Composable
private fun SectionHeader(@StringRes text: Int) {
    SectionTitle(stringResource(text))
}
