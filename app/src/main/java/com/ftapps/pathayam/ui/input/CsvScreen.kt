package com.ftapps.pathayam.ui.input

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.ActivityLog
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.ItemForm
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.ThumbChange
import com.ftapps.pathayam.data.commitInBackground
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.Item
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import com.ftapps.pathayam.data.model.Subcategory
import com.ftapps.pathayam.domain.csv.CsvError
import com.ftapps.pathayam.domain.csv.CsvExisting
import com.ftapps.pathayam.domain.csv.CsvImportPlan
import com.ftapps.pathayam.domain.csv.CsvImportPlanner
import com.ftapps.pathayam.domain.csv.ItemCsv
import com.ftapps.pathayam.domain.csv.ItemCsvRow
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.rememberItemActions
import com.ftapps.pathayam.ui.items.rememberListActions
import com.ftapps.pathayam.util.Formats
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun csvErrorLabel(error: CsvError): Int = when (error) {
    CsvError.MISSING_HEADER -> R.string.csv_error_missing_header
    CsvError.MISSING_NAME -> R.string.csv_error_missing_name
    CsvError.BAD_NUMBER -> R.string.csv_error_bad_number
    CsvError.UNKNOWN_UNIT -> R.string.csv_error_unknown_unit
    CsvError.BAD_BOOLEAN -> R.string.csv_error_bad_boolean
    CsvError.UNIT_MISMATCH -> R.string.csv_error_unit_mismatch
}

private const val SAVED_TEXT_LIMIT = 200_000

val CsvTextSaver: Saver<String?, String> = Saver(
    save = { text -> text?.takeIf { it.length <= SAVED_TEXT_LIMIT } },
    restore = { it },
)

object CsvColumn {
    const val CATEGORY = "category"
    const val SUBCATEGORY = "subcategory"
    const val QUANTITY = "quantity"
    const val PACK_SIZE = "pack_size"
    const val PACK_UNIT = "pack_unit"
    const val LOCATION = "location"
    const val NOTES = "notes"
    const val ON_BUY_LIST = "on_buy_list"
    const val NEEDED = "needed_quantity"
    const val URGENT = "urgent"
    const val FAVOURITE = "favourite"
    const val ARCHIVED = "archived"
    const val USUAL_SHOP = "usual_shop"
}

