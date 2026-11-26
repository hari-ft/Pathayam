package com.ftapps.pathayam.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.dblOr
import com.ftapps.pathayam.data.snapshotsFlow
import com.ftapps.pathayam.domain.money.Budget
import com.ftapps.pathayam.domain.money.BudgetLevel
import com.ftapps.pathayam.domain.reminders.ApplianceInfo
import com.ftapps.pathayam.domain.reminders.LoanInfo
import com.ftapps.pathayam.domain.reminders.RefillInfo
import com.ftapps.pathayam.domain.reminders.ReminderKind
import com.ftapps.pathayam.domain.reminders.ReminderPlanner
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.main.BottomTabs
import com.ftapps.pathayam.ui.main.HouseholdTopBar
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.ui.main.SyncBanner
import com.ftapps.pathayam.ui.main.navigateTab
import com.ftapps.pathayam.ui.trackers.rememberToday
import com.ftapps.pathayam.ui.theme.BrandGradient
import com.ftapps.pathayam.util.Formats
import java.time.YearMonth
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@Composable
fun monthSpent(hid: String): Double {
    val month = YearMonth.now()
    val spent by produceState(initialValue = 0.0, hid, month) {
        Fs.purchases(hid)
            .whereGreaterThanOrEqualTo("date", month.atDay(1).toString())
            .whereLessThanOrEqualTo("date", month.atEndOfMonth().toString())
            .snapshotsFlow()
            .map { snap -> snap.documents.sumOf { it.dblOr("total") } }
            .catch { emit(0.0) }
            .collect { value = it }
    }
    return spent
}

@Composable
fun HomeScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val refills by container.store.refills.collectAsStateWithLifecycle()
    val appliances by container.store.appliances.collectAsStateWithLifecycle()
    val loans by container.store.loans.collectAsStateWithLifecycle()
    val spent = monthSpent(session.hid)
    val budget = Budget.status(session.household.monthlyBudget, spent)
    val onList = items.filter { it.onBuyList && !it.archived }
    val urgent = onList.filter { it.urgent }
    val outOfStock = items.count { !it.archived && it.quantity <= 0 }
    val today = rememberToday()
    val reminders = remember(refills, appliances, loans, today) {
        ReminderPlanner.plan(
            today,
            refills.map { RefillInfo(it.id, it.name, it.lastRefill, it.gapDays) },
            appliances.map { ApplianceInfo(it.id, it.name, it.warrantyEnd, it.nextService) },
            loans.map { LoanInfo(it.id, it.what, it.withWhom, it.lent, it.date, it.returned) },
        )
    }
    Scaffold(
        topBar = {
            HouseholdTopBar(session, stringResource(R.string.home_greeting, session.profile.name.substringBefore(' ')), onAddHousehold = { nav.navigateTab(Routes.HOUSEHOLD_ADD) }) {
                IconButton(onClick = { nav.navigateTab(Routes.SEARCH) }) { Icon(Icons.Default.Search, contentDescription = stringResource(R.string.action_search)) }
            }
        },
        bottomBar = { BottomTabs(nav) },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { SyncBanner() }
            item {
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(BrandGradient).padding(20.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.home_month_spent), color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                        Text(Formats.money(spent), color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                        if (budget.level != BudgetLevel.NONE) {
                            LinearProgressIndicator(
                                progress = { budget.fraction.toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = if (budget.level == BudgetLevel.OK) Color.White else Color(0xFFFFC94D),
                                trackColor = Color.White.copy(alpha = 0.25f),
                            )
                            Text(
                                if (budget.remaining >= 0) stringResource(R.string.home_budget_left, Formats.money(budget.remaining))
                                else stringResource(R.string.home_budget_over, Formats.money(-budget.remaining)),
                                color = Color.White,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else if (session.isOwner) {
                            TextButton(onClick = { nav.navigateTab(Routes.HOUSEHOLD) }) { Text(stringResource(R.string.home_set_budget), color = Color.White) }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuickAction(painterResource(R.drawable.ic_receipt), stringResource(R.string.home_scan_bill), MaterialTheme.colorScheme.primaryContainer, Modifier.weight(1f)) { nav.navigate(Routes.SCAN) { launchSingleTop = true } }
                    QuickAction(rememberVectorPainter(Icons.Default.Add), stringResource(R.string.items_add), MaterialTheme.colorScheme.secondaryContainer, Modifier.weight(1f)) { nav.navigate(Routes.itemNew()) { launchSingleTop = true } }
                    QuickAction(painterResource(R.drawable.ic_cart), stringResource(R.string.buy_shopping_mode), MaterialTheme.colorScheme.tertiaryContainer, Modifier.weight(1f)) { nav.navigate(Routes.SHOPPING) { launchSingleTop = true } }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard(stringResource(R.string.home_to_buy), onList.size.toString(), Modifier.weight(1f)) { nav.navigateTab(Routes.BUY) }
                    StatCard(stringResource(R.string.home_out_of_stock), outOfStock.toString(), Modifier.weight(1f)) { nav.navigateTab(Routes.ITEMS) }
                }
            }
            if (urgent.isNotEmpty()) {
                item {
                    DashCard(stringResource(R.string.home_urgent), MaterialTheme.colorScheme.errorContainer) {
                        urgent.take(6).forEach { item ->
                            Text(
                                stringResource(R.string.home_urgent_line, item.name, Formats.quantity(item.neededQuantity, item.unit)),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        TextButton(onClick = { nav.navigateTab(Routes.BUY) }) { Text(stringResource(R.string.home_open_list)) }
                    }
                }
            }
            if (reminders.isNotEmpty()) {
                item {
                    DashCard(stringResource(R.string.home_due), MaterialTheme.colorScheme.secondaryContainer) {
                        reminders.take(6).forEach { reminder ->
                            val label = when (reminder.kind) {
                                ReminderKind.REFILL_DUE -> stringResource(R.string.reminder_refill_due, reminder.name, Formats.date(reminder.dueDate))
                                ReminderKind.REFILL_OVERDUE -> stringResource(R.string.reminder_refill_overdue, reminder.name)
                                ReminderKind.WARRANTY_ENDING -> stringResource(R.string.reminder_warranty, reminder.name, Formats.date(reminder.dueDate))
                                ReminderKind.SERVICE_DUE -> stringResource(R.string.reminder_service, reminder.name, Formats.date(reminder.dueDate))
                                ReminderKind.LOAN_OPEN -> stringResource(R.string.reminder_loan, reminder.name)
                            }
                            Text(stringResource(R.string.home_bullet_line, label), style = MaterialTheme.typography.bodyMedium)
                        }
                        TextButton(onClick = { nav.navigateTab(Routes.TRACKERS) }) { Text(stringResource(R.string.home_open_trackers)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickAction(icon: Painter, label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = color)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                minLines = 2,
            )
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun DashCard(title: String, color: Color, content: @Composable () -> Unit) {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = color), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
