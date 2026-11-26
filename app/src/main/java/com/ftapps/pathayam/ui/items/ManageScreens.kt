package com.ftapps.pathayam.ui.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.filled.DateRange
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.ActivityEntry
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.data.model.Purchase
import com.ftapps.pathayam.data.model.Subcategory
import com.ftapps.pathayam.data.snapshotsFlow
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.Units
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.TextInputDialog
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.util.Formats
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun BinScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val bin by container.store.binItems.collectAsStateWithLifecycle()
    val actions = rememberItemActions(session)
    var confirmEmpty by remember { mutableStateOf(false) }
    var purgeTarget by remember { mutableStateOf<Item?>(null) }
    ScreenScaffold(
        title = stringResource(R.string.bin_title),
        onBack = { nav.popBackStack() },
        actions = {
            if (bin.isNotEmpty()) TextButton(onClick = { confirmEmpty = true }) { Text(stringResource(R.string.bin_empty_all)) }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text(stringResource(R.string.bin_body, session.household.recycleBinDays), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (bin.isEmpty()) item { EmptyState(Icons.Default.Delete, stringResource(R.string.bin_empty)) }
            items(bin, key = { it.id }) { item ->
                Card(shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ItemThumb(session.hid, item, 44.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(item.name, fontWeight = FontWeight.SemiBold)
                            item.deletedAt?.let { Text(stringResource(R.string.bin_deleted_on, Formats.date(it)), style = MaterialTheme.typography.bodySmall) }
                        }
                        TextButton(onClick = { actions.restore(item) }) { Text(stringResource(R.string.bin_restore)) }
                        IconButton(onClick = { purgeTarget = item }) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.bin_delete_forever)) }
                    }
                }
            }
        }
    }
    if (confirmEmpty) {
        ConfirmDialog(
            title = stringResource(R.string.bin_empty_all),
            message = stringResource(R.string.bin_empty_confirm),
            confirmLabel = stringResource(R.string.bin_delete_forever),
            destructive = true,
            onConfirm = { confirmEmpty = false; actions.purge(bin) },
            onDismiss = { confirmEmpty = false },
        )
    }
    purgeTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.bin_delete_forever),
            message = target.name,
            confirmLabel = stringResource(R.string.bin_delete_forever),
            destructive = true,
            onConfirm = { purgeTarget = null; actions.purge(listOf(target)) },
            onDismiss = { purgeTarget = null },
        )
    }
}

@Composable
fun MergeScreen(nav: NavHostController, session: SessionState.Ready, sourceId: String) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val actions = rememberItemActions(session)
    val scope = rememberCoroutineScope()
    val source = items.firstOrNull { it.id == sourceId }
    var query by rememberSaveable { mutableStateOf("") }
    var target by remember { mutableStateOf<Item?>(null) }
    var mismatch by remember { mutableStateOf<String?>(null) }
    ScreenScaffold(title = stringResource(R.string.merge_title, source?.name.orEmpty()), onBack = { nav.popBackStack() }) { padding ->
        if (source == null) return@ScreenScaffold
        val candidates = items.filter { it.id != source.id && (query.isBlank() || it.name.contains(query, ignoreCase = true)) }.sortedBy { it.name.lowercase() }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            item {
                Text(stringResource(R.string.merge_body, source.name), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.items_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
                mismatch?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            items(candidates, key = { it.id }) { candidate ->
                ListItem(
                    leadingContent = { ItemThumb(session.hid, candidate, 40.dp) },
                    headlineContent = { Text(candidate.name) },
                    supportingContent = { Text(Formats.quantity(candidate.quantity, candidate.unit)) },
                    modifier = Modifier.padding(vertical = 2.dp).then(Modifier),
                    trailingContent = { TextButton(onClick = { target = candidate }) { Text(stringResource(R.string.action_confirm)) } },
                )
            }
        }
    }
    val chosen = target
    if (chosen != null && source != null) {
        ConfirmDialog(
            title = stringResource(R.string.merge_confirm_title, chosen.name),
            message = stringResource(R.string.merge_body, source.name),
            confirmLabel = stringResource(R.string.action_confirm),
            onConfirm = {
                target = null
                val a = UnitKey.fromKey(source.unit)
                val b = UnitKey.fromKey(chosen.unit)
                if (a == null || b == null || !Units.compatible(a, b)) {
                    mismatch = "${source.unit} / ${chosen.unit}"
                } else {
                    scope.launch {
                        if (actions.merge(source, chosen)) {
                            nav.navigate(Routes.item(chosen.id)) { popUpTo(Routes.ITEM) { inclusive = true }; launchSingleTop = true }
                        }
                    }
                }
            },
            onDismiss = { target = null },
        )
    }
    mismatch?.let { pair ->
        val parts = pair.split(" / ")
        ConfirmDialog(
            title = stringResource(R.string.item_merge),
            message = stringResource(R.string.merge_unit_mismatch, parts.getOrElse(0) { "" }, parts.getOrElse(1) { "" }),
            confirmLabel = stringResource(R.string.action_ok),
            onConfirm = { mismatch = null },
            onDismiss = { mismatch = null },
        )
    }
}

