package com.ftapps.pathayam.data

import com.ftapps.pathayam.data.auth.AuthRepository
import com.ftapps.pathayam.data.model.Household
import com.ftapps.pathayam.data.model.UserProfile
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class AccountService(
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val households: HouseholdRepository,
    private val prefs: AppPrefs,
) {
    fun updateMemberNames(profile: UserProfile, newName: String) {
        for (hid in profile.householdIds) {
            Fs.members(hid).document(profile.uid).update(mapOf("displayName" to newName.trim()))
                .addOnFailureListener { error ->
                    AppLog.w(TAG, "Could not update member name", error)
                    WriteErrors.report(error)
                }
        }
    }

    suspend fun deleteAccount(profile: UserProfile) = withContext(NonCancellable) {
        val actor = Actor(profile.uid, profile.name)
        for (hid in profile.householdIds) {
            val household = householdToLeave(hid) ?: continue
            households.leave(household, actor)
        }
        profiles.delete(profile.uid)
        prefs.clearForSignOut()
        runCatching { auth.deleteAuthUser() }
            .onFailure { AppLog.e(TAG, "Sign-in account could not be deleted, signing out instead: ${it.javaClass.simpleName}") }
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
