package com.ftapps.pathayam.ui.input

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.ActivityLog
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.ItemForm
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.commitInBackground
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.domain.bulk.BulkLineParser
import com.ftapps.pathayam.domain.bulk.BulkPlanEntry
import com.ftapps.pathayam.domain.bulk.BulkPlanner
import com.ftapps.pathayam.domain.bulk.BulkTarget
import com.ftapps.pathayam.domain.text.NameKey
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.SwitchRow
import com.ftapps.pathayam.ui.items.rememberItemActions
import com.ftapps.pathayam.util.Formats
import kotlinx.coroutines.launch

data class BulkPlan(val entry: BulkPlanEntry, val existing: Item?) {
    val key: String get() = NameKey.of(entry.name)
}

fun planBulk(text: String, items: List<Item>): List<BulkPlan> {
    val byId = items.associateBy { it.id }
    val targets = items.map { BulkTarget(it.id, it.nameKey, it.unit, it.archived) }
    return BulkPlanner.plan(BulkLineParser.parse(text), targets).map { BulkPlan(it, it.existingId?.let(byId::get)) }
}

@Composable
fun BulkAddScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val shared by container.pendingShareText.collectAsStateWithLifecycle()
    val actions = rememberItemActions(session)
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var toList by rememberSaveable { mutableStateOf(true) }
    val excluded = remember(text) { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(shared) {
        shared?.let {
            text = if (text.isBlank()) it else text + "\n" + it
            container.pendingShareText.value = null
        }
    }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                val asLines = spoken.replace(Regex("\\s+(and|comma|next)\\s+", RegexOption.IGNORE_CASE), "\n").replace(",", "\n")
                text = if (text.isBlank()) asLines else text.trimEnd() + "\n" + asLines
            }
        }
    }
    val plans = remember(text, items) { planBulk(text, items) }
    val chosen = plans.filter { !it.entry.mismatch && excluded[it.key] != true }

    fun commit() {
        if (chosen.isEmpty()) return
        val existing = chosen.filter { it.existing != null }
        if (toList && existing.isNotEmpty()) actions.addLinesToBuyList(existing.map { it.existing!! to it.entry.quantity })
        if (!toList) existing.forEach { actions.changeQuantity(it.existing!!, it.entry.quantity) }
        chosen.filter { it.existing == null }.chunked(120).forEach { chunk ->
            val batch = Fs.db.batch()
            chunk.forEach { plan ->
                actions.addItemTo(
                    batch,
                    actions.newItemRef(),
                    ItemForm(
                        name = plan.entry.name,
                        unit = plan.entry.unit,
                        quantity = if (toList) 0.0 else plan.entry.quantity,
                        onBuyList = toList,
                        neededQuantity = if (toList) plan.entry.quantity else 0.0,
                    ),
                    null,
                )
            }
            ActivityLog.add(batch, session.hid, session.actor, ActivityLog.BULK_ADDED, chunk.joinToString { it.entry.name }.take(180))
            batch.commitInBackground("Bulk", "bulk add")
        }
        val count = chosen.size
        text = ""
        excluded.clear()
        scope.launch { snackbar.showSnackbar(context.getString(R.string.bulk_done, count)) }
    }

    ScreenScaffold(title = stringResource(R.string.bulk_title), onBack = { nav.popBackStack() }, snackbarHostState = snackbar) { padding ->
        LazyColumn(
            Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Text(stringResource(R.string.bulk_body), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(stringResource(R.string.bulk_text_hint)) },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                                .putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.bulk_voice_prompt))
                            if (intent.resolveActivity(context.packageManager) != null) voice.launch(intent)
                            else scope.launch { snackbar.showSnackbar(context.getString(R.string.bulk_voice_unavailable)) }
                        },
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    ) {
                        Icon(painterResource(R.drawable.ic_mic), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(R.string.bulk_voice))
                    }
                }
            }
            item { SwitchRow(stringResource(R.string.bulk_to_list), toList) { toList = it } }
            if (plans.isNotEmpty()) item { Text(stringResource(R.string.bulk_preview), style = MaterialTheme.typography.titleMedium) }
            items(plans, key = { it.key }) { plan ->
                val mismatch = plan.entry.mismatch
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            mismatch -> MaterialTheme.colorScheme.errorContainer
                            plan.existing != null -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ),
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = !mismatch && excluded[plan.key] != true,
                            onCheckedChange = { excluded[plan.key] = !it },
                            enabled = !mismatch,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(plan.existing?.name ?: plan.entry.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                stringResource(
                                    R.string.bulk_line_summary,
                                    Formats.quantity(plan.entry.quantity, plan.entry.unit),
                                    stringResource(if (plan.existing != null) R.string.bulk_existing else R.string.bulk_new),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (plan.entry.lines.size > 1) {
                                Text(stringResource(R.string.bulk_lines_merged, plan.entry.lines.size), style = MaterialTheme.typography.bodySmall)
                            }
                            if (mismatch) {
                                Text(
                                    stringResource(R.string.bulk_unit_mismatch, plan.entry.unit),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
            item {
                Button(onClick = ::commit, enabled = chosen.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                    Text(if (chosen.isEmpty()) stringResource(R.string.bulk_nothing) else stringResource(R.string.bulk_add, chosen.size))
                }
            }
        }
    }
}
