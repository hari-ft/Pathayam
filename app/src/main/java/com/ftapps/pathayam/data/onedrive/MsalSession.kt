package com.ftapps.pathayam.data.onedrive

import com.microsoft.identity.client.AcquireTokenParameters
import android.app.Activity
import android.content.Context
import com.ftapps.pathayam.R
import com.ftapps.pathayam.ui.gate.ExternalActivityGuard
import com.ftapps.pathayam.log.AppLog
import com.microsoft.identity.client.AcquireTokenSilentParameters
import com.microsoft.identity.client.AuthenticationCallback
import com.microsoft.identity.client.IAccount
import com.microsoft.identity.client.IAuthenticationResult
import com.microsoft.identity.client.IPublicClientApplication
import com.microsoft.identity.client.ISingleAccountPublicClientApplication
import com.microsoft.identity.client.Prompt
import com.microsoft.identity.client.PublicClientApplication
import com.microsoft.identity.client.SignInParameters
import com.microsoft.identity.client.SilentAuthenticationCallback
import com.microsoft.identity.client.exception.MsalException
import com.microsoft.identity.client.exception.MsalUiRequiredException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class MsalSession(context: Context) {
    private val appContext = context.applicationContext
    private val mutex = Mutex()

    @Volatile
    private var application: ISingleAccountPublicClientApplication? = null

    suspend fun currentAccount(): IAccount? {
        val app = application()
        return suspendCancellableCoroutine { continuation ->
            app.getCurrentAccountAsync(object : ISingleAccountPublicClientApplication.CurrentAccountCallback {
                override fun onAccountLoaded(activeAccount: IAccount?) {
                    if (continuation.isActive) continuation.resume(activeAccount)
                }

                override fun onAccountChanged(priorAccount: IAccount?, currentAccount: IAccount?) = Unit

                override fun onError(exception: MsalException) {
                    if (continuation.isActive) continuation.resumeWithException(exception)
                }
            })
        }
    }

    suspend fun signIn(activity: Activity, kind: MicrosoftAccountKind = MicrosoftAccountKind.ANY) {
        val app = application()
        val existing = runCatching { currentAccount() }.getOrNull()
        suspendCancellableCoroutine { continuation ->
            val callback = object : AuthenticationCallback {
                override fun onSuccess(authenticationResult: IAuthenticationResult) {
                    if (continuation.isActive) continuation.resume(Unit)
                }

                override fun onError(exception: MsalException) {
                    if (!continuation.isActive) return
                    if (MsalErrors.needsAdminConsent(exception.errorCode, exception.message)) {
                        AppLog.w(TAG, "Interactive sign-in needs admin consent: ${exception.errorCode}")
                        continuation.resumeWithException(OneDriveAdminConsentRequired())
                    } else {
                        AppLog.w(TAG, "Interactive sign-in failed: ${exception.errorCode}")
                        continuation.resumeWithException(OneDriveException("Sign-in failed: ${exception.errorCode}", exception))
                    }
                }

                override fun onCancel() {
                    AppLog.i(TAG, "Interactive sign-in cancelled")
                    if (continuation.isActive) continuation.resumeWithException(OneDriveSignInCancelled())
                }
            }
            val authority = kind.authority
            ExternalActivityGuard.markLaunching()
            if (existing == null && authority != null) {
                val parameters = AcquireTokenParameters.Builder()
                    .startAuthorizationFromActivity(activity)
                    .fromAuthority(authority)
                    .withScopes(SCOPES.toList())
                    .withPrompt(Prompt.SELECT_ACCOUNT)
                    .withCallback(callback)
                    .build()
                app.acquireToken(parameters)
            } else {
                val parameters = SignInParameters.builder()
                    .withActivity(activity)
                    .withScopes(SCOPES)
                    .withPrompt(if (existing == null) Prompt.SELECT_ACCOUNT else Prompt.LOGIN)
                    .withCallback(callback)
                    .build()
                if (existing == null) app.signIn(parameters) else app.signInAgain(parameters)
            }
        }
        AppLog.i(TAG, "Microsoft account connected (${kind.name.lowercase()})")
    }

    suspend fun signOut() {
        val app = application()
        suspendCancellableCoroutine { continuation ->
            app.signOut(object : ISingleAccountPublicClientApplication.SignOutCallback {
                override fun onSignOut() {
                    if (continuation.isActive) continuation.resume(Unit)
                }

                override fun onError(exception: MsalException) {
                    AppLog.w(TAG, "Sign-out failed: ${exception.errorCode}")
                    if (continuation.isActive) {
                        continuation.resumeWithException(OneDriveException("Sign-out failed: ${exception.errorCode}", exception))
                    }
                }
            })
        }
        AppLog.i(TAG, "Microsoft account disconnected")
    }

    suspend fun authorizationHeader(): String {
        val app = application()
        val account = try {
            currentAccount()
        } catch (exception: MsalException) {
            AppLog.w(TAG, "Account lookup failed: ${exception.errorCode}")
            throw OneDriveException("Account lookup failed: ${exception.errorCode}", exception)
        } ?: throw OneDriveReconnectRequired()
        val authority = account.authority.takeIf { it.isNotBlank() }
            ?: app.configuration.defaultAuthority.authorityURL.toString()
        return suspendCancellableCoroutine { continuation ->
            val parameters = AcquireTokenSilentParameters.Builder()
                .forAccount(account)
                .fromAuthority(authority)
                .withScopes(SCOPES)
                .withCallback(object : SilentAuthenticationCallback {
                    override fun onSuccess(authenticationResult: IAuthenticationResult) {
                        if (continuation.isActive) continuation.resume(authenticationResult.authorizationHeader)
                    }

                    override fun onError(exception: MsalException) {
                        if (!continuation.isActive) return
                        if (exception !is MsalUiRequiredException &&
                            MsalErrors.needsAdminConsent(exception.errorCode, exception.message)
                        ) {
                            AppLog.w(TAG, "Silent token needs admin consent: ${exception.errorCode}")
                            continuation.resumeWithException(OneDriveAdminConsentRequired())
                        } else if (exception is MsalUiRequiredException) {
                            AppLog.w(TAG, "Silent token needs interaction: ${exception.errorCode}")
                            continuation.resumeWithException(OneDriveReconnectRequired())
                        } else {
                            AppLog.w(TAG, "Silent token failed: ${exception.errorCode}")
                            continuation.resumeWithException(
                                OneDriveException("Token request failed: ${exception.errorCode}", exception)
                            )
                        }
                    }
                })
                .build()
            app.acquireTokenSilentAsync(parameters)
        }
    }

    private suspend fun application(): ISingleAccountPublicClientApplication {
        application?.let { return it }
        return mutex.withLock {
            application ?: create().also { application = it }
        }
    }

    private suspend fun create(): ISingleAccountPublicClientApplication =
        suspendCancellableCoroutine { continuation ->
            PublicClientApplication.createSingleAccountPublicClientApplication(
                appContext,
                R.raw.msal_config,
                object : IPublicClientApplication.ISingleAccountApplicationCreatedListener {
                    override fun onCreated(application: ISingleAccountPublicClientApplication) {
                        if (continuation.isActive) continuation.resume(application)
                    }

                    override fun onError(exception: MsalException) {
                        AppLog.e(TAG, "MSAL setup failed: ${exception.errorCode}")
                        if (continuation.isActive) {
                            continuation.resumeWithException(
                                OneDriveException("Microsoft sign-in setup failed: ${exception.errorCode}", exception)
                            )
                        }
                    }
                },
            )
        }

    private companion object {
        const val TAG = "OneDriveAuth"
        val SCOPES = listOf("Files.ReadWrite.AppFolder", "User.Read")
    }
}
