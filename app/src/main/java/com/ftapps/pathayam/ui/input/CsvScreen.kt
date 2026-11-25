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
import com.ftapps.pathayam.domain.csv.CsvError
import com.ftapps.pathayam.domain.csv.CsvImportResult
import com.ftapps.pathayam.domain.csv.ItemCsv
import com.ftapps.pathayam.domain.csv.ItemCsvRow
import com.ftapps.pathayam.domain.text.NameKey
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
    var preview by remember { mutableStateOf<CsvImportResult?>(null) }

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
            if (text == null) snackbar.showSnackbar(context.getString(R.string.csv_read_failed)) else preview = ItemCsv.import(text)
        }
    }

    fun runImport(result: CsvImportResult) {
        val byKey = items.associateBy(Item::nameKey)
        val categoryByName = categories.associateBy { it.name.lowercase() }.toMutableMap()
        val shopByName = shops.associateBy { it.name.lowercase() }.mapValues { it.value.id }.toMutableMap()
        fun categoryId(name: String?): String {
            if (name.isNullOrBlank()) return Category.OTHER_ID
            categoryByName[name.lowercase()]?.let { return it.id }
            val id = listActions.addCategory(name, categories.size + categoryByName.size)
            categoryByName[name.lowercase()] = Category(id, name, 0, emptyList())
            return id
        }
        fun shopId(name: String?): String? {
            if (name.isNullOrBlank()) return null
            return shopByName.getOrPut(name.lowercase()) { listActions.addShop(name) }
        }
        val creates = mutableListOf<ItemForm>()
        result.rows.forEach { row ->
            val catId = categoryId(row.category)
            val subId = categoryByName.values.firstOrNull { it.id == catId }?.subcategories?.firstOrNull { it.name.equals(row.subcategory, ignoreCase = true) }?.id
            val form = ItemForm(
                name = row.name,
                categoryId = catId,
                subcategoryId = subId,
                quantity = row.quantity,
                unit = row.unit.key,
                packSize = row.packSize,
                packUnit = row.packUnit?.key,
                location = row.location,
                notes = row.notes,
                usualShopId = shopId(row.usualShop),
                favourite = row.favourite,
                onBuyList = row.onBuyList,
                neededQuantity = row.neededQuantity ?: if (row.onBuyList) 1.0 else 0.0,
            )
            val existing = byKey[NameKey.of(row.name)]
            if (existing != null) {
                actions.update(existing, form.copy(unit = existing.unit), ThumbChange.KEEP, null)
                if (row.onBuyList != existing.onBuyList) actions.setOnBuyList(existing, row.onBuyList, form.neededQuantity)
                if (row.archived != existing.archived) actions.setArchived(existing, row.archived)
            } else {
                creates += form
            }
        }
        creates.chunked(120).forEach { chunk ->
            val batch = Fs.db.batch()
            chunk.forEach { actions.addItemTo(batch, actions.newItemRef(), it, null) }
            ActivityLog.add(batch, session.hid, session.actor, ActivityLog.CSV_IMPORTED, LocalDate.now().toString())
            batch.commitInBackground("Csv", "csv import")
        }
        preview = null
        scope.launch { snackbar.showSnackbar(context.getString(R.string.csv_imported, result.rows.size)) }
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
            preview?.let { result ->
                val keys = items.map { it.nameKey }.toSet()
                item { Text(stringResource(R.string.csv_preview_title, result.rows.size), style = MaterialTheme.typography.titleMedium) }
                if (result.errors.isNotEmpty()) {
                    item { Text(stringResource(R.string.csv_errors, result.errors.size), color = MaterialTheme.colorScheme.error) }
                    items(result.errors.take(20)) { error ->
                        Text(stringResource(R.string.csv_row_error, error.lineNumber, stringResource(csvErrorLabel(error.error))), style = MaterialTheme.typography.bodySmall)
                    }
                }
                items(result.rows.take(200)) { row ->
                    ListItem(
                        headlineContent = { Text(row.name, fontWeight = FontWeight.SemiBold) },
                        supportingContent = { Text(listOfNotNull(Formats.quantity(row.quantity, row.unit.key), row.category, row.location).joinToString(" · ")) },
                        trailingContent = { Text(stringResource(if (NameKey.of(row.name) in keys) R.string.csv_preview_update else R.string.csv_preview_new)) },
                    )
                }
                item {
                    Button(onClick = { runImport(result) }, enabled = result.rows.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.csv_do_import, result.rows.size))
                    }
                }
            }
        }
    }
}
