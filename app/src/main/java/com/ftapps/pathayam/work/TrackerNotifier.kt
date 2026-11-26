package com.ftapps.pathayam.work

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ftapps.pathayam.AppStartup
import com.ftapps.pathayam.MainActivity
import com.ftapps.pathayam.R
import com.ftapps.pathayam.domain.reminders.Reminder
import com.ftapps.pathayam.domain.reminders.ReminderKind
import com.ftapps.pathayam.domain.reminders.ReminderPlanner
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.util.Formats
import java.time.LocalDate

class TrackerNotifier(context: Context) {
    private val context = context.applicationContext
    private val manager = NotificationManagerCompat.from(this.context)

    fun canNotify(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return manager.areNotificationsEnabled()
    }

    fun postReminder(reminder: Reminder, householdName: String?, loanDate: LocalDate? = null): Boolean {
        val due = Formats.date(reminder.dueDate)
        val (title, body) = when (reminder.kind) {
            ReminderKind.REFILL_DUE ->
                context.getString(R.string.notif_refill_due_title, reminder.name) to context.getString(R.string.notif_refill_due_body, due)
            ReminderKind.REFILL_OVERDUE ->
                context.getString(R.string.notif_refill_overdue_title, reminder.name) to context.getString(R.string.notif_refill_overdue_body, due)
            ReminderKind.WARRANTY_ENDING ->
                context.getString(R.string.notif_warranty_title, reminder.name) to context.getString(R.string.notif_warranty_body, due)
            ReminderKind.SERVICE_DUE ->
                context.getString(R.string.notif_service_title, reminder.name) to context.getString(R.string.notif_service_body, due)
            ReminderKind.LOAN_OPEN -> {
                val since = Formats.date(loanDate ?: reminder.dueDate.minusDays(ReminderPlanner.LOAN_OPEN_DAYS))
                context.getString(R.string.notif_loan_title, reminder.name) to context.getString(R.string.notif_loan_body, since)
            }
            ReminderKind.LOAN_RETURN_DUE ->
                context.getString(R.string.notif_loan_return_title, reminder.name) to context.getString(R.string.notif_loan_return_body, due)
            ReminderKind.LOAN_RETURN_OVERDUE ->
                context.getString(R.string.notif_loan_return_overdue_title, reminder.name) to context.getString(R.string.notif_loan_return_overdue_body, due)
        }
        return post(
            id = reminder.key.hashCode(),
            channel = AppStartup.CHANNEL_REMINDERS,
            icon = R.drawable.ic_calendar,
            title = title,
            body = withHousehold(body, householdName),
            route = Routes.TRACKERS,
            requestCode = REQUEST_TRACKERS,
            group = GROUP_REMINDERS,
        )
    }

    fun postBudget(hid: String, level: Int, spent: Double, budget: Double, householdName: String?): Boolean {
        val title = context.getString(if (level >= 100) R.string.notif_budget_100_title else R.string.notif_budget_80_title)
        val body = context.getString(R.string.notif_budget_body, Formats.money(spent), Formats.money(budget))
        return post(
            id = "budget:$hid".hashCode(),
            channel = AppStartup.CHANNEL_BUDGET,
            icon = R.drawable.ic_wallet,
            title = title,
            body = withHousehold(body, householdName),
            route = Routes.MONEY,
            requestCode = REQUEST_MONEY,
            group = null,
        )
    }

    private fun withHousehold(body: String, householdName: String?): String =
        if (householdName.isNullOrBlank()) body else context.getString(R.string.notif_household_suffix, householdName, body)

    @SuppressLint("MissingPermission")
    private fun post(
        id: Int,
        channel: String,
        icon: Int,
        title: String,
        body: String,
        route: String,
        requestCode: Int,
        group: String?,
    ): Boolean {
        if (!canNotify()) return false
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_ROUTE, route)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        if (group != null) builder.setGroup(group)
        return try {
            manager.notify(id, builder.build())
            true
        } catch (error: SecurityException) {
            AppLog.w(TAG, "Notification permission missing", error)
            false
        }
    }

    private companion object {
        const val TAG = "TrackerNotifier"
        const val REQUEST_TRACKERS = 8101
        const val REQUEST_MONEY = 8102
        const val GROUP_REMINDERS = "pathayam_reminders"
    }
}
