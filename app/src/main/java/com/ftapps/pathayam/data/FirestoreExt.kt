package com.ftapps.pathayam.data

import com.ftapps.pathayam.log.AppLog
import com.google.firebase.Timestamp
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.WriteBatch
import java.time.Instant
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

fun Query.snapshotsFlow(): Flow<QuerySnapshot> = callbackFlow {
    val registration = addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
        if (error != null) {
            close(error)
            return@addSnapshotListener
        }
        if (snapshot != null) trySend(snapshot)
    }
    awaitClose { registration.remove() }
}

fun DocumentReference.snapshotsFlow(): Flow<DocumentSnapshot> = callbackFlow {
    val registration = addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
        if (error != null) {
            close(error)
            return@addSnapshotListener
        }
        if (snapshot != null) trySend(snapshot)
    }
    awaitClose { registration.remove() }
}

private val estimate = DocumentSnapshot.ServerTimestampBehavior.ESTIMATE

fun DocumentSnapshot.str(field: String): String? = get(field) as? String
fun DocumentSnapshot.strOr(field: String, fallback: String = ""): String = str(field) ?: fallback
fun DocumentSnapshot.dbl(field: String): Double? = (get(field) as? Number)?.toDouble()
fun DocumentSnapshot.dblOr(field: String, fallback: Double = 0.0): Double = dbl(field) ?: fallback
fun DocumentSnapshot.lng(field: String): Long? = (get(field) as? Number)?.toLong()
fun DocumentSnapshot.bool(field: String): Boolean = get(field) as? Boolean ?: false
fun DocumentSnapshot.instant(field: String): Instant? = getTimestamp(field, estimate)?.toInstant()
fun DocumentSnapshot.blobBytes(field: String): ByteArray? = (get(field) as? Blob)?.toBytes()

@Suppress("UNCHECKED_CAST")
fun DocumentSnapshot.strList(field: String): List<String> = (get(field) as? List<*>)?.filterIsInstance<String>().orEmpty()

@Suppress("UNCHECKED_CAST")
fun DocumentSnapshot.mapList(field: String): List<Map<String, Any?>> =
    (get(field) as? List<*>)?.filterIsInstance<Map<String, Any?>>().orEmpty()

fun Map<String, Any?>.str(key: String): String? = this[key] as? String
fun Map<String, Any?>.dbl(key: String): Double? = (this[key] as? Number)?.toDouble()
fun Map<String, Any?>.bool(key: String): Boolean = this[key] as? Boolean ?: false

fun Instant.toTimestamp(): Timestamp = Timestamp(epochSecond, nano)

fun FirebaseFirestoreException.isPermissionDenied(): Boolean = code == FirebaseFirestoreException.Code.PERMISSION_DENIED

object WriteErrors {
    private val _errors = MutableSharedFlow<Throwable>(extraBufferCapacity = 8)
    val errors: SharedFlow<Throwable> = _errors.asSharedFlow()

    fun report(error: Throwable) {
        _errors.tryEmit(error)
    }
}

fun WriteBatch.commitInBackground(tag: String, what: String) {
    commit().addOnFailureListener { error ->
        AppLog.e(tag, "Write failed: $what", error)
        WriteErrors.report(error)
    }
}

suspend fun WriteBatch.commitOnline(timeoutMs: Long = 20_000): Boolean {
    val task = commit()
    val confirmed = withTimeoutOrNull(timeoutMs) {
        task.await()
        true
    } ?: false
    if (!confirmed) {
        AppLog.w("Firestore", "Write not confirmed within ${timeoutMs}ms, it stays queued and commits when online")
        task.addOnFailureListener { error ->
            AppLog.e("Firestore", "Queued write failed", error)
            WriteErrors.report(error)
        }
    }
    return confirmed
}
