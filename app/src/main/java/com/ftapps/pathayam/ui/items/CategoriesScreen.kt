package com.ftapps.pathayam.ui.items

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.Subcategory
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.TextInputDialog
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.ui.main.navigateSingle

private class CategoryCounts(val items: Int, val bySub: Map<String, Int>)

@Composable
fun CategoriesScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val categories by container.store.categories.collectAsStateWithLifecycle()
    val items by container.store.items.collectAsStateWithLifecycle()
    val allItems by container.store.allItems.collectAsStateWithLifecycle()
    val actions = rememberListActions(session)
    var query by rememberSaveable { mutableStateOf("") }
    var reordering by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(listOf<String>()) }
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Category?>(null) }
    var deleting by remember { mutableStateOf<Category?>(null) }
    var addingSub by remember { mutableStateOf<Category?>(null) }
    var renamingSub by remember { mutableStateOf<Pair<Category, Subcategory>?>(null) }
    var deletingSub by remember { mutableStateOf<Pair<Category, Subcategory>?>(null) }

    val counts = remember(items) {
        items.groupBy { it.categoryId }.mapValues { (_, list) ->
            CategoryCounts(list.size, list.mapNotNull { it.subcategoryId }.groupingBy { it }.eachCount())
        }
    }
    val movable = categories.filter { it.id != Category.OTHER_ID }
    val needle = query.trim()
    val shown = if (needle.isEmpty() || reordering) categories else categories.filter { category ->
        category.name.contains(needle, ignoreCase = true) || category.subcategories.any { it.name.contains(needle, ignoreCase = true) }
    }
    val subTotal = categories.sumOf { it.subcategories.size }

    fun viewItems(category: Category) {
        container.pendingItemCategory.value = category.id
        nav.navigateSingle(Routes.ITEMS)
    }

    ScreenScaffold(
        title = stringResource(R.string.categories_title),
        onBack = { nav.popBackStack() },
        actions = {
            TextButton(onClick = { reordering = !reordering }, enabled = movable.size > 1 || reordering) {
                Text(stringResource(if (reordering) R.string.categories_reorder_done else R.string.categories_reorder))
            }
        },
        floatingActionButton = {
            if (!reordering) {
                ExtendedFloatingActionButton(
                    onClick = { adding = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.categories_add)) },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "summary") {
                SummaryCard(categories.size, subTotal, items.size)
            }
            if (reordering) {
                item(key = "reorder_hint") {
                    Text(
                        stringResource(R.string.categories_reorder_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                item(key = "search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.categories_search)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) { Icon(Icons.Default.Clear, contentDescription = stringResource(R.string.action_clear)) }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (shown.isEmpty()) {
                item(key = "empty") {
                    EmptyState(Icons.Default.Search, stringResource(R.string.categories_no_match, needle))
                }
            }
            items(shown, key = { it.id }) { category ->
                val index = movable.indexOf(category)
                val isOther = category.id == Category.OTHER_ID
                val subMatch = needle.isNotEmpty() && category.subcategories.any { it.name.contains(needle, ignoreCase = true) }
                val open = !reordering && (category.id in expanded || subMatch)
                CategoryCard(
                    category = category,
                    colorIndex = if (isOther) -1 else index,
                    counts = counts[category.id],
                    isOther = isOther,
                    open = open,
                    reordering = reordering,
                    canMoveUp = !isOther && index > 0,
                    canMoveDown = !isOther && index in 0 until movable.lastIndex,
                    onToggle = { expanded = if (category.id in expanded) expanded - category.id else expanded + category.id },
                    onMoveUp = { actions.reorder(movable.toMutableList().apply { add(index - 1, removeAt(index)) }) },
                    onMoveDown = { actions.reorder(movable.toMutableList().apply { add(index + 1, removeAt(index)) }) },
                    onRename = { renaming = category },
                    onDelete = { deleting = category },
                    onViewItems = { viewItems(category) },
                    onAddSub = { addingSub = category },
                    onRenameSub = { renamingSub = category to it },
                    onDeleteSub = { deletingSub = category to it },
                )
            }
        }
    }

    if (adding) {
        TextInputDialog(stringResource(R.string.categories_add), stringResource(R.string.item_name), onConfirm = { name ->
            adding = false
            if (name.isNotBlank()) actions.addCategory(name, movable.size)
        }, onDismiss = { adding = false })
    }
    renaming?.let { c ->
        TextInputDialog(stringResource(R.string.action_rename), stringResource(R.string.item_name), c.name, onConfirm = { name ->
            renaming = null
            if (name.isNotBlank()) actions.renameCategory(c, name)
        }, onDismiss = { renaming = null })
    }
    deleting?.let { c ->
        val count = counts[c.id]?.items ?: 0
        ConfirmDialog(
            stringResource(R.string.categories_delete_title, c.name),
            if (count == 0) stringResource(R.string.categories_delete_empty) else pluralStringResource(R.plurals.categories_delete_moves, count, count),
            stringResource(R.string.action_delete),
            onConfirm = { deleting = null; actions.deleteCategory(c, allItems) },
            onDismiss = { deleting = null },
            destructive = true,
        )
    }
    addingSub?.let { c ->
        TextInputDialog(stringResource(R.string.categories_add_sub), stringResource(R.string.item_name), onConfirm = { name ->
            addingSub = null
            if (name.isNotBlank()) {
                actions.addSubcategory(c, name)
                if (c.id !in expanded) expanded = expanded + c.id
            }
        }, onDismiss = { addingSub = null })
    }
    renamingSub?.let { (c, s) ->
        TextInputDialog(stringResource(R.string.action_rename), stringResource(R.string.item_name), s.name, onConfirm = { name ->
            renamingSub = null
            if (name.isNotBlank()) actions.renameSubcategory(c, s, name)
        }, onDismiss = { renamingSub = null })
    }
    deletingSub?.let { (c, s) ->
        ConfirmDialog(
            stringResource(R.string.categories_delete_title, s.name),
            stringResource(R.string.categories_sub_delete_body),
            stringResource(R.string.action_delete),
            onConfirm = { deletingSub = null; actions.deleteSubcategory(c, s, allItems) },
            onDismiss = { deletingSub = null },
            destructive = true,
        )
    }
}

@Composable
private fun SummaryCard(categories: Int, subcategories: Int, items: Int) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            SummaryValue(categories, pluralStringResource(R.plurals.categories_stat_categories, categories))
            SummaryValue(subcategories, pluralStringResource(R.plurals.categories_stat_subcategories, subcategories))
            SummaryValue(items, pluralStringResource(R.plurals.categories_stat_items, items))
        }
    }
}

