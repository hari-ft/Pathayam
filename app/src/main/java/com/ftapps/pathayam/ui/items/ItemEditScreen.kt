package com.ftapps.pathayam.ui.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.ftapps.pathayam.data.model.Item
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.ItemForm
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.ThumbCache
import com.ftapps.pathayam.data.ThumbChange
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.domain.text.NameKey
import com.ftapps.pathayam.domain.units.Units
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.ThumbImage
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.common.rememberPhotoPicker
import com.ftapps.pathayam.ui.label.LabelResult
import com.ftapps.pathayam.ui.label.ScanLabelDialog
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.util.Formats

@Composable
fun ItemEditScreen(nav: NavHostController, session: SessionState.Ready, itemId: String?, initialName: String?, addToList: Boolean) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val allItems by container.store.allItems.collectAsStateWithLifecycle()
    val categories by container.store.categories.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val actions = rememberItemActions(session)
    val existing = itemId?.let { id -> items.firstOrNull { it.id == id } }
    var saving by remember { mutableStateOf(false) }
    var form by rememberSaveable(itemId, stateSaver = ItemFormSaver) {
        mutableStateOf(ItemForm(name = initialName.orEmpty(), onBuyList = addToList, neededQuantity = if (addToList) 1.0 else 0.0))
    }
    var quantityText by rememberSaveable(itemId) { mutableStateOf("0") }
    var packText by rememberSaveable(itemId) { mutableStateOf("") }
    var initialized by rememberSaveable(itemId) { mutableStateOf(itemId == null) }
    var opened by remember(itemId) { mutableStateOf<Item?>(null) }
    val missing = itemId != null && existing == null && (opened != null || initialized || allItems.isNotEmpty())
    LaunchedEffect(existing) {
        if (existing != null && opened == null) opened = existing
        if (!initialized && existing != null) {
            form = ItemForm.from(existing)
            quantityText = Formats.plain(existing.quantity)
            packText = existing.packSize?.let(Formats::plain).orEmpty()
            initialized = true
        }
    }
    var thumb by rememberSaveable { mutableStateOf<ByteArray?>(null) }
    var thumbChange by rememberSaveable { mutableStateOf(ThumbChange.KEEP) }
    var photoMenu by remember { mutableStateOf(false) }
    var duplicatePrompt by remember { mutableStateOf(false) }
    var scanLabel by rememberSaveable { mutableStateOf(false) }
    val existingThumb by produceState<ByteArray?>(null, existing?.id) {
        value = existing?.takeIf { it.hasThumbnail }?.let { ThumbCache.load(session.hid, it.id, it.thumbVersion) }
    }
    val picker = rememberPhotoPicker { bytes ->
        if (bytes != null) {
            thumb = bytes
            thumbChange = ThumbChange.SET
        }
    }
    LaunchedEffect(categories) {
        if (existing == null && categories.isNotEmpty() && categories.none { it.id == form.categoryId }) {
            form = form.copy(categoryId = Category.OTHER_ID)
        }
    }
    val duplicate = remember(form.name, items) {
        val key = NameKey.of(form.name)
        if (key.isEmpty()) null else items.firstOrNull { it.nameKey == key && it.id != existing?.id }
    }
    val category = categories.firstOrNull { it.id == form.categoryId }
    val quantity = quantityText.replace(',', '.').toDoubleOrNull()
    val canSave = form.name.isNotBlank() && quantity != null && quantity >= 0 && !saving && (itemId == null || existing != null)

    fun save(force: Boolean) {
        if (!canSave) return
        if (duplicate != null && existing == null && !force) {
            duplicatePrompt = true
            return
        }
        saving = true
        val final = form.copy(quantity = quantity ?: 0.0, packSize = packText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 })
        if (existing == null) {
            val id = actions.add(final, thumb)
            nav.popBackStack()
            nav.navigateSingle(Routes.item(id))
        } else {
            actions.update(opened ?: existing, final, thumbChange, thumb)
            nav.popBackStack()
        }
    }

    ScreenScaffold(
        title = stringResource(if (itemId == null) R.string.item_new_title else R.string.item_edit_title),
        onBack = { nav.popBackStack() },
        actions = { TextButton(onClick = { save(false) }, enabled = canSave) { Text(stringResource(R.string.action_save)) } },
    ) { padding ->
        if (missing) {
            EmptyState(Icons.Default.Delete, stringResource(R.string.item_not_found), modifier = Modifier.padding(padding))
            return@ScreenScaffold
        }
        Column(
            Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column {
                    ThumbImage(
                        bytes = if (thumbChange == ThumbChange.KEEP) existingThumb else thumb,
                        size = 96.dp,
                        modifier = Modifier.clickable { photoMenu = true },
                    ) { Icon(painterResource(R.drawable.ic_camera), contentDescription = stringResource(R.string.item_photo), modifier = Modifier.size(32.dp)) }
                    DropdownMenu(expanded = photoMenu, onDismissRequest = { photoMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.photo_camera)) }, onClick = { photoMenu = false; picker.takePhoto() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.photo_gallery)) }, onClick = { photoMenu = false; picker.pickFromGallery() })
                        if (existingThumb != null || thumb != null) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.profile_photo_remove)) }, onClick = {
                                photoMenu = false
                                thumb = null
                                thumbChange = ThumbChange.REMOVE
                            })
                        }
                    }
                }
                OutlinedButton(onClick = { scanLabel = true }) {
                    Text(stringResource(R.string.label_scan))
                }
            }
            OutlinedTextField(
                value = form.name,
                onValueChange = { form = form.copy(name = it.take(80)) },
                label = { Text(stringResource(R.string.item_name)) },
                singleLine = true,
                isError = duplicate != null,
                supportingText = duplicate?.let { { Text(stringResource(R.string.item_duplicate_inline)) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            DropdownField(
                label = stringResource(R.string.item_category),
                selected = category,
                options = categories,
                display = { it.name },
                onSelect = { selected -> form = form.copy(categoryId = selected?.id ?: Category.OTHER_ID, subcategoryId = null) },
            )
            if (category != null && category.subcategories.isNotEmpty()) {
                DropdownField(
                    label = stringResource(R.string.item_subcategory),
                    selected = category.subcategories.firstOrNull { it.id == form.subcategoryId },
                    options = category.subcategories,
                    display = { it.name },
                    onSelect = { form = form.copy(subcategoryId = it?.id) },
                    allowNone = true,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = quantityText,
                    onValueChange = { quantityText = it.take(10) },
                    label = { Text(stringResource(R.string.item_quantity)) },
                    singleLine = true,
                    isError = quantity == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                UnitDropdown(
                    label = stringResource(R.string.item_unit),
                    selected = form.unit,
                    onSelect = { form = form.copy(unit = it ?: form.unit) },
                    enabled = existing == null,
                    modifier = Modifier.weight(1f),
                )
            }
            if (existing != null) Text(stringResource(R.string.item_unit_locked), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = packText,
                    onValueChange = { packText = it.take(10) },
                    label = { Text(stringResource(R.string.item_pack_size)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                UnitDropdown(
                    label = stringResource(R.string.item_pack_unit),
                    selected = form.packUnit,
                    onSelect = { form = form.copy(packUnit = it) },
                    allowNone = true,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(stringResource(R.string.item_pack_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = form.location.orEmpty(),
                onValueChange = { form = form.copy(location = it.take(80)) },
                label = { Text(stringResource(R.string.item_location)) },
                placeholder = { Text(stringResource(R.string.item_location_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            DropdownField(
                label = stringResource(R.string.item_usual_shop),
                selected = shops.firstOrNull { it.id == form.usualShopId },
                options = shops,
                display = { it.name },
                onSelect = { form = form.copy(usualShopId = it?.id) },
                allowNone = true,
            )
            OutlinedTextField(
                value = form.notes.orEmpty(),
                onValueChange = { form = form.copy(notes = it.take(500)) },
                label = { Text(stringResource(R.string.item_notes)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            SwitchRow(stringResource(R.string.item_favourite), form.favourite) { form = form.copy(favourite = it) }
            if (existing == null) {
                SwitchRow(stringResource(R.string.item_add_to_list), form.onBuyList) {
                    form = form.copy(onBuyList = it, neededQuantity = if (it) maxOf(1.0, form.neededQuantity) else 0.0)
                }
            }
            Button(onClick = { save(false) }, enabled = canSave, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_save)) }
        }
    }
    if (duplicatePrompt && duplicate != null) {
        AlertDialog(
            onDismissRequest = { duplicatePrompt = false },
            title = { Text(stringResource(R.string.item_duplicate_title, duplicate.name)) },
            text = { Text(stringResource(R.string.item_duplicate_body)) },
            confirmButton = {
                TextButton(onClick = {
                    duplicatePrompt = false
                    nav.popBackStack()
                    nav.navigateSingle(Routes.itemEdit(duplicate.id))
                }) { Text(stringResource(R.string.item_duplicate_open)) }
            },
            dismissButton = {
                TextButton(onClick = { duplicatePrompt = false; save(true) }) { Text(stringResource(R.string.item_duplicate_add)) }
            },
        )
    }
    if (scanLabel) {
        ScanLabelDialog(
            onDismiss = { scanLabel = false },
            onResult = { result: LabelResult ->
                scanLabel = false
                result.name?.let { form = form.copy(name = it) }
                result.packSize?.let { measure ->
                    packText = Units.format(measure.quantity)
                    form = form.copy(packUnit = measure.unit?.key ?: form.packUnit)
                }
            },
        )
    }
}

val ItemFormSaver = listSaver<ItemForm, Any?>(
    save = {
        listOf(
            it.name, it.categoryId, it.subcategoryId, it.quantity, it.unit, it.packSize, it.packUnit,
            it.location, it.notes, it.usualShopId, it.favourite, it.onBuyList, it.neededQuantity,
        )
    },
    restore = {
        ItemForm(
            name = it[0] as String,
            categoryId = it[1] as String,
            subcategoryId = it[2] as String?,
            quantity = it[3] as Double,
            unit = it[4] as String,
            packSize = it[5] as Double?,
            packUnit = it[6] as String?,
            location = it[7] as String?,
            notes = it[8] as String?,
            usualShopId = it[9] as String?,
            favourite = it[10] as Boolean,
            onBuyList = it[11] as Boolean,
            neededQuantity = it[12] as Double,
        )
    },
)

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
