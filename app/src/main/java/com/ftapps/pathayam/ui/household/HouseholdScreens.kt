package com.ftapps.pathayam.ui.household

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Household
import com.ftapps.pathayam.data.model.Member
import com.ftapps.pathayam.ui.auth.ErrorCard
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.TextInputDialog
import com.ftapps.pathayam.ui.common.appViewModel
import com.ftapps.pathayam.ui.settings.ChoiceRow
import com.ftapps.pathayam.util.Formats
import com.ftapps.pathayam.util.Qr

@Composable
fun HouseholdSetupScreen(onBack: (() -> Unit)? = null, onDone: () -> Unit = {}) {
    val vm = appViewModel(key = "household_setup") { HouseholdViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var name by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(ui.scannedCode) {
        ui.scannedCode?.let {
            code = it
            vm.consumeScanned()
            vm.join(it, onDone)
        }
    }
    val content: @Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier = modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (onBack == null) {
                Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Text(stringResource(R.string.setup_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.household_create_title), style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(60) },
                        label = { Text(stringResource(R.string.household_name)) },
                        placeholder = { Text(stringResource(R.string.household_name_hint)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(onClick = { vm.create(name, onDone) }, enabled = !ui.busy && name.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.household_create))
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.household_join_title), style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.uppercase().take(10) },
                        label = { Text(stringResource(R.string.household_code)) },
                        placeholder = { Text(stringResource(R.string.household_code_hint)) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace, letterSpacing = 3.sp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { vm.join(code, onDone) }, enabled = !ui.busy && code.length >= 8, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.household_join_action))
                        }
                        OutlinedButton(onClick = { vm.scan(context) }, enabled = !ui.busy, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.household_scan_qr))
                        }
                    }
                }
            }
            if (ui.busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            ui.error?.let { ErrorCard(stringResource(it)) }
        }
    }
    if (onBack != null) {
        ScreenScaffold(title = stringResource(R.string.household_add_another), onBack = onBack) { padding -> content(Modifier.padding(padding)) }
    } else {
        content(Modifier.systemBarsPadding())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HouseholdScreen(onBack: () -> Unit, onOpenBackup: () -> Unit) {
    val vm = appViewModel(key = "household_manage") { HouseholdViewModel(it) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val session by vm.session.collectAsStateWithLifecycle()
    val s = session as? SessionState.Ready ?: return
    val context = LocalContext.current
    var confirmRegenerate by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var removeTarget by remember { mutableStateOf<Member?>(null) }
    var ownerTarget by remember { mutableStateOf<Member?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var budgetEdit by remember { mutableStateOf(false) }
    var binEdit by remember { mutableStateOf(false) }
    var billMonthsEdit by remember { mutableStateOf(false) }
    val qr = remember(s.household.inviteCode) { Qr.bitmap(Qr.payload(s.household.inviteCode)).asImageBitmap() }

    BackHandler(enabled = ui.busy) {}
    ScreenScaffold(title = s.household.name, onBack = { if (!ui.busy) onBack() }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(Modifier.padding(20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.household_invite), style = MaterialTheme.typography.titleMedium)
                    Surface(shape = RoundedCornerShape(16.dp), color = androidx.compose.ui.graphics.Color.White) {
                        Image(qr, contentDescription = null, modifier = Modifier.size(180.dp).padding(8.dp))
                    }
                    Text(
                        s.household.inviteCode,
                        style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Monospace, letterSpacing = 4.sp),
                        fontWeight = FontWeight.Bold,
                    )
                    Text(stringResource(R.string.household_invite_body), style = MaterialTheme.typography.bodySmall)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(onClick = {
                            val text = context.getString(R.string.household_share_text, s.household.inviteCode)
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                        }) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.household_share_code))
                        }
                        if (s.isOwner) {
                            OutlinedButton(onClick = { confirmRegenerate = true }, enabled = !ui.busy) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.household_regenerate))
                            }
                        }
                    }
                }
            }
            SectionTitle(stringResource(R.string.household_members))
            s.members.forEach { member ->
                MemberRow(
                    member = member,
                    isOwner = member.uid == s.household.ownerId,
                    isMe = member.uid == s.profile.uid,
                    canManage = s.isOwner && member.uid != s.profile.uid,
                    onRemove = { removeTarget = member },
                    onMakeOwner = { ownerTarget = member },
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.household_settings))
            SettingRow(stringResource(R.string.household_rename), s.household.name, s.isOwner) { renaming = true }
            SettingRow(
                stringResource(R.string.household_budget),
                if (s.household.monthlyBudget > 0) Formats.money(s.household.monthlyBudget) else stringResource(R.string.household_budget_none),
                s.isOwner,
            ) { budgetEdit = true }
            SettingRow(
                stringResource(R.string.household_bin_days),
                pluralStringResource(R.plurals.log_retention_days, s.household.recycleBinDays, s.household.recycleBinDays),
                s.isOwner,
            ) { binEdit = true }
            SettingRow(
                stringResource(R.string.household_bill_months),
                billMonthsLabel(s.household.billImageMonths),
                s.isOwner,
            ) { billMonthsEdit = true }
            if (s.isOwner) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.backup_title)) },
                    supportingContent = { Text(stringResource(R.string.backup_subtitle)) },
                    modifier = Modifier.padding(horizontal = 4.dp).clickableRow(onOpenBackup),
                )
            } else {
                Text(
                    stringResource(R.string.household_owner_only),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            TextButton(onClick = { confirmLeave = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.household_leave), color = MaterialTheme.colorScheme.error)
            }
            if (s.isOwner) {
                TextButton(onClick = { confirmDelete = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(R.string.household_delete), color = MaterialTheme.colorScheme.error)
                }
            }
            if (ui.busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(16.dp))
            ui.error?.let { Column(Modifier.padding(16.dp)) { ErrorCard(stringResource(it)) } }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (confirmRegenerate) {
        ConfirmDialog(
            title = stringResource(R.string.household_regenerate_title),
            message = stringResource(R.string.household_regenerate_body),
            confirmLabel = stringResource(R.string.household_regenerate),
            onConfirm = { confirmRegenerate = false; vm.regenerate() },
            onDismiss = { confirmRegenerate = false },
        )
    }
    removeTarget?.let { member ->
        ConfirmDialog(
            title = stringResource(R.string.household_remove_title, member.displayName),
            message = stringResource(R.string.household_remove_body),
            confirmLabel = stringResource(R.string.action_remove),
            destructive = true,
            onConfirm = { removeTarget = null; vm.remove(member) },
            onDismiss = { removeTarget = null },
        )
    }
    ownerTarget?.let { member ->
        ConfirmDialog(
            title = stringResource(R.string.household_make_owner_title, member.displayName),
            message = stringResource(R.string.household_make_owner_body),
            confirmLabel = stringResource(R.string.household_make_owner),
            onConfirm = { ownerTarget = null; vm.handOver(member) },
            onDismiss = { ownerTarget = null },
        )
    }
    if (confirmLeave) {
        val last = s.members.size <= 1
        ConfirmDialog(
            title = stringResource(if (last) R.string.household_leave_last_title else R.string.household_leave_title),
            message = stringResource(
                when {
                    last -> R.string.household_leave_last_body
                    s.isOwner -> R.string.household_leave_owner_body
                    else -> R.string.household_leave_body
                },
            ),
            confirmLabel = stringResource(if (last) R.string.household_delete else R.string.household_leave),
            destructive = true,
            onConfirm = { confirmLeave = false; vm.leave() },
            onDismiss = { confirmLeave = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.household_delete_title),
            message = stringResource(R.string.household_delete_body),
            confirmLabel = stringResource(R.string.household_delete),
            destructive = true,
            onConfirm = { confirmDelete = false; vm.deleteHousehold() },
            onDismiss = { confirmDelete = false },
        )
    }
    if (renaming) {
        TextInputDialog(
            title = stringResource(R.string.household_rename),
            label = stringResource(R.string.household_name),
            initial = s.household.name,
            onConfirm = { renaming = false; vm.rename(it) },
            onDismiss = { renaming = false },
        )
    }
    if (budgetEdit) {
        TextInputDialog(
            title = stringResource(R.string.household_budget),
            label = stringResource(R.string.household_budget),
            initial = if (s.household.monthlyBudget > 0) Formats.plain(s.household.monthlyBudget) else "",
            keyboardType = KeyboardType.Decimal,
            onConfirm = { value -> budgetEdit = false; value.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }?.let(vm::setBudget) },
            onDismiss = { budgetEdit = false },
        )
    }
    if (billMonthsEdit) {
        AlertDialog(
            onDismissRequest = { billMonthsEdit = false },
            title = { Text(stringResource(R.string.household_bill_months)) },
            text = {
                Column(Modifier.selectableGroup()) {
                    Text(
                        stringResource(R.string.household_bill_months_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Household.BILL_MONTH_OPTIONS.forEach { months ->
                        ChoiceRow(
                            label = billMonthsLabel(months),
                            selected = s.household.billImageMonths == months,
                            onSelect = { billMonthsEdit = false; vm.setBillImageMonths(months) },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { billMonthsEdit = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (binEdit) {
        TextInputDialog(
            title = stringResource(R.string.household_bin_days),
            label = stringResource(R.string.household_bin_days),
            initial = s.household.recycleBinDays.toString(),
            keyboardType = KeyboardType.Number,
            onConfirm = { value -> binEdit = false; value.toIntOrNull()?.takeIf { it in 1..365 }?.let(vm::setBinDays) },
            onDismiss = { binEdit = false },
        )
    }
}

@Composable
private fun billMonthsLabel(months: Int): String =
    if (months == Household.BILL_MONTHS_FOREVER) stringResource(R.string.household_bill_forever)
    else pluralStringResource(R.plurals.household_bill_months_value, months, months)

@Composable
private fun MemberRow(member: Member, isOwner: Boolean, isMe: Boolean, canManage: Boolean, onRemove: () -> Unit, onMakeOwner: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    ListItem(
        leadingContent = { Icon(if (isOwner) Icons.Default.Star else Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        headlineContent = { Text(if (isMe) "${member.displayName} (${stringResource(R.string.you)})" else member.displayName) },
        supportingContent = {
            val joined = member.joinedAt?.let { stringResource(R.string.household_joined, Formats.date(it)) }
            Text(listOfNotNull(if (isOwner) stringResource(R.string.household_owner) else null, joined).joinToString(" · "))
        },
        trailingContent = {
            if (canManage) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.household_make_owner)) }, onClick = { menu = false; onMakeOwner() })
                    DropdownMenuItem(text = { Text(stringResource(R.string.household_remove_member)) }, onClick = { menu = false; onRemove() })
                }
            }
        },
    )
}

@Composable
private fun SettingRow(label: String, value: String, editable: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(value) },
        modifier = if (editable) Modifier.clickableRow(onClick) else Modifier,
    )
}

fun Modifier.clickableRow(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)

@Composable
fun HouseholdSwitcherMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    currentId: String,
    onAddAnother: () -> Unit,
) {
    val vm = appViewModel(key = "household_switch") { HouseholdViewModel(it) }
    val list by vm.households.collectAsStateWithLifecycle()
    LaunchedEffect(expanded) { if (expanded) vm.refreshHouseholds() }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        list.forEach { summary ->
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Default.Home, contentDescription = null, tint = if (summary.id == currentId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                text = { Text(summary.name, fontWeight = if (summary.id == currentId) FontWeight.Bold else FontWeight.Normal) },
                onClick = { onDismiss(); vm.switchTo(summary.id) },
            )
        }
        HorizontalDivider()
        DropdownMenuItem(text = { Text(stringResource(R.string.household_add_another)) }, onClick = { onDismiss(); onAddAnother() })
    }
}
