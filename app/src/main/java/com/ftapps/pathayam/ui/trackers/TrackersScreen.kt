package com.ftapps.pathayam.ui.trackers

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Appliance
import com.ftapps.pathayam.data.model.Loan
import com.ftapps.pathayam.data.model.Refill
import com.ftapps.pathayam.data.trackers.RefillForm
import com.ftapps.pathayam.data.trackers.TrackerActions
import com.ftapps.pathayam.domain.reminders.DueStatus
import com.ftapps.pathayam.domain.reminders.ReminderPlanner
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.util.Formats
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.launch

private sealed interface TrackerDialogState {
    data class EditRefill(val refill: Refill?) : TrackerDialogState
    data class EditAppliance(val appliance: Appliance?) : TrackerDialogState
    data class EditLoan(val loan: Loan?) : TrackerDialogState
    data class DeleteRefill(val refill: Refill) : TrackerDialogState
    data class DeleteAppliance(val appliance: Appliance) : TrackerDialogState
    data class DeleteLoan(val loan: Loan) : TrackerDialogState
}

private const val WARRANTY_SOON_DAYS = 30
private const val SERVICE_SOON_DAYS = 3
private const val LOAN_SOON_DAYS = 7
private const val LOAN_RETURN_SOON_DAYS = 2

fun refillTone(today: LocalDate, refill: Refill): TrackerTone =
    DueStatus.of(today, refill.nextRefill()).tone()

fun Refill.nextRefill(): LocalDate = lastRefill.plusDays(gapDays.toLong())

fun applianceWarrantyTone(today: LocalDate, appliance: Appliance): TrackerTone? {
    val end = appliance.warrantyEnd ?: return null
    if (end.isBefore(today)) return TrackerTone.NEUTRAL
    return DueStatus.of(today, end, WARRANTY_SOON_DAYS).tone()
}

fun applianceServiceTone(today: LocalDate, appliance: Appliance): TrackerTone? =
    appliance.nextService?.let { DueStatus.of(today, it, SERVICE_SOON_DAYS).tone() }

fun loanTone(today: LocalDate, loan: Loan): TrackerTone = when {
    loan.returned -> TrackerTone.NEUTRAL
    loan.returnBy != null -> DueStatus.of(today, loan.returnBy, LOAN_RETURN_SOON_DAYS).tone()
    else -> DueStatus.of(today, loan.date.plusDays(ReminderPlanner.LOAN_OPEN_DAYS), LOAN_SOON_DAYS).tone()
}

