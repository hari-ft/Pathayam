package com.ftapps.pathayam.data

import com.ftapps.pathayam.data.auth.AuthRepository
import com.ftapps.pathayam.data.model.Household
import com.ftapps.pathayam.data.model.UserProfile
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class AccountService(
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val households: HouseholdRepository,
    private val prefs: AppPrefs,
) {
    suspend fun updateMemberNames(profile: UserProfile, newName: String) {
        for (hid in profile.householdIds) {
            runCatching {
                Fs.members(hid).document(profile.uid).update(mapOf("displayName" to newName.trim())).await()
            }.onFailure { AppLog.w(TAG, "Could not update member name", it) }
        }
    }

    suspend fun deleteAccount(profile: UserProfile) {
        val actor = Actor(profile.uid, profile.name)
        for (hid in profile.householdIds) {
            val household = householdToLeave(hid) ?: continue
            households.leave(household, actor)
        }
        profiles.delete(profile.uid)
        prefs.clearForSignOut()
        auth.deleteAuthUser()
        auth.signOut()
        AppLog.i(TAG, "Account and memberships removed")
    }

    private suspend fun householdToLeave(hid: String): Household? {
        val doc = try {
            withTimeoutOrNull(READ_TIMEOUT) { Fs.household(hid).get(Source.SERVER).await() }
                ?: throw IllegalStateException("Household check timed out")
        } catch (error: FirebaseFirestoreException) {
            if (error.isPermissionDenied() || error.code == FirebaseFirestoreException.Code.NOT_FOUND) return null
            throw error
        }
        return if (doc.exists()) Household.from(doc) else null
    }

    private companion object {
        const val READ_TIMEOUT = 20_000L
        const val TAG = "Account"
    }
}
