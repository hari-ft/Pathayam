package com.ftapps.pathayam.work

import android.content.Context
import com.ftapps.pathayam.data.AppPrefs
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.bool
import com.ftapps.pathayam.data.instant
import com.ftapps.pathayam.data.isPermissionDenied
import com.ftapps.pathayam.data.toTimestamp
import com.ftapps.pathayam.domain.cleanup.BinItem
import com.ftapps.pathayam.domain.cleanup.CleanupPlanner
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

object CleanupService {
    private const val TAG = "CleanupService"
    private const val BATCH_LIMIT = 400
    private const val ITEMS_PER_BATCH = 200
    private const val MAX_ROUNDS = 25
    private const val COMMIT_TIMEOUT_MS = 30_000L

    private val mutex = Mutex()

    suspend fun runIfDue(context: Context, hid: String, recycleBinDays: Int) {
        mutex.withLock {
            val prefs = AppPrefs(context)
            val now = Instant.now()
            val last = prefs.lastCleanup(hid)?.let(Instant::ofEpochMilli)
            if (!CleanupPlanner.shouldRun(last, now)) return
            val activityOk = step("activity") { deleteOldActivity(hid, now) }
            val binOk = step("recycle bin") { purgeBin(hid, now, recycleBinDays) }
            if (activityOk || binOk) prefs.setLastCleanup(hid, now.toEpochMilli())
        }
    }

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

    private suspend fun deleteOldActivity(hid: String, now: Instant): Int {
        val cutoff = CleanupPlanner.activityCutoff(now).toTimestamp()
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
            withTimeout(COMMIT_TIMEOUT_MS) { batch.commit().await() }
            removed += snapshot.size()
            if (snapshot.size() < BATCH_LIMIT) return removed
        }
        return removed
    }

    private suspend fun purgeBin(hid: String, now: Instant, recycleBinDays: Int): Int {
        val snapshot = Fs.items(hid).whereNotEqualTo("deletedAt", null).get(Source.SERVER).await()
        val docs = snapshot.documents.associateBy { it.id }
        val binItems = snapshot.documents.mapNotNull { doc -> doc.instant("deletedAt")?.let { BinItem(doc.id, it) } }
        val expired = CleanupPlanner.expiredBinItems(binItems, now, recycleBinDays)
        if (expired.isEmpty()) return 0
        var removed = 0
        expired.chunked(ITEMS_PER_BATCH).forEach { chunk ->
            val batch = Fs.db.batch()
            chunk.forEach { id ->
                batch.delete(Fs.items(hid).document(id))
                if (docs[id]?.bool("hasThumbnail") == true) batch.delete(Fs.thumbs(hid).document(id))
            }
            withTimeout(COMMIT_TIMEOUT_MS) { batch.commit().await() }
            removed += chunk.size
        }
        return removed
    }
}
