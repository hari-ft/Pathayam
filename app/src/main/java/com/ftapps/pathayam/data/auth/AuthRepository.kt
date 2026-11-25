package com.ftapps.pathayam.data.auth

import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.ftapps.pathayam.R
import com.ftapps.pathayam.log.AppLog
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await

sealed interface AuthState {
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class NeedsVerification(val email: String) : AuthState
    data class SignedIn(
        val uid: String,
        val email: String,
        val displayName: String?,
        val photoUrl: String?,
        val hasPassword: Boolean,
        val hasGoogle: Boolean,
    ) : AuthState
}

enum class AuthError {
    CANCELLED,
    NETWORK,
    INVALID_CREDENTIALS,
    NO_ACCOUNT,
    EMAIL_IN_USE,
    WEAK_PASSWORD,
    INVALID_EMAIL,
    TOO_MANY_REQUESTS,
    ACCOUNT_EXISTS_OTHER_METHOD,
    RECENT_LOGIN_REQUIRED,
    NO_GOOGLE_ACCOUNT,
    UNKNOWN,
}

class AuthException(val error: AuthError, cause: Throwable? = null) : Exception(error.name, cause)

data class GoogleProfile(val displayName: String?, val photoUrl: String?)

class AuthRepository(private val appContext: Context) {
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val _pendingLink = MutableStateFlow<PendingLink?>(null)
    val pendingLink: StateFlow<PendingLink?> = _pendingLink.asStateFlow()

    data class PendingLink(val email: String?, val credential: AuthCredential)

    var lastGoogleProfile: GoogleProfile? = null
        private set

    init {
        auth.addIdTokenListener(FirebaseAuth.IdTokenListener { publish() })
        publish()
    }

    val currentUser: FirebaseUser? get() = auth.currentUser
    val uid: String? get() = auth.currentUser?.uid

