package com.ftapps.pathayam.data

import com.ftapps.pathayam.data.auth.AuthRepository
import com.ftapps.pathayam.data.model.UserProfile
import com.ftapps.pathayam.log.AppLog
import kotlinx.coroutines.tasks.await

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
            val household = households.fetchHousehold(hid) ?: continue
            households.leave(household, actor)
        }
        profiles.delete(profile.uid)
        prefs.clearForSignOut()
        auth.deleteAuthUser()
        auth.signOut()
        AppLog.i(TAG, "Account and memberships removed")
    }

    private companion object {
        const val TAG = "Account"
    }
}
