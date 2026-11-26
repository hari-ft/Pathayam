package com.ftapps.pathayam.data.onedrive

import java.time.Instant
import java.util.Locale

data class DriveFile(
    val id: String,
    val name: String,
    val size: Long,
    val lastModified: Instant?,
)

class OneDriveReconnectRequired : Exception()

class OneDriveSignInCancelled : Exception()

class OneDriveAdminConsentRequired : Exception()

class OneDriveException(message: String, cause: Throwable? = null) : Exception(message, cause)

object MsalErrors {
    private val consentErrorCodes = setOf("consent_required")
    private val adminConsentServerCodes = listOf("AADSTS65001", "AADSTS90094", "AADSTS90095")

    fun needsAdminConsent(errorCode: String?, message: String?): Boolean {
        val code = errorCode?.lowercase(Locale.ROOT)
        if (code != null && code in consentErrorCodes) return true
        val text = message ?: return false
        return adminConsentServerCodes.any { text.contains(it, ignoreCase = true) }
    }
}
