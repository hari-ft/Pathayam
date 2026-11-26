package com.ftapps.pathayam.ui.bills

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.PurchaseService
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Purchase
import com.ftapps.pathayam.data.snapshotsFlow
import com.ftapps.pathayam.domain.money.TripSummaryCalculator
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.LabeledValue
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.main.Routes
import androidx.navigation.NavGraph.Companion.findStartDestination
import com.ftapps.pathayam.ui.theme.BrandGradient
import com.ftapps.pathayam.util.Formats
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun purchaseState(hid: String, id: String): Pair<Boolean, Purchase?> {
    val state by produceState(initialValue = false to null as Purchase?, hid, id) {
        Fs.purchases(hid).document(id).snapshotsFlow()
            .map { doc -> true to (if (doc.exists()) Purchase.from(doc) else null) }
            .catch { emit(true to null) }
            .collect { value = it }
    }
    return state
}

@Composable
fun basisLabel(basis: String?): String = when (basis) {
    "PER_KG" -> stringResource(R.string.basis_PER_KG)
    "PER_LITRE" -> stringResource(R.string.basis_PER_LITRE)
    "PER_PIECE" -> stringResource(R.string.basis_PER_PIECE)
    else -> stringResource(R.string.basis_PER_UNIT)
}

@Composable
fun PurchaseDetailScreen(nav: NavHostController, session: SessionState.Ready, id: String) {
    val container = appContainer()
    val allItems by container.store.allItems.collectAsStateWithLifecycle()
    val (loaded, purchase) = purchaseState(session.hid, id)
    val scope = rememberCoroutineScope()
    var confirmUndo by remember { mutableStateOf(false) }
    var undoFailed by remember { mutableStateOf(false) }
    var undoing by remember { mutableStateOf(false) }
    val memberIds = session.members.map { it.uid }.toSet()
    ScreenScaffold(title = purchase?.shopName ?: stringResource(R.string.purchase_title), onBack = { nav.popBackStack() }) { padding ->
        if (purchase == null) {
            if (loaded) EmptyState(Icons.Default.Delete, stringResource(R.string.purchase_not_found), modifier = Modifier.padding(padding))
            return@ScreenScaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(Formats.money(purchase.total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Text(listOf(Formats.date(purchase.date), stringResource(if (purchase.source == Purchase.SOURCE_BILL) R.string.bills_source_bill else R.string.bills_source_manual)).joinToString(stringResource(R.string.bills_separator)))
                        Text(
                            stringResource(R.string.purchase_by, if (purchase.addedBy in memberIds) purchase.addedByName else stringResource(R.string.former_member)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            items(purchase.lines) { line ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(line.name, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOfNotNull(
                                Formats.quantity(line.quantity, line.unit),
                                stringResource(if (line.planned) R.string.purchase_planned else R.string.purchase_unplanned),
                                line.mrp?.let { stringResource(R.string.mrp_value, Formats.money(it)) },
                            ).joinToString(stringResource(R.string.bills_separator)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(Formats.money(line.price), fontWeight = FontWeight.SemiBold)
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { nav.navigate(Routes.summary(purchase.id)) { launchSingleTop = true } }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.purchase_summary)) }
                    OutlinedButton(onClick = { confirmUndo = true }, enabled = !undoing, modifier = Modifier.weight(1f)) {
                        Text(stringResource(if (undoing) R.string.purchase_undoing else R.string.purchase_undo))
                    }
                }
            }
            if (undoFailed) item { Text(stringResource(R.string.error_offline), color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirmUndo && purchase != null) {
        ConfirmDialog(
            title = stringResource(R.string.purchase_undo_title),
            message = stringResource(R.string.purchase_undo_body),
            confirmLabel = stringResource(R.string.purchase_undo),
            destructive = true,
            onConfirm = {
                confirmUndo = false
                if (!undoing) {
                    undoing = true
                    undoFailed = false
                    scope.launch {
                        val done = runCatching { PurchaseService(session.hid, session.actor).undo(purchase, allItems) }.getOrNull()
                        undoing = false
                        if (done == null) undoFailed = true else nav.popBackStack()
                    }
                }
            },
            onDismiss = { confirmUndo = false },
        )
    }
}

@Composable
fun TripSummaryScreen(nav: NavHostController, session: SessionState.Ready, id: String) {
    val (loaded, purchase) = purchaseState(session.hid, id)
    ScreenScaffold(title = stringResource(R.string.summary_title), onBack = { nav.popBackStack() }) { padding ->
        if (purchase == null) {
            if (loaded) EmptyState(Icons.Default.Delete, stringResource(R.string.purchase_not_found), modifier = Modifier.padding(padding))
            return@ScreenScaffold
        }
        val trip = remember(purchase) {
            val lines = purchase.lines.map {
                TripSummaryCalculator.TripLine(it.itemId, it.name, it.planned, it.price, it.quantity, it.mrp, it.perUnit, it.previousPerUnit)
            }
            val planned = purchase.lines.filter { it.planned && it.itemId != null }.map { TripSummaryCalculator.PlannedItem(it.itemId!!, it.name) } +
                purchase.missed.map { TripSummaryCalculator.PlannedItem(it.itemId, it.name) }
            TripSummaryCalculator.summarise(planned, lines, purchase.total)
        }
        val basisByName = purchase.lines.associate { it.name to it.basis }
        val plannedBought = trip.plannedBought.map { stringResource(R.string.summary_amount_line, it.name, Formats.money(it.amount)) }
        val unplannedBought = trip.unplannedBought.map { stringResource(R.string.summary_amount_line, it.name, Formats.money(it.amount)) }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(BrandGradient).padding(20.dp)) {
                    Text(stringResource(R.string.summary_total), color = Color.White.copy(alpha = 0.85f))
                    Text(Formats.money(trip.totalPaid), color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    if (trip.savedVsMrp > 0) Text(stringResource(R.string.summary_saved_value, Formats.money(trip.savedVsMrp)), color = Color.White)
                }
            }
            summarySection(R.string.summary_planned_bought, plannedBought)
            summarySection(R.string.summary_planned_missed, trip.plannedMissed.map { it.name })
            summarySection(R.string.summary_unplanned, unplannedBought)
            item {
                if (trip.costlierThanLast.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.summary_costlier), Modifier.padding(0.dp))
                    trip.costlierThanLast.forEach { line ->
                        Text(
                            stringResource(
                                R.string.summary_costlier_line,
                                line.name,
                                Formats.money(line.previousPerUnit ?: 0.0),
                                Formats.money(line.perUnit ?: 0.0),
                                basisLabel(basisByName[line.name]),
                            ),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            item {
                Button(
                    onClick = {
                        nav.navigate(Routes.BILLS) {
                            popUpTo(nav.graph.findStartDestination().id)
                            launchSingleTop = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.summary_done))
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.summarySection(title: Int, lines: List<String>) {
    if (lines.isEmpty()) return
    item {
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.summary_section_count, stringResource(title), lines.size), style = MaterialTheme.typography.titleMedium)
                val bullet = stringResource(R.string.summary_bullet)
                lines.forEach { LabeledValue(bullet, it) }
            }
        }
    }
}