private fun applianceTone(today: LocalDate, appliance: Appliance): TrackerTone {
    val tones = listOfNotNull(applianceServiceTone(today, appliance), applianceWarrantyTone(today, appliance))
    return tones.minByOrNull { it.rank() } ?: TrackerTone.NEUTRAL
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackersScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val context = LocalContext.current
    val refills by container.store.refills.collectAsStateWithLifecycle()
    val appliances by container.store.appliances.collectAsStateWithLifecycle()
    val loans by container.store.loans.collectAsStateWithLifecycle()
    val actions = remember(session.hid, session.actor) { TrackerActions(context, session.hid, session.actor) }
    val today = rememberToday()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var dialog by remember { mutableStateOf<TrackerDialogState?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val sortedRefills = remember(refills, today) { refills.sortedWith(compareBy<Refill> { it.nextRefill() }.thenBy { it.name.lowercase() }) }
    val sortedAppliances = remember(appliances, today) {
        appliances.sortedWith(
            compareBy<Appliance> { applianceTone(today, it).rank() }
                .thenBy { listOfNotNull(it.nextService, it.warrantyEnd?.takeIf { end -> !end.isBefore(today) }).minOrNull() ?: LocalDate.MAX }
                .thenBy { it.name.lowercase() },
        )
    }
    val openLoans = remember(loans) { loans.filter { !it.returned }.sortedBy { it.date } }
    val returnedLoans = remember(loans) { loans.filter { it.returned }.sortedByDescending { it.date } }

    val attention = listOf(
        refills.count { refillTone(today, it).needsAttention() },
        appliances.count { applianceTone(today, it).needsAttention() },
        openLoans.count { loanTone(today, it).needsAttention() },
    )
    val tabs = listOf(
        stringResource(R.string.trackers_tab_refills),
        stringResource(R.string.trackers_tab_appliances),
        stringResource(R.string.trackers_tab_loans),
    )
    val addLabel = stringResource(
        when (tab) {
            0 -> R.string.trackers_add_refill
            1 -> R.string.trackers_add_appliance
            else -> R.string.trackers_add_loan
        },
    )

    ScreenScaffold(
        title = stringResource(R.string.trackers_title),
        onBack = { nav.popBackStack() },
        snackbarHostState = snackbar,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    dialog = when (tab) {
                        0 -> TrackerDialogState.EditRefill(null)
                        1 -> TrackerDialogState.EditAppliance(null)
                        else -> TrackerDialogState.EditLoan(null)
                    }
                },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(addLabel) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            PrimaryTabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { index, label ->
                    Tab(
                        selected = tab == index,
                        onClick = { tab = index },
                        text = {
                            BadgedBox(badge = { if (attention[index] > 0) Badge { Text(attention[index].toString()) } }) {
                                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 6.dp))
                            }
                        },
                    )
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (tab) {
                    0 -> refillItems(
                        sortedRefills,
                        today,
                        onRefilled = { refill ->
                            actions.refilledToday(refill, today)
                            scope.launch {
                                val result = snackbar.showSnackbar(
                                    context.getString(R.string.refill_marked, refill.name),
                                    actionLabel = context.getString(R.string.action_undo),
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    actions.saveRefill(refill.id, RefillForm(refill.name, refill.lastRefill, refill.gapDays, refill.notes))
                                }
                            }
                        },
                        onEdit = { dialog = TrackerDialogState.EditRefill(it) },
                        onDelete = { dialog = TrackerDialogState.DeleteRefill(it) },
                    )
                    1 -> applianceItems(
                        sortedAppliances,
                        today,
                        onEdit = { dialog = TrackerDialogState.EditAppliance(it) },
                        onDelete = { dialog = TrackerDialogState.DeleteAppliance(it) },
                    )
                    else -> loanItems(
                        openLoans,
                        returnedLoans,
                        today,
                        onToggleReturned = { loan -> actions.setReturned(loan, !loan.returned) },
                        onEdit = { dialog = TrackerDialogState.EditLoan(it) },
                        onDelete = { dialog = TrackerDialogState.DeleteLoan(it) },
                    )
                }
            }
        }
    }

    when (val current = dialog) {
        null -> Unit
        is TrackerDialogState.EditRefill -> RefillDialog(
            initial = current.refill,
            onSave = { form ->
                actions.saveRefill(current.refill?.id, form)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        is TrackerDialogState.EditAppliance -> ApplianceDialog(
            initial = current.appliance,
            onSave = { form ->
                actions.saveAppliance(current.appliance?.id, form)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        is TrackerDialogState.EditLoan -> LoanDialog(
            initial = current.loan,
            onSave = { form ->
                actions.saveLoan(current.loan?.id, form)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        is TrackerDialogState.DeleteRefill -> ConfirmDialog(
            title = stringResource(R.string.refill_delete_title),
            message = stringResource(R.string.refill_delete_body, current.refill.name),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                actions.deleteRefill(current.refill)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        is TrackerDialogState.DeleteAppliance -> ConfirmDialog(
            title = stringResource(R.string.appliance_delete_title),
            message = stringResource(R.string.appliance_delete_body, current.appliance.name),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                actions.deleteAppliance(current.appliance)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        is TrackerDialogState.DeleteLoan -> ConfirmDialog(
            title = stringResource(R.string.loan_delete_title),
            message = stringResource(R.string.loan_delete_body, current.loan.what),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                actions.deleteLoan(current.loan)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
    }
}

private fun LazyListScope.refillItems(
    refills: List<Refill>,
    today: LocalDate,
    onRefilled: (Refill) -> Unit,
    onEdit: (Refill) -> Unit,
    onDelete: (Refill) -> Unit,
) {
    if (refills.isEmpty()) {
        item {
            EmptyState(Icons.Default.Refresh, stringResource(R.string.refills_empty_title), stringResource(R.string.refills_empty_body))
        }
        return
    }
    items(refills, key = { it.id }) { refill ->
        RefillCard(refill, today, { onRefilled(refill) }, { onEdit(refill) }, { onDelete(refill) })
    }
}

private fun LazyListScope.applianceItems(
    appliances: List<Appliance>,
    today: LocalDate,
    onEdit: (Appliance) -> Unit,
    onDelete: (Appliance) -> Unit,
) {
    if (appliances.isEmpty()) {
        item {
            EmptyState(Icons.Default.Build, stringResource(R.string.appliances_empty_title), stringResource(R.string.appliances_empty_body))
        }
        return
    }
    items(appliances, key = { it.id }) { appliance ->
        ApplianceCard(appliance, today, { onEdit(appliance) }, { onDelete(appliance) })
    }
}

private fun LazyListScope.loanItems(
    open: List<Loan>,
    returned: List<Loan>,
    today: LocalDate,
    onToggleReturned: (Loan) -> Unit,
    onEdit: (Loan) -> Unit,
    onDelete: (Loan) -> Unit,
) {
    if (open.isEmpty() && returned.isEmpty()) {
        item {
            EmptyState(Icons.Default.Person, stringResource(R.string.loans_empty_title), stringResource(R.string.loans_empty_body))
        }
        return
    }
    if (open.isNotEmpty()) {
        item(key = "open_header") { SectionTitle(stringResource(R.string.loans_open), Modifier.padding(top = 0.dp)) }
        items(open, key = { it.id }) { loan ->
            LoanCard(loan, today, { onToggleReturned(loan) }, { onEdit(loan) }, { onDelete(loan) })
        }
    }
    if (returned.isNotEmpty()) {
        item(key = "returned_header") { SectionTitle(stringResource(R.string.loans_returned)) }
        items(returned, key = { it.id }) { loan ->
            LoanCard(loan, today, { onToggleReturned(loan) }, { onEdit(loan) }, { onDelete(loan) })
        }
    }
}

@Composable
private fun TrackerCard(
    icon: ImageVector,
    tone: TrackerTone,
    title: String,
    pill: String,
    body: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ToneBadge(icon, tone)
                Column(Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.size(8.dp))
                        StatusPill(pill, tone)
                    }
                    body()
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).padding(start = 62.dp)) { actions() }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun DetailLine(text: String, emphasis: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (emphasis) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = if (emphasis) FontWeight.Medium else FontWeight.Normal,
    )
}

@Composable
private fun RefillCard(refill: Refill, today: LocalDate, onRefilled: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val next = refill.nextRefill()
    val tone = refillTone(today, refill)
    val daysLeft = ChronoUnit.DAYS.between(today, next)
    val pill = when {
        daysLeft < 0 -> stringResource(R.string.trackers_days_late, (-daysLeft).toInt())
        else -> tone.label()
    }
    val elapsed = ChronoUnit.DAYS.between(refill.lastRefill, today).toFloat() / refill.gapDays.coerceAtLeast(1)
    TrackerCard(
        icon = Icons.Default.Refresh,
        tone = tone,
        title = refill.name,
        pill = pill,
        body = {
            DetailLine(stringResource(R.string.trackers_detail_joined, stringResource(R.string.refill_next, Formats.date(next)), relativeDays(today, next)), emphasis = true)
            DetailLine(stringResource(R.string.refill_last, Formats.date(refill.lastRefill)))
            DetailLine(stringResource(R.string.refill_every, refill.gapDays))
            refill.notes?.let { DetailLine(it) }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { elapsed.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                color = tone.color(),
                trackColor = tone.color().copy(alpha = 0.18f),
                drawStopIndicator = {},
            )
        },
        actions = {
            FilledTonalButton(onClick = onRefilled, enabled = refill.lastRefill != today) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.refill_done_today))
            }
        },
        onEdit = onEdit,
        onDelete = onDelete,
    )
}

@Composable
private fun ApplianceCard(appliance: Appliance, today: LocalDate, onEdit: () -> Unit, onDelete: () -> Unit) {
    val warrantyTone = applianceWarrantyTone(today, appliance)
    val serviceTone = applianceServiceTone(today, appliance)
    val tone = applianceTone(today, appliance)
    TrackerCard(
        icon = Icons.Default.Build,
        tone = tone,
        title = appliance.name,
        pill = if (tone == TrackerTone.NEUTRAL) stringResource(R.string.trackers_status_ok) else tone.label(),
        body = {
            val service = appliance.nextService
            if (service != null && serviceTone != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(stringResource(R.string.appliance_service_chip), serviceTone)
                    DetailLine(stringResource(R.string.trackers_detail_joined, Formats.date(service), relativeDays(today, service)), emphasis = true)
                }
            } else {
                DetailLine(stringResource(R.string.appliance_no_service))
            }
            val warranty = appliance.warrantyEnd
            if (warranty != null && warrantyTone != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill(
                        if (warrantyTone == TrackerTone.NEUTRAL) stringResource(R.string.appliance_expired) else stringResource(R.string.appliance_warranty_chip),
                        warrantyTone,
                    )
                    DetailLine(
                        if (warranty.isBefore(today)) stringResource(R.string.appliance_warranty_ended, Formats.date(warranty))
                        else stringResource(R.string.trackers_detail_joined, stringResource(R.string.appliance_warranty_until, Formats.date(warranty)), relativeDays(today, warranty)),
                    )
                }
            } else {
                DetailLine(stringResource(R.string.appliance_no_warranty))
            }
            appliance.purchaseDate?.let { DetailLine(stringResource(R.string.appliance_bought, Formats.date(it))) }
            appliance.notes?.let { DetailLine(it) }
        },
        actions = {},
        onEdit = onEdit,
        onDelete = onDelete,
    )
}

@Composable
private fun LoanCard(loan: Loan, today: LocalDate, onToggleReturned: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val tone = loanTone(today, loan)
    TrackerCard(
        icon = if (loan.returned) Icons.Default.CheckCircle else Icons.Default.Person,
        tone = tone,
        title = loan.what,
        pill = when {
            loan.returned -> stringResource(R.string.trackers_status_returned)
            loan.returnBy != null -> relativeDays(today, loan.returnBy)
            else -> relativeDays(today, loan.date)
        },
        body = {
            DetailLine(
                stringResource(if (loan.lent) R.string.loan_lent_to else R.string.loan_borrowed_from, loan.withWhom),
                emphasis = true,
            )
            DetailLine(stringResource(R.string.loan_since, Formats.date(loan.date), relativeDays(today, loan.date)))
            loan.returnBy?.let { DetailLine(stringResource(R.string.loan_return_by_line, Formats.date(it))) }
        },
        actions = {
            if (loan.returned) {
                OutlinedButton(onClick = onToggleReturned) { Text(stringResource(R.string.loan_mark_open)) }
            } else {
                FilledTonalButton(onClick = onToggleReturned) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.loan_mark_returned))
                }
            }
        },
        onEdit = onEdit,
        onDelete = onDelete,
    )
}
