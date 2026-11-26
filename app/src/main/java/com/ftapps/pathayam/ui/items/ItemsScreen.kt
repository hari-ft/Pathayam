package com.ftapps.pathayam.ui.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.main.BottomTabs
import com.ftapps.pathayam.ui.main.HouseholdTopBar
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.ui.main.SyncBanner
import com.ftapps.pathayam.util.Formats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

enum class ItemFilter(val label: Int) {
    ALL(R.string.filter_all),
    FAVOURITES(R.string.filter_favourites),
    RECENT(R.string.filter_recent),
    OUT(R.string.filter_low),
    ARCHIVED(R.string.filter_archived),
}

enum class ItemSort(val label: Int) {
    NAME(R.string.sort_name),
    UPDATED(R.string.sort_updated),
    QUANTITY(R.string.sort_quantity),
    CATEGORY(R.string.sort_category),
}

fun filterItems(items: List<Item>, query: String, filter: ItemFilter, categoryId: String?, sort: ItemSort, categories: List<Category>): List<Item> {
    val q = query.trim().lowercase()
    var list = items.filter { item ->
        val matchesQuery = q.isEmpty() || item.name.lowercase().contains(q) ||
            item.location?.lowercase()?.contains(q) == true || item.notes?.lowercase()?.contains(q) == true
        val matchesFilter = when (filter) {
            ItemFilter.ARCHIVED -> item.archived
            ItemFilter.FAVOURITES -> !item.archived && item.favourite
            ItemFilter.OUT -> !item.archived && item.quantity <= 0.0
            else -> !item.archived
        }
        matchesQuery && matchesFilter && (categoryId == null || item.categoryId == categoryId)
    }
    if (filter == ItemFilter.RECENT) return list.sortedByDescending { it.updated }.take(RECENT_COUNT)
    val order = categories.mapIndexed { index, category -> category.id to index }.toMap()
    list = when (sort) {
        ItemSort.NAME -> list.sortedBy { it.name.lowercase() }
        ItemSort.UPDATED -> list.sortedByDescending { it.updated }
        ItemSort.QUANTITY -> list.sortedWith(compareBy({ it.quantity }, { it.name.lowercase() }))
        ItemSort.CATEGORY -> list.sortedWith(compareBy({ order[it.categoryId] ?: Int.MAX_VALUE }, { it.name.lowercase() }))
    }
    return list
}

private const val RECENT_COUNT = 15

