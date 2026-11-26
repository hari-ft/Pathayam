package com.ftapps.pathayam.ui.items

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.ActivityLog
import com.ftapps.pathayam.data.ItemActions
import com.ftapps.pathayam.data.ListActions
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.ThumbCache
import com.ftapps.pathayam.data.model.Item
import com.ftapps.pathayam.domain.units.UnitKey
import com.ftapps.pathayam.ui.common.ThumbImage

@Composable
fun rememberItemActions(session: SessionState.Ready): ItemActions =
    remember(session.hid, session.actor) { ItemActions(session.hid, session.actor) }

@Composable
fun rememberListActions(session: SessionState.Ready): ListActions =
    remember(session.hid, session.actor) { ListActions(session.hid, session.actor) }

@Composable
fun ItemThumb(hid: String, item: Item, size: Dp) {
    val version = item.thumbVersion
    val bytes by produceState(initialValue = ThumbCache.peek(hid, item.id, version), hid, item.id, item.hasThumbnail, version) {
        if (!item.hasThumbnail) {
            value = null
            return@produceState
        }
        val cached = ThumbCache.peek(hid, item.id, version)
        if (cached != null) {
            value = cached
            return@produceState
        }
        ThumbCache.load(hid, item.id, version)?.let { value = it }
    }
    ThumbImage(bytes = bytes, size = size) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                item.name.take(1).uppercase(),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropdownField(
    label: String,
    selected: T?,
    options: List<T>,
    display: (T) -> String,
    onSelect: (T?) -> Unit,
    modifier: Modifier = Modifier,
    allowNone: Boolean = false,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value = selected?.let(display) ?: stringResource(R.string.none),
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text(label) },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            modifier = Modifier.fillMaxWidth(),
        )
        Box(Modifier.matchParentSize().clickable(enabled = enabled) { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (allowNone) {
                DropdownMenuItem(text = { Text(stringResource(R.string.none)) }, onClick = { expanded = false; onSelect(null) })
            }
            options.forEach { option ->
                DropdownMenuItem(text = { Text(display(option)) }, onClick = { expanded = false; onSelect(option) })
            }
        }
    }
}

@Composable
fun UnitDropdown(label: String, selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier, allowNone: Boolean = false, enabled: Boolean = true) {
    DropdownField(
        label = label,
        selected = selected?.let { UnitKey.fromKey(it) },
        options = UnitKey.entries.toList(),
        display = { it.key },
        onSelect = { onSelect(it?.key) },
        modifier = modifier,
        allowNone = allowNone,
        enabled = enabled,
    )
}

@StringRes
fun historyLabel(action: String): Int = when (action) {
    ItemActions.HISTORY_CREATED -> R.string.history_created
    ItemActions.HISTORY_QUANTITY -> R.string.history_quantity
    ItemActions.HISTORY_FINISHED -> R.string.history_finished
    ItemActions.HISTORY_DELETED -> R.string.history_deleted
    ItemActions.HISTORY_RESTORED -> R.string.history_restored
    ItemActions.HISTORY_MERGED -> R.string.history_merged
    ItemActions.HISTORY_BUY_ADDED -> R.string.history_buy_added
    ItemActions.HISTORY_BUY_REMOVED -> R.string.history_buy_removed
    ItemActions.HISTORY_PURCHASED -> R.string.history_purchased
    ItemActions.HISTORY_PURCHASE_UNDONE -> R.string.history_purchase_undone
    else -> R.string.history_edited
}

@StringRes
fun fieldLabel(field: String): Int? = when (field) {
    "name" -> R.string.field_name
    "categoryId" -> R.string.field_categoryId
    "subcategoryId" -> R.string.field_subcategoryId
    "quantity" -> R.string.field_quantity
    "unit" -> R.string.field_unit
    "packSize" -> R.string.field_packSize
    "packUnit" -> R.string.field_packUnit
    "location" -> R.string.field_location
    "notes" -> R.string.field_notes
    "usualShopId" -> R.string.field_usualShopId
    "favourite" -> R.string.field_favourite
    "archived" -> R.string.field_archived
    "photo" -> R.string.field_photo
    "neededQuantity" -> R.string.field_neededQuantity
    "urgent" -> R.string.field_urgent
    "merged" -> R.string.field_merged
    else -> null
}

@StringRes
fun activityLabel(action: String): Int = when (action) {
    ActivityLog.ITEM_ADDED -> R.string.act_item_added
    ActivityLog.ITEM_EDITED -> R.string.act_item_edited
    ActivityLog.ITEM_DELETED -> R.string.act_item_deleted
    ActivityLog.ITEM_RESTORED -> R.string.act_item_restored
    ActivityLog.ITEM_PURGED -> R.string.act_item_purged
    ActivityLog.ITEM_MERGED -> R.string.act_item_merged
    ActivityLog.ITEM_FINISHED -> R.string.act_item_finished
    ActivityLog.BUY_ADDED -> R.string.act_buy_added
    ActivityLog.BUY_REMOVED -> R.string.act_buy_removed
    ActivityLog.BUY_CLAIMED -> R.string.act_buy_claimed
    ActivityLog.PURCHASE_SAVED -> R.string.act_purchase_saved
    ActivityLog.PURCHASE_UNDONE -> R.string.act_purchase_undone
    ActivityLog.MEMBER_JOINED -> R.string.act_member_joined
    ActivityLog.MEMBER_LEFT -> R.string.act_member_left
    ActivityLog.MEMBER_REMOVED -> R.string.act_member_removed
    ActivityLog.OWNER_CHANGED -> R.string.act_owner_changed
    ActivityLog.CODE_REGENERATED -> R.string.act_code_regenerated
    ActivityLog.SETTINGS_CHANGED -> R.string.act_settings_changed
    ActivityLog.CATEGORY_CHANGED -> R.string.act_category_changed
    ActivityLog.SHOP_CHANGED -> R.string.act_shop_changed
    ActivityLog.TEMPLATE_CHANGED -> R.string.act_template_changed
    ActivityLog.TRACKER_CHANGED -> R.string.act_tracker_changed
    ActivityLog.BULK_ADDED -> R.string.act_bulk_added
    ActivityLog.CSV_IMPORTED -> R.string.act_csv_imported
    ActivityLog.BACKUP_RESTORED -> R.string.act_backup_restored
    else -> R.string.act_other
}

fun NavHostController.navigateSingle(route: String) = navigate(route) { launchSingleTop = true }

const val DELETED_ITEM_ID = "deletedItemId"
const val DELETED_ITEM_NAME = "deletedItemName"

@Composable
fun QuantityBadgeSize(): Dp = 44.dp

@Composable
fun SquareSpacer(size: Dp) = Box(Modifier.size(size))
