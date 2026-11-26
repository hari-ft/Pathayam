package com.ftapps.pathayam.ui.trackers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.delay

object DayClock {
    private const val MIN_WAIT_MS = 1_000L
    private const val PAST_MIDNIGHT_MS = 500L

    fun millisUntilNextDay(now: LocalDateTime): Long {
        val nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay()
        return (Duration.between(now, nextMidnight).toMillis() + PAST_MIDNIGHT_MS).coerceAtLeast(MIN_WAIT_MS)
    }
}

@Composable
fun rememberToday(): LocalDate {
    var today by remember { mutableStateOf(LocalDate.now()) }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(DayClock.millisUntilNextDay(LocalDateTime.now()))
            today = LocalDate.now()
        }
    }
    return today
}