    fun publish() {
        val user = auth.currentUser
        _state.value = when {
            user == null -> AuthState.SignedOut
            needsVerification(user) -> AuthState.NeedsVerification(user.email.orEmpty())
            else -> AuthState.SignedIn(
                uid = user.uid,
                email = user.email.orEmpty(),
                displayName = user.displayName ?: lastGoogleProfile?.displayName,
                photoUrl = (user.photoUrl?.toString()) ?: lastGoogleProfile?.photoUrl,
                hasPassword = user.providerData.any { it.providerId == EmailAuthProvider.PROVIDER_ID },
                hasGoogle = user.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID },
            )
        }
    }

    private fun needsVerification(user: FirebaseUser): Boolean {
        val google = user.providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        return !google && !user.isEmailVerified
    }

    suspend fun signUpWithEmail(email: String, password: String) {
        val result = guard { auth.createUserWithEmailAndPassword(email.trim(), password).await() }
        guard { result.user?.sendEmailVerification()?.await() }
        AppLog.i(TAG, "Email account created, verification sent")
        publish()
    }

    suspend fun signInWithEmail(email: String, password: String) {
        guard { auth.signInWithEmailAndPassword(email.trim(), password).await() }
        AppLog.i(TAG, "Signed in with email")
        linkPendingIfAny()
        publish()
    }

    suspend fun sendPasswordReset(email: String) {
        guard { auth.sendPasswordResetEmail(email.trim()).await() }
        AppLog.i(TAG, "Password reset requested")
    }

    suspend fun resendVerification() {
        val user = auth.currentUser ?: throw AuthException(AuthError.UNKNOWN)
        guard { user.sendEmailVerification().await() }
        AppLog.i(TAG, "Verification email resent")
    }

    suspend fun refreshVerification(): Boolean {
        val user = auth.currentUser ?: return false
        guard { user.reload().await() }
        val refreshed = auth.currentUser ?: return false
        if (refreshed.isEmailVerified) {
            guard { refreshed.getIdToken(true).await() }
            AppLog.i(TAG, "Email verified, token refreshed")
        }
        publish()
        return refreshed.isEmailVerified
    }

    suspend fun signInWithGoogle(activityContext: Context) {
        val credential = googleCredential(activityContext)
        try {
            auth.signInWithCredential(credential).await()
            AppLog.i(TAG, "Signed in with Google")
        } catch (error: FirebaseAuthUserCollisionException) {
            _pendingLink.value = PendingLink(error.email, credential)
            AppLog.w(TAG, "Google sign-in collided with an existing account")
            throw AuthException(AuthError.ACCOUNT_EXISTS_OTHER_METHOD, error)
        } catch (error: Exception) {
            throw map(error)
        }
        publish()
    }

    suspend fun linkGoogle(activityContext: Context) {
        val user = auth.currentUser ?: throw AuthException(AuthError.UNKNOWN)
        val credential = googleCredential(activityContext)
        guard { user.linkWithCredential(credential).await() }
        AppLog.i(TAG, "Google linked to account")
        publish()
    }

    suspend fun linkPassword(password: String) {
        val user = auth.currentUser ?: throw AuthException(AuthError.UNKNOWN)
        val email = user.email ?: throw AuthException(AuthError.INVALID_EMAIL)
        guard { user.linkWithCredential(EmailAuthProvider.getCredential(email, password)).await() }
        AppLog.i(TAG, "Password linked to account")
        publish()
    }

    fun clearPendingLink() {
        _pendingLink.value = null
    }

    private suspend fun linkPendingIfAny() {
        val pending = _pendingLink.value ?: return
        val user = auth.currentUser ?: return
        runCatching { user.linkWithCredential(pending.credential).await() }
            .onSuccess { AppLog.i(TAG, "Pending Google credential linked") }
            .onFailure { AppLog.w(TAG, "Could not link pending credential", it) }
        _pendingLink.value = null
    }

    suspend fun reauthenticateWithPassword(password: String) {
        val user = auth.currentUser ?: throw AuthException(AuthError.UNKNOWN)
        val email = user.email ?: throw AuthException(AuthError.INVALID_EMAIL)
        guard { user.reauthenticate(EmailAuthProvider.getCredential(email, password)).await() }
    }

    suspend fun reauthenticateWithGoogle(activityContext: Context) {
        val user = auth.currentUser ?: throw AuthException(AuthError.UNKNOWN)
        val credential = googleCredential(activityContext)
        guard { user.reauthenticate(credential).await() }
    }

    suspend fun deleteAuthUser() {
        val user = auth.currentUser ?: return
        guard { user.delete().await() }
        AppLog.i(TAG, "Account deleted")
        publish()
    }

    suspend fun signOut() {
        auth.signOut()
        lastGoogleProfile = null
        runCatching { CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest()) }
        AppLog.i(TAG, "Signed out")
        publish()
    }

    private suspend fun googleCredential(activityContext: Context): AuthCredential {
        val option = GetSignInWithGoogleOption.Builder(appContext.getString(R.string.default_web_client_id)).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val response = try {
            CredentialManager.create(activityContext).getCredential(activityContext, request)
        } catch (error: GetCredentialCancellationException) {
            throw AuthException(AuthError.CANCELLED, error)
        } catch (error: NoCredentialException) {
            throw AuthException(AuthError.NO_GOOGLE_ACCOUNT, error)
        } catch (error: GetCredentialException) {
            AppLog.w(TAG, "Credential Manager failed: ${error.type}")
            throw AuthException(AuthError.UNKNOWN, error)
        }
        val credential = response.credential
        if (credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            throw AuthException(AuthError.UNKNOWN)
        }
        val google = GoogleIdTokenCredential.createFrom(credential.data)
        lastGoogleProfile = GoogleProfile(google.displayName, google.profilePictureUri?.toString())
        return GoogleAuthProvider.getCredential(google.idToken, null)
    }

    private suspend fun <T> guard(block: suspend () -> T): T = try {
        block()
    } catch (error: AuthException) {
        throw error
    } catch (error: Exception) {
        throw map(error)
    }

    private fun map(error: Exception): AuthException {
        val mapped = when (error) {
            is FirebaseNetworkException -> AuthError.NETWORK
            is FirebaseTooManyRequestsException -> AuthError.TOO_MANY_REQUESTS
            is FirebaseAuthWeakPasswordException -> AuthError.WEAK_PASSWORD
            is FirebaseAuthUserCollisionException ->
                if (error.errorCode == "ERROR_EMAIL_ALREADY_IN_USE") AuthError.EMAIL_IN_USE else AuthError.ACCOUNT_EXISTS_OTHER_METHOD
            is FirebaseAuthInvalidUserException -> AuthError.NO_ACCOUNT
            is FirebaseAuthRecentLoginRequiredException -> AuthError.RECENT_LOGIN_REQUIRED
            is FirebaseAuthInvalidCredentialsException ->
                if (error.errorCode == "ERROR_INVALID_EMAIL") AuthError.INVALID_EMAIL else AuthError.INVALID_CREDENTIALS
            is FirebaseAuthException -> AuthError.UNKNOWN
            else -> AuthError.UNKNOWN
        }
        AppLog.w(TAG, "Auth error ${mapped.name}: ${error.javaClass.simpleName}")
        return AuthException(mapped, error)
    }

    private companion object {
        const val TAG = "Auth"
    }
}
