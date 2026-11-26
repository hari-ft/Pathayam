package com.ftapps.pathayam.work

import android.content.Context
import com.ftapps.pathayam.PathayamApp
import com.ftapps.pathayam.data.AppPrefs
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.PurchaseService
import com.ftapps.pathayam.data.bool
import com.ftapps.pathayam.data.instant
import com.ftapps.pathayam.data.isPermissionDenied
import com.ftapps.pathayam.data.toTimestamp
import com.ftapps.pathayam.domain.cleanup.BinItem
import com.ftapps.pathayam.domain.cleanup.CleanupPlanner
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

object CleanupService {
    private const val TAG = "CleanupService"
    private const val BATCH_LIMIT = 400
    private const val ITEMS_PER_BATCH = 30
    private const val MAX_ROUNDS = 25
    private const val COMMIT_TIMEOUT_MS = 30_000L
    private const val PURCHASES_PER_BATCH = 40

    private val mutex = Mutex()

    suspend fun runIfDue(context: Context, hid: String, recycleBinDays: Int, billImageMonths: Int, isOwner: Boolean) {
        mutex.withLock {
            val prefs = AppPrefs(context)
            val now = Instant.now()
            val last = prefs.lastCleanup(hid)?.let(Instant::ofEpochMilli)
            if (!CleanupPlanner.shouldRun(last, now)) return
            val retentionDays = logRetentionDays(context)
            val activityOk = step("activity") { deleteOldActivity(hid, now, CleanupPlanner.activityDays(isOwner, retentionDays)) }
            val binOk = step("recycle bin") { purgeBin(hid, now, recycleBinDays) }
            val billsOk = step("bill images") { deleteOldBillImages(hid, now, billImageMonths) }
            if (activityOk && binOk && billsOk) prefs.setLastCleanup(hid, now.toEpochMilli())
        }
    }

    suspend fun runActivityNow(hid: String, retentionDays: Int, isOwner: Boolean) {
        mutex.withLock {
            step("activity") { deleteOldActivity(hid, Instant.now(), CleanupPlanner.activityDays(isOwner, retentionDays)) }
        }
    }

    private suspend fun logRetentionDays(context: Context): Int =
        (context.applicationContext as PathayamApp).logSettings.settings.first().retentionDays

    private suspend fun step(name: String, block: suspend () -> Int): Boolean = try {
        val count = block()
        AppLog.i(TAG, "Clean-up $name removed $count")
        true
    } catch (error: CancellationException) {
        throw error
    } catch (error: FirebaseFirestoreException) {
        if (error.isPermissionDenied()) {
            AppLog.w(TAG, "Clean-up $name not allowed", error)
            true
        } else {
            AppLog.w(TAG, "Clean-up $name failed: ${error.code}", error)
            false
        }
    } catch (error: Exception) {
        AppLog.w(TAG, "Clean-up $name failed", error)
        false
    }

    private suspend fun commit(batch: WriteBatch) {
        withTimeoutOrNull(COMMIT_TIMEOUT_MS) {
            batch.commit().await()
            true
        } ?: throw IllegalStateException("Clean-up write not confirmed in time")
    }

    private suspend fun deleteOldActivity(hid: String, now: Instant, days: Int): Int {
        val cutoff = CleanupPlanner.activityCutoff(now, days).toTimestamp()
        var removed = 0
        repeat(MAX_ROUNDS) {
            val snapshot = Fs.activity(hid)
                .whereLessThan("at", cutoff)
                .limit(BATCH_LIMIT.toLong())
                .get(Source.SERVER)
                .await()
            if (snapshot.isEmpty) return removed
            val batch = Fs.db.batch()
            snapshot.documents.forEach { batch.delete(it.reference) }
            commit(batch)
            removed += snapshot.size()
            if (snapshot.size() < BATCH_LIMIT) return removed
        }
        return removed
    }