@Composable
private fun SummaryValue(value: Int, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun avatarColors(index: Int): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when {
        index < 0 -> scheme.surfaceVariant to scheme.onSurfaceVariant
        index % 3 == 0 -> scheme.primaryContainer to scheme.onPrimaryContainer
        index % 3 == 1 -> scheme.secondaryContainer to scheme.onSecondaryContainer
        else -> scheme.tertiaryContainer to scheme.onTertiaryContainer
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryCard(
    category: Category,
    colorIndex: Int,
    counts: CategoryCounts?,
    isOther: Boolean,
    open: Boolean,
    reordering: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onViewItems: () -> Unit,
    onAddSub: () -> Unit,
    onRenameSub: (Subcategory) -> Unit,
    onDeleteSub: (Subcategory) -> Unit,
) {
    val (avatarBg, avatarFg) = avatarColors(colorIndex)
    val itemCount = counts?.items ?: 0
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !reordering, onClick = onToggle).padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(avatarBg), contentAlignment = Alignment.Center) {
                Text(
                    category.name.trim().take(1).uppercase().ifEmpty { "?" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = avatarFg,
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(category.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(
                        pluralStringResource(R.plurals.categories_stat_items, itemCount, itemCount),
                        pluralStringResource(R.plurals.categories_card_subs, category.subcategories.size, category.subcategories.size),
                    ).joinToString(stringResource(R.string.bills_separator)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isOther) {
                    Text(stringResource(R.string.categories_other_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (reordering) {
                if (!isOther) {
                    IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.categories_move_up))
                    }
                    IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(R.string.categories_move_down))
                    }
                }
            } else {
                Icon(
                    if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OverflowActions(
                    listOfNotNull(
                        MenuAction(stringResource(R.string.categories_view_items), Icons.Default.List, itemCount > 0, onViewItems),
                        MenuAction(stringResource(R.string.categories_add_sub), Icons.Default.Add, onClick = onAddSub),
                        MenuAction(stringResource(R.string.action_rename), Icons.Default.Edit, onClick = onRename),
                        if (!isOther) MenuAction(stringResource(R.string.action_delete), Icons.Default.Delete, onClick = onDelete) else null,
                    ),
                )
            }
        }
        AnimatedVisibility(visible = open) {
            Column(Modifier.fillMaxWidth().padding(start = 72.dp, end = 14.dp, bottom = 14.dp)) {
                if (category.subcategories.isEmpty()) {
                    Text(
                        stringResource(R.string.categories_no_subs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    category.subcategories.forEach { sub ->
                        SubcategoryChip(sub, counts?.bySub?.get(sub.id) ?: 0, { onRenameSub(sub) }, { onDeleteSub(sub) })
                    }
                    AssistChip(
                        onClick = onAddSub,
                        label = { Text(stringResource(R.string.categories_add_sub)) },
                        leadingIcon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
                Spacer(Modifier.size(2.dp))
            }
        }
    }
}

@Composable
private fun SubcategoryChip(sub: Subcategory, count: Int, onRename: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        AssistChip(
            onClick = { menu = true },
            label = { Text(stringResource(R.string.categories_sub_chip, sub.name, count), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_rename)) },
                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                onClick = { menu = false; onRename() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_delete)) },
                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                onClick = { menu = false; onDelete() },
            )
        }
    }
}
