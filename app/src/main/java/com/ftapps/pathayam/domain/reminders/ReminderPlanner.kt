package com.ftapps.pathayam.domain.reminders

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

data class RefillInfo(val id: String, val name: String, val lastRefill: LocalDate, val gapDays: Int)

data class ApplianceInfo(
    val id: String,
    val name: String,
    val warrantyEnd: LocalDate?,
    val nextService: LocalDate?,
)

data class LoanInfo(
    val id: String,
    val what: String,
    val withWhom: String,
    val lent: Boolean,
    val date: LocalDate,
    val returned: Boolean,
    val returnBy: LocalDate? = null,
)

enum class ReminderKind { REFILL_DUE, REFILL_OVERDUE, WARRANTY_ENDING, SERVICE_DUE, LOAN_OPEN, LOAN_RETURN_DUE, LOAN_RETURN_OVERDUE }

data class Reminder(
    val key: String,
    val kind: ReminderKind,
    val targetId: String,
    val name: String,
    val dueDate: LocalDate,
    val daysLeft: Long,
)

object ReminderPlanner {
    const val REFILL_SOON_DAYS = 2L
    const val WARRANTY_DAYS = 30L
    const val SERVICE_SOON_DAYS = 3L
    const val LOAN_OPEN_DAYS = 30L
    const val LOAN_REPEAT_DAYS = 7L
    const val LOAN_RETURN_SOON_DAYS = 1L

    fun nextRefill(info: RefillInfo): LocalDate = info.lastRefill.plusDays(info.gapDays.toLong())

    fun plan(
        today: LocalDate,
        refills: List<RefillInfo>,
        appliances: List<ApplianceInfo>,
        loans: List<LoanInfo>,
    ): List<Reminder> {
        val reminders = ArrayList<Reminder>()
        for (refill in refills) {
            val due = nextRefill(refill)
            val days = ChronoUnit.DAYS.between(today, due)
            when {
                days < 0 -> reminders.add(
                    Reminder("refill:${refill.id}:$due:overdue", ReminderKind.REFILL_OVERDUE, refill.id, refill.name, due, days),
                )
                days <= REFILL_SOON_DAYS -> reminders.add(
                    Reminder("refill:${refill.id}:$due:due", ReminderKind.REFILL_DUE, refill.id, refill.name, due, days),
                )
            }
        }
        for (appliance in appliances) {
            val end = appliance.warrantyEnd
            if (end != null) {
                val days = ChronoUnit.DAYS.between(today, end)
                if (days in 0..WARRANTY_DAYS) {
                    val milestone = when {
                        days == 0L -> 0
                        days <= 7L -> 7
                        else -> 30
                    }
                    reminders.add(
                        Reminder(
                            "warranty:${appliance.id}:$end:$milestone",
                            ReminderKind.WARRANTY_ENDING,
                            appliance.id,
                            appliance.name,
                            end,
                            days,
                        ),
                    )
                }
            }
            val service = appliance.nextService
            if (service != null) {
                val days = ChronoUnit.DAYS.between(today, service)
                if (days <= SERVICE_SOON_DAYS) {
                    reminders.add(
                        Reminder(
                            "service:${appliance.id}:$service",
                            ReminderKind.SERVICE_DUE,
                            appliance.id,
                            appliance.name,
                            service,
                            days,
                        ),
                    )
                }
            }
        }
        for (loan in loans) {
            if (loan.returned) continue
            val returnBy = loan.returnBy
            if (returnBy != null) {
                loanReturnReminder(loan, returnBy, today)?.let(reminders::add)
                continue
            }
            val age = ChronoUnit.DAYS.between(loan.date, today)
            if (age < LOAN_OPEN_DAYS) continue
            val week = (age - LOAN_OPEN_DAYS) / LOAN_REPEAT_DAYS
            val due = loan.date.plusDays(LOAN_OPEN_DAYS + week * LOAN_REPEAT_DAYS)
            reminders.add(
                Reminder(
                    "loan:${loan.id}:$week",
                    ReminderKind.LOAN_OPEN,
                    loan.id,
                    loan.what,
                    due,
                    ChronoUnit.DAYS.between(today, due),
                ),
            )
        }
        return reminders.sortedWith(compareBy<Reminder> { it.daysLeft }.thenBy { it.name }.thenBy { it.key })
    }

    private fun loanReturnReminder(loan: LoanInfo, returnBy: LocalDate, today: LocalDate): Reminder? {
        val days = ChronoUnit.DAYS.between(today, returnBy)
        val (kind, stage) = when {
            days < 0 -> ReminderKind.LOAN_RETURN_OVERDUE to "overdue:${(-days - 1) / LOAN_REPEAT_DAYS}"
            days == 0L -> ReminderKind.LOAN_RETURN_DUE to "due"
            days <= LOAN_RETURN_SOON_DAYS -> ReminderKind.LOAN_RETURN_DUE to "soon"
            else -> return null
        }
        return Reminder("loanreturn:${loan.id}:$returnBy:$stage", kind, loan.id, loan.what, returnBy, days)
    }

    fun delayUntilNextRun(now: LocalDateTime, hour: Int = 9): Duration {
        require(hour in 0..23) { "hour must be 0..23" }
        var target = now.toLocalDate().atTime(LocalTime.of(hour, 0))
        if (!now.isBefore(target)) target = target.plusDays(1)
        return Duration.between(now, target)
    }
}

object DueStatus {
    enum class Level { OK, SOON, DUE, OVERDUE }

    fun of(today: LocalDate, due: LocalDate, soonDays: Int = 2): Level {
        val days = ChronoUnit.DAYS.between(today, due)
        return when {
            days < 0 -> Level.OVERDUE
            days == 0L -> Level.DUE
            days <= soonDays -> Level.SOON
            else -> Level.OK
        }
    }
}
