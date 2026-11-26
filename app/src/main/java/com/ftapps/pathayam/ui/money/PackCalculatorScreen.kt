package com.ftapps.pathayam.ui.money

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.domain.pack.PackComparison
import com.ftapps.pathayam.domain.pack.PackOption
import com.ftapps.pathayam.domain.units.PriceBasis
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.domain.units.Units
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.items.UnitDropdown
import com.ftapps.pathayam.ui.label.ScanLabelDialog
import com.ftapps.pathayam.util.Formats

private data class PackInput(val label: String = "", val price: String = "", val quantity: String = "1", val unit: String = UnitKey.PACK.key, val packSize: String = "", val packUnit: String? = UnitKey.G.key) {
    fun toFields(): List<String> = listOf(label, price, quantity, unit, packSize, packUnit.orEmpty())

    companion object {
        const val FIELD_COUNT = 6

        fun fromFields(fields: List<String>): PackInput = PackInput(
            label = fields[0],
            price = fields[1],
            quantity = fields[2],
            unit = fields[3],
            packSize = fields[4],
            packUnit = fields[5].ifEmpty { null },
        )
    }
}

private val packInputListSaver = listSaver<SnapshotStateList<PackInput>, String>(
    save = { inputs -> inputs.flatMap { it.toFields() } },
    restore = { fields -> fields.chunked(PackInput.FIELD_COUNT).map(PackInput::fromFields).toMutableStateList() },
)

@Composable
fun PackCalculatorScreen(nav: NavHostController) {
    val inputs = rememberSaveable(saver = packInputListSaver) { mutableStateListOf(PackInput(), PackInput()) }
    var scanFor by rememberSaveable { mutableStateOf<Int?>(null) }
    val options = inputs.mapIndexed { index, input ->
        PackOption(
            label = input.label.ifBlank { "#${index + 1}" },
            price = input.price.replace(',', '.').toDoubleOrNull() ?: -1.0,
            quantity = input.quantity.replace(',', '.').toDoubleOrNull() ?: 0.0,
            unit = UnitKey.fromKey(input.unit) ?: UnitKey.PACK,
            packSize = input.packSize.replace(',', '.').toDoubleOrNull(),
            packUnit = input.packUnit?.let { UnitKey.fromKey(it) },
        )
    }
    val results = PackComparison.compare(options)
    ScreenScaffold(title = stringResource(R.string.pack_title), onBack = { nav.popBackStack() }) { padding ->
        LazyColumn(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text(stringResource(R.string.pack_body), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(inputs) { index, input ->
                val result = results.getOrNull(index)
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = if (result?.isCheapest == true) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.pack_option, index + 1), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { scanFor = index }) { Text(stringResource(R.string.pack_scan)) }
                            if (inputs.size > 2) IconButton(onClick = { inputs.removeAt(index) }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_remove)) }
                        }
                        OutlinedTextField(input.label, { inputs[index] = input.copy(label = it.take(40)) }, label = { Text(stringResource(R.string.pack_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberField(stringResource(R.string.pack_price), input.price, Modifier.weight(1f)) { inputs[index] = input.copy(price = it) }
                            NumberField(stringResource(R.string.pack_quantity), input.quantity, Modifier.weight(1f)) { inputs[index] = input.copy(quantity = it) }
                            UnitDropdown(stringResource(R.string.item_unit), input.unit, { inputs[index] = input.copy(unit = it ?: input.unit) }, Modifier.weight(1.1f))
                        }
                        if (UnitKey.fromKey(input.unit)?.isContainer == true) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField(stringResource(R.string.item_pack_size), input.packSize, Modifier.weight(1f)) { inputs[index] = input.copy(packSize = it) }
                                UnitDropdown(stringResource(R.string.item_pack_unit), input.packUnit, { inputs[index] = input.copy(packUnit = it) }, Modifier.weight(1f), allowNone = true)
                            }
                        }
                        result?.unitPrice?.let { price ->
                            val basis = when (price.basis) {
                                PriceBasis.PER_KG -> stringResource(R.string.basis_PER_KG)
                                PriceBasis.PER_LITRE -> stringResource(R.string.basis_PER_LITRE)
                                PriceBasis.PER_PIECE -> stringResource(R.string.basis_PER_PIECE)
                                PriceBasis.PER_UNIT -> price.unit.key
                            }
                            Text(stringResource(R.string.prices_per, Formats.money(price.value), basis), fontWeight = FontWeight.Bold)
                            when {
                                !result.comparable -> Text(stringResource(R.string.pack_not_comparable), color = MaterialTheme.colorScheme.error)
                                result.isCheapest -> Text(stringResource(R.string.pack_cheapest), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                result.percentMoreThanCheapest != null -> Text(stringResource(R.string.pack_more, Formats.percent(result.percentMoreThanCheapest)), color = MaterialTheme.colorScheme.tertiary)
                            }
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { inputs.add(PackInput()) }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.pack_add))
                }
            }
        }
    }
    scanFor?.let { index ->
        ScanLabelDialog(onDismiss = { scanFor = null }) { result ->
            val current = inputs.getOrNull(index) ?: PackInput()
            inputs[index] = current.copy(
                label = result.name ?: current.label,
                price = result.price?.let { Units.format(it) } ?: current.price,
                packSize = result.packSize?.let { Units.format(it.quantity) } ?: current.packSize,
                packUnit = result.packSize?.unit?.key ?: current.packUnit,
            )
            scanFor = null
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.take(10)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}
