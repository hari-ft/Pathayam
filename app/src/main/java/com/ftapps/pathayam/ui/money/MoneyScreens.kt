package com.ftapps.pathayam.ui.money

import com.ftapps.pathayam.domain.money.LinePrice
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.PriceRecord
import com.ftapps.pathayam.data.snapshotsFlow
import com.ftapps.pathayam.data.model.Purchase
import com.ftapps.pathayam.domain.money.Budget
import com.ftapps.pathayam.domain.money.BudgetLevel
import com.ftapps.pathayam.domain.money.PriceAnalytics
import com.ftapps.pathayam.domain.money.PricePoint
import com.ftapps.pathayam.domain.money.SpendAnalytics
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.ui.bills.basisLabel
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.clickableNav
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.ui.theme.BrandGradient
import com.ftapps.pathayam.ui.theme.ChartPalette
import com.ftapps.pathayam.util.Formats
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private const val TAG = "Money"

fun PriceRecord.toPoint() = PricePoint(itemId, shopId, date, price, quantity, pricePerUnit, basis, mrp, purchaseId)

@Composable
fun MoneyScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.allItems.collectAsStateWithLifecycle()
    val categories by container.store.categories.collectAsStateWithLifecycle()
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val ym = YearMonth.parse(month)
    val purchases by produceState(initialValue = emptyList<Purchase>(), session.hid, month) {
        Fs.purchases(session.hid)
            .whereGreaterThanOrEqualTo("date", ym.atDay(1).toString())
            .whereLessThanOrEqualTo("date", ym.atEndOfMonth().toString())
            .snapshotsFlow()
            .map { snapshot -> snapshot.documents.map(Purchase::from) }
            .catch { error -> AppLog.w(TAG, "Could not listen to purchases", error) }
            .collect { value = it }
    }
    val prices by produceState(initialValue = emptyList<PriceRecord>(), session.hid, month) {
        Fs.prices(session.hid)
            .whereGreaterThanOrEqualTo("date", ym.minusMonths(12).atDay(1).toString())
            .whereLessThanOrEqualTo("date", ym.atEndOfMonth().toString())
            .snapshotsFlow()
            .map { snapshot -> snapshot.documents.map(PriceRecord::from) }
            .catch { error -> AppLog.w(TAG, "Could not listen to prices", error) }
            .collect { value = it }
    }
    val spend = remember(purchases, month) {
        SpendAnalytics.month(
            purchases.map { p -> SpendAnalytics.PurchaseInput(p.id, p.date, p.total, p.lines.map { SpendAnalytics.SpendLine(it.categoryId, it.planned, it.price, it.mrp, it.quantity) }) },
            ym,
        )
    }
    val points = remember(prices) { prices.map { it.toPoint() } }
    val rises = remember(points, month) { PriceAnalytics.priceRises(points, ym.atDay(1)).take(10) }
    val paidMore = remember(points, month) { PriceAnalytics.paidMore(points, ym.atDay(1)).filter { it.current.date <= ym.atEndOfMonth() }.take(10) }
    val budget = Budget.status(session.household.monthlyBudget, spend.total)
    val names = remember(items) { items.associate { it.id to it.name } }
    val categoryNames = remember(categories) { categories.associate { it.id to it.name } }
    val spendByCategory = remember(spend, categoryNames) {
        spend.byCategory.entries
            .groupBy({ (categoryId, _) -> categoryId?.takeIf(categoryNames::containsKey) ?: Category.OTHER_ID }, { it.value })
            .mapValues { (_, amounts) -> amounts.sum() }
    }
    val uncategorised = stringResource(R.string.money_uncategorised)

    ScreenScaffold(title = stringResource(R.string.money_title), onBack = { nav.popBackStack() }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = ym.minusMonths(1).toString() }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.money_previous_month)) }
                    Text(
                        "${ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${ym.year}",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { month = ym.plusMonths(1).toString() }, enabled = ym < YearMonth.now()) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.money_next_month))
                    }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(BrandGradient).padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.money_spent), color = Color.White.copy(alpha = 0.85f))
                    Text(Formats.money(spend.total), color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.money_purchases, spend.purchaseCount), color = Color.White)
                    if (budget.level != BudgetLevel.NONE) {
                        LinearProgressIndicator(
                            progress = { budget.fraction.toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = when (budget.level) {
                                BudgetLevel.OK -> Color.White
                                BudgetLevel.WARN_80 -> Color(0xFFFFC94D)
                                else -> Color(0xFFFF7A59)
                            },
                            trackColor = Color.White.copy(alpha = 0.25f),
                        )
                        Text(
                            when (budget.level) {
                                BudgetLevel.OVER_100 -> stringResource(R.string.money_budget_over, Formats.money(-budget.remaining))
                                BudgetLevel.WARN_80 -> stringResource(R.string.money_budget_warn, (budget.fraction * 100).toInt())
                                else -> stringResource(R.string.money_budget, Formats.money(session.household.monthlyBudget))
                            },
                            color = Color.White,
                        )
                    }
                    if (spend.savedVsMrp > 0) Text(stringResource(R.string.money_saved_mrp_value, Formats.money(spend.savedVsMrp)), color = Color.White)
                }
            }
            if (spend.purchaseCount == 0) {
                item { EmptyState(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.money_none)) }
            } else {
                item {
                    MoneyCard(stringResource(R.string.money_by_category)) {
                        val entries = spendByCategory.entries.sortedByDescending { it.value }
                        val max = entries.maxOfOrNull { it.value } ?: 1.0
                        entries.forEachIndexed { index, (categoryId, amount) ->
                            BarRow(categoryNames[categoryId] ?: uncategorised, amount, (amount / max).toFloat(), ChartPalette[index % ChartPalette.size])
                        }
                        if (spend.unallocated > 0.5) BarRow(stringResource(R.string.money_unallocated), spend.unallocated, (spend.unallocated / max).toFloat().coerceIn(0f, 1f), MaterialTheme.colorScheme.outline)
                    }
                }
                item {
                    MoneyCard(stringResource(R.string.money_planned_vs)) {
                        val sum = (spend.planned + spend.notPlanned).takeIf { it > 0 } ?: 1.0
                        Row(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp))) {
                            if (spend.planned > 0) Box(Modifier.weight((spend.planned / sum).toFloat()).fillMaxHeight().background(ChartPalette[0]))
                            if (spend.notPlanned > 0) Box(Modifier.weight((spend.notPlanned / sum).toFloat()).fillMaxHeight().background(ChartPalette[3]))
                        }
                        LegendRow(ChartPalette[0], stringResource(R.string.money_planned), spend.planned)
                        LegendRow(ChartPalette[3], stringResource(R.string.money_not_planned), spend.notPlanned)
                    }
                }
            }
            if (rises.isNotEmpty()) {
                item {
                    MoneyCard(stringResource(R.string.money_rises)) {
                        rises.forEach { rise ->
                            Row(Modifier.fillMaxWidth().clickableNav { nav.navigate(Routes.prices(rise.itemId)) { launchSingleTop = true } }.padding(vertical = 4.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(names[rise.itemId] ?: "", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        stringResource(R.string.money_rise_line, Formats.money(rise.previous.perUnit ?: 0.0), Formats.money(rise.latest.perUnit ?: 0.0), basisLabel(rise.latest.basis)),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Text(Formats.percent(rise.percent), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            if (paidMore.isNotEmpty()) {
                item {
                    MoneyCard(stringResource(R.string.money_paid_more)) {
                        paidMore.forEach { entry ->
                            Row(Modifier.fillMaxWidth().clickableNav { nav.navigate(Routes.prices(entry.itemId)) { launchSingleTop = true } }.padding(vertical = 4.dp)) {
                                Column(Modifier.weight(1f)) {
                                    Text(names[entry.itemId] ?: "", fontWeight = FontWeight.SemiBold)
                                    Text(Formats.date(entry.current.date), style = MaterialTheme.typography.bodySmall)
                                }
                                Text(Formats.percent(entry.percent), color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MoneyCard(title: String, content: @Composable () -> Unit) {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun BarRow(label: String, amount: Double, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(Formats.money(amount), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(color))
        }
    }
}

@Composable
private fun LegendRow(color: Color, label: String, amount: Double) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Text(label, modifier = Modifier.padding(start = 8.dp).weight(1f))
        Text(Formats.money(amount), fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PricesScreen(nav: NavHostController, session: SessionState.Ready, itemId: String) {
    val container = appContainer()
    val items by container.store.allItems.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val item = items.firstOrNull { it.id == itemId }
    val records by produceState(initialValue = emptyList<PriceRecord>(), session.hid, itemId) {
        Fs.prices(session.hid).whereEqualTo("itemId", itemId)
            .snapshotsFlow()
            .map { snapshot -> snapshot.documents.map(PriceRecord::from).sortedBy { it.date } }
            .catch { error -> AppLog.w(TAG, "Could not listen to item prices", error) }
            .collect { value = it }
    }
    val shopNames = shops.associate { it.id to it.name }
    val unknownShop = stringResource(R.string.prices_unknown_shop)
    val recordPoints = remember(records) { records.map { it.toPoint() } }
    val comparison = remember(recordPoints) { PriceAnalytics.shopComparison(recordPoints) }
    val chartPoints = remember(recordPoints) { PriceAnalytics.chartSeries(recordPoints) }
    val chartColor = MaterialTheme.colorScheme.primary
    ScreenScaffold(title = stringResource(R.string.prices_title, item?.name.orEmpty()), onBack = { nav.popBackStack() }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (records.isEmpty()) {
                item { Text(stringResource(R.string.prices_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                return@LazyColumn
            }
            if (chartPoints.size >= 2) {
                item {
                    Card(shape = RoundedCornerShape(22.dp)) {
                        Canvas(Modifier.fillMaxWidth().height(160.dp).padding(16.dp)) {
                            val min = chartPoints.min()
                            val max = chartPoints.max()
                            val span = (max - min).takeIf { it > 0 } ?: 1.0
                            val step = size.width / (chartPoints.size - 1)
                            val path = Path()
                            chartPoints.forEachIndexed { index, value ->
                                val x = index * step
                                val y = size.height - ((value - min) / span * size.height).toFloat()
                                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                drawCircle(chartColor, radius = 6f, center = Offset(x, y))
                            }
                            drawPath(path, chartColor, style = Stroke(width = 5f, cap = StrokeCap.Round))
                        }
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.prices_compare), Modifier.padding(0.dp)) }
            items(comparison) { entry ->
                val first = comparison.firstOrNull() == entry
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = if (first) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.shopId?.let(shopNames::get) ?: unknownShop, fontWeight = FontWeight.SemiBold)
                            Text(Formats.date(entry.latest.date), style = MaterialTheme.typography.bodySmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            entry.latest.perUnit?.let { Text(stringResource(R.string.prices_per, Formats.money(it), basisLabel(entry.latest.basis)), fontWeight = FontWeight.Bold) }
                            if (first && comparison.size > 1) Text(stringResource(R.string.prices_cheapest), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            item { SectionTitle(stringResource(R.string.prices_history), Modifier.padding(0.dp)) }
            items(records.reversed()) { record ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(record.shopId?.let(shopNames::get) ?: unknownShop)
                        Text(Formats.date(record.date), style = MaterialTheme.typography.bodySmall)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(stringResource(R.string.prices_paid, Formats.money(record.price), Formats.quantity(record.quantity, record.unit)))
                        val unitPrice = LinePrice.unitPrice(record.price, record.quantity)
                        if (unitPrice != null && LinePrice.differsFromQuantityOfOne(record.quantity) && unitPrice != record.pricePerUnit) {
                            Text(stringResource(R.string.line_each, Formats.money(unitPrice), record.unit), style = MaterialTheme.typography.bodySmall)
                        }
                        record.pricePerUnit?.let { Text(stringResource(R.string.prices_per, Formats.money(it), basisLabel(record.basis)), style = MaterialTheme.typography.bodySmall) }
                        record.mrp?.let { Text(stringResource(R.string.mrp_value, Formats.money(it)),style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}
