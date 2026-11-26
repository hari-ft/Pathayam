package com.ftapps.pathayam.data.trackers

import android.content.Context
import com.ftapps.pathayam.data.Actor
import com.ftapps.pathayam.data.ActivityLog
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.commitInBackground
import com.ftapps.pathayam.data.model.Appliance
import com.ftapps.pathayam.data.model.Loan
import com.ftapps.pathayam.data.model.Refill
import com.ftapps.pathayam.work.ReminderWorker
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.SetOptions
import java.time.LocalDate

data class RefillForm(
    val name: String,
    val lastRefill: LocalDate,
    val gapDays: Int,
    val notes: String?,
)

data class ApplianceForm(
    val name: String,
    val purchaseDate: LocalDate?,
    val warrantyEnd: LocalDate?,
    val nextService: LocalDate?,
    val notes: String?,
)

data class LoanForm(
    val what: String,
    val withWhom: String,
    val lent: Boolean,
    val date: LocalDate,
    val returnBy: LocalDate? = null,
)

class TrackerActions(context: Context, private val hid: String, private val actor: Actor) {
    private val appContext = context.applicationContext

    fun saveRefill(id: String?, form: RefillForm) {
        val ref = id?.let { Fs.refills(hid).document(it) } ?: Fs.refills(hid).document()
        val name = form.name.trim()
        write(ref, mapOf(
            "name" to name,
            "lastRefill" to form.lastRefill.toString(),
            "gapDays" to form.gapDays.coerceIn(MIN_GAP, MAX_GAP),
            "notes" to form.notes.clean(),
        ), name, if (id == null) "add refill" else "update refill")
    }

    fun refilledToday(refill: Refill, today: LocalDate = LocalDate.now()) {
        write(Fs.refills(hid).document(refill.id), mapOf("lastRefill" to today.toString()), refill.name, "refilled today")
    }

    fun deleteRefill(refill: Refill) = delete(Fs.refills(hid).document(refill.id), refill.name, "delete refill")

    fun saveAppliance(id: String?, form: ApplianceForm) {
        val ref = id?.let { Fs.appliances(hid).document(it) } ?: Fs.appliances(hid).document()
        val name = form.name.trim()
        write(ref, mapOf(
            "name" to name,
            "purchaseDate" to form.purchaseDate?.toString(),
            "warrantyEnd" to form.warrantyEnd?.toString(),
            "nextService" to form.nextService?.toString(),
            "notes" to form.notes.clean(),
        ), name, if (id == null) "add appliance" else "update appliance")
    }

    fun deleteAppliance(appliance: Appliance) =
        delete(Fs.appliances(hid).document(appliance.id), appliance.name, "delete appliance")

    fun saveLoan(id: String?, form: LoanForm) {
        val ref = id?.let { Fs.loans(hid).document(it) } ?: Fs.loans(hid).document()
        val what = form.what.trim()
        val data = hashMapOf<String, Any?>(
            "what" to what,
            "withWhom" to form.withWhom.trim(),
            "lent" to form.lent,
            "date" to form.date.toString(),
            "returnBy" to form.returnBy?.toString(),
        )
        if (id == null) data["returned"] = false
        write(ref, data, what, if (id == null) "add loan" else "update loan")
    }

    fun setReturned(loan: Loan, returned: Boolean) {
        write(Fs.loans(hid).document(loan.id), mapOf("returned" to returned), loan.what, "loan returned flag")
    }

    fun deleteLoan(loan: Loan) = delete(Fs.loans(hid).document(loan.id), loan.what, "delete loan")

    private fun write(ref: DocumentReference, data: Map<String, Any?>, target: String, what: String) {
        val batch = Fs.db.batch()
        batch.set(ref, data, SetOptions.merge())
        ActivityLog.add(batch, hid, actor, ActivityLog.TRACKER_CHANGED, target)
        batch.commitInBackground(TAG, "$what ${ref.id}")
        ReminderWorker.runNow(appContext)
    }

    private fun delete(ref: DocumentReference, target: String, what: String) {
        val batch = Fs.db.batch()
        batch.delete(ref)
        ActivityLog.add(batch, hid, actor, ActivityLog.TRACKER_CHANGED, target)
        batch.commitInBackground(TAG, "$what ${ref.id}")
        ReminderWorker.runNow(appContext)
    }

    private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

    companion object {
        const val MIN_GAP = 1
        const val MAX_GAP = 3650
        private const val TAG = "TrackerActions"
    }
}