    private suspend fun deleteOldBillImages(hid: String, now: Instant, months: Int): Int {
        val cutoff = CleanupPlanner.billImageCutoff(now, months) ?: return 0
        var removed = 0
        repeat(MAX_ROUNDS) {
            val snapshot = Fs.purchases(hid)
                .whereLessThan("billAt", cutoff.toTimestamp())
                .limit(PURCHASES_PER_BATCH.toLong())
                .get(Source.SERVER)
                .await()
            if (snapshot.isEmpty) return removed
            val batch = Fs.db.batch()
            snapshot.documents.forEach { doc ->
                val pages = (doc.getLong("billPages") ?: 0L).toInt().coerceIn(0, PurchaseService.MAX_BILL_PAGES)
                (0 until pages).forEach { batch.delete(Fs.billImages(hid).document(PurchaseService.billImageId(doc.id, it))) }
                batch.update(
                    doc.reference,
                    mapOf("billAt" to FieldValue.delete(), "billBytes" to 0L, "billRemoved" to true),
                )
            }
            commit(batch)
            removed += snapshot.size()
            if (snapshot.size() < PURCHASES_PER_BATCH) return removed
        }
        return removed
    }

    private suspend fun purgeBin(hid: String, now: Instant, recycleBinDays: Int): Int {
        val snapshot = Fs.items(hid).whereNotEqualTo("deletedAt", null).get(Source.SERVER).await()
        val expired = CleanupPlanner.expiredBinItems(binItems(snapshot.documents), now, recycleBinDays)
        if (expired.isEmpty()) return 0
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return 0
        val isOwner = Fs.household(hid).get(Source.SERVER).await().getString("ownerId") == uid
        var removed = 0
        var skipped = 0
        var failure: Exception? = null
        expired.chunked(ITEMS_PER_BATCH).forEach { chunk ->
            val fresh = Fs.items(hid).whereIn(FieldPath.documentId(), chunk).get(Source.SERVER).await().documents
            val stillExpired = CleanupPlanner.expiredBinItems(binItems(fresh), now, recycleBinDays).toSet()
            val plans = fresh.filter { it.id in stillExpired }.mapNotNull { doc ->
                val plan = purgePlan(hid, doc, uid, isOwner)
                if (plan == null) skipped++
                plan
            }
            if (plans.isEmpty()) return@forEach
            try {
                commitAll(plans.flatten())
                removed += plans.size
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLog.w(TAG, "Bin batch failed, retrying one item at a time", error)
                plans.forEach { plan ->
                    try {
                        commitAll(plan)
                        removed += 1
                    } catch (itemError: CancellationException) {
                        throw itemError
                    } catch (itemError: Exception) {
                        if (itemError is FirebaseFirestoreException && itemError.isPermissionDenied()) {
                            AppLog.w(TAG, "Bin item purge not allowed", itemError)
                        } else {
                            AppLog.w(TAG, "Bin item purge failed", itemError)
                            failure = itemError
                        }
                    }
                }
            }
        }
        if (skipped > 0) AppLog.i(TAG, "Left $skipped bin items for the owner because they have other members' comments")
        failure?.let { throw it }
        return removed
    }

    private fun binItems(docs: List<DocumentSnapshot>): List<BinItem> =
        docs.mapNotNull { doc -> doc.instant("deletedAt")?.let { BinItem(doc.id, it) } }

    private suspend fun purgePlan(hid: String, doc: DocumentSnapshot, uid: String, isOwner: Boolean): List<DocumentReference>? {
        val comments = Fs.comments(hid, doc.id).get(Source.SERVER).await().documents
        if (!isOwner && comments.any { it.getString("by") != uid }) return null
        val refs = ArrayList<DocumentReference>(comments.size + 2)
        comments.forEach { refs += it.reference }
        if (doc.bool("hasThumbnail")) refs += Fs.thumbs(hid).document(doc.id)
        refs += Fs.items(hid).document(doc.id)
        return refs
    }

    private suspend fun commitAll(refs: List<DocumentReference>) {
        refs.chunked(BATCH_LIMIT).forEach { group ->
            val batch = Fs.db.batch()
            group.forEach { batch.delete(it) }
            commit(batch)
        }
    }
}
