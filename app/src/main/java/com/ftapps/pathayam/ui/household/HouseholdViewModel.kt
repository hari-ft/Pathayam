package com.ftapps.pathayam.ui.household

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ftapps.pathayam.AppContainer
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Actor
import com.ftapps.pathayam.data.HouseholdError
import com.ftapps.pathayam.data.HouseholdException
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.Member
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.util.Qr
import com.ftapps.pathayam.ui.gate.ExternalActivityGuard
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HouseholdUi(
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
    val scannedCode: String? = null,
)

@StringRes
fun HouseholdError.message(): Int = when (this) {
    HouseholdError.CODE_NOT_FOUND -> R.string.household_error_code
    HouseholdError.BAD_CODE -> R.string.household_error_bad_code
    HouseholdError.ALREADY_MEMBER -> R.string.household_error_already
    HouseholdError.NOT_ALLOWED -> R.string.error_not_allowed
    HouseholdError.OFFLINE -> R.string.error_offline
    HouseholdError.UNKNOWN -> R.string.error_generic
}

class HouseholdViewModel(private val c: AppContainer) : ViewModel() {
    private val _ui = MutableStateFlow(HouseholdUi())
    val ui: StateFlow<HouseholdUi> = _ui.asStateFlow()
    val session = c.session.state
    val households = c.session.householdList

    private fun actorAndIds(): Pair<Actor, List<String>>? = when (val s = c.session.state.value) {
        is SessionState.Ready -> s.actor to s.profile.householdIds
        is SessionState.NoHousehold -> Actor(s.profile.uid, s.profile.name) to s.profile.householdIds
        else -> null
    }

    private fun run(mustFinish: Boolean = false, block: suspend () -> Unit) {
        if (_ui.value.busy) return
        _ui.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                if (mustFinish) withContext(NonCancellable) { block() } else block()
                _ui.update { it.copy(busy = false) }
            } catch (error: HouseholdException) {
                _ui.update { it.copy(busy = false, error = error.error.message()) }
            } catch (error: Exception) {
                AppLog.e(TAG, "Household action failed", error)
                _ui.update { it.copy(busy = false, error = R.string.error_generic) }
            }
        }
    }

    fun clearError() = _ui.update { it.copy(error = null) }

    fun create(name: String, onDone: () -> Unit = {}) = run {
        val (actor, _) = actorAndIds() ?: return@run
        val hid = c.households.create(name, actor)
        c.session.switchTo(hid)
        onDone()
    }

    fun join(code: String, onDone: () -> Unit = {}) = run {
        val (actor, ids) = actorAndIds() ?: return@run
        val hid = c.households.join(code, actor, ids)
        c.session.switchTo(hid)
        onDone()
    }

    fun scan(context: Context) {
        viewModelScope.launch {
            try {
                ExternalActivityGuard.markLaunching()
                val code = Qr.scan(context)
                if (code != null) _ui.update { it.copy(scannedCode = code) }
            } catch (error: CancellationException) {
                ensureActive()
                AppLog.i(TAG, "QR scan cancelled")
            } catch (error: Exception) {
                AppLog.w(TAG, "QR scan failed", error)
                _ui.update { it.copy(error = R.string.household_error_scan) }
            }
        }
    }

    fun consumeScanned() = _ui.update { it.copy(scannedCode = null) }

    fun refreshHouseholds() = c.session.refreshHouseholds()

    fun switchTo(hid: String) {
        viewModelScope.launch { c.session.switchTo(hid) }
    }

    private fun ready(): SessionState.Ready? = c.session.state.value as? SessionState.Ready

    fun regenerate() = run {
        val s = ready() ?: return@run
        c.households.regenerateCode(s.household, s.actor)
    }

    fun handOver(member: Member) = run {
        val s = ready() ?: return@run
        c.households.handOver(s.hid, member, s.actor)
    }

    fun remove(member: Member) = run {
        val s = ready() ?: return@run
        c.households.removeMember(s.hid, member, s.actor)
    }

    fun rename(name: String) = run {
        val s = ready() ?: return@run
        c.households.updateSettings(s.hid, name = name, actor = s.actor)
    }

    fun setBudget(amount: Double) = run {
        val s = ready() ?: return@run
        c.households.updateSettings(s.hid, monthlyBudget = amount, actor = s.actor)
    }

    fun setBinDays(days: Int) = run {
        val s = ready() ?: return@run
        c.households.updateSettings(s.hid, recycleBinDays = days, actor = s.actor)
    }

    fun setBillImageMonths(months: Int) = run {
        val s = ready() ?: return@run
        c.households.updateSettings(s.hid, billImageMonths = months, actor = s.actor)
    }

    fun leave() = run(mustFinish = true) {
        val s = ready() ?: return@run
        c.households.leave(s.household, s.actor)
        c.profiles.removeHousehold(s.profile.uid, s.hid)
        c.prefs.setLastHousehold(null)
    }

    fun deleteHousehold() = run(mustFinish = true) {
        val s = ready() ?: return@run
        if (!s.isOwner) return@run
        c.households.deleteEverything(s.household)
        c.profiles.removeHousehold(s.profile.uid, s.hid)
        c.prefs.setLastHousehold(null)
    }

    private companion object {
        const val TAG = "HouseholdVM"
    }
}
