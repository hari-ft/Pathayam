package com.ftapps.pathayam.ui.trackers

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.model.Appliance
import com.ftapps.pathayam.data.model.Loan
import com.ftapps.pathayam.data.model.Refill
import com.ftapps.pathayam.data.trackers.ApplianceForm
import com.ftapps.pathayam.data.trackers.LoanForm
import com.ftapps.pathayam.data.trackers.RefillForm
import com.ftapps.pathayam.data.trackers.TrackerActions
import java.time.LocalDate

private val gapPresets = listOf(15, 30, 45, 60, 90)

@Composable
private fun FormDialog(
    title: String,
    canSave: Boolean,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
            }
        },
        confirmButton = { TextButton(onClick = onSave, enabled = canSave) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun NameField(value: String, onChange: (String) -> Unit, label: String, hint: String) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text(hint) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun NotesField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.trackers_notes)) },
        minLines = 2,
        maxLines = 4,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefillDialog(initial: Refill?, onSave: (RefillForm) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var lastDay by rememberSaveable { mutableStateOf((initial?.lastRefill ?: LocalDate.now()).toEpochDay()) }
    var gap by rememberSaveable { mutableStateOf((initial?.gapDays ?: 30).toString()) }
    var notes by rememberSaveable { mutableStateOf(initial?.notes.orEmpty()) }
    val gapValue = gap.trim().toIntOrNull()
    val gapValid = gapValue != null && gapValue in TrackerActions.MIN_GAP..TrackerActions.MAX_GAP
    FormDialog(
        title = stringResource(if (initial == null) R.string.refill_dialog_new else R.string.refill_dialog_edit),
        canSave = name.isNotBlank() && gapValid,
        onSave = { onSave(RefillForm(name, LocalDate.ofEpochDay(lastDay), gapValue ?: 30, notes)) },
        onDismiss = onDismiss,
    ) {
        NameField(name, { name = it }, stringResource(R.string.refill_name), stringResource(R.string.refill_name_hint))
        DateField(stringResource(R.string.refill_last_date), LocalDate.ofEpochDay(lastDay), { it?.let { date -> lastDay = date.toEpochDay() } })
        OutlinedTextField(
            value = gap,
            onValueChange = { value -> gap = value.filter(Char::isDigit).take(4) },
            label = { Text(stringResource(R.string.refill_gap)) },
            isError = !gapValid,
            supportingText = if (!gapValid) { { Text(stringResource(R.string.refill_gap_invalid)) } } else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            gapPresets.forEach { preset ->
                FilterChip(selected = gapValue == preset, onClick = { gap = preset.toString() }, label = { Text(preset.toString()) })
            }
        }
        NotesField(notes) { notes = it }
    }
}

@Composable
fun ApplianceDialog(initial: Appliance?, onSave: (ApplianceForm) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var purchase by rememberSaveable { mutableStateOf(initial?.purchaseDate?.toEpochDay()) }
    var warranty by rememberSaveable { mutableStateOf(initial?.warrantyEnd?.toEpochDay()) }
    var service by rememberSaveable { mutableStateOf(initial?.nextService?.toEpochDay()) }
    var notes by rememberSaveable { mutableStateOf(initial?.notes.orEmpty()) }
    FormDialog(
        title = stringResource(if (initial == null) R.string.appliance_dialog_new else R.string.appliance_dialog_edit),
        canSave = name.isNotBlank(),
        onSave = {
            onSave(
                ApplianceForm(
                    name = name,
                    purchaseDate = purchase?.let(LocalDate::ofEpochDay),
                    warrantyEnd = warranty?.let(LocalDate::ofEpochDay),
                    nextService = service?.let(LocalDate::ofEpochDay),
                    notes = notes,
                ),
            )
        },
        onDismiss = onDismiss,
    ) {
        NameField(name, { name = it }, stringResource(R.string.appliance_name), stringResource(R.string.appliance_name_hint))
        DateField(stringResource(R.string.appliance_purchase_date), purchase?.let(LocalDate::ofEpochDay), { purchase = it?.toEpochDay() }, clearable = true)
        DateField(stringResource(R.string.appliance_warranty_end), warranty?.let(LocalDate::ofEpochDay), { warranty = it?.toEpochDay() }, clearable = true)
        DateField(stringResource(R.string.appliance_next_service), service?.let(LocalDate::ofEpochDay), { service = it?.toEpochDay() }, clearable = true)
        NotesField(notes) { notes = it }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoanDialog(initial: Loan?, onSave: (LoanForm) -> Unit, onDismiss: () -> Unit) {
    var what by rememberSaveable { mutableStateOf(initial?.what.orEmpty()) }
    var withWhom by rememberSaveable { mutableStateOf(initial?.withWhom.orEmpty()) }
    var lent by rememberSaveable { mutableStateOf(initial?.lent ?: true) }
    var day by rememberSaveable { mutableStateOf((initial?.date ?: LocalDate.now()).toEpochDay()) }
    var returnDay by rememberSaveable { mutableStateOf(initial?.returnBy?.toEpochDay()) }
    val returnBeforeDate = returnDay?.let { it < day } == true
    FormDialog(
        title = stringResource(if (initial == null) R.string.loan_dialog_new else R.string.loan_dialog_edit),
        canSave = what.isNotBlank() && withWhom.isNotBlank() && !returnBeforeDate,
        onSave = { onSave(LoanForm(what, withWhom, lent, LocalDate.ofEpochDay(day), returnDay?.let(LocalDate::ofEpochDay))) },
        onDismiss = onDismiss,
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(selected = lent, onClick = { lent = true }, shape = SegmentedButtonDefaults.itemShape(0, 2)) {
                Text(stringResource(R.string.loan_lent))
            }
            SegmentedButton(selected = !lent, onClick = { lent = false }, shape = SegmentedButtonDefaults.itemShape(1, 2)) {
                Text(stringResource(R.string.loan_borrowed))
            }
        }
        NameField(what, { what = it }, stringResource(R.string.loan_what), stringResource(R.string.loan_what_hint))
        OutlinedTextField(
            value = withWhom,
            onValueChange = { withWhom = it },
            label = { Text(stringResource(R.string.loan_with_whom)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            modifier = Modifier.fillMaxWidth(),
        )
        DateField(stringResource(R.string.loan_date), LocalDate.ofEpochDay(day), { it?.let { date -> day = date.toEpochDay() } })
        DateField(stringResource(R.string.loan_return_by), returnDay?.let(LocalDate::ofEpochDay), { returnDay = it?.toEpochDay() }, clearable = true)
        Text(
            stringResource(if (returnBeforeDate) R.string.loan_return_before_date else R.string.loan_return_by_note),
            style = MaterialTheme.typography.bodySmall,
            color = if (returnBeforeDate) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
