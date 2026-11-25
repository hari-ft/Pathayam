package com.ftapps.pathayam.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.log.LogLevel
import com.ftapps.pathayam.log.LogSettings
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.SwitchRow
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.widget.BuyListWidget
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
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    ScreenScaffold(title = stringResource(R.string.settings_title), onBack = { nav.popBackStack() }) { padding ->
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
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
            Column(Modifier.selectableGroup()) {
                households.forEach { household ->
                    ChoiceRow(
                        label = household.name,
                        selected = (widgetHid ?: session.hid) == household.id,
                        onSelect = {
                            scope.launch {
                                container.prefs.setWidgetHousehold(household.id)
                                BuyListWidget.refreshAll(context)
                            }
                        },
                    )
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                SectionHeader(R.string.settings_notifications)
                OutlinedButton(
                    onClick = { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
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
            SubHeader(R.string.settings_log_level)
            Column(Modifier.selectableGroup()) {
                LogLevel.entries.forEach { level ->
                    ChoiceRow(
                        label = stringResource(level.labelRes()),
                        selected = settings.level == level,
                        onSelect = { viewModel.setLevel(level) },
                    )
                }
            }
            SubHeader(R.string.settings_log_retention)
            Column(Modifier.selectableGroup()) {
                LogSettings.RETENTION_OPTIONS.forEach { days ->
                    ChoiceRow(
                        label = pluralStringResource(R.plurals.log_retention_days, days, days),
                        selected = settings.retentionDays == days,
                        onSelect = { viewModel.setRetentionDays(days) },
                    )
                }
            }
            OutlinedButton(onClick = { nav.navigate(Routes.APP_LOG) }, modifier = Modifier.padding(16.dp)) {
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

@Composable
private fun SubHeader(@StringRes text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
    )
}

@Composable
fun ChoiceRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onSelect, role = Role.RadioButton)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text = label, modifier = Modifier.padding(start = 16.dp))
    }
}
