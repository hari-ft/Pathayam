package com.ftapps.pathayam.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ftapps.pathayam.data.AppPrefs
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.dblOr
import com.ftapps.pathayam.data.model.Appliance
import com.ftapps.pathayam.data.model.Household
import com.ftapps.pathayam.data.model.Loan
import com.ftapps.pathayam.data.model.Refill
import com.ftapps.pathayam.data.model.UserProfile
import com.ftapps.pathayam.domain.money.Budget
import com.ftapps.pathayam.domain.money.BudgetLevel
import com.ftapps.pathayam.domain.reminders.ApplianceInfo
import com.ftapps.pathayam.domain.reminders.LoanInfo
import com.ftapps.pathayam.domain.reminders.RefillInfo
import com.ftapps.pathayam.domain.reminders.Reminder
import com.ftapps.pathayam.domain.reminders.ReminderKind
import com.ftapps.pathayam.domain.reminders.ReminderPlanner
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.auth.FirebaseAuth
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.tasks.await

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        try {
            checkAll(applicationContext)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppLog.e(TAG, "Reminder check failed", error)
        }
        return Result.success()
    }

    companion object {
        private const val TAG = "ReminderWorker"
        const val UNIQUE_DAILY = "pathayam_reminders_daily"
        const val UNIQUE_NOW = "pathayam_reminders_now"
        const val RUN_HOUR = 9

        fun schedule(context: Context) {
            val delay = ReminderPlanner.delayUntilNextRun(LocalDateTime.now(), RUN_HOUR)
            val request = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .addTag(TAG)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(UNIQUE_DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<ReminderWorker>().addTag(TAG).build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_NOW, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            val manager = WorkManager.getInstance(context.applicationContext)
            manager.cancelUniqueWork(UNIQUE_DAILY)
            manager.cancelUniqueWork(UNIQUE_NOW)
        }

        suspend fun checkAll(context: Context) {
            val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
            val prefs = AppPrefs(context)
            val profile = UserProfile.from(Fs.user(uid).get().await())
            if (profile.householdIds.isEmpty()) return
            val today = LocalDate.now()
            val notifier = TrackerNotifier(context)
            if (!notifier.canNotify()) {
                AppLog.i(TAG, "Notifications are off, skipping reminder check")
                return
            }
            var failures = 0
            for (hid in profile.householdIds) {
                try {
                    val household = Household.from(Fs.household(hid).get().await())
                    val showHousehold = profile.householdIds.size > 1
                    checkTrackers(prefs, notifier, household, today, showHousehold)
                    checkBudget(prefs, notifier, household, today, showHousehold)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    failures++
                    AppLog.w(TAG, "Reminder check failed for household $hid", error)
                }
            }
            AppLog.i(TAG, "Reminder check done for ${profile.householdIds.size} households, $failures failed")
        }

        private suspend fun checkTrackers(
            prefs: AppPrefs,
            notifier: TrackerNotifier,
            household: Household,
            today: LocalDate,
            showHousehold: Boolean,
        ) {
            val hid = household.id
            val refills = Fs.refills(hid).get().await().documents.map(Refill::from)
            val appliances = Fs.appliances(hid).get().await().documents.map(Appliance::from)
            val loans = Fs.loans(hid).get().await().documents.map(Loan::from)
            val reminders = ReminderPlanner.plan(
                today,
                refills.map { RefillInfo(it.id, it.name, it.lastRefill, it.gapDays) },
                appliances.map { ApplianceInfo(it.id, it.name, it.warrantyEnd, it.nextService) },
                loans.map { LoanInfo(it.id, it.what, it.withWhom, it.lent, it.date, it.returned, it.returnBy) },
            )
            val already = prefs.notifiedKeys()
            val fresh: List<Reminder> = reminders.filter { it.key !in already }
            if (fresh.isEmpty()) return
            val loanDates = loans.associate { it.id to it.date }
            val posted = fresh.filter { reminder ->
                val loanDate = if (reminder.kind == ReminderKind.LOAN_OPEN) loanDates[reminder.targetId] else null
                notifier.postReminder(reminder, household.name.takeIf { showHousehold }, loanDate)
            }
            if (posted.isNotEmpty()) prefs.addNotifiedKeys(posted.map { it.key })
            AppLog.i(TAG, "Posted ${posted.size} of ${fresh.size} reminders for household $hid")
        }

        private suspend fun checkBudget(
            prefs: AppPrefs,
            notifier: TrackerNotifier,
            household: Household,
            today: LocalDate,
            showHousehold: Boolean,
        ) {
            if (household.monthlyBudget <= 0.0) return
            val month = YearMonth.from(today)
            val spent = Fs.purchases(household.id)
                .whereGreaterThanOrEqualTo("date", month.atDay(1).toString())
                .whereLessThanOrEqualTo("date", month.atEndOfMonth().toString())
                .get().await()
                .documents.sumOf { it.dblOr("total") }
            val status = Budget.status(household.monthlyBudget, spent)
            val levels = when (status.level) {
                BudgetLevel.OVER_100 -> listOf(100, 80)
                BudgetLevel.WARN_80 -> listOf(80)
                else -> emptyList()
            }
            if (levels.isEmpty()) return
            val keys = levels.map { budgetKey(household.id, month, it) }
            val already = prefs.notifiedKeys()
            val topKey = keys.first()
            if (topKey in already) return
            val posted = notifier.postBudget(
                household.id,
                levels.first(),
                spent,
                household.monthlyBudget,
                household.name.takeIf { showHousehold },
            )
            if (posted) {
                prefs.addNotifiedKeys(keys)
                AppLog.i(TAG, "Budget warning ${levels.first()} posted for household ${household.id}")
            }
        }

        fun budgetKey(hid: String, month: YearMonth, level: Int): String = "budget:$hid:$month:$level"
    }
}
