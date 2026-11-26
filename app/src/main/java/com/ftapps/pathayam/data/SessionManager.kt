package com.ftapps.pathayam.data

import com.ftapps.pathayam.data.auth.AuthRepository
import com.ftapps.pathayam.data.auth.AuthState
import com.ftapps.pathayam.data.model.Household
import com.ftapps.pathayam.data.model.Member
import com.ftapps.pathayam.data.model.UserProfile
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

sealed interface SessionState {
    data object Loading : SessionState
    data object SignedOut : SessionState
    data class NeedsVerification(val email: String) : SessionState
    data class NeedsProfile(val auth: AuthState.SignedIn) : SessionState
    data class NoHousehold(val auth: AuthState.SignedIn, val profile: UserProfile) : SessionState
    data class Ready(
        val auth: AuthState.SignedIn,
        val profile: UserProfile,
        val household: Household,
        val members: List<Member>,
    ) : SessionState {
        val actor: Actor get() = Actor(profile.uid, profile.name)
        val isOwner: Boolean get() = household.ownerId == profile.uid
        val hid: String get() = household.id
    }
}

data class HouseholdSummary(val id: String, val name: String, val isOwner: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
class SessionManager(
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val households: HouseholdRepository,
    private val prefs: AppPrefs,
    private val scope: CoroutineScope,
) {
    private val profileState: Flow<Pair<AuthState, ProfileStatus>> = auth.state.flatMapLatest { state ->
        if (state is AuthState.SignedIn) {
            profiles.profileStatus(state.uid)
                .map<ProfileStatus, Pair<AuthState, ProfileStatus>> { state to it }
                .retryWhen { error, attempt ->
                    AppLog.w(TAG, "Profile listener failed, retrying", error)
                    emit(state to ProfileStatus.Loading)
                    delay(backoff(attempt, PROFILE_RETRY_BASE_MS))
                    true
                }
        } else {
            flowOf(state to ProfileStatus.Missing)
        }
    }.distinctUntilChanged()

    private val presentProfile: Flow<UserProfile?> = profileState.map { (it.second as? ProfileStatus.Present)?.profile }

    private val selectedHid: Flow<String?> = combine(presentProfile, prefs.lastHouseholdId) { profile, last ->
        val ids = profile?.householdIds.orEmpty()
        when {
            ids.isEmpty() -> null
            last != null && last in ids -> last
            else -> ids.first()
        }
    }.distinctUntilChanged()

    val state: StateFlow<SessionState> = combine(profileState, selectedHid) { pair, hid -> Triple(pair.first, pair.second, hid) }
        .distinctUntilChanged()
        .flatMapLatest { (authState, profileStatus, hid) ->
            when (authState) {
                AuthState.Loading -> flowOf(SessionState.Loading)
                AuthState.SignedOut -> flowOf(SessionState.SignedOut)
                is AuthState.NeedsVerification -> flowOf(SessionState.NeedsVerification(authState.email))
                is AuthState.SignedIn -> when (profileStatus) {
                    ProfileStatus.Loading -> flowOf(SessionState.Loading)
                    ProfileStatus.Missing -> flowOf(SessionState.NeedsProfile(authState))
                    is ProfileStatus.Present -> when {
                        hid == null -> flowOf(SessionState.NoHousehold(authState, profileStatus.profile))
                        hid !in profileStatus.profile.householdIds -> flowOf(SessionState.Loading)
                        else -> householdState(authState, profileStatus.profile, hid)
                    }
                }
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, SessionState.Loading)

    private fun householdState(authState: AuthState.SignedIn, profile: UserProfile, hid: String): Flow<SessionState> =
        combine(Fs.household(hid).snapshotsFlow(), Fs.members(hid).snapshotsFlow()) { householdDoc, memberSnap ->
            val members = memberSnap.documents.map(Member::from).sortedBy { it.joinedAt }
            val fromServer = !householdDoc.metadata.isFromCache && !memberSnap.metadata.isFromCache
            if (!householdDoc.exists() || members.none { it.uid == profile.uid }) {
                if (fromServer) onLostAccess(profile, hid)
                SessionState.Loading
            } else {
                SessionState.Ready(authState, profile, Household.from(householdDoc), members)
            }
        }.onStart { emit(SessionState.Loading) }.retryWhen { error, attempt ->
            val denied = error is FirebaseFirestoreException && error.isPermissionDenied()
            if (denied) {
                AppLog.w(TAG, "Household not readable, retrying")
            } else {
                AppLog.w(TAG, "Household listener failed, retrying", error)
            }
            if (denied && attempt >= PRUNE_AFTER_ATTEMPTS && pruneIfStale(profile.uid, hid)) {
                emit(SessionState.NoHousehold(authState, profile.copy(householdIds = profile.householdIds - hid)))
                false
            } else {
                emit(SessionState.Loading)
                delay(backoff(attempt, HOUSEHOLD_RETRY_BASE_MS))
                true
            }
        }

    private val summaryRefresh = MutableStateFlow(0)

    val householdList: StateFlow<List<HouseholdSummary>> = combine(
        presentProfile.map { it?.uid to it?.householdIds.orEmpty() }.distinctUntilChanged(),
        summaryRefresh,
    ) { ids, _ -> ids }
        .mapLatest { (uid, ids) ->
            ids.mapNotNull { id -> summary(uid, id) }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun refreshHouseholds() {
        summaryRefresh.update { it + 1 }
    }

    private suspend fun summary(uid: String?, hid: String): HouseholdSummary? {
        repeat(SUMMARY_ATTEMPTS) { attempt ->
            try {
                val doc = Fs.household(hid).get().await()
                return if (doc.exists()) Household.from(doc).let { HouseholdSummary(it.id, it.name, it.ownerId == uid) } else null
            } catch (error: FirebaseFirestoreException) {
                if (!error.isPermissionDenied()) {
                    AppLog.w(TAG, "Could not load a household summary", error)
                    return null
                }
                if (attempt == SUMMARY_ATTEMPTS - 1) {
                    if (uid != null) pruneIfStale(uid, hid)
                    return null
                }
                delay(HOUSEHOLD_RETRY_BASE_MS * (attempt + 1))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AppLog.w(TAG, "Could not load a household summary", error)
                return null
            }
        }
        return null
    }

    private suspend fun pruneIfStale(uid: String, hid: String): Boolean {
        val userDoc = try {
            Fs.user(uid).get(Source.SERVER).await()
        } catch (error: FirebaseFirestoreException) {
            return false
        }
        if (userDoc.metadata.hasPendingWrites()) return false
        val committedIds = userDoc.strList("householdIds")
        if (hid !in committedIds) return false
        val denied = try {
            Fs.household(hid).get(Source.SERVER).await()
            false
        } catch (error: FirebaseFirestoreException) {
            error.isPermissionDenied()
        }
        if (!denied) return false
        AppLog.w(TAG, "Household no longer readable, removing it from the profile")
        val removed = profiles.removeHousehold(uid, hid)
        if (removed && prefs.lastHouseholdNow() == hid) prefs.setLastHousehold(null)
        return removed
    }

    private fun onLostAccess(profile: UserProfile, hid: String) {
        scope.launch { pruneIfStale(profile.uid, hid) }
    }

    suspend fun switchTo(hid: String) {
        prefs.setLastHousehold(hid)
        AppLog.i(TAG, "Switched household")
    }

    suspend fun ready(): SessionState.Ready? = state.first { it !is SessionState.Loading } as? SessionState.Ready

    private fun backoff(attempt: Long, baseMs: Long): Long = minOf(RETRY_MAX_MS, baseMs * (attempt + 1))

    private companion object {
        const val TAG = "Session"
        const val PROFILE_RETRY_BASE_MS = 2_000L
        const val RETRY_MAX_MS = 30_000L
        const val HOUSEHOLD_RETRY_BASE_MS = 1_000L
        const val PRUNE_AFTER_ATTEMPTS = 3L
        const val SUMMARY_ATTEMPTS = 5
    }
}
