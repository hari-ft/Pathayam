package com.ftapps.pathayam.ui.bills

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Purchase
import com.ftapps.pathayam.data.snapshotsFlow
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.ui.theme.BrandGradient
import com.ftapps.pathayam.util.Formats
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@Composable
fun MonthPurchasesScreen(nav: NavHostController, session: SessionState.Ready, monthArg: String) {
    val initial = runCatching { YearMonth.parse(monthArg) }.getOrNull() ?: YearMonth.now()
    var monthText by rememberSaveable(monthArg) { mutableStateOf(initial.toString()) }
    val month = YearMonth.parse(monthText)
    val thisMonth = YearMonth.now()
    val loaded by produceState<List<Purchase>?>(initialValue = null, session.hid, month) {
        value = null
        Fs.purchases(session.hid)
            .whereGreaterThanOrEqualTo("date", month.atDay(1).toString())
            .whereLessThanOrEqualTo("date", month.atEndOfMonth().toString())
            .snapshotsFlow()
            .map { snap -> snap.documents.map(Purchase::from).sortedWith(compareByDescending<Purchase> { it.date }.thenByDescending { it.at }) }
            .catch { emit(emptyList()) }
            .collect { value = it }
    }
    val purchases = loaded.orEmpty()
    val total = purchases.sumOf { it.total }
    val planned = purchases.sumOf { p -> p.lines.filter { it.planned }.sumOf { it.price } }
    val unplanned = purchases.sumOf { p -> p.lines.filter { !it.planned }.sumOf { it.price } }
    val title = month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))

    ScreenScaffold(title = stringResource(R.string.month_purchases_title), onBack = { nav.popBackStack() }) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "header") {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(BrandGradient).padding(vertical = 12.dp, horizontal = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { monthText = month.minusMonths(1).toString() }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.month_previous), tint = Color.White)
                        }
                        Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        IconButton(onClick = { monthText = month.plusMonths(1).toString() }, enabled = month < thisMonth) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.month_next),
                                tint = if (month < thisMonth) Color.White else Color.White.copy(alpha = 0.3f),
                            )
                        }
                    }
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(Formats.money(total), color = Color.White, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                        Text(
                            pluralStringResource(R.plurals.month_purchases_count, purchases.size, purchases.size),
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (purchases.isNotEmpty()) {
                            Text(
                                stringResource(R.string.month_purchases_split, Formats.money(planned), Formats.money(unplanned)),
                                color = Color.White.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
            when {
                loaded == null -> item(key = "loading") {
                    Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
                }
                purchases.isEmpty() -> item(key = "empty") {
                    EmptyState(Icons.Default.ShoppingCart, stringResource(R.string.month_purchases_empty, title))
                }
            }
            items(purchases, key = { it.id }) { purchase ->
                Card(
                    onClick = { nav.navigate(Routes.purchase(purchase.id)) { launchSingleTop = true } },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(purchase.shopName ?: stringResource(R.string.unknown), fontWeight = FontWeight.SemiBold)
                            Text(
                                listOf(
                                    Formats.date(purchase.date),
                                    stringResource(if (purchase.source == Purchase.SOURCE_BILL) R.string.bills_source_bill else R.string.bills_source_manual),
                                    pluralStringResource(R.plurals.bills_lines, purchase.lines.size, purchase.lines.size),
                                ).joinToString(stringResource(R.string.bills_separator)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(Formats.money(purchase.total), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
