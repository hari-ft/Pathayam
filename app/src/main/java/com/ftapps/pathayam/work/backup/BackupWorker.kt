package com.ftapps.pathayam.work.backup

import java.time.LocalDateTime
import com.ftapps.pathayam.domain.reminders.ReminderPlanner
import com.ftapps.pathayam.domain.backup.BackupSchedule
import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ftapps.pathayam.AppStartup
import com.ftapps.pathayam.MainActivity
import com.ftapps.pathayam.PathayamApp
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.backup.BackupService
import com.ftapps.pathayam.data.onedrive.OneDriveAdminConsentRequired
import com.ftapps.pathayam.data.onedrive.OneDriveReconnectRequired
import com.ftapps.pathayam.data.strList
import com.ftapps.pathayam.data.strOr
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.ui.main.Routes
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.Source
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val prefs = (applicationContext as PathayamApp).container.prefs
        if (prefs.backupEveryDays.first() <= BackupSchedule.OFF) return Result.success()
        val user = FirebaseAuth.getInstance().currentUser ?: return Result.success()
        if (!user.isEmailVerified) return Result.success()
        val service = BackupService(applicationContext)
        if (!service.isOneDriveConnected()) return Result.success()
        var failed = false
        try {
            val householdIds = Fs.user(user.uid).get(Source.SERVER).await().strList("householdIds")
            for (hid in householdIds) {
                val household = Fs.household(hid).get(Source.SERVER).await()
                if (!household.exists() || household.strOr("ownerId") != user.uid) continue
                try {
                    service.backupToOneDrive(hid)
                    AppLog.i(TAG, "Daily backup uploaded")
                } catch (exception: OneDriveReconnectRequired) {
                    throw exception
                } catch (exception: OneDriveAdminConsentRequired) {
                    AppLog.w(TAG, "Daily backup blocked until an administrator approves the app")
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    AppLog.w(TAG, "Daily backup failed: ${exception.javaClass.simpleName}")
                    failed = true
                }
            }
        } catch (exception: OneDriveReconnectRequired) {
            AppLog.w(TAG, "Daily backup needs OneDrive reconnect")
            notifyReconnect(applicationContext)
            return Result.success()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            AppLog.w(TAG, "Daily backup could not start: ${exception.javaClass.simpleName}")
            failed = true
        }
        return if (failed && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    companion object {
        private const val TAG = "BackupWorker"
        private const val WORK_NAME = "daily_backup"
        private const val NOTIFICATION_ID = 9001
        private const val MAX_ATTEMPTS = 3

        fun schedule(context: Context, everyDays: Int, hour: Int, replace: Boolean) {
            if (everyDays <= BackupSchedule.OFF) {
                cancel(context)
                return
            }
            val delay = ReminderPlanner.delayUntilNextRun(LocalDateTime.now(), hour)
            val request = PeriodicWorkRequestBuilder<BackupWorker>(everyDays.toLong(), TimeUnit.DAYS)
                .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .build()
            val policy = if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, policy, request)
            AppLog.i(TAG, "Auto backup every $everyDays day(s) at $hour:00")
        }

        suspend fun scheduleFromPrefs(context: Context, replace: Boolean) {
            val prefs = (context.applicationContext as PathayamApp).container.prefs
            schedule(context, prefs.backupEveryDays.first(), prefs.backupHour.first(), replace)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }

        private fun notifyReconnect(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val intent = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ROUTE, Routes.BACKUP)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pending = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, AppStartup.CHANNEL_BACKUP)
                .setSmallIcon(R.drawable.ic_cloud_off)
                .setContentTitle(context.getString(R.string.backup_notify_reconnect_title))
                .setContentText(context.getString(R.string.backup_notify_reconnect_body))
                .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.backup_notify_reconnect_body)))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            } catch (exception: SecurityException) {
                AppLog.w(TAG, "Notification not allowed")
            }
        }
    }
}
