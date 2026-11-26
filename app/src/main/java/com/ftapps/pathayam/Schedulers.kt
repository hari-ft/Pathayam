package com.ftapps.pathayam

import android.content.Context
import com.ftapps.pathayam.work.ReminderWorker
import com.ftapps.pathayam.work.backup.BackupWorker
import kotlinx.coroutines.launch

object Schedulers {
    fun scheduleAll(context: Context) {
        ReminderWorker.schedule(context)
        (context.applicationContext as PathayamApp).appScope.launch {
            runCatching { BackupWorker.scheduleFromPrefs(context, replace = false) }
        }
    }
}
