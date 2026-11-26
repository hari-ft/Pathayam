package com.ftapps.pathayam.ui.buy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.data.model.ListLine
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.Units
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.navigateSingle
import com.ftapps.pathayam.ui.items.rememberItemActions
import com.ftapps.pathayam.ui.items.rememberListActions
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.util.Formats
import kotlinx.coroutines.launch

fun lineQuantityInItemUnit(line: ListLine, item: Item): Double? {
    val from = UnitKey.fromKey(line.unit) ?: return null
    val to = UnitKey.fromKey(item.unit) ?: return null
    return Units.convert(line.quantity, from, to)
}

@Composable
fun TemplatesScreen(nav: NavHostController, session: SessionState.Ready, dishes: Boolean) {
    val container = appContainer()
    val templates by container.store.templates.collectAsStateWithLifecycle()
    val dishList by container.store.dishes.collectAsStateWithLifecycle()
    val items by container.store.items.collectAsStateWithLifecycle()
    val itemActions = rememberItemActions(session)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val selected = remember { mutableStateListOf<String>() }
    val entries = if (dishes) dishList.map { Triple(it.id, it.name, it.lines) } else templates.map { Triple(it.id, it.name, it.lines) }
    val byId = items.associateBy { it.id }

    fun applyTemplate(lines: List<ListLine>) {
        val pairs = lines.mapNotNull { line -> byId[line.itemId]?.let { item -> lineQuantityInItemUnit(line, item)?.let { item to it } } }
        itemActions.addLinesToBuyList(pairs)
        scope.launch { snackbar.showSnackbar(context.getString(R.string.templates_applied, pairs.size)) }
    }

    fun mealToList() {
        val needed = mutableMapOf<String, Double>()
        dishList.filter { it.id in selected }.forEach { dish ->
            dish.lines.forEach { line ->
                val item = byId[line.itemId] ?: return@forEach
                val q = lineQuantityInItemUnit(line, item) ?: return@forEach
                needed[item.id] = (needed[item.id] ?: 0.0) + q
            }
        }
        val short = needed.mapNotNull { (id, required) ->
            val item = byId[id] ?: return@mapNotNull null
            val missing = required - item.quantity
            if (missing > 0) item to missing else null
        }
        if (short.isNotEmpty()) itemActions.addLinesToBuyList(short)
        selected.clear()
        scope.launch {
            snackbar.showSnackbar(
                if (short.isEmpty()) context.getString(R.string.dishes_meal_none) else context.getString(R.string.dishes_meal_done, short.size),
            )
        }
    }

    ScreenScaffold(
        title = stringResource(if (dishes) R.string.dishes_title else R.string.templates_title),
        onBack = { nav.popBackStack() },
        snackbarHostState = snackbar,
        floatingActionButton = {
            if (dishes && selected.isNotEmpty()) {
                ExtendedFloatingActionButton(onClick = ::mealToList, icon = { Icon(Icons.Default.List, contentDescription = null) }, text = { Text(stringResource(R.string.dishes_meal_to_list)) })
            } else {
                FloatingActionButton(onClick = { nav.navigateSingle(if (dishes) Routes.dish(NEW) else Routes.template(NEW)) }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(if (dishes) R.string.dishes_add else R.string.templates_add))
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text(stringResource(if (dishes) R.string.dishes_body else R.string.templates_body), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (entries.isEmpty()) item { EmptyState(Icons.Default.List, stringResource(if (dishes) R.string.dishes_empty else R.string.templates_empty)) }
            items(entries, key = { it.first }) { (id, name, lines) ->
                Card(onClick = { nav.navigateSingle(if (dishes) Routes.dish(id) else Routes.template(id)) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (dishes) {
                            Checkbox(checked = id in selected, onCheckedChange = { if (it) selected.add(id) else selected.remove(id) })
                        }
                        Column(Modifier.weight(1f)) {
                            Text(name, fontWeight = FontWeight.SemiBold)
                            Text(lines.mapNotNull { byId[it.itemId]?.name }.joinToString(", "), style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                        if (!dishes) TextButton(onClick = { applyTemplate(lines) }) { Text(stringResource(R.string.templates_apply)) }
                    }
                }
            }
        }
    }
}

const val NEW = "new"

val ListLinesSaver = listSaver<SnapshotStateList<ListLine>, Any>(
    save = { list -> list.flatMap { listOf(it.itemId, it.quantity, it.unit) } },
    restore = { flat -> flat.chunked(3).map { ListLine(it[0] as String, it[1] as Double, it[2] as String) }.toMutableStateList() },
)

val TextListSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)

@Composable
fun ListEditScreen(nav: NavHostController, session: SessionState.Ready, id: String, dish: Boolean) {
    val container = appContainer()
    val templates by container.store.templates.collectAsStateWithLifecycle()
    val dishList by container.store.dishes.collectAsStateWithLifecycle()
    val items by container.store.items.collectAsStateWithLifecycle()
    val actions = rememberListActions(session)
    val existing = if (dish) dishList.firstOrNull { it.id == id }?.let { it.name to it.lines } else templates.firstOrNull { it.id == id }?.let { it.name to it.lines }
    var name by rememberSaveable(id) { mutableStateOf("") }
    val lines = rememberSaveable(id, saver = ListLinesSaver) { mutableStateListOf<ListLine>() }
    val quantityTexts = rememberSaveable(id, saver = TextListSaver) { mutableStateListOf<String>() }
    var initialized by rememberSaveable(id) { mutableStateOf(id == NEW) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(existing) {
        if (!initialized && existing != null) {
            name = existing.first
            lines.addAll(existing.second)
            quantityTexts.addAll(existing.second.map { Formats.plain(it.quantity) })
            initialized = true
        }
    }
    var picking by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val byId = items.associateBy { it.id }
    val parsed = quantityTexts.map { text -> text.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } }
    val canSave = name.isNotBlank() && lines.isNotEmpty() && parsed.size == lines.size && parsed.all { it != null } && !saving
    ScreenScaffold(
        title = name.ifBlank { stringResource(if (dish) R.string.dishes_add else R.string.templates_add) },
        onBack = { nav.popBackStack() },
        actions = {
            if (id != NEW) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete)) }
            TextButton(onClick = {
                if (!canSave) return@TextButton
                saving = true
                val finalLines = lines.mapIndexed { index, line -> line.copy(quantity = parsed[index] ?: line.quantity) }
                if (dish) actions.saveDish(id.takeIf { it != NEW }, name, finalLines) else actions.saveTemplate(id.takeIf { it != NEW }, name, finalLines)
                nav.popBackStack()
            }, enabled = canSave) { Text(stringResource(R.string.action_save)) }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedTextField(value = name, onValueChange = { name = it.take(60) }, label = { Text(stringResource(R.string.list_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            items(lines.indices.toList(), key = { "${lines[it].itemId}_$it" }) { index ->
                val line = lines[index]
                val item = byId[line.itemId]
                val qtyText = quantityTexts.getOrElse(index) { Formats.plain(line.quantity) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item?.name ?: stringResource(R.string.unknown), modifier = Modifier.weight(1f))
                    OutlinedTextField(
                        value = qtyText,
                        onValueChange = { value -> if (index < quantityTexts.size) quantityTexts[index] = value.take(8) },
                        singleLine = true,
                        isError = parsed.getOrNull(index) == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.width(90.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(line.unit)
                    IconButton(onClick = {
                        lines.removeAt(index)
                        if (index < quantityTexts.size) quantityTexts.removeAt(index)
                    }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_remove)) }
                }
            }
            item {
                OutlinedButton(onClick = { picking = true }, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.list_add_line))
                }
            }
        }
    }
    if (picking) {
        ItemPickerDialog(items = items, onDismiss = { picking = false }) { item ->
            picking = false
            lines.add(ListLine(item.id, 1.0, item.unit))
            quantityTexts.add(Formats.plain(1.0))
        }
    }
    if (confirmDelete) {
        ConfirmDialog(
            stringResource(R.string.list_delete_title, name), stringResource(R.string.list_delete_body), stringResource(R.string.action_delete),
            onConfirm = {
                confirmDelete = false
                if (dish) actions.deleteDish(id) else actions.deleteTemplate(id)
                nav.popBackStack()
            },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}

@Composable
fun ItemPickerDialog(items: List<Item>, onDismiss: () -> Unit, extra: (@Composable (String) -> Unit)? = null, onPick: (Item) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = items.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }.sortedBy { it.name.lowercase() }.take(80)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.list_pick_item)) },
        text = {
            Column {
                OutlinedTextField(value = query, onValueChange = { query = it }, placeholder = { Text(stringResource(R.string.items_search)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                extra?.invoke(query)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(shown, key = { it.id }) { item ->
                        ListItem(
                            headlineContent = { Text(item.name) },
                            supportingContent = { Text(item.unit) },
                            modifier = Modifier.padding(vertical = 0.dp).then(Modifier),
                            trailingContent = { Button(onClick = { onPick(item) }) { Text(stringResource(R.string.action_add)) } },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