@Composable
fun ItemsScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val categories by container.store.categories.collectAsStateWithLifecycle()
    val actions = rememberItemActions(session)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(ItemFilter.ALL) }
    var sort by rememberSaveable { mutableStateOf(ItemSort.NAME) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var categoryMenu by remember { mutableStateOf(false) }
    val shown = remember(items, query, filter, sort, categoryId, categories) { filterItems(items, query, filter, categoryId, sort, categories) }
    val categoryNames = remember(categories) { categories.associate { it.id to it.name } }
    val allItems by container.store.allItems.collectAsStateWithLifecycle()
    val entryHandle = remember(nav) { runCatching { nav.getBackStackEntry(Routes.ITEMS).savedStateHandle }.getOrNull() }
    val deletedFlow = remember(entryHandle) { entryHandle?.getStateFlow<String?>(DELETED_ITEM_ID, null) ?: MutableStateFlow<String?>(null) }
    val deletedId by deletedFlow.collectAsStateWithLifecycle()
    LaunchedEffect(deletedId) {
        val id = deletedId ?: return@LaunchedEffect
        val name = entryHandle?.get<String>(DELETED_ITEM_NAME).orEmpty()
        entryHandle?.remove<String>(DELETED_ITEM_ID)
        entryHandle?.remove<String>(DELETED_ITEM_NAME)
        val result = snackbar.showSnackbar(
            context.getString(R.string.item_deleted, name),
            actionLabel = context.getString(R.string.action_undo),
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) allItems.firstOrNull { it.id == id }?.let(actions::restore)
    }

    Scaffold(
        topBar = {
            HouseholdTopBar(session, stringResource(R.string.items_title), onAddHousehold = { nav.navigateSingle(Routes.HOUSEHOLD_ADD) }) {
                IconButton(onClick = { nav.navigateSingle(Routes.SEARCH) }) { Icon(Icons.Default.Search, contentDescription = stringResource(R.string.action_search)) }
                IconButton(onClick = { nav.navigateSingle(Routes.BULK) }) { Icon(painterResource(R.drawable.ic_mic), contentDescription = stringResource(R.string.items_bulk)) }
                IconButton(onClick = { sortMenu = true }) { Icon(painterResource(R.drawable.ic_sort), contentDescription = stringResource(R.string.sort_title)) }
                DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    ItemSort.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(stringResource(option.label), fontWeight = if (option == sort) FontWeight.Bold else FontWeight.Normal) },
                            onClick = { sort = option; sortMenu = false },
                        )
                    }
                }
            }
        },
        bottomBar = { BottomTabs(nav) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigateSingle(Routes.itemNew(query.takeIf { shown.isEmpty() })) },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.items_add)) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            SyncBanner()
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.items_search)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ItemFilter.entries.forEach { option ->
                    FilterChip(selected = filter == option, onClick = { filter = option }, label = { Text(stringResource(option.label)) })
                }
                Column {
                    FilterChip(
                        selected = categoryId != null,
                        onClick = { categoryMenu = true },
                        label = { Text(categoryId?.let { categoryNames[it] } ?: stringResource(R.string.filter_category)) },
                    )
                    DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.filter_all_categories)) }, onClick = { categoryId = null; categoryMenu = false })
                        categories.forEach { category ->
                            DropdownMenuItem(text = { Text(category.name) }, onClick = { categoryId = category.id; categoryMenu = false })
                        }
                    }
                }
            }
            if (shown.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.Add,
                    title = stringResource(if (items.isEmpty()) R.string.items_empty else R.string.items_no_match),
                    body = if (items.isEmpty()) stringResource(R.string.items_empty_body) else null,
                )
            }
            LazyColumn(contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { item ->
                    SwipeToDelete(onDelete = {
                        actions.softDelete(item)
                        scope.launch {
                            val result = snackbar.showSnackbar(
                                context.getString(R.string.item_deleted, item.name),
                                actionLabel = context.getString(R.string.action_undo),
                                duration = SnackbarDuration.Long,
                            )
                            if (result == SnackbarResult.ActionPerformed) actions.restore(item)
                        }
                    }) {
                        ItemRow(
                            hid = session.hid,
                            item = item,
                            categoryName = categoryNames[item.categoryId],
                            onClick = { nav.navigateSingle(Routes.item(item.id)) },
                            onPlus = { actions.changeQuantity(item, 1.0) },
                            onMinus = { if (item.quantity > 0) actions.changeQuantity(item, -minOf(1.0, item.quantity)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        onDismiss = { value -> if (value == SwipeToDismissBoxValue.EndToStart) onDelete() },
        backgroundContent = {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
            }
        },
    ) { content() }
}

@Composable
fun ItemRow(hid: String, item: Item, categoryName: String?, onClick: () -> Unit, onPlus: () -> Unit, onMinus: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            ItemThumb(hid, item, 52.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (item.favourite) Icon(Icons.Default.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                    if (item.pendingWrites) Icon(painterResource(R.drawable.ic_cloud_off), contentDescription = stringResource(R.string.not_synced), tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(16.dp))
                }
                val meta = listOfNotNull(categoryName, item.location).joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (item.onBuyList) {
                    Text(
                        stringResource(if (item.urgent) R.string.item_urgent else R.string.item_on_list),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            FilledTonalIconButton(onClick = onMinus, modifier = Modifier.size(36.dp), enabled = item.quantity > 0) {
                Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.item_decrease), modifier = Modifier.size(18.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(60.dp).clickable(onClick = onClick)) {
                Text(
                    Formats.plain(item.quantity),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (item.quantity <= 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text(item.unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalIconButton(onClick = onPlus, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.item_increase), modifier = Modifier.size(18.dp))
            }
        }
    }
}
