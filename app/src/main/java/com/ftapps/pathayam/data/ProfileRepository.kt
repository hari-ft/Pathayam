package com.ftapps.pathayam.data

import com.ftapps.pathayam.data.model.UserProfile
import com.ftapps.pathayam.log.AppLog
import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

class ProfileRepository {
    fun profile(uid: String): Flow<UserProfile?> =
        Fs.user(uid).snapshotsFlow().map { doc -> if (doc.exists()) UserProfile.from(doc) else null }

    suspend fun fetch(uid: String): UserProfile? {
        val doc = Fs.user(uid).get().await()
        return if (doc.exists()) UserProfile.from(doc) else null
    }

    suspend fun create(uid: String, name: String, mobile: String, email: String, photo: ByteArray?) {
        val data = hashMapOf<String, Any?>(
            "name" to name.trim(),
            "mobile" to mobile,
            "email" to email,
            "photo" to photo?.let { Blob.fromBytes(it) },
            "householdIds" to emptyList<String>(),
            "created" to FieldValue.serverTimestamp(),
        )
        awaitOrQueue(Fs.user(uid).set(data), "Profile created")
    }

    suspend fun update(uid: String, name: String, mobile: String, photo: ByteArray?, photoChanged: Boolean) {
        val data = hashMapOf<String, Any?>(
            "name" to name.trim(),
            "mobile" to mobile,
            "updated" to FieldValue.serverTimestamp(),
        )
        if (photoChanged) data["photo"] = photo?.let { Blob.fromBytes(it) }
        awaitOrQueue(Fs.user(uid).update(data), "Profile updated")
    }

    suspend fun removeHousehold(uid: String, hid: String) {
        runCatching {
            withTimeout(WRITE_TIMEOUT) {
                Fs.user(uid).update(mapOf("householdIds" to FieldValue.arrayRemove(hid))).await()
            }
        }.onFailure { AppLog.w(TAG, "Could not remove household from profile", it) }
    }

    suspend fun delete(uid: String) {
        withTimeout(WRITE_TIMEOUT) { Fs.user(uid).delete().await() }
        AppLog.i(TAG, "Profile deleted")
    }

    private suspend fun awaitOrQueue(task: Task<Void>, done: String) {
        val confirmed = withTimeoutOrNull(WRITE_TIMEOUT) {
            task.await()
            true
        } ?: false
        if (confirmed) {
            AppLog.i(TAG, done)
        } else {
            AppLog.w(TAG, "$done locally, waiting to sync")
            task.addOnFailureListener { error ->
                AppLog.e(TAG, "Queued profile write failed", error)
                WriteErrors.report(error)
            }
        }
    }

    private companion object {
        const val TAG = "Profile"
        const val WRITE_TIMEOUT = 20_000L
    }
}
