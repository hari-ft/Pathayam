package com.ftapps.pathayam.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ftapps.pathayam.PathayamApp
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.log.LogLevel
import com.ftapps.pathayam.log.LogSettings
import com.ftapps.pathayam.log.LogSettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val logSettings: LogSettingsRepository) : ViewModel() {
    val settings: StateFlow<LogSettings> = logSettings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LogSettings())

    fun setLevel(level: LogLevel) {
        viewModelScope.launch {
            logSettings.setLevel(level)
            AppLog.i(TAG, "Log level set to ${level.name}")
        }
    }

    fun setRetentionDays(days: Int) {
        viewModelScope.launch {
            logSettings.setRetentionDays(days)
            AppLog.i(TAG, "Log retention set to $days days")
        }
    }

    companion object {
        private const val TAG = "Settings"

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as PathayamApp
                SettingsViewModel(app.logSettings)
            }
        }
    }
}
