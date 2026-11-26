package com.ftapps.pathayam.ui.buy

import com.ftapps.pathayam.ui.main.navigateTab
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextOverflow
import com.ftapps.pathayam.ui.common.ConfirmDialog
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.data.model.Shop
import com.ftapps.pathayam.domain.money.RunningTotal
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.TextInputDialog
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.DropdownField
import com.ftapps.pathayam.ui.items.ItemThumb
import com.ftapps.pathayam.ui.items.navigateSingle
import com.ftapps.pathayam.ui.items.rememberItemActions
import com.ftapps.pathayam.ui.main.BottomTabs
import com.ftapps.pathayam.ui.main.HouseholdTopBar
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.ui.main.SyncBanner
import com.ftapps.pathayam.util.Formats

data class ShopGroup(val shop: Shop?, val items: List<Item>)

fun groupByShop(items: List<Item>, shops: List<Shop>): List<ShopGroup> {
    val byId = shops.associateBy { it.id }
    return items.groupBy { it.usualShopId?.takeIf { id -> id in byId } }
        .map { (shopId, list) -> ShopGroup(shopId?.let(byId::get), list.sortedWith(compareByDescending<Item> { it.urgent }.thenBy { it.name.lowercase() })) }
        .sortedWith(compareBy<ShopGroup> { it.shop == null }.thenBy { it.shop?.name?.lowercase() })
}

fun estimate(items: List<Item>): RunningTotal.Result =
    RunningTotal.of(items.map { RunningTotal.Entry(it.neededQuantity, it.lastPrice) })

fun shareBuyList(context: Context, householdName: String, groups: List<ShopGroup>) {
    val text = buildString {
        appendLine(context.getString(R.string.buy_share_header, householdName))
        groups.forEach { group ->
            appendLine()
            appendLine("*${group.shop?.name ?: context.getString(R.string.buy_any_shop)}*")
            group.items.forEach { item ->
                append("• ${item.name}")
                if (item.neededQuantity > 0) append(" – ${Formats.quantity(item.neededQuantity, item.unit)}")
                if (item.urgent) append(" ${context.getString(R.string.buy_share_urgent)}")
                appendLine()
            }
        }
    }.trim()
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    val whatsapp = Intent(send).setPackage("com.whatsapp")
    val target = if (whatsapp.resolveActivity(context.packageManager) != null) whatsapp else Intent.createChooser(send, null)
    context.startActivity(target)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuyListScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val actions = rememberItemActions(session)
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var neededFor by remember { mutableStateOf<Item?>(null) }
    var shopFor by remember { mutableStateOf<Item?>(null) }
    var takeOverFor by remember { mutableStateOf<Item?>(null) }
    val onList = remember(items) { items.filter { it.onBuyList && !it.archived } }
    val groups = remember(onList, shops) { groupByShop(onList, shops) }
    val total = remember(onList) { estimate(onList) }
    val suggestions = remember(query, items) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) emptyList() else items.filter { !it.onBuyList && it.name.lowercase().contains(q) }.take(6)
    }

    Scaffold(
        topBar = {
            HouseholdTopBar(session, stringResource(R.string.buy_title), onAddHousehold = { nav.navigateSingle(Routes.HOUSEHOLD_ADD) }) {
                IconButton(onClick = { shareBuyList(context, session.household.name, groups) }, enabled = onList.isNotEmpty()) {
                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.buy_share))
                }
            }
        },
        bottomBar = { BottomTabs(nav) },
        floatingActionButton = {
            if (onList.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { nav.navigateTab(Routes.SHOPPING) },
                    icon = { Icon(painterResource(R.drawable.ic_cart), contentDescription = null) },
                    text = { Text(stringResource(R.string.buy_shopping_mode)) },
                )
            }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp)) {
            item { SyncBanner() }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.buy_add_hint)) },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            }
            items(suggestions, key = { "s" + it.id }) { item ->
                Card(onClick = { actions.setOnBuyList(item, true); query = "" }, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ItemThumb(session.hid, item, 36.dp)
                        Text(item.name, modifier = Modifier.padding(start = 12.dp).weight(1f))
                        Icon(Icons.Default.Add, contentDescription = null)
                    }
                }
            }
            if (query.isNotBlank()) {
                item {
                    AssistChip(
                        onClick = { nav.navigateSingle(Routes.itemNew(query.trim(), buy = true)); query = "" },
                        label = { Text(stringResource(R.string.buy_create_new, query.trim())) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                    )
                }
            }
            item {
                FlowRow(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { nav.navigateSingle(Routes.TEMPLATES) }, label = { Text(stringResource(R.string.buy_templates)) })
                    AssistChip(onClick = { nav.navigateSingle(Routes.DISHES) }, label = { Text(stringResource(R.string.buy_dishes)) })
                    AssistChip(onClick = { nav.navigateSingle(Routes.SHOPS) }, label = { Text(stringResource(R.string.shops_title)) })
                }
            }
            if (onList.isEmpty()) {
                item { EmptyState(Icons.Default.Add, stringResource(R.string.buy_empty), stringResource(R.string.buy_empty_body)) }
            } else {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.buy_count, onList.size), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(stringResource(R.string.buy_estimate, Formats.money(total.total)), fontWeight = FontWeight.SemiBold)
                                if (total.unknownCount > 0) Text(stringResource(R.string.buy_estimate_unknown, total.unknownCount), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            groups.forEach { group ->
                item(key = "g" + (group.shop?.id ?: "any")) { SectionTitle(group.shop?.name ?: stringResource(R.string.buy_any_shop), Modifier.padding(top = 8.dp)) }
                items(group.items, key = { it.id }) { item ->
                    BuyRow(
                        hid = session.hid,
                        item = item,
                        myUid = session.profile.uid,
                        onOpen = { nav.navigateSingle(Routes.item(item.id)) },
                        onClaim = {
                            when (item.claimedBy) {
                                session.profile.uid -> actions.claim(item, false)
                                null -> actions.claim(item, true)
                                else -> takeOverFor = item
                            }
                        },
                        onUrgent = { actions.setUrgent(item, !item.urgent) },
                        onNeeded = { neededFor = item },
                        onShop = { shopFor = item },
                        onRemove = { actions.setOnBuyList(item, false) },
                    )
                }
            }
        }
    }
    neededFor?.let { item ->
        TextInputDialog(
            title = stringResource(R.string.buy_set_needed),
            label = stringResource(R.string.buy_quantity_in_unit, item.unit),
            initial = Formats.plain(item.neededQuantity),
            keyboardType = KeyboardType.Decimal,
            onConfirm = { value -> neededFor = null; value.replace(',', '.').toDoubleOrNull()?.let { actions.setNeeded(item, it) } },
            onDismiss = { neededFor = null },
        )
    }
    takeOverFor?.let { item ->
        val claimer = item.claimedByName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.former_member)
        ConfirmDialog(
            title = stringResource(R.string.buy_take_over_title),
            message = stringResource(R.string.buy_take_over_body, claimer, item.name),
            confirmLabel = stringResource(R.string.buy_take_over),
            onConfirm = { takeOverFor = null; actions.claim(item, true) },
            onDismiss = { takeOverFor = null },
        )
    }
    shopFor?.let { item ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { shopFor = null },
            title = { Text(stringResource(R.string.buy_set_shop)) },
            text = {
                DropdownField(
                    label = stringResource(R.string.item_usual_shop),
                    selected = shops.firstOrNull { it.id == item.usualShopId },
                    options = shops,
                    display = { it.name },
                    onSelect = { actions.setUsualShop(item, it?.id); shopFor = null },
                    allowNone = true,
                )
            },
            confirmButton = {},
        )
    }
}