@Composable
fun CategoriesScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val categories by container.store.categories.collectAsStateWithLifecycle()
    val items by container.store.items.collectAsStateWithLifecycle()
    val allItems by container.store.allItems.collectAsStateWithLifecycle()
    val actions = rememberListActions(session)
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Category?>(null) }
    var deleting by remember { mutableStateOf<Category?>(null) }
    var addingSub by remember { mutableStateOf<Category?>(null) }
    var renamingSub by remember { mutableStateOf<Pair<Category, Subcategory>?>(null) }
    var deletingSub by remember { mutableStateOf<Pair<Category, Subcategory>?>(null) }
    ScreenScaffold(
        title = stringResource(R.string.categories_title),
        onBack = { nav.popBackStack() },
        floatingActionButton = { FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.categories_add)) } },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            val movable = categories.filter { it.id != Category.OTHER_ID }
            items(categories, key = { it.id }) { category ->
                val index = movable.indexOf(category)
                val canMove = category.id != Category.OTHER_ID
                Column {
                    ListItem(
                        headlineContent = { Text(category.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text("${items.count { it.categoryId == category.id }}") },
                        trailingContent = {
                            OverflowActions(
                                listOfNotNull(
                                    if (canMove) MenuAction(stringResource(R.string.categories_move_up), Icons.Default.KeyboardArrowUp, index > 0) {
                                        actions.reorder(movable.toMutableList().apply { add(index - 1, removeAt(index)) })
                                    } else null,
                                    if (canMove) MenuAction(stringResource(R.string.categories_move_down), Icons.Default.KeyboardArrowDown, index in 0 until movable.lastIndex) {
                                        actions.reorder(movable.toMutableList().apply { add(index + 1, removeAt(index)) })
                                    } else null,
                                    MenuAction(stringResource(R.string.action_rename), Icons.Default.Edit) { renaming = category },
                                    if (canMove) MenuAction(stringResource(R.string.action_delete), Icons.Default.Delete) { deleting = category } else null,
                                ),
                            )
                        },
                    )
                    category.subcategories.forEach { sub ->
                        ListItem(
                            headlineContent = { Text(stringResource(R.string.categories_sub_row, sub.name)) },
                            modifier = Modifier.padding(start = 24.dp),
                            trailingContent = {
                                OverflowActions(
                                    listOf(
                                        MenuAction(stringResource(R.string.action_rename), Icons.Default.Edit) { renamingSub = category to sub },
                                        MenuAction(stringResource(R.string.action_delete), Icons.Default.Delete) { deletingSub = category to sub },
                                    ),
                                )
                            },
                        )
                    }
                    TextButton(onClick = { addingSub = category }, modifier = Modifier.padding(start = 32.dp)) { Text(stringResource(R.string.categories_add_sub)) }
                    HorizontalDivider()
                }
            }
        }
    }
    if (adding) TextInputDialog(stringResource(R.string.categories_add), stringResource(R.string.item_name), onConfirm = { adding = false; actions.addCategory(it, categories.size) }, onDismiss = { adding = false })
    renaming?.let { c -> TextInputDialog(stringResource(R.string.action_rename), stringResource(R.string.item_name), c.name, onConfirm = { renaming = null; actions.renameCategory(c, it) }, onDismiss = { renaming = null }) }
    deleting?.let { c ->
        ConfirmDialog(stringResource(R.string.categories_delete_title, c.name), stringResource(R.string.categories_delete_body), stringResource(R.string.action_delete),
            onConfirm = { deleting = null; actions.deleteCategory(c, allItems) }, onDismiss = { deleting = null }, destructive = true)
    }
    addingSub?.let { c -> TextInputDialog(stringResource(R.string.categories_add_sub), stringResource(R.string.item_name), onConfirm = { addingSub = null; actions.addSubcategory(c, it) }, onDismiss = { addingSub = null }) }
    renamingSub?.let { (c, s) -> TextInputDialog(stringResource(R.string.action_rename), stringResource(R.string.item_name), s.name, onConfirm = { renamingSub = null; actions.renameSubcategory(c, s, it) }, onDismiss = { renamingSub = null }) }
    deletingSub?.let { (c, s) ->
        ConfirmDialog(stringResource(R.string.categories_delete_title, s.name), stringResource(R.string.categories_sub_delete_body), stringResource(R.string.action_delete),
            onConfirm = { deletingSub = null; actions.deleteSubcategory(c, s, allItems) }, onDismiss = { deletingSub = null }, destructive = true)
    }
}

