package com.ftapps.pathayam.ui.settings

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.work.ReminderWorker
import com.ftapps.pathayam.work.TrackerNotifier

class NotificationAccess(val allowed: Boolean, val request: () -> Unit)

object NotificationPermissionRules {
    const val INSTANT_DENIAL_MS = 600L

    fun shouldOpenSettings(sdk: Int, permissionGranted: Boolean, askedBefore: Boolean, showRationale: Boolean): Boolean =
        when {
            sdk < Build.VERSION_CODES.TIRAMISU -> true
            permissionGranted -> true
            else -> askedBefore && !showRationale
        }

    fun deniedWithoutDialog(granted: Boolean, showRationale: Boolean, elapsedMs: Long): Boolean =
        !granted && !showRationale && elapsedMs in 0 until INSTANT_DENIAL_MS
}

@Composable
fun rememberNotificationAccess(): NotificationAccess {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(TrackerNotifier(context).canNotify()) }
    var launchedAt by remember { mutableLongStateOf(0L) }
    LifecycleResumeEffect(Unit) {
        allowed = TrackerNotifier(context).canNotify()
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = TrackerNotifier(context).canNotify()
        if (granted) {
            ReminderWorker.runNow(context)
            return@rememberLauncherForActivityResult
        }
        val rationale = context.showNotificationRationale()
        if (NotificationPermissionRules.deniedWithoutDialog(false, rationale, SystemClock.elapsedRealtime() - launchedAt)) {
            openNotificationSettings(context)
        }
    }
    return NotificationAccess(allowed) {
        val sdk = Build.VERSION.SDK_INT
        val permissionGranted = sdk < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val askedBefore = prefs.getBoolean(KEY_ASKED, false)
        if (NotificationPermissionRules.shouldOpenSettings(sdk, permissionGranted, askedBefore, context.showNotificationRationale())) {
            openNotificationSettings(context)
        } else {
            prefs.edit().putBoolean(KEY_ASKED, true).apply()
            launchedAt = SystemClock.elapsedRealtime()
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

private fun Context.showNotificationRationale(): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val activity = findActivity() ?: return false
    return activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
}

private fun openNotificationSettings(context: Context) {
    val appSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    for (intent in listOf(appSettings, details)) {
        try {
            context.startActivity(if (context is Activity) intent else intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (exception: ActivityNotFoundException) {
            AppLog.w(TAG, "Settings screen not available: ${intent.action}")
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private const val TAG = "NotificationAccess"
private const val PREFS = "notification_permission"
private const val KEY_ASKED = "asked"
