package com.ftapps.pathayam.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPermissionRulesTest {
    private val tiramisu = 33
    private val pie = 28

    @Test
    fun olderAndroidAlwaysOpensSettings() {
        assertTrue(NotificationPermissionRules.shouldOpenSettings(pie, permissionGranted = true, askedBefore = false, showRationale = false))
    }

    @Test
    fun grantedButSwitchedOffOpensSettings() {
        assertTrue(NotificationPermissionRules.shouldOpenSettings(tiramisu, permissionGranted = true, askedBefore = false, showRationale = false))
    }

    @Test
    fun firstRequestAsksTheSystem() {
        assertFalse(NotificationPermissionRules.shouldOpenSettings(tiramisu, permissionGranted = false, askedBefore = false, showRationale = false))
    }

    @Test
    fun deniedOnceAsksAgain() {
        assertFalse(NotificationPermissionRules.shouldOpenSettings(tiramisu, permissionGranted = false, askedBefore = true, showRationale = true))
    }

    @Test
    fun permanentlyDeniedOpensSettings() {
        assertTrue(NotificationPermissionRules.shouldOpenSettings(tiramisu, permissionGranted = false, askedBefore = true, showRationale = false))
    }

    @Test
    fun instantDenialMeansNoDialogWasShown() {
        assertTrue(NotificationPermissionRules.deniedWithoutDialog(granted = false, showRationale = false, elapsedMs = 120))
        assertFalse(NotificationPermissionRules.deniedWithoutDialog(granted = false, showRationale = false, elapsedMs = 4_000))
        assertFalse(NotificationPermissionRules.deniedWithoutDialog(granted = false, showRationale = true, elapsedMs = 120))
        assertFalse(NotificationPermissionRules.deniedWithoutDialog(granted = true, showRationale = false, elapsedMs = 120))
    }
}
