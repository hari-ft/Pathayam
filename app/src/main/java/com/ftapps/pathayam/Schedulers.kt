package com.ftapps.pathayam

import android.content.Context
import com.ftapps.pathayam.work.ReminderWorker
import com.ftapps.pathayam.work.backup.BackupWorker

object Schedulers {
    fun scheduleAll(context: Context) {
        ReminderWorker.schedule(context)
        BackupWorker.schedule(context)
    }
}
