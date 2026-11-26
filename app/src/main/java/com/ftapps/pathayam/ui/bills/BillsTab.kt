package com.ftapps.pathayam.ui.bills

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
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
import com.ftapps.pathayam.ui.main.BottomTabs
import com.ftapps.pathayam.ui.main.HouseholdTopBar
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.ui.main.SyncBanner
import com.ftapps.pathayam.util.Formats
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillsTabScreen(nav: NavHostController, session: SessionState.Ready) {
    val purchases by produceState(initialValue = emptyList<Purchase>(), session.hid) {
        Fs.purchases(session.hid).orderBy("date", Query.Direction.DESCENDING).limit(200).snapshotsFlow()
            .map { snap -> snap.documents.map(Purchase::from).sortedWith(compareByDescending<Purchase> { it.date }.thenByDescending { it.at }) }
            .catch { emit(emptyList()) }
            .collect { value = it }
    }
    Scaffold(
        topBar = { HouseholdTopBar(session, stringResource(R.string.bills_title), onAddHousehold = { nav.navigate(Routes.HOUSEHOLD_ADD) { launchSingleTop = true } }, onBack = { nav.popBackStack() }) },
        bottomBar = { BottomTabs(nav) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate(Routes.SCAN) { launchSingleTop = true } },
                icon = { Icon(painterResource(R.drawable.ic_camera), contentDescription = null) },
                text = { Text(stringResource(R.string.bills_scan)) },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SyncBanner() }
            item {
                FlowRow(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OutlinedButton(onClick = { nav.navigate(Routes.MANUAL_PURCHASE) { launchSingleTop = true } }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.bills_manual))
                    }
                    OutlinedButton(onClick = { nav.navigate(Routes.MONEY) { launchSingleTop = true } }) { Text(stringResource(R.string.more_money)) }
                }
            }
            if (purchases.isEmpty()) item { EmptyState(Icons.Default.Add, stringResource(R.string.bills_empty), stringResource(R.string.bills_empty_body)) }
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
                                    pluralItems(purchase.lines.size),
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

@Composable
private fun pluralItems(count: Int): String = androidx.compose.ui.res.pluralStringResource(R.plurals.bills_lines, count, count)
