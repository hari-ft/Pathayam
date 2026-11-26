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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.stateIn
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
    private val profileState: Flow<Pair<AuthState, UserProfile?>> = auth.state.flatMapLatest { state ->
        if (state is AuthState.SignedIn) {
            profiles.profile(state.uid)
                .map<UserProfile?, Pair<AuthState, UserProfile?>> { state to it }
                .retryWhen { error, attempt ->
                    AppLog.w(TAG, "Profile listener failed, retrying", error)
                    emit(state to null)
                    delay(minOf(PROFILE_RETRY_MAX_MS, PROFILE_RETRY_BASE_MS * (attempt + 1)))
                    true
                }
        } else {
            flowOf(state to null)
        }
    }

    private val selectedHid: Flow<String?> = combine(profileState, prefs.lastHouseholdId) { (_, profile), last ->
        val ids = profile?.householdIds.orEmpty()
        when {
            ids.isEmpty() -> null
            last != null && last in ids -> last
            else -> ids.first()
        }
    }.distinctUntilChanged()

    val state: StateFlow<SessionState> = combine(profileState, selectedHid) { pair, hid -> Triple(pair.first, pair.second, hid) }
        .flatMapLatest { (authState, profile, hid) ->
            when (authState) {
                AuthState.Loading -> flowOf(SessionState.Loading)
                AuthState.SignedOut -> flowOf(SessionState.SignedOut)
                is AuthState.NeedsVerification -> flowOf(SessionState.NeedsVerification(authState.email))
                is AuthState.SignedIn -> when {
                    profile == null -> flowOf(SessionState.NeedsProfile(authState))
                    hid == null -> flowOf(SessionState.NoHousehold(authState, profile))
                    else -> householdState(authState, profile, hid)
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
            if (denied && attempt < HOUSEHOLD_RETRIES) {
                AppLog.w(TAG, "Household not readable yet, retrying")
                emit(SessionState.Loading)
                delay(HOUSEHOLD_RETRY_BASE_MS * (attempt + 1))
                true
            } else {
                false
            }
        }.catch { error ->
            if (error is FirebaseFirestoreException && error.isPermissionDenied()) {
                pruneIfStale(profile.uid, hid)
            } else {
                AppLog.e(TAG, "Household listener failed", error)
            }
            emit(SessionState.NoHousehold(authState, profile))
        }

    val householdList: StateFlow<List<HouseholdSummary>> = profileState
        .map { it.second?.uid to it.second?.householdIds.orEmpty() }
        .distinctUntilChanged()
        .mapLatest { (uid, ids) ->
            ids.mapNotNull { id -> summary(uid, id) }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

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

    private suspend fun pruneIfStale(uid: String, hid: String) {
        val userDoc = try {
            Fs.user(uid).get(Source.SERVER).await()
        } catch (error: FirebaseFirestoreException) {
            return
        }
        if (userDoc.metadata.hasPendingWrites()) return
        val committedIds = userDoc.strList("householdIds")
        if (hid !in committedIds) return
        val denied = try {
            Fs.household(hid).get(Source.SERVER).await()
            false
        } catch (error: FirebaseFirestoreException) {
            error.isPermissionDenied()
        }
        if (!denied) return
        AppLog.w(TAG, "Household no longer readable, removing it from the profile")
        profiles.removeHousehold(uid, hid)
        if (prefs.lastHouseholdNow() == hid) prefs.setLastHousehold(null)
    }

    private fun onLostAccess(profile: UserProfile, hid: String) {
        scope.launch { pruneIfStale(profile.uid, hid) }
    }

    suspend fun switchTo(hid: String) {
        prefs.setLastHousehold(hid)
        AppLog.i(TAG, "Switched household")
    }

    suspend fun ready(): SessionState.Ready? = state.first { it !is SessionState.Loading } as? SessionState.Ready

    private companion object {
        const val TAG = "Session"
        const val PROFILE_RETRY_BASE_MS = 2_000L
        const val PROFILE_RETRY_MAX_MS = 30_000L
        const val HOUSEHOLD_RETRIES = 5L
        const val HOUSEHOLD_RETRY_BASE_MS = 1_000L
        const val SUMMARY_ATTEMPTS = 5
    }
}
