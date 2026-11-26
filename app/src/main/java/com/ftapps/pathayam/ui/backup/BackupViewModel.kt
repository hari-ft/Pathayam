package com.ftapps.pathayam.ui.backup

import com.ftapps.pathayam.domain.backup.BackupSchedule
import com.ftapps.pathayam.data.onedrive.MicrosoftAccountKind
import android.app.Activity
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ftapps.pathayam.AppContainer
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Actor
import com.ftapps.pathayam.data.backup.BackupNotOwnerException
import com.ftapps.pathayam.data.backup.BackupService
import com.ftapps.pathayam.data.backup.OneDriveBackup
import com.ftapps.pathayam.data.backup.RestoreFailedException
import com.ftapps.pathayam.data.backup.SafetyBackup
import com.ftapps.pathayam.data.backup.SafetyBackupResult
import com.ftapps.pathayam.data.isPermissionDenied
import com.ftapps.pathayam.data.onedrive.OneDriveAdminConsentRequired
import com.ftapps.pathayam.data.onedrive.OneDriveException
import com.ftapps.pathayam.data.onedrive.OneDriveReconnectRequired
import com.ftapps.pathayam.data.onedrive.OneDriveSignInCancelled
import com.ftapps.pathayam.domain.backup.BackupArchive
import com.ftapps.pathayam.domain.backup.BackupFormatException
import com.ftapps.pathayam.domain.backup.BackupProblem
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.work.backup.BackupWorker
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BackupBusy { CONNECTING, BACKING_UP, PREPARING, OPENING }

enum class RestoreSource { ONEDRIVE, FILE, SAFETY }

data class PendingRestore(val archive: BackupArchive, val source: RestoreSource)

sealed interface RestoreStatus {
    data object Idle : RestoreStatus
    data class Running(val progress: Float) : RestoreStatus
    data object Done : RestoreStatus
    data class Failed(
        @StringRes val message: Int,
        val safety: SafetyBackupResult? = null,
        val dataChanged: Boolean = false,
    ) : RestoreStatus
}

data class BackupUiState(
    val connected: Boolean? = null,
    val lastBackup: Instant? = null,
    val files: List<OneDriveBackup> = emptyList(),
    val filesLoading: Boolean = false,
    val filesLoaded: Boolean = false,
    val busy: BackupBusy? = null,
    val pending: PendingRestore? = null,
    val restore: RestoreStatus = RestoreStatus.Idle,
    val safetyBackups: List<SafetyBackup> = emptyList(),
)

sealed interface BackupEvent {
    data class Message(@StringRes val text: Int) : BackupEvent
    data class Share(val uri: Uri) : BackupEvent
}

class BackupViewModel(private val container: AppContainer, private val hid: String, private val isOwner: Boolean) : ViewModel() {
    private val service = BackupService(container.app)
    private val prefs = container.prefs

    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state.asStateFlow()

    private val _events = Channel<BackupEvent>(Channel.BUFFERED)
    val events: Flow<BackupEvent> = _events.receiveAsFlow()

    val needsReconnect: StateFlow<Boolean> = prefs.oneDriveNeedsReconnect.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val backupEveryDays: StateFlow<Int> = prefs.backupEveryDays.stateIn(viewModelScope, SharingStarted.Eagerly, BackupSchedule.DEFAULT_EVERY_DAYS)
    val backupHour: StateFlow<Int> = prefs.backupHour.stateIn(viewModelScope, SharingStarted.Eagerly, BackupSchedule.DEFAULT_HOUR)
    val backupKeepDays: StateFlow<Int> = prefs.backupKeepDays.stateIn(viewModelScope, SharingStarted.Eagerly, BackupSchedule.DEFAULT_KEEP_DAYS)
    val safetyKeep: StateFlow<Int> = prefs.safetyKeep.stateIn(viewModelScope, SharingStarted.Eagerly, BackupSchedule.DEFAULT_SAFETY_KEEP)

