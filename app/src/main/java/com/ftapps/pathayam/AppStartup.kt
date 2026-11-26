package com.ftapps.pathayam

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.content.getSystemService
import com.ftapps.pathayam.ui.common.Captures

object AppStartup {
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_BUDGET = "budget"
    const val CHANNEL_BACKUP = "backup"

    fun run(context: Context) {
        createChannels(context)
        clearOldCaptures(context)
        Schedulers.scheduleAll(context)
    }

    private fun clearOldCaptures(context: Context) {
        val oldest = System.currentTimeMillis() - CAPTURE_MAX_AGE_MS
        Captures.dir(context).listFiles()?.filter { it.lastModified() < oldest }?.forEach { it.delete() }
    }

    private const val CAPTURE_MAX_AGE_MS = 24L * 60 * 60 * 1000

    private fun createChannels(context: Context) {
        val manager = context.getSystemService<NotificationManager>() ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_REMINDERS, context.getString(R.string.channel_reminders), NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_BUDGET, context.getString(R.string.channel_budget), NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CHANNEL_BACKUP, context.getString(R.string.channel_backup), NotificationManager.IMPORTANCE_LOW),
            ),
        )
    }
}
