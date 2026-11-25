package com.ftapps.pathayam.data

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.WriteBatch

data class Actor(val uid: String, val name: String)

object ActivityLog {
    const val ITEM_ADDED = "item_added"
    const val ITEM_EDITED = "item_edited"
    const val ITEM_DELETED = "item_deleted"
    const val ITEM_RESTORED = "item_restored"
    const val ITEM_PURGED = "item_purged"
    const val ITEM_MERGED = "item_merged"
    const val ITEM_FINISHED = "item_finished"
    const val BUY_ADDED = "buy_added"
    const val BUY_REMOVED = "buy_removed"
    const val BUY_CLAIMED = "buy_claimed"
    const val PURCHASE_SAVED = "purchase_saved"
    const val PURCHASE_UNDONE = "purchase_undone"
    const val MEMBER_JOINED = "member_joined"
    const val MEMBER_LEFT = "member_left"
    const val MEMBER_REMOVED = "member_removed"
    const val OWNER_CHANGED = "owner_changed"
    const val CODE_REGENERATED = "code_regenerated"
    const val SETTINGS_CHANGED = "settings_changed"
    const val CATEGORY_CHANGED = "category_changed"
    const val SHOP_CHANGED = "shop_changed"
    const val TEMPLATE_CHANGED = "template_changed"
    const val TRACKER_CHANGED = "tracker_changed"
    const val BULK_ADDED = "bulk_added"
    const val CSV_IMPORTED = "csv_imported"
    const val BACKUP_RESTORED = "backup_restored"

    fun add(batch: WriteBatch, hid: String, actor: Actor, action: String, target: String) {
        batch.set(Fs.activity(hid).document(), entry(actor, action, target))
    }

    fun entry(actor: Actor, action: String, target: String): Map<String, Any?> = mapOf(
        "at" to FieldValue.serverTimestamp(),
        "by" to actor.uid,
        "byName" to actor.name,
        "action" to action,
        "target" to target.take(200),
    )
}