@Composable
fun CsvScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val categories by container.store.categories.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val actions = rememberItemActions(session)
    val listActions = rememberListActions(session)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var previewText by rememberSaveable(stateSaver = CsvTextSaver) { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val preview = remember(previewText) { previewText?.let(ItemCsv::import) }
    val plan = remember(preview, items) {
        preview?.let { result -> CsvImportPlanner.plan(result.rows, items.map { CsvExisting(it.id, it.nameKey, it.unit, it.archived) }) }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val catNames = categories.associate { it.id to it }
        val shopNames = shops.associate { it.id to it.name }
        val rows = items.map { item ->
            val category = catNames[item.categoryId]
            ItemCsvRow(
                name = item.name,
                category = category?.name,
                subcategory = category?.subcategories?.firstOrNull { it.id == item.subcategoryId }?.name,
                quantity = item.quantity,
                unit = UnitKey.fromKey(item.unit) ?: UnitKey.PCS,
                packSize = item.packSize,
                packUnit = item.packUnit?.let { UnitKey.fromKey(it) },
                location = item.location,
                notes = item.notes,
                onBuyList = item.onBuyList,
                neededQuantity = item.neededQuantity.takeIf { it > 0 },
                urgent = item.urgent,
                favourite = item.favourite,
                archived = item.archived,
                usualShop = item.usualShopId?.let(shopNames::get),
                lastPrice = item.lastPrice,
            )
        }
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(ItemCsv.export(rows).toByteArray(Charsets.UTF_8)) } }
                    .onFailure { AppLog.w("Csv", "Export failed", it) }.isSuccess
            }
            snackbar.showSnackbar(if (ok) context.getString(R.string.csv_exported, rows.size) else context.getString(R.string.error_generic))
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            }
            if (text == null) snackbar.showSnackbar(context.getString(R.string.csv_read_failed)) else previewText = text
        }
    }

    fun runImport(plan: CsvImportPlan) {
        if (importing) return
        importing = true
        val byId = items.associateBy(Item::id)
        val known = categories.associateBy { it.id }.toMutableMap()
        val idByName = categories.associate { it.name.trim().lowercase() to it.id }.toMutableMap()
        val shopByName = shops.associateBy { it.name.trim().lowercase() }.mapValues { it.value.id }.toMutableMap()
        var addedCategories = 0
        fun categoryIdFor(name: String?): String {
            if (name.isNullOrBlank()) return Category.OTHER_ID
            val wanted = name.trim().lowercase()
            idByName[wanted]?.let { return it }
            val id = listActions.addCategory(name, categories.size + addedCategories++)
            known[id] = Category(id, name.trim(), 0, emptyList())
            idByName[wanted] = id
            return id
        }
        fun subcategoryIdFor(categoryId: String, name: String?): String? {
            if (name.isNullOrBlank()) return null
            val category = known[categoryId] ?: return null
            category.subcategories.firstOrNull { it.name.trim().equals(name.trim(), ignoreCase = true) }?.let { return it.id }
            val id = listActions.addSubcategory(category, name)
            known[categoryId] = category.copy(subcategories = category.subcategories + Subcategory(id, name.trim()))
            return id
        }
        fun shopId(name: String?): String? {
            if (name.isNullOrBlank()) return null
            return shopByName.getOrPut(name.trim().lowercase()) { listActions.addShop(name) }
        }
        plan.updates.forEach { update ->
            val existing = byId[update.existingId] ?: return@forEach
            val row = update.row
            val filled = row.filled
            var form = ItemForm.from(existing)
            if (CsvColumn.CATEGORY in filled) {
                val categoryId = categoryIdFor(row.category)
                form = form.copy(categoryId = categoryId, subcategoryId = form.subcategoryId.takeIf { categoryId == existing.categoryId })
            }
            if (CsvColumn.SUBCATEGORY in filled) form = form.copy(subcategoryId = subcategoryIdFor(form.categoryId, row.subcategory))
            if (CsvColumn.QUANTITY in filled) form = form.copy(quantity = row.quantity)
            if (CsvColumn.PACK_SIZE in filled) form = form.copy(packSize = row.packSize)
            if (CsvColumn.PACK_UNIT in filled) form = form.copy(packUnit = row.packUnit?.key)
            if (CsvColumn.LOCATION in filled) form = form.copy(location = row.location)
            if (CsvColumn.NOTES in filled) form = form.copy(notes = row.notes)
            if (CsvColumn.USUAL_SHOP in filled) form = form.copy(usualShopId = shopId(row.usualShop))
            if (CsvColumn.FAVOURITE in filled) form = form.copy(favourite = row.favourite)
            actions.update(existing, form, ThumbChange.KEEP, null)
            val listChanged = CsvColumn.ON_BUY_LIST in filled && row.onBuyList != existing.onBuyList
            val onList = if (CsvColumn.ON_BUY_LIST in filled) row.onBuyList else existing.onBuyList
            if (listChanged) {
                actions.setOnBuyList(existing, row.onBuyList, row.neededQuantity ?: 1.0)
            } else if (onList && CsvColumn.NEEDED in filled && row.neededQuantity != null && row.neededQuantity != existing.neededQuantity) {
                actions.setNeeded(existing, row.neededQuantity)
            }
            if (onList && CsvColumn.URGENT in filled && row.urgent != existing.urgent) actions.setUrgent(existing, row.urgent)
            val archivedNow = existing.archived && !(listChanged && row.onBuyList)
            if (CsvColumn.ARCHIVED in filled && row.archived != archivedNow) actions.setArchived(existing.copy(archived = archivedNow), row.archived)
        }
        val creates = plan.creates.map { row ->
            val categoryId = categoryIdFor(row.category)
            ItemForm(
                name = row.name,
                categoryId = categoryId,
                subcategoryId = subcategoryIdFor(categoryId, row.subcategory),
                quantity = row.quantity,
                unit = row.unit.key,
                packSize = row.packSize,
                packUnit = row.packUnit?.key,
                location = row.location,
                notes = row.notes,
                usualShopId = shopId(row.usualShop),
                favourite = row.favourite,
                onBuyList = row.onBuyList,
                neededQuantity = if (row.onBuyList) row.neededQuantity?.takeIf { it > 0 } ?: 1.0 else 0.0,
                urgent = row.urgent,
                archived = row.archived,
            )
        }
        creates.chunked(120).forEach { chunk ->
            val batch = Fs.db.batch()
            chunk.forEach { actions.addItemTo(batch, actions.newItemRef(), it, null) }
            ActivityLog.add(batch, session.hid, session.actor, ActivityLog.CSV_IMPORTED, LocalDate.now().toString())
            batch.commitInBackground("Csv", "csv import")
        }
        previewText = null
        importing = false
        scope.launch { snackbar.showSnackbar(context.getString(R.string.csv_imported, plan.size)) }
    }

    ScreenScaffold(title = stringResource(R.string.csv_title), onBack = { nav.popBackStack() }, snackbarHostState = snackbar) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.csv_export), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.csv_export_body))
                        Button(onClick = { exporter.launch("pathayam-items-${LocalDate.now()}.csv") }) { Text(stringResource(R.string.csv_export)) }
                    }
                }
            }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.csv_import), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.csv_import_body, ItemCsv.HEADER.joinToString(", ")), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { importer.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) }) {
                            Text(stringResource(R.string.csv_import))
                        }
                    }
                }
            }
            if (preview != null && plan != null) {
                val errors = (preview.errors + plan.errors).sortedBy { it.lineNumber }
                val names = items.associate { it.id to it.name }
                val shown = plan.updates.map { Triple(names[it.existingId] ?: it.row.name, it.row, true) } + plan.creates.map { Triple(it.name, it, false) }
                item { Text(stringResource(R.string.csv_preview_title, plan.size), style = MaterialTheme.typography.titleMedium) }
                if (errors.isNotEmpty()) {
                    item { Text(stringResource(R.string.csv_errors, errors.size), color = MaterialTheme.colorScheme.error) }
                    items(errors.take(20)) { error ->
                        Text(stringResource(R.string.csv_row_error, error.lineNumber, stringResource(csvErrorLabel(error.error))), style = MaterialTheme.typography.bodySmall)
                    }
                }
                items(shown.take(200)) { (name, row, isUpdate) ->
                    val parts = listOfNotNull(
                        if (CsvColumn.QUANTITY in row.filled || !isUpdate) Formats.quantity(row.quantity, row.unit.key) else null,
                        row.category,
                        row.location,
                    )
                    ListItem(
                        headlineContent = { Text(name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = if (parts.isEmpty()) null else { { Text(parts.joinToString(" · ")) } },
                        trailingContent = { Text(stringResource(if (isUpdate) R.string.csv_preview_update else R.string.csv_preview_new)) },
                    )
                }
                item {
                    Button(onClick = { runImport(plan) }, enabled = plan.size > 0 && !importing, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.csv_do_import, plan.size))
                    }
                }
            }
        }
    }
}
