package com.ftapps.pathayam.ui.auth

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.AccountService
import com.ftapps.pathayam.data.ProfileAlreadyExistsException
import com.ftapps.pathayam.data.ProfileRepository
import com.ftapps.pathayam.data.auth.AuthError
import com.ftapps.pathayam.data.auth.AuthException
import com.ftapps.pathayam.data.auth.AuthRepository
import com.ftapps.pathayam.data.auth.AuthState
import com.ftapps.pathayam.data.model.UserProfile
import com.ftapps.pathayam.domain.text.MobileNumber
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.ui.gate.ExternalActivityGuard
import com.ftapps.pathayam.util.Thumbnails
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileForm(
    val name: String = "",
    val countryCode: String = "+91",
    val mobile: String = "",
    val email: String = "",
    val photo: ByteArray? = null,
    val photoChanged: Boolean = false,
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
    @StringRes val info: Int? = null,
    val loaded: Boolean = false,
    val hasPassword: Boolean = false,
    val hasGoogle: Boolean = false,
) {
    val mobileValid: Boolean get() = MobileNumber.normalize(countryCode, mobile) != null
    val canSave: Boolean get() = !busy && name.isNotBlank() && mobileValid
}

class ProfileViewModel(
    private val auth: AuthRepository,
    private val profiles: ProfileRepository,
    private val account: AccountService,
    private val existing: UserProfile?,
) : ViewModel() {
    private val _form = MutableStateFlow(ProfileForm())
    val form: StateFlow<ProfileForm> = _form.asStateFlow()

    init {
        val state = auth.state.value as? AuthState.SignedIn
        if (existing != null) {
            val digits = existing.mobile.takeLast(10)
            val code = existing.mobile.dropLast(10).ifBlank { "+91" }
            _form.value = ProfileForm(
                name = existing.name,
                countryCode = code,
                mobile = digits,
                email = existing.email,
                photo = existing.photo,
                loaded = true,
                hasPassword = state?.hasPassword ?: false,
                hasGoogle = state?.hasGoogle ?: false,
            )
        } else {
            _form.value = ProfileForm(
                name = state?.displayName.orEmpty(),
                email = state?.email.orEmpty(),
                loaded = true,
                hasPassword = state?.hasPassword ?: false,
                hasGoogle = state?.hasGoogle ?: false,
            )
            state?.photoUrl?.let { url ->
                viewModelScope.launch {
                    val bytes = Thumbnails.fromUrl(url)
                    if (bytes != null && !_form.value.photoChanged) _form.update { it.copy(photo = bytes) }
                }
            }
        }
    }

    fun setName(value: String) = _form.update { it.copy(name = value.take(80)) }
    fun setCountryCode(value: String) = _form.update { it.copy(countryCode = value.filter { c -> c == '+' || c.isDigit() }.take(4)) }
    fun setMobile(value: String) = _form.update { it.copy(mobile = value.filter(Char::isDigit).take(10)) }
    fun setPhoto(bytes: ByteArray?) = _form.update { it.copy(photo = bytes, photoChanged = true) }

    fun save(onDone: () -> Unit) {
        val current = _form.value
        val signedIn = auth.state.value as? AuthState.SignedIn ?: return
        val uid = signedIn.uid
        if (existing != null && existing.uid != uid) return
        val mobile = MobileNumber.normalize(current.countryCode, current.mobile) ?: return
        _form.update { it.copy(busy = true, error = null, info = null) }
        viewModelScope.launch {
            try {
                if (existing == null) {
                    try {
                        profiles.create(uid, current.name, mobile, signedIn.email, current.photo)
                    } catch (error: ProfileAlreadyExistsException) {
                        AppLog.i(TAG, "Profile found on the server, using it")
                    }
                } else {
                    profiles.update(uid, current.name, mobile, current.photo, current.photoChanged)
                    if (current.name.trim() != existing.name) account.updateMemberNames(existing, current.name)
                }
                _form.update { it.copy(busy = false, info = R.string.profile_saved, photoChanged = false) }
                onDone()
            } catch (error: Exception) {
                AppLog.e(TAG, "Saving profile failed", error)
                _form.update { it.copy(busy = false, error = R.string.error_generic) }
            }
        }
    }

    fun linkGoogle(activityContext: Context) = authAction {
        ExternalActivityGuard.markLaunching()
        auth.linkGoogle(activityContext)
    }

    fun addPassword(password: String) = authAction { auth.linkPassword(password) }

    private fun authAction(block: suspend () -> Unit) {
        _form.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                block()
                val state = auth.state.value as? AuthState.SignedIn
                _form.update { it.copy(busy = false, hasPassword = state?.hasPassword ?: it.hasPassword, hasGoogle = state?.hasGoogle ?: it.hasGoogle) }
            } catch (error: AuthException) {
                _form.update { it.copy(busy = false, error = if (error.error == AuthError.CANCELLED) null else error.error.message()) }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }

    fun deleteAccount(activityContext: Context, password: String?) {
        val profile = existing ?: return
        _form.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                if (password != null) {
                    auth.reauthenticateWithPassword(password)
                } else {
                    ExternalActivityGuard.markLaunching()
                    auth.reauthenticateWithGoogle(activityContext)
                }
                account.deleteAccount(profile)
            } catch (error: AuthException) {
                _form.update { it.copy(busy = false, error = if (error.error == AuthError.CANCELLED) null else error.error.message()) }
            } catch (error: Exception) {
                AppLog.e(TAG, "Account deletion failed", error)
                _form.update { it.copy(busy = false, error = R.string.error_generic) }
            }
        }
    }

    private companion object {
        const val TAG = "Profile"
    }
}