    init {
        if (isOwner) refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            loadSafetyBackups()
            val connected = service.isOneDriveConnected()
            _state.update { it.copy(connected = connected, lastBackup = service.lastBackup(hid)) }
            if (connected) loadFiles()
        }
    }

    private suspend fun loadSafetyBackups() {
        val safety = try {
            service.safetyBackups(hid)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            AppLog.w(TAG, "List safety backups failed: ${exception.javaClass.simpleName}")
            emptyList()
        }
        _state.update { it.copy(safetyBackups = safety) }
    }

    fun openSafety(backup: SafetyBackup) = runBusy(BackupBusy.OPENING, "Open safety backup") {
        val archive = service.readSafetyBackup(hid, backup.fileName)
        _state.update { it.copy(pending = PendingRestore(archive, RestoreSource.SAFETY)) }
    }

    fun restoreLatestSafety() {
        val failed = _state.value.restore as? RestoreStatus.Failed
        val name = failed?.safety?.fileName
        val backup = _state.value.safetyBackups.firstOrNull { it.fileName == name } ?: _state.value.safetyBackups.firstOrNull()
        _state.update { it.copy(restore = RestoreStatus.Idle) }
        if (backup != null) openSafety(backup)
    }

    private suspend fun loadFiles() {
        _state.update { it.copy(filesLoading = true) }
        try {
            val files = service.listOneDrive(hid)
            _state.update { it.copy(files = files, filesLoaded = true) }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            report(exception, "List backups")
        } finally {
            _state.update { it.copy(filesLoading = false) }
        }
    }

    fun connect(activity: Activity, kind: MicrosoftAccountKind = MicrosoftAccountKind.ANY) = runBusy(BackupBusy.CONNECTING, "Connect") {
        service.connectOneDrive(activity, kind)
        _state.update { it.copy(connected = true) }
        BackupWorker.scheduleFromPrefs(container.app, replace = false)
        send(R.string.backup_connected_message)
        loadFiles()
    }

    fun disconnect() = runBusy(BackupBusy.CONNECTING, "Disconnect") {
        service.disconnectOneDrive()
        _state.update { it.copy(connected = false, files = emptyList(), filesLoaded = false) }
        send(R.string.backup_disconnected_message)
    }

    fun backupNow() = runBusy(BackupBusy.BACKING_UP, "Back up now") {
        service.backupToOneDrive(hid)
        _state.update { it.copy(lastBackup = service.lastBackup(hid)) }
        send(R.string.backup_done_message)
        loadFiles()
    }

    fun setBackupEveryDays(days: Int) {
        viewModelScope.launch {
            prefs.setBackupEveryDays(days)
            BackupWorker.scheduleFromPrefs(container.app, replace = true)
        }
    }

    fun setBackupHour(hour: Int) {
        viewModelScope.launch {
            prefs.setBackupHour(hour)
            BackupWorker.scheduleFromPrefs(container.app, replace = true)
        }
    }

    fun setBackupKeepDays(days: Int) {
        viewModelScope.launch { prefs.setBackupKeepDays(days) }
    }

    fun setSafetyKeep(count: Int) {
        viewModelScope.launch { prefs.setSafetyKeep(count) }
    }

    fun saveTo(uri: Uri) = runBusy(BackupBusy.PREPARING, "Save file") {
        service.writeTo(uri, service.export(hid))
        send(R.string.backup_saved_message)
    }

    fun share() = runBusy(BackupBusy.PREPARING, "Share file") {
        val uri = service.shareableFile(service.export(hid))
        _events.send(BackupEvent.Share(uri))
    }

    fun openOneDrive(backup: OneDriveBackup) = runBusy(BackupBusy.OPENING, "Download backup") {
        val archive = service.downloadOneDrive(backup.file.id)
        _state.update { it.copy(pending = PendingRestore(archive, RestoreSource.ONEDRIVE)) }
    }

    fun openFile(uri: Uri) = runBusy(BackupBusy.OPENING, "Open file") {
        val archive = service.readFrom(uri)
        _state.update { it.copy(pending = PendingRestore(archive, RestoreSource.FILE)) }
    }

    fun dismissPending() {
        _state.update { it.copy(pending = null) }
    }

    fun confirmRestore(actor: Actor) {
        val pending = _state.value.pending ?: return
        if (_state.value.restore is RestoreStatus.Running) return
        _state.update { it.copy(pending = null, restore = RestoreStatus.Running(0f)) }
        viewModelScope.launch {
            try {
                service.restore(hid, pending.archive, actor) { progress ->
                    _state.update { it.copy(restore = RestoreStatus.Running(progress)) }
                }
                _state.update { it.copy(restore = RestoreStatus.Done) }
                loadSafetyBackups()
                if (_state.value.connected == true) loadFiles()
            } catch (exception: TimeoutCancellationException) {
                AppLog.w(TAG, "Restore timed out")
                _state.update { it.copy(restore = RestoreStatus.Failed(R.string.backup_error_offline)) }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: RestoreFailedException) {
                AppLog.e(TAG, "Restore failed: ${exception.reason.javaClass.simpleName}, data changed ${exception.dataChanged}")
                loadSafetyBackups()
                _state.update {
                    it.copy(restore = RestoreStatus.Failed(messageFor(exception.reason), exception.safety, exception.dataChanged))
                }
            } catch (exception: Exception) {
                AppLog.e(TAG, "Restore failed: ${exception.javaClass.simpleName}")
                _state.update { it.copy(restore = RestoreStatus.Failed(messageFor(exception))) }
            }
        }
    }

    fun clearRestoreStatus() {
        _state.update { it.copy(restore = RestoreStatus.Idle) }
    }

    private fun runBusy(kind: BackupBusy, what: String, block: suspend () -> Unit) {
        if (_state.value.busy != null || _state.value.restore is RestoreStatus.Running) return
        _state.update { it.copy(busy = kind) }
        viewModelScope.launch {
            try {
                block()
            } catch (exception: TimeoutCancellationException) {
                report(exception, what)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                report(exception, what)
            } finally {
                _state.update { it.copy(busy = null) }
            }
        }
    }

    private suspend fun report(exception: Exception, what: String) {
        when (exception) {
            is OneDriveSignInCancelled -> AppLog.i(TAG, "$what cancelled")
            is BackupFormatException -> AppLog.w(TAG, "$what: ${exception.problem}")
            else -> AppLog.w(TAG, "$what failed: ${exception.javaClass.simpleName}")
        }
        if (exception is OneDriveReconnectRequired) _state.update { it.copy(connected = service.isOneDriveConnected()) }
        send(messageFor(exception))
    }

    private suspend fun send(@StringRes text: Int) {
        _events.send(BackupEvent.Message(text))
    }

    @StringRes
    private fun messageFor(exception: Exception): Int = when (exception) {
        is BackupFormatException -> when (exception.problem) {
            BackupProblem.NOT_A_BACKUP -> R.string.backup_error_not_backup
            BackupProblem.NEWER_VERSION -> R.string.backup_error_newer
            BackupProblem.CORRUPT -> R.string.backup_error_corrupt
        }
        is OneDriveSignInCancelled -> R.string.backup_connect_cancelled
        is OneDriveAdminConsentRequired -> R.string.backup_error_admin_consent
        is RestoreFailedException -> messageFor(exception.reason)
        is OneDriveReconnectRequired -> R.string.backup_error_reconnect
        is OneDriveException -> R.string.backup_error_onedrive
        is BackupNotOwnerException -> R.string.backup_owner_only_body
        is TimeoutCancellationException -> R.string.backup_error_offline
        is FirebaseFirestoreException -> when {
            exception.isPermissionDenied() -> R.string.backup_error_permission
            exception.code == FirebaseFirestoreException.Code.UNAVAILABLE -> R.string.backup_error_offline
            else -> R.string.backup_error_generic
        }
        is IOException -> R.string.backup_error_file
        else -> R.string.backup_error_generic
    }

    private companion object {
        const val TAG = "BackupScreen"
    }
}
