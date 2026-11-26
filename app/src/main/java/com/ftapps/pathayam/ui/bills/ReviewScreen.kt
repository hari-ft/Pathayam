package com.ftapps.pathayam.ui.bills

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import com.ftapps.pathayam.domain.money.LinePrice
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.saveable.rememberSaveable
import com.ftapps.pathayam.ui.common.ConfirmDialog
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.BillDraft
import com.ftapps.pathayam.data.DraftBuilder
import com.ftapps.pathayam.data.DraftLine
import com.ftapps.pathayam.data.LineProblem
import com.ftapps.pathayam.data.PurchaseService
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.data.model.Purchase
import com.ftapps.pathayam.domain.bill.MatchSource
import com.ftapps.pathayam.ui.buy.ItemPickerDialog
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.DropdownField
import com.ftapps.pathayam.ui.items.UnitDropdown
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.util.Formats
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.launch

@Composable
fun ManualPurchaseScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val existing = container.billDraft.restore(session.hid)
        if (existing?.source != Purchase.SOURCE_MANUAL) {
            container.billDraft.set(DraftBuilder.manual(session.hid, items.filter { it.onBuyList && it.inCart }, shops))
        }
        ready = true
    }
    if (ready) ReviewScreen(nav, session)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val draftState by container.billDraft.draft.collectAsStateWithLifecycle()
    var restoring by remember { mutableStateOf(draftState?.hid != session.hid) }
    LaunchedEffect(session.hid) {
        container.billDraft.restore(session.hid)
        restoring = false
    }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val draft = draftState?.takeIf { it.hid == session.hid }
    if (draft == null) {
        if (!restoring && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            ScreenScaffold(title = stringResource(R.string.review_title), onBack = { nav.popBackStack() }) { padding ->
                Column(Modifier.padding(padding).fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.review_draft_lost), style = MaterialTheme.typography.bodyLarge)
                    Button(onClick = { nav.popBackStack() }) { Text(stringResource(R.string.action_back)) }
                }
            }
        }
        return
    }
    ReviewContent(nav, session, draft)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewContent(nav: NavHostController, session: SessionState.Ready, draft: BillDraft) {
    val container = appContainer()
    val items by container.store.items.collectAsStateWithLifecycle()
    val allItems by container.store.allItems.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val categories by container.store.categories.collectAsStateWithLifecycle()
    val service = remember(session.hid, session.actor) { PurchaseService(session.hid, session.actor) }
    val scope = rememberCoroutineScope()
    val byId = remember(items) { items.associateBy { it.id } }
    var pickingFor by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var duplicateWarning by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var edited by rememberSaveable { mutableStateOf(false) }
    var totalText by remember(draft.total) { mutableStateOf(draft.total?.let(Formats::plain).orEmpty()) }

    fun update(transform: (BillDraft) -> BillDraft) {
        edited = true
        container.billDraft.update(transform)
    }
    fun updateLine(key: Long, transform: (DraftLine) -> DraftLine) = update { d -> d.copy(lines = d.lines.map { if (it.key == key) transform(it) else it }) }

    fun discardAndLeave() {
        container.billDraft.clear()
        nav.popBackStack()
    }
    fun leave() {
        if (edited || draft.source == Purchase.SOURCE_BILL) confirmDiscard = true else discardAndLeave()
    }

    val problems = draft.lines.mapNotNull { line -> service.problem(line, byId)?.let { line.key to it } }.toMap()
    val shopMissing = draft.shopId == null && draft.shopName.isBlank()

    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }

    fun doSave() {
        val toSave = draft
        scope.launch {
            val pages = withContext(Dispatchers.IO) {
                toSave.imagePaths.mapNotNull { path -> runCatching { File(path).readBytes() }.getOrNull() }
            }
            val id = try {
                service.save(toSave, allItems, shops, pages)
            } catch (error: IllegalStateException) {
                saving = false
                saveError = true
                return@launch
            }
            container.billDraft.clear()
            val current = nav.currentDestination?.id
            nav.navigate(Routes.summary(id)) {
                if (current != null) popUpTo(current) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    BackHandler(enabled = !saving) { leave() }
    ScreenScaffold(
        title = stringResource(if (draft.source == Purchase.SOURCE_BILL) R.string.review_title else R.string.review_manual_title),
        onBack = { if (!saving) leave() },
        bottomBar = {
            Surface(tonalElevation = 6.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
                    Text(stringResource(R.string.review_lines_total, Formats.money(draft.linesTotal)), style = MaterialTheme.typography.bodyMedium)
                    if (saveError) Text(stringResource(R.string.review_too_long), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = {
                            saving = true
                            scope.launch {
                                if (service.duplicateExists(draft, shops)) {
                                    duplicateWarning = true
                                    saving = false
                                } else {
                                    doSave()
                                }
                            }
                        },
                        enabled = !saving && problems.isEmpty() && !shopMissing && draft.lines.any { !it.skip },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (problems.isNotEmpty()) stringResource(R.string.review_fix_first, problems.size) else stringResource(R.string.review_save))
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text(stringResource(R.string.review_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DropdownField(
                            label = stringResource(R.string.review_shop),
                            selected = shops.firstOrNull { it.id == draft.shopId },
                            options = shops,
                            display = { it.name },
                            onSelect = { shop -> update { it.copy(shopId = shop?.id, shopName = shop?.name.orEmpty()) } },
                            allowNone = true,
                        )
                        if (draft.shopId == null) {
                            OutlinedTextField(
                                value = draft.shopName,
                                onValueChange = { value -> update { it.copy(shopName = value.take(60)) } },
                                label = { Text(stringResource(R.string.review_shop_new_name)) },
                                isError = shopMissing,
                                supportingText = if (shopMissing) { { Text(stringResource(R.string.review_shop_required)) } } else null,
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        draft.printedShopName?.let { Text(stringResource(R.string.review_shop_printed, it), style = MaterialTheme.typography.bodySmall) }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(onClick = { pickingDate = true }) {
                                Icon(Icons.Default.DateRange, contentDescription = stringResource(R.string.review_date))
                                Spacer(Modifier.width(8.dp))
                                Text(Formats.date(draft.date))
                            }
                            OutlinedTextField(
                                value = totalText,
                                onValueChange = { value ->
                                    totalText = value.take(12)
                                    update { it.copy(total = value.replace(',', '.').toDoubleOrNull()) }
                                },
                                label = { Text(stringResource(R.string.review_total)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
            items(draft.lines, key = { it.key }) { line ->
                ReviewLine(
                    line = line,
                    item = line.itemId?.let(byId::get),
                    problem = problems[line.key],
                    categories = categories,
                    onChange = { transform -> updateLine(line.key, transform) },
                    onPick = { pickingFor = line.key },
                )
            }
            item {
                OutlinedButton(onClick = {
                    update { d ->
                        val key = (d.lines.maxOfOrNull { it.key } ?: 0L) + 1
                        d.copy(lines = d.lines + DraftLine(key, "", null, null, 0.0, MatchSource.NONE, 1.0, "pcs", 0.0, null, null))
                    }
                }) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.review_add_line))
                }
            }
        }
    }

    pickingFor?.let { key ->
        ItemPickerDialog(items = items, onDismiss = { pickingFor = null }) { picked ->
            pickingFor = null
            updateLine(key) { it.copy(itemId = picked.id, newName = null, unit = if (it.unitFromBill && it.unit.isNotBlank()) it.unit else picked.unit, text = it.text.ifBlank { picked.name }) }
        }
    }
    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = draft.date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { millis -> update { it.copy(date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()) } }
                    pickingDate = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(state = state) }
    }
    if (duplicateWarning) {
        AlertDialog(
            onDismissRequest = { duplicateWarning = false },
            title = { Text(stringResource(R.string.review_duplicate_title)) },
            text = { Text(stringResource(R.string.review_duplicate_body)) },
            confirmButton = {
                TextButton(onClick = {
                    duplicateWarning = false
                    if (!saving) {
                        saving = true
                        doSave()
                    }
                }) { Text(stringResource(R.string.review_save_anyway)) }
            },
            dismissButton = { TextButton(onClick = { duplicateWarning = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (confirmDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.review_discard_title),
            message = stringResource(R.string.review_discard_body),
            confirmLabel = stringResource(R.string.review_discard),
            destructive = true,
            onConfirm = {
                confirmDiscard = false
                discardAndLeave()
            },
            onDismiss = { confirmDiscard = false },
        )
    }
}

@Composable
private fun UnitPriceSummary(amount: Double, quantity: Double, unit: String, mrp: Double?) {
    val unitPrice = LinePrice.unitPrice(amount, quantity) ?: return
    val difference = LinePrice.mrpDifference(mrp, unitPrice)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.line_unit_price, Formats.money(unitPrice), unit),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f),
        )
        when {
            difference == null -> Unit
            difference > 0 -> Text(stringResource(R.string.line_below_mrp, Formats.money(difference)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            difference < 0 -> Text(stringResource(R.string.line_above_mrp, Formats.money(-difference)), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            else -> Text(stringResource(R.string.line_at_mrp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewLine(
    line: DraftLine,
    item: Item?,
    problem: LineProblem?,
    categories: List<Category>,
    onChange: ((DraftLine) -> DraftLine) -> Unit,
    onPick: () -> Unit,
) {
    var qtyText by remember(line.key) { mutableStateOf(Formats.plain(line.quantity)) }
    var amountText by remember(line.key) { mutableStateOf(Formats.plain(line.price)) }
    var mrpText by remember(line.key) { mutableStateOf(line.mrp?.let(Formats::plain).orEmpty()) }
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                line.skip -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
                problem != null -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surfaceContainerLow
            },
        ),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (line.text.isNotBlank()) Text(line.text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (line.skip) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.review_skipped), modifier = Modifier.weight(1f))
                    TextButton(onClick = { onChange { it.copy(skip = false) } }) { Text(stringResource(R.string.review_unskip)) }
                }
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    when {
                        item != null -> {
                            Text(item.name, fontWeight = FontWeight.SemiBold)
                            val source = when (line.source) {
                                MatchSource.LEARNED -> stringResource(R.string.review_source_learned)
                                MatchSource.BUY_LIST -> stringResource(R.string.review_source_list)
                                MatchSource.ALL_ITEMS -> stringResource(R.string.review_source_all)
                                MatchSource.NONE -> ""
                            }
                            if (line.itemId == line.suggestedItemId && source.isNotEmpty()) {
                                Text(stringResource(R.string.review_confidence_source, (line.confidence * 100).toInt(), source), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        line.newName != null -> OutlinedTextField(
                            value = line.newName,
                            onValueChange = { value -> onChange { it.copy(newName = value.take(80)) } },
                            label = { Text(stringResource(R.string.review_new_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        else -> Text(stringResource(R.string.review_no_match), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (line.newName != null && item == null) {
                DropdownField(
                    label = stringResource(R.string.item_category),
                    selected = categories.firstOrNull { it.id == line.newCategoryId },
                    options = categories,
                    display = { it.name },
                    onSelect = { selected -> onChange { it.copy(newCategoryId = selected?.id ?: Category.OTHER_ID) } },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { value -> qtyText = value.take(8); value.replace(',', '.').toDoubleOrNull()?.let { q -> onChange { it.copy(quantity = q) } } },
                    label = { Text(stringResource(R.string.review_quantity)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                UnitDropdown(stringResource(R.string.review_unit), line.unit, { unit -> onChange { it.copy(unit = unit ?: it.unit, unitFromBill = it.unitFromBill || unit != null) } }, Modifier.weight(1.1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { value -> amountText = value.take(10); value.replace(',', '.').toDoubleOrNull()?.let { a -> onChange { it.copy(price = a) } } },
                    label = { Text(stringResource(R.string.review_amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = mrpText,
                    onValueChange = { value -> mrpText = value.take(10); onChange { it.copy(mrp = value.replace(',', '.').toDoubleOrNull()) } },
                    label = { Text(stringResource(R.string.review_mrp)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            UnitPriceSummary(line.price, line.quantity, line.unit, line.mrp)
            when (problem) {
                LineProblem.NO_ITEM -> Text(stringResource(R.string.review_problem_no_item), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                LineProblem.UNIT_MISMATCH -> Text(stringResource(R.string.review_problem_unit, line.unit, item?.unit.orEmpty()), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                LineProblem.BAD_QUANTITY -> Text(stringResource(R.string.review_problem_quantity), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                null -> Unit
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = onPick, label = { Text(stringResource(R.string.review_change_match)) })
                AssistChip(onClick = { onChange { it.copy(itemId = null, newName = it.newName ?: DraftBuilder.cleanName(it.text)) } }, label = { Text(stringResource(R.string.review_make_new)) })
                AssistChip(onClick = { onChange { it.copy(skip = true) } }, label = { Text(stringResource(R.string.review_skip)) })
            }
        }
    }
}