class MenuAction(val label: String, val icon: ImageVector, val enabled: Boolean = true, val onClick: () -> Unit)

@Composable
fun OverflowActions(entries: List<MenuAction>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            entries.forEach { entry ->
                DropdownMenuItem(
                    text = { Text(entry.label) },
                    leadingIcon = { Icon(entry.icon, contentDescription = null) },
                    enabled = entry.enabled,
                    onClick = { open = false; entry.onClick() },
                )
            }
        }
    }
}

@Composable
fun SearchScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val templates by container.store.templates.collectAsStateWithLifecycle()
    val dishes by container.store.dishes.collectAsStateWithLifecycle()
    val refills by container.store.refills.collectAsStateWithLifecycle()
    val appliances by container.store.appliances.collectAsStateWithLifecycle()
    val loans by container.store.loans.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val purchases by produceState(initialValue = emptyList<Purchase>(), session.hid) {
        value = runCatching {
            Fs.purchases(session.hid).orderBy("date", Query.Direction.DESCENDING).limit(300).get().await().documents.map(Purchase::from)
        }.getOrDefault(emptyList())
    }
    val q = query.trim().lowercase()
    fun hit(text: String?) = q.isNotEmpty() && text?.lowercase()?.contains(q) == true
    ScreenScaffold(title = stringResource(R.string.search_title), onBack = { nav.popBackStack() }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }
            val itemHits = items.filter { hit(it.name) || hit(it.location) || hit(it.notes) }
            val shopHits = shops.filter { s -> hit(s.name) || s.aliases.any { hit(it) } }
            val listHits = templates.filter { hit(it.name) }.map { it.id to it.name } + dishes.filter { hit(it.name) }.map { "d:" + it.id to it.name }
            val purchaseHits = purchases.filter { p -> hit(p.shopName) || p.lines.any { hit(it.name) || hit(it.text) } }
            val trackerHits = refills.filter { hit(it.name) }.map { it.name } + appliances.filter { hit(it.name) }.map { it.name } +
                loans.filter { hit(it.what) || hit(it.withWhom) }.map { "${it.what} · ${it.withWhom}" }
            if (q.isNotEmpty() && itemHits.isEmpty() && shopHits.isEmpty() && listHits.isEmpty() && purchaseHits.isEmpty() && trackerHits.isEmpty()) {
                item { EmptyState(Icons.Default.Search, stringResource(R.string.search_nothing)) }
            }
            if (itemHits.isNotEmpty()) item { SectionTitle(stringResource(R.string.search_items)) }
            items(itemHits, key = { "i" + it.id }) { found ->
                ListItem(
                    leadingContent = { ItemThumb(session.hid, found, 40.dp) },
                    headlineContent = { Text(found.name) },
                    supportingContent = { Text(listOfNotNull(Formats.quantity(found.quantity, found.unit), found.location).joinToString(" · ")) },
                    modifier = Modifier.clickableNav { nav.navigateSingle(Routes.item(found.id)) },
                )
            }
            if (shopHits.isNotEmpty()) item { SectionTitle(stringResource(R.string.search_shops)) }
            items(shopHits, key = { "s" + it.id }) { shop ->
                ListItem(headlineContent = { Text(shop.name) }, modifier = Modifier.clickableNav { nav.navigateSingle(Routes.SHOPS) })
            }
            if (listHits.isNotEmpty()) item { SectionTitle(stringResource(R.string.search_lists)) }
            items(listHits, key = { "l" + it.first }) { (id, name) ->
                ListItem(headlineContent = { Text(name) }, modifier = Modifier.clickableNav {
                    nav.navigateSingle(if (id.startsWith("d:")) Routes.dish(id.removePrefix("d:")) else Routes.template(id))
                })
            }
            if (purchaseHits.isNotEmpty()) item { SectionTitle(stringResource(R.string.search_purchases)) }
            items(purchaseHits, key = { "p" + it.id }) { purchase ->
                ListItem(
                    headlineContent = { Text(purchase.shopName ?: stringResource(R.string.unknown)) },
                    supportingContent = { Text("${Formats.date(purchase.date)} · ${Formats.money(purchase.total)}") },
                    modifier = Modifier.clickableNav { nav.navigateSingle(Routes.purchase(purchase.id)) },
                )
            }
            if (trackerHits.isNotEmpty()) item { SectionTitle(stringResource(R.string.search_trackers)) }
            items(trackerHits) { name ->
                ListItem(headlineContent = { Text(name) }, modifier = Modifier.clickableNav { nav.navigateSingle(Routes.TRACKERS) })
            }
        }
    }
}

fun Modifier.clickableNav(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)

@Composable
fun ActivityScreen(nav: NavHostController, session: SessionState.Ready) {
    val entries by produceState(initialValue = emptyList<ActivityEntry>(), session.hid) {
        Fs.activity(session.hid).orderBy("at", Query.Direction.DESCENDING).limit(300).snapshotsFlow()
            .map { snap -> snap.documents.map(ActivityEntry::from) }
            .catch { emit(emptyList()) }
            .collect { value = it }
    }
    val memberIds = remember(session.members) { session.members.map { it.uid }.toSet() }
    val formerMember = stringResource(R.string.former_member)
    ScreenScaffold(title = stringResource(R.string.activity_title), onBack = { nav.popBackStack() }) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text(stringResource(R.string.activity_kept), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (entries.isEmpty()) item { EmptyState(Icons.Default.DateRange, stringResource(R.string.activity_empty)) }
            items(entries, key = { it.id }) { entry ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        val who = if (entry.by in memberIds) entry.byName else formerMember
                        Text("$who ${stringResource(activityLabel(entry.action), entry.target)}", style = MaterialTheme.typography.bodyMedium)
                        Text(entry.at?.let(Formats::dateTime).orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
