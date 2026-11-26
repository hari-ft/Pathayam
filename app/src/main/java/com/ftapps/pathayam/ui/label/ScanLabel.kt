package com.ftapps.pathayam.ui.label

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ftapps.pathayam.R
import com.ftapps.pathayam.domain.units.Measure
import com.ftapps.pathayam.domain.units.Units
import com.ftapps.pathayam.ui.common.Captures
import com.ftapps.pathayam.util.Formats
import com.ftapps.pathayam.util.Ocr
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class LabelResult(val name: String?, val packSize: Measure?, val price: Double?)

private enum class LabelTarget(val label: Int) { NAME(R.string.label_name), SIZE(R.string.label_size), PRICE(R.string.label_price) }

private val stringStateListSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScanLabelDialog(onDismiss: () -> Unit, onResult: (LabelResult) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val frontWords = rememberSaveable(saver = stringStateListSaver) { mutableStateListOf<String>() }
    val tagWords = rememberSaveable(saver = stringStateListSaver) { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var target by rememberSaveable { mutableStateOf(LabelTarget.NAME) }
    val nameWords = rememberSaveable(saver = stringStateListSaver) { mutableStateListOf<String>() }
    var sizeText by rememberSaveable { mutableStateOf<String?>(null) }
    var priceText by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingFront by rememberSaveable { mutableStateOf(true) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val file = pendingPath?.let(::File) ?: return@rememberLauncherForActivityResult
        val isFront = pendingFront
        pendingPath = null
        scope.launch {
            if (saved) {
                busy = true
                val words = Ocr.words(context, Captures.uriFor(context, file))
                if (isFront) { frontWords.clear(); frontWords.addAll(words) } else { tagWords.clear(); tagWords.addAll(words) }
                busy = false
            }
            withContext(Dispatchers.IO) { file.delete() }
        }
    }

    fun capture(front: Boolean) {
        val file = Captures.newFile(context)
        pendingPath = file.absolutePath
        pendingFront = front
        camera.launch(Captures.uriFor(context, file))
    }

    fun tap(word: String) {
        when (target) {
            LabelTarget.NAME -> if (word in nameWords) nameWords.remove(word) else nameWords.add(word)
            LabelTarget.SIZE -> sizeText = if (sizeText == null) word else "$sizeText $word"
            LabelTarget.PRICE -> priceText = word
        }
    }

    val measure = sizeText?.let { Units.parseMeasure(it) }
    val price = priceText?.let { raw -> raw.filter { it.isDigit() || it == '.' || it == ',' }.replace(",", "").toDoubleOrNull() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.label_scan)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.label_body), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { capture(true) }, enabled = !busy) {
                        Icon(painterResource(R.drawable.ic_camera), contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.label_front))
                    }
                    OutlinedButton(onClick = { capture(false) }, enabled = !busy) {
                        Icon(painterResource(R.drawable.ic_camera), contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.label_tag))
                    }
                }
                if (busy) CircularProgressIndicator()
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    LabelTarget.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = target == option,
                            onClick = { target = option },
                            shape = SegmentedButtonDefaults.itemShape(index, LabelTarget.entries.size),
                        ) { Text(stringResource(option.label)) }
                    }
                }
                Text(stringResource(R.string.label_tap_words), style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (frontWords + tagWords).distinct().forEach { word ->
                        FilterChip(selected = word in nameWords || word == priceText || sizeText?.split(" ")?.contains(word) == true, onClick = { tap(word) }, label = { Text(word) })
                    }
                }
                val notChosen = stringResource(R.string.label_not_chosen)
                val sizeShown = measure?.let { stringResource(R.string.label_size_value, Formats.plain(it.quantity), it.unit?.key.orEmpty()).trim() } ?: sizeText ?: notChosen
                Text(stringResource(R.string.label_field_value, stringResource(R.string.label_name), nameWords.joinToString(" ").ifBlank { notChosen }), fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.label_field_value, stringResource(R.string.label_size), sizeShown), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f, fill = false))
                    if (sizeText != null) InputChip(selected = false, onClick = { sizeText = null }, label = { Text(stringResource(R.string.action_clear)) })
                }
                Text(stringResource(R.string.label_field_value, stringResource(R.string.label_price), price?.let(Formats::money) ?: notChosen), fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onResult(LabelResult(nameWords.joinToString(" ").ifBlank { null }, measure, price)) },
                enabled = nameWords.isNotEmpty() || measure != null || price != null,
            ) { Text(stringResource(R.string.label_use)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
