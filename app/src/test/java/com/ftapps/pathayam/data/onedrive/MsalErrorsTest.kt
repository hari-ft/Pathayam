package com.ftapps.pathayam.data.onedrive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MsalErrorsTest {
    @Test
    fun consentRequiredCodeNeedsAdmin() {
        assertTrue(MsalErrors.needsAdminConsent("consent_required", null))
        assertTrue(MsalErrors.needsAdminConsent("CONSENT_REQUIRED", "anything"))
    }

    @Test
    fun serverConsentCodesInMessageNeedAdmin() {
        assertTrue(MsalErrors.needsAdminConsent("invalid_grant", "AADSTS65001: The user or administrator has not consented"))
        assertTrue(MsalErrors.needsAdminConsent("access_denied", "aadsts90094: admin consent required"))
        assertTrue(MsalErrors.needsAdminConsent(null, "Error AADSTS90095 occurred"))
    }

    @Test
    fun otherErrorsDoNotNeedAdmin() {
        assertFalse(MsalErrors.needsAdminConsent("device_network_not_available", "No network"))
        assertFalse(MsalErrors.needsAdminConsent("access_denied", "AADSTS65004: user declined"))
        assertFalse(MsalErrors.needsAdminConsent(null, null))
    }
}
