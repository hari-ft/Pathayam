package com.ftapps.pathayam.domain.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class ReminderPlannerTest {

    private val today = LocalDate.of(2026, 5, 10)

    private fun refillsOnly(vararg refills: RefillInfo) = ReminderPlanner.plan(today, refills.toList(), emptyList(), emptyList())

    private fun appliancesOnly(vararg appliances: ApplianceInfo) =
        ReminderPlanner.plan(today, emptyList(), appliances.toList(), emptyList())

    private fun loansOnly(vararg loans: LoanInfo) = ReminderPlanner.plan(today, emptyList(), emptyList(), loans.toList())

    @Test
    fun nextRefillAddsGap() {
        assertEquals(LocalDate.of(2026, 6, 4), ReminderPlanner.nextRefill(RefillInfo("g", "Gas", LocalDate.of(2026, 5, 5), 30)))
        assertEquals(LocalDate.of(2026, 3, 1), ReminderPlanner.nextRefill(RefillInfo("g", "Gas", LocalDate.of(2026, 2, 27), 2)))
    }

    @Test
    fun refillDueWithinTwoDays() {
        val inTwo = RefillInfo("gas", "Gas", today.minusDays(28), 30)
        val reminder = refillsOnly(inTwo).single()
        assertEquals(ReminderKind.REFILL_DUE, reminder.kind)
        assertEquals("refill:gas:2026-05-12:due", reminder.key)
        assertEquals(2L, reminder.daysLeft)
        assertEquals(LocalDate.of(2026, 5, 12), reminder.dueDate)
        assertEquals("gas", reminder.targetId)
        assertEquals("Gas", reminder.name)
        val dueToday = refillsOnly(RefillInfo("w", "Water", today.minusDays(7), 7)).single()
        assertEquals(ReminderKind.REFILL_DUE, dueToday.kind)
        assertEquals(0L, dueToday.daysLeft)
    }

    @Test
    fun refillThreeDaysAwayIsQuiet() {
        assertTrue(refillsOnly(RefillInfo("gas", "Gas", today.minusDays(27), 30)).isEmpty())
    }

    @Test
    fun refillPastIsOverdue() {
        val reminder = refillsOnly(RefillInfo("gas", "Gas", today.minusDays(31), 30)).single()
        assertEquals(ReminderKind.REFILL_OVERDUE, reminder.kind)
        assertEquals("refill:gas:2026-05-09:overdue", reminder.key)
        assertEquals(-1L, reminder.daysLeft)
    }

    @Test
    fun warrantyMilestones() {
        fun at(daysLeft: Long) = appliancesOnly(ApplianceInfo("tv", "TV", today.plusDays(daysLeft), null))
        assertTrue(at(31).isEmpty())
        assertEquals("warranty:tv:2026-06-09:30", at(30).single().key)
        assertEquals("warranty:tv:2026-05-18:30", at(8).single().key)
        assertEquals("warranty:tv:2026-05-17:7", at(7).single().key)
        assertEquals("warranty:tv:2026-05-11:7", at(1).single().key)
        val last = at(0).single()
        assertEquals("warranty:tv:2026-05-10:0", last.key)
        assertEquals(ReminderKind.WARRANTY_ENDING, last.kind)
        assertEquals(0L, last.daysLeft)
        assertTrue(at(-1).isEmpty())
    }

    @Test
    fun warrantyKeyStableAcrossDaysInSameBucket() {
        val end = LocalDate.of(2026, 6, 1)
        val keys = (8L..30L).map { offset ->
            ReminderPlanner.plan(end.minusDays(offset), emptyList(), listOf(ApplianceInfo("f", "Fridge", end, null)), emptyList())
                .single().key
        }.toSet()
        assertEquals(setOf("warranty:f:2026-06-01:30"), keys)
    }

    @Test
    fun serviceDueWithinThreeDaysOrOverdue() {
        fun at(daysLeft: Long) = appliancesOnly(ApplianceInfo("ac", "AC", null, today.plusDays(daysLeft)))
        assertTrue(at(4).isEmpty())
        val soon = at(3).single()
        assertEquals(ReminderKind.SERVICE_DUE, soon.kind)
        assertEquals("service:ac:2026-05-13", soon.key)
        assertEquals(3L, soon.daysLeft)
        val overdue = at(-20).single()
        assertEquals("service:ac:2026-04-20", overdue.key)
        assertEquals(-20L, overdue.daysLeft)
    }

    @Test
    fun applianceCanHaveBothWarrantyAndService() {
        val reminders = appliancesOnly(ApplianceInfo("wm", "Washer", today.plusDays(5), today.plusDays(1)))
        assertEquals(listOf(ReminderKind.SERVICE_DUE, ReminderKind.WARRANTY_ENDING), reminders.map { it.kind })
    }

    @Test
    fun loanOpenAfterThirtyDaysThenWeekly() {
        fun at(age: Long, returned: Boolean = false) =
            loansOnly(LoanInfo("l1", "Ladder", "Ravi", true, today.minusDays(age), returned))
        assertTrue(at(29).isEmpty())
        val first = at(30).single()
        assertEquals(ReminderKind.LOAN_OPEN, first.kind)
        assertEquals("loan:l1:0", first.key)
        assertEquals(today, first.dueDate)
        assertEquals(0L, first.daysLeft)
        assertEquals("Ladder", first.name)
        assertEquals("loan:l1:0", at(36).single().key)
        assertEquals(-6L, at(36).single().daysLeft)
        val second = at(37).single()
        assertEquals("loan:l1:1", second.key)
        assertEquals(today, second.dueDate)
        assertEquals("loan:l1:2", at(44).single().key)
        assertTrue(at(100, returned = true).isEmpty())
    }

    @Test
    fun planSortsByDaysLeft() {
        val reminders = ReminderPlanner.plan(
            today,
            listOf(RefillInfo("gas", "Gas", today.minusDays(29), 30), RefillInfo("water", "Water", today.minusDays(40), 30)),
            listOf(ApplianceInfo("tv", "TV", today.plusDays(20), today.minusDays(3))),
            listOf(LoanInfo("l", "Book", "Anu", false, today.minusDays(32), false)),
        )
        assertEquals(
            listOf("refill:water:2026-04-30:overdue", "service:tv:2026-05-07", "loan:l:0", "refill:gas:2026-05-11:due", "warranty:tv:2026-05-30:30"),
            reminders.map { it.key },
        )
        assertEquals(listOf(-10L, -3L, -2L, 1L, 20L), reminders.map { it.daysLeft })
    }

    @Test
    fun delayUntilNextRun() {
        assertEquals(Duration.ofHours(1), ReminderPlanner.delayUntilNextRun(LocalDateTime.of(2026, 5, 10, 8, 0)))
        assertEquals(Duration.ofHours(24), ReminderPlanner.delayUntilNextRun(LocalDateTime.of(2026, 5, 10, 9, 0)))
        assertEquals(
            Duration.ofHours(23).plusMinutes(59).plusSeconds(59),
            ReminderPlanner.delayUntilNextRun(LocalDateTime.of(2026, 5, 10, 9, 0, 1)),
        )
        assertEquals(Duration.ofMinutes(30), ReminderPlanner.delayUntilNextRun(LocalDateTime.of(2026, 5, 10, 23, 30), hour = 0))
        assertEquals(Duration.ofHours(10), ReminderPlanner.delayUntilNextRun(LocalDateTime.of(2026, 12, 31, 20, 0), hour = 6))
    }

    @Test(expected = IllegalArgumentException::class)
    fun delayRejectsBadHour() {
        ReminderPlanner.delayUntilNextRun(LocalDateTime.of(2026, 5, 10, 8, 0), hour = 24)
    }

    @Test
    fun dueStatusLevels() {
        assertEquals(DueStatus.Level.OVERDUE, DueStatus.of(today, today.minusDays(1)))
        assertEquals(DueStatus.Level.DUE, DueStatus.of(today, today))
        assertEquals(DueStatus.Level.SOON, DueStatus.of(today, today.plusDays(1)))
        assertEquals(DueStatus.Level.SOON, DueStatus.of(today, today.plusDays(2)))
        assertEquals(DueStatus.Level.OK, DueStatus.of(today, today.plusDays(3)))
        assertEquals(DueStatus.Level.SOON, DueStatus.of(today, today.plusDays(7), soonDays = 7))
        assertEquals(DueStatus.Level.OK, DueStatus.of(today, today.plusDays(1), soonDays = 0))
    }

    @Test
    fun loanWithReturnDateRemindsDayBeforeOnTheDayThenWeeklyOverdue() {
        val returnBy = today.plusDays(10)
        fun at(daysBefore: Long) = ReminderPlanner.plan(
            returnBy.minusDays(daysBefore),
            emptyList(),
            emptyList(),
            listOf(LoanInfo("l1", "Ladder", "Ravi", true, today.minusDays(60), false, returnBy)),
        )
        assertEquals(emptyList<Reminder>(), at(2))
        assertEquals("loanreturn:l1:$returnBy:soon", at(1).single().key)
        assertEquals(ReminderKind.LOAN_RETURN_DUE, at(1).single().kind)
        assertEquals("loanreturn:l1:$returnBy:due", at(0).single().key)
        assertEquals(ReminderKind.LOAN_RETURN_OVERDUE, at(-1).single().kind)
        assertEquals("loanreturn:l1:$returnBy:overdue:0", at(-1).single().key)
        assertEquals("loanreturn:l1:$returnBy:overdue:0", at(-7).single().key)
        assertEquals("loanreturn:l1:$returnBy:overdue:1", at(-8).single().key)
    }

    @Test
    fun returnedLoanWithReturnDateHasNoReminder() {
        val returnBy = today
        val reminders = ReminderPlanner.plan(today, emptyList(), emptyList(), listOf(LoanInfo("l1", "Ladder", "Ravi", true, today.minusDays(60), true, returnBy)))
        assertEquals(emptyList<Reminder>(), reminders)
    }
}
