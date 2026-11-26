package com.ftapps.pathayam.ui.auth

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.auth.AuthError
import com.ftapps.pathayam.data.auth.AuthException
import com.ftapps.pathayam.data.auth.AuthRepository
import com.ftapps.pathayam.data.auth.AuthState
import com.ftapps.pathayam.ui.gate.ExternalActivityGuard
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
    @StringRes val info: Int? = null,
    val resendWait: Int = 0,
)

@StringRes
fun AuthError.message(): Int = when (this) {
    AuthError.CANCELLED -> R.string.auth_error_cancelled
    AuthError.NETWORK -> R.string.auth_error_network
    AuthError.INVALID_CREDENTIALS -> R.string.auth_error_invalid
    AuthError.NO_ACCOUNT -> R.string.auth_error_no_account
    AuthError.EMAIL_IN_USE -> R.string.auth_error_email_in_use
    AuthError.WEAK_PASSWORD -> R.string.auth_error_weak
    AuthError.INVALID_EMAIL -> R.string.auth_error_invalid_email
    AuthError.TOO_MANY_REQUESTS -> R.string.auth_error_too_many
    AuthError.ACCOUNT_EXISTS_OTHER_METHOD -> R.string.auth_link_pending
    AuthError.RECENT_LOGIN_REQUIRED -> R.string.auth_error_recent_login
    AuthError.NO_GOOGLE_ACCOUNT -> R.string.auth_error_no_google
    AuthError.UNKNOWN -> R.string.error_generic
}

class AuthViewModel(private val auth: AuthRepository) : ViewModel() {
    private val _ui = MutableStateFlow(AuthUiState())
    val ui: StateFlow<AuthUiState> = _ui.asStateFlow()
    val pendingLink = auth.pendingLink
    private var cooldownJob: Job? = null
    private var cooldownEmail: String? = null

    init {
        viewModelScope.launch {
            auth.state.map(::authKey).distinctUntilChanged().drop(1).collect { clearMessages() }
        }
    }

    private fun authKey(state: AuthState): String = when (state) {
        AuthState.Loading -> "loading"
        AuthState.SignedOut -> "signed_out"
        is AuthState.NeedsVerification -> "verify:" + state.email.hashCode()
        is AuthState.SignedIn -> "in:" + state.uid
    }

    fun clearMessages() = _ui.update { it.copy(error = null, info = null) }

    private fun run(onSuccess: () -> Unit = {}, block: suspend () -> Unit) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null, info = null) }
        viewModelScope.launch {
            try {
                block()
                _ui.update { it.copy(busy = false) }
                onSuccess()
            } catch (error: AuthException) {
                _ui.update { it.copy(busy = false, error = if (error.error == AuthError.CANCELLED) null else error.error.message()) }
            }
        }
    }

    fun google(activityContext: Context, onNeedsPassword: () -> Unit) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                ExternalActivityGuard.markLaunching()
                auth.signInWithGoogle(activityContext)
                _ui.update { it.copy(busy = false) }
            } catch (error: AuthException) {
                _ui.update { it.copy(busy = false, error = if (error.error == AuthError.CANCELLED) null else error.error.message()) }
                if (error.error == AuthError.ACCOUNT_EXISTS_OTHER_METHOD) onNeedsPassword()
            }
        }
    }

    fun signIn(email: String, password: String) = run { auth.signInWithEmail(email, password) }

    fun signUp(email: String, password: String) = run { auth.signUpWithEmail(email, password) }

    fun reset(email: String) = run(onSuccess = { _ui.update { it.copy(info = R.string.auth_reset_sent) } }) {
        auth.sendPasswordReset(email)
    }

    fun resend() {
        if (_ui.value.resendWait > 0) return
        run(onSuccess = {
            _ui.update { it.copy(info = R.string.verify_resent) }
            restartCooldown()
        }) { auth.resendVerification() }
    }

    fun startInitialCooldown(email: String) {
        if (cooldownEmail == email) return
        cooldownEmail = email
        restartCooldown()
    }

    private fun restartCooldown() {
        cooldownJob?.cancel()
        cooldownJob = viewModelScope.launch {
            for (seconds in RESEND_WAIT downTo 0) {
                _ui.update { it.copy(resendWait = seconds) }
                if (seconds > 0) delay(1_000)
            }
        }
    }

    fun checkVerified() = run {
        if (!auth.refreshVerification()) _ui.update { it.copy(info = R.string.verify_not_yet) }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }

    companion object {
        const val RESEND_WAIT = 60
    }
}

object AuthValidation {
    private val email = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    const val MIN_PASSWORD = 8

    fun isEmail(value: String): Boolean = email.matches(value.trim())
}
