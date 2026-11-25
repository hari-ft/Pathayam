package com.ftapps.pathayam

import android.app.Application
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.log.LogSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class PathayamApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var logSettings: LogSettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        AppCheckSetup.install()
        logSettings = LogSettingsRepository(this)
        AppLog.init(this, logSettings.settings, appScope)
        AppLog.i(TAG, "App started, version ${packageManager.getPackageInfo(packageName, 0).versionName}")
    }

    private companion object {
        const val TAG = "App"
    }
}