@Composable
private fun BuyRow(
    hid: String,
    item: Item,
    myUid: String,
    onOpen: () -> Unit,
    onClaim: () -> Unit,
    onUrgent: () -> Unit,
    onNeeded: () -> Unit,
    onShop: () -> Unit,
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (item.urgent) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ItemThumb(hid, item, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.urgent) Icon(painterResource(R.drawable.ic_bolt), contentDescription = stringResource(R.string.item_urgent), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                    Text(item.name, fontWeight = FontWeight.SemiBold)
                }
                Text(stringResource(R.string.buy_needed, Formats.quantity(item.neededQuantity, item.unit)), style = MaterialTheme.typography.bodySmall)
                item.claimedBy?.let { by ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            if (by == myUid) stringResource(R.string.buy_claimed_by_you) else stringResource(R.string.buy_claimed_by, item.claimedByName.orEmpty()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            AssistChip(
                onClick = onClaim,
                label = {
                    Text(
                        when (item.claimedBy) {
                            null -> stringResource(R.string.buy_claim)
                            myUid -> stringResource(R.string.buy_unclaim)
                            else -> stringResource(R.string.buy_claimed_chip, item.claimedByName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.former_member))
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = Modifier.widthIn(max = 140.dp),
            )
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.buy_set_needed)) }, onClick = { menu = false; onNeeded() })
                DropdownMenuItem(text = { Text(stringResource(if (item.urgent) R.string.buy_unmark_urgent else R.string.buy_mark_urgent)) }, onClick = { menu = false; onUrgent() })
                DropdownMenuItem(text = { Text(stringResource(R.string.buy_set_shop)) }, onClick = { menu = false; onShop() })
                DropdownMenuItem(text = { Text(stringResource(R.string.buy_remove)) }, onClick = { menu = false; onRemove() })
            }
        }
    }
}
