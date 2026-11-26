package com.ftapps.pathayam.log

import android.content.Context
import java.io.File
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

object AppLog {
    private val writer: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AppLog").apply { isDaemon = true }
    }

    @Volatile
    private var directory: File? = null

    @Volatile
    private var settings = LogSettings()

    @Volatile
    private var currentDay: LocalDate? = null

    @Volatile
    private var settingsLoaded = false

    fun init(context: Context, settingsFlow: Flow<LogSettings>, scope: CoroutineScope) {
        directory = File(context.filesDir, "logs").apply { mkdirs() }
        scope.launch {
            settingsFlow.collect { latest ->
                settings = latest
                settingsLoaded = true
                currentDay = LocalDate.now()
                prune()
            }
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) = write(LogLevel.ERROR, tag, message, throwable)

    fun w(tag: String, message: String, throwable: Throwable? = null) = write(LogLevel.WARNING, tag, message, throwable)

    fun i(tag: String, message: String, throwable: Throwable? = null) = write(LogLevel.INFO, tag, message, throwable)

    fun d(tag: String, message: String, throwable: Throwable? = null) = write(LogLevel.DEBUG, tag, message, throwable)

    fun logFiles(): List<File> =
        directory?.listFiles()
            ?.filter { LogFiles.dateOf(it.name) != null }
            ?.sortedByDescending { it.name }
            .orEmpty()

    private fun write(level: LogLevel, tag: String, message: String, throwable: Throwable?) {
        val target = directory ?: return
        if (!settings.level.allows(level)) return
        val now = OffsetDateTime.now()
        val day = now.toLocalDate()
        if (settingsLoaded && day != currentDay) {
            currentDay = day
            prune()
        }
        val entry = buildString {
            append(LogFiles.formatLine(now, level, tag, LogRedactor.redact(message)))
            if (throwable != null) {
                appendLine()
                append(LogRedactor.redact(throwable.stackTraceToString()).trimEnd())
            }
            appendLine()
        }
        writer.execute {
            runCatching { File(target, LogFiles.fileName(now.toLocalDate())).appendText(entry) }
        }
    }

    private fun prune() {
        val target = directory ?: return
        val retentionDays = settings.retentionDays
        writer.execute {
            val names = target.list()?.toList().orEmpty()
            LogFiles.namesToDelete(names, LocalDate.now(), retentionDays).forEach { name ->
                File(target, name).delete()
            }
        }
    }
}
