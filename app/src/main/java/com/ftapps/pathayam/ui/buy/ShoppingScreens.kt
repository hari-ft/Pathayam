package com.ftapps.pathayam.ui.buy

import com.ftapps.pathayam.ui.main.BottomTabs
import com.ftapps.pathayam.ui.main.LocalOpenDrawer
import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Shop
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.navigateSingle
import com.ftapps.pathayam.ui.items.rememberItemActions
import com.ftapps.pathayam.ui.items.rememberListActions
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.util.Formats

@Composable
fun ShoppingModeScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val actions = rememberItemActions(session)
    val context = LocalContext.current
    var finish by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    val onList = items.filter { it.onBuyList && !it.archived }
    val groups = groupByShop(onList, shops)
    val inCart = onList.filter { it.inCart }
    val cartTotal = estimate(inCart)
    ScreenScaffold(
        title = stringResource(R.string.shopping_title),
        onBack = null,
        onMenu = LocalOpenDrawer.current,
        actions = { TextButton(onClick = { nav.navigateSingle(Routes.PACK) }) { Text(stringResource(R.string.shopping_pack_calc)) } },
        bottomBar = {
            Column {
                if (onList.isNotEmpty()) Surface(tonalElevation = 6.dp) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.shopping_in_cart, inCart.size, onList.size), fontWeight = FontWeight.Bold)
                        Text(stringResource(R.string.shopping_running_total, Formats.money(cartTotal.total)), style = MaterialTheme.typography.bodyMedium)
                        if (cartTotal.unknownCount > 0) Text(stringResource(R.string.buy_estimate_unknown, cartTotal.unknownCount), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { finish = true }, enabled = inCart.isNotEmpty()) { Text(stringResource(R.string.shopping_finish)) }
                }
                }
                BottomTabs(nav)
            }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
            if (onList.isEmpty()) item { EmptyState(Icons.Default.ShoppingCart, stringResource(R.string.buy_empty)) }
            groups.forEach { group ->
                item { SectionTitle(group.shop?.name ?: stringResource(R.string.buy_any_shop)) }
                items(group.items, key = { it.id }) { item ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = if (item.inCart) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { actions.setInCart(item, !item.inCart) },
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = item.inCart, onCheckedChange = { actions.setInCart(item, it) }, modifier = Modifier.scale(1.6f).padding(8.dp))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(
                                    item.name,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    textDecoration = if (item.inCart) TextDecoration.LineThrough else TextDecoration.None,
                                )
                                Text(Formats.quantity(item.neededQuantity, item.unit), style = MaterialTheme.typography.bodyLarge)
                            }
                            item.lastPrice?.let { Text(Formats.money(it * maxOf(item.neededQuantity, 1.0)), style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
            }
        }
    }
    if (finish) {
        AlertDialog(
            onDismissRequest = { finish = false },
            title = { Text(stringResource(R.string.shopping_finish_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.shopping_finish_body))
                    Button(onClick = { finish = false; nav.navigateSingle(Routes.SCAN) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.shopping_scan_bill)) }
                    OutlinedButton(onClick = { finish = false; nav.navigateSingle(Routes.MANUAL_PURCHASE) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.shopping_no_bill)) }
                    TextButton(onClick = { finish = false; actions.clearCart(onList) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.shopping_clear_cart)) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { finish = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

@Composable
fun ShopsScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val items by container.store.allItems.collectAsStateWithLifecycle()
    val actions = rememberListActions(session)
    var editing by remember { mutableStateOf<Shop?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Shop?>(null) }
    ScreenScaffold(
        title = stringResource(R.string.shops_title),
        onBack = { nav.popBackStack() },
        floatingActionButton = { FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.shops_add)) } },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            if (shops.isEmpty()) item { EmptyState(Icons.Default.ShoppingCart, stringResource(R.string.shops_empty)) }
            items(shops, key = { it.id }) { shop ->
                ListItem(
                    headlineContent = { Text(shop.name, fontWeight = FontWeight.SemiBold) },
                    supportingContent = { if (shop.aliases.isNotEmpty()) Text(shop.aliases.joinToString(", ")) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { editing = shop }) { Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit)) }
                            IconButton(onClick = { deleting = shop }) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete)) }
                        }
                    },
                )
            }
        }
    }
    if (adding || editing != null) {
        ShopDialog(editing, onDismiss = { adding = false; editing = null }) { name, aliases ->
            val target = editing
            if (target == null) actions.addShop(name, aliases) else actions.updateShop(target, name, aliases)
            adding = false
            editing = null
        }
    }
    deleting?.let { shop ->
        ConfirmDialog(
            stringResource(R.string.shops_delete_title, shop.name), stringResource(R.string.shops_delete_body), stringResource(R.string.action_delete),
            onConfirm = { deleting = null; actions.deleteShop(shop, items) }, onDismiss = { deleting = null }, destructive = true,
        )
    }
}

@Composable
private fun ShopDialog(shop: Shop?, onDismiss: () -> Unit, onSave: (String, List<String>) -> Unit) {
    var name by rememberSaveable(shop?.id) { mutableStateOf(shop?.name.orEmpty()) }
    var aliases by rememberSaveable(shop?.id) { mutableStateOf(shop?.aliases?.joinToString(", ").orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (shop == null) R.string.shops_add else R.string.action_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text(stringResource(R.string.shops_name)) }, singleLine = true)
                OutlinedTextField(
                    value = aliases,
                    onValueChange = { aliases = it.take(300) },
                    label = { Text(stringResource(R.string.shops_aliases)) },
                    supportingText = { Text(stringResource(R.string.shops_aliases_hint)) },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, aliases.split(",")) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
fun CircleCount(count: Int) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary) {
        Text("$count", color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp).size(16.dp))
    }
}
