package com.ftapps.pathayam

import android.content.Context
import com.ftapps.pathayam.work.ReminderWorker

object Schedulers {
    fun scheduleAll(context: Context) {
        ReminderWorker.schedule(context)
    }
}
