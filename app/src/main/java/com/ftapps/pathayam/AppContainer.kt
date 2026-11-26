package com.ftapps.pathayam

import com.ftapps.pathayam.data.AccountService
import com.ftapps.pathayam.data.AppPrefs
import com.ftapps.pathayam.data.BillDraftStore
import com.ftapps.pathayam.data.HouseholdRepository
import com.ftapps.pathayam.data.HouseholdStore
import com.ftapps.pathayam.data.ProfileRepository
import com.ftapps.pathayam.data.SessionManager
import com.ftapps.pathayam.data.auth.AuthRepository
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow

class AppContainer(val app: PathayamApp) {
    val prefs = AppPrefs(app)
    val auth = AuthRepository(app)
    val profiles = ProfileRepository()
    val households = HouseholdRepository(app)
    val session = SessionManager(auth, profiles, households, prefs, app.appScope)
    val store = HouseholdStore(session, app.appScope)
    val account = AccountService(auth, profiles, households, prefs)
    val pendingShareText = MutableStateFlow<String?>(null)
    val pendingRoute = MutableStateFlow<String?>(null)
    val pendingItemCategory = MutableStateFlow<String?>(null)
    val billDraft = BillDraftStore(File(app.noBackupFilesDir, "bill_draft.json"), File(app.noBackupFilesDir, "bill_images"), app.appScope)
}
