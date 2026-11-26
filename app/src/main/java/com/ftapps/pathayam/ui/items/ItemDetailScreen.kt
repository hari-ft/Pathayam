package com.ftapps.pathayam.ui.items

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Comment
import com.ftapps.pathayam.data.model.HistoryEntry
import com.ftapps.pathayam.data.snapshotsFlow
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.EmptyState
import com.ftapps.pathayam.ui.common.LabeledValue
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.util.Formats
import com.google.firebase.firestore.Query
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemDetailScreen(nav: NavHostController, session: SessionState.Ready, itemId: String) {
    val container = appContainer()
    val all by container.store.allItems.collectAsStateWithLifecycle()
    val categories by container.store.categories.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val item = all.firstOrNull { it.id == itemId }
    val actions = rememberItemActions(session)
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var comment by rememberSaveable { mutableStateOf("") }
    val history by produceState(initialValue = emptyList<HistoryEntry>(), itemId, session.hid) {
        Fs.history(session.hid, itemId).orderBy("at", Query.Direction.DESCENDING).limit(100).snapshotsFlow()
            .map { snap -> snap.documents.map(HistoryEntry::from) }
            .catch { emit(emptyList()) }
            .collect { value = it }
    }
    val comments by produceState(initialValue = emptyList<Comment>(), itemId, session.hid) {
        Fs.comments(session.hid, itemId).orderBy("at", Query.Direction.ASCENDING).limit(200).snapshotsFlow()
            .map { snap -> snap.documents.map(Comment::from) }
            .catch { emit(emptyList()) }
            .collect { value = it }
    }
    val memberIds = remember(session.members) { session.members.map { it.uid }.toSet() }
    val formerMember = stringResource(R.string.former_member)

    ScreenScaffold(
        title = item?.name ?: "",
        onBack = { nav.popBackStack() },
        actions = {
            if (item != null && !item.isDeleted) {
                IconButton(onClick = { actions.setFavourite(item, !item.favourite) }) {
                    Icon(
                        if (item.favourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = stringResource(if (item.favourite) R.string.item_favourite_remove else R.string.item_favourite_add),
                        tint = if (item.favourite) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = { nav.navigateSingle(Routes.itemEdit(item.id)) }) { Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.action_edit)) }
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.action_more)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(if (item.archived) R.string.item_unarchive else R.string.item_archive)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_archive), contentDescription = null) },
                        onClick = { menu = false; actions.setArchived(item, !item.archived) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.item_merge)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_merge), contentDescription = null) },
                        onClick = { menu = false; nav.navigateSingle(Routes.merge(item.id)) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.item_prices)) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_chart), contentDescription = null) },
                        onClick = { menu = false; nav.navigateSingle(Routes.prices(item.id)) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_delete)) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                        onClick = { menu = false; confirmDelete = true },
                    )
                }
            }
        },
    ) { padding ->
        if (item == null) {
            EmptyState(Icons.Default.Delete, stringResource(R.string.item_not_found), modifier = Modifier.padding(padding))
            return@ScreenScaffold
        }
        LazyColumn(Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        ItemThumb(session.hid, item, 96.dp)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.item_in_stock), style = MaterialTheme.typography.labelMedium)
                            Text(
                                Formats.quantity(item.quantity, item.unit),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            item.packSize?.let { size -> Text(stringResource(R.string.item_pack_of, Formats.plain(size), item.packUnit.orEmpty()), style = MaterialTheme.typography.bodySmall) }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalIconButton(onClick = { actions.changeQuantity(item, 1.0) }) { Icon(Icons.Default.Add, contentDescription = stringResource(R.string.item_increase)) }
                            FilledTonalIconButton(onClick = { if (item.quantity > 0) actions.changeQuantity(item, -minOf(1.0, item.quantity)) }, enabled = item.quantity > 0) {
                                Icon(painterResource(R.drawable.ic_remove), contentDescription = stringResource(R.string.item_decrease))
                            }
                        }
                    }
                }
            }
            item {
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { actions.finished(item) }) { Text(stringResource(R.string.item_finished)) }
                    FilledTonalButton(onClick = { actions.setOnBuyList(item, !item.onBuyList) }) {
                        Text(stringResource(if (item.onBuyList) R.string.item_buy_remove else R.string.item_buy_add))
                    }
                    if (item.onBuyList) {
                        AssistChip(onClick = { actions.setUrgent(item, !item.urgent) }, label = { Text(stringResource(R.string.item_urgent)) },
                            leadingIcon = if (item.urgent) { { Icon(painterResource(R.drawable.ic_bolt), contentDescription = null, tint = MaterialTheme.colorScheme.error) } } else null)
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    LabeledValue(stringResource(R.string.item_category), listOfNotNull(
                        categories.firstOrNull { it.id == item.categoryId }?.name,
                        categories.firstOrNull { it.id == item.categoryId }?.subcategories?.firstOrNull { it.id == item.subcategoryId }?.name,
                    ).joinToString(" › "))
                    item.location?.let { LabeledValue(stringResource(R.string.item_location), it) }
                    item.usualShopId?.let { id -> shops.firstOrNull { it.id == id }?.let { LabeledValue(stringResource(R.string.item_usual_shop), it.name) } }
                    if (item.onBuyList) LabeledValue(stringResource(R.string.item_needed), Formats.quantity(item.neededQuantity, item.unit))
                    item.lastPrice?.let { price ->
                        val shopName = item.lastShopId?.let { id -> shops.firstOrNull { it.id == id }?.name }
                        LabeledValue(stringResource(R.string.item_last_price), listOfNotNull(Formats.money(price), shopName).joinToString(" · "))
                    }
                    item.notes?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
                    val adder = when {
                        item.addedBy == null -> null
                        item.addedBy in memberIds -> session.members.first { it.uid == item.addedBy }.displayName
                        else -> formerMember
                    }
                    adder?.let { Text(stringResource(R.string.item_added_by, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
                }
                HorizontalDivider()
            }
            item { SectionTitle(stringResource(R.string.item_comments)) }
            if (comments.isEmpty()) item { Text(stringResource(R.string.item_no_comments), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp)) }
            items(comments, key = { "c_" + it.id }) { c ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = if (c.by == session.profile.uid) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.text)
                            Text(
                                stringResource(R.string.history_by, if (c.by in memberIds) c.byName else formerMember, c.at?.let(Formats::dateTime).orEmpty()),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (c.by == session.profile.uid || session.isOwner) {
                            IconButton(onClick = { actions.deleteComment(item.id, c.id) }) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(18.dp)) }
                        }
                    }
                }
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = comment,
                        onValueChange = { comment = it.take(2000) },
                        placeholder = { Text(stringResource(R.string.item_comment_hint)) },
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { actions.addComment(item, comment); comment = "" }, enabled = comment.isNotBlank()) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.item_comment_send))
                    }
                }
                HorizontalDivider()
            }
            item { SectionTitle(stringResource(R.string.item_history)) }
            if (history.isEmpty()) item { Text(stringResource(R.string.item_no_history), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp)) }
            val categoryNames = categories.associate { it.id to it.name }
            val subcategoryNames = categories.flatMap { it.subcategories }.associate { it.id to it.name }
            val shopNames = shops.associate { it.id to it.name }
            items(history, key = { "h_" + it.id }) { entry ->
                HistoryRow(entry, if (entry.by in memberIds) entry.byName else formerMember, categoryNames, subcategoryNames, shopNames)
            }
        }
    }
    if (confirmDelete && item != null) {
        ConfirmDialog(
            title = stringResource(R.string.action_delete),
            message = stringResource(R.string.item_delete_confirm, item.name),
            confirmLabel = stringResource(R.string.action_delete),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                actions.softDelete(item)
                nav.previousBackStackEntry?.takeIf { it.destination.route == Routes.ITEMS }?.savedStateHandle?.let { handle ->
                    handle[DELETED_ITEM_NAME] = item.name
                    handle[DELETED_ITEM_ID] = item.id
                }
                nav.popBackStack()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun HistoryRow(
    entry: HistoryEntry,
    who: String,
    categoryNames: Map<String, String>,
    subcategoryNames: Map<String, String>,
    shopNames: Map<String, String>,
) {
    val emptyValue = stringResource(R.string.history_empty_value)
    val removedValue = stringResource(R.string.history_removed_value)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(stringResource(historyLabel(entry.action)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        entry.changes.forEach { change ->
            val label = fieldLabel(change.field)?.let { stringResource(it) } ?: change.field
            fun show(value: String?): String = when (change.field) {
                "categoryId" -> value?.let { categoryNames[it] ?: removedValue }
                "subcategoryId" -> value?.let { subcategoryNames[it] ?: removedValue }
                "usualShopId" -> value?.let { shopNames[it] ?: removedValue }
                else -> value
            } ?: emptyValue
            Text(stringResource(R.string.history_change, label, show(change.from), show(change.to)), style = MaterialTheme.typography.bodySmall)
        }
        Text(stringResource(R.string.history_by, who, entry.at?.let(Formats::dateTime).orEmpty()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
