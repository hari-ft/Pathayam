package com.ftapps.pathayam.data

import android.content.Context
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.model.Category
import com.ftapps.pathayam.data.model.Household
import com.ftapps.pathayam.data.model.Member
import com.ftapps.pathayam.domain.text.InviteCode
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

enum class HouseholdError { CODE_NOT_FOUND, BAD_CODE, ALREADY_MEMBER, NOT_ALLOWED, OFFLINE, UNKNOWN }

class HouseholdException(val error: HouseholdError, cause: Throwable? = null) : Exception(error.name, cause)

class HouseholdRepository(private val appContext: Context) {

    fun household(hid: String): Flow<Household?> =
        Fs.household(hid).snapshotsFlow().map { if (it.exists()) Household.from(it) else null }

    fun members(hid: String): Flow<List<Member>> =
        Fs.members(hid).snapshotsFlow().map { snap ->
            snap.documents.map(Member::from).sortedBy { it.joinedAt }
        }

    suspend fun fetchHousehold(hid: String): Household? = runCatching {
        val doc = Fs.household(hid).get().await()
        if (doc.exists()) Household.from(doc) else null
    }.getOrNull()

    suspend fun fetchMembers(hid: String): List<Member> =
        Fs.members(hid).get().await().documents.map(Member::from).sortedBy { it.joinedAt }

    suspend fun create(name: String, actor: Actor): String {
        repeat(3) { attempt ->
            val code = InviteCode.generate()
            val ref = Fs.households().document()
            val batch = Fs.db.batch()
            batch.set(
                ref,
                mapOf(
                    "name" to name.trim(),
                    "ownerId" to actor.uid,
                    "inviteCode" to code,
                    "monthlyBudget" to 0.0,
                    "recycleBinDays" to Household.DEFAULT_BIN_DAYS,
                    "created" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(
                Fs.members(ref.id).document(actor.uid),
                mapOf("displayName" to actor.name, "joinedAt" to FieldValue.serverTimestamp(), "inviteCode" to code),
            )
            batch.set(Fs.invite(code), mapOf("householdId" to ref.id))
            batch.update(Fs.user(actor.uid), mapOf("householdIds" to FieldValue.arrayUnion(ref.id), "joinHid" to ref.id))
            try {
                val confirmed = batch.commitOnline()
                seedCategories(ref.id)
                AppLog.i(TAG, if (confirmed) "Household created" else "Household created, waiting to sync")
                return ref.id
            } catch (error: FirebaseFirestoreException) {
                AppLog.w(TAG, "Create household attempt ${attempt + 1} failed: ${error.code}")
                if (!error.isPermissionDenied()) throw HouseholdException(HouseholdError.UNKNOWN, error)
            }
        }
        throw HouseholdException(HouseholdError.UNKNOWN)
    }

    suspend fun join(codeInput: String, actor: Actor, currentIds: List<String>): String {
        val code = InviteCode.normalize(codeInput) ?: throw HouseholdException(HouseholdError.BAD_CODE)
        val invite = try {
            withTimeout(TIMEOUT) { Fs.invite(code).get().await() }
        } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
            throw HouseholdException(HouseholdError.OFFLINE, error)
        } catch (error: FirebaseFirestoreException) {
            throw HouseholdException(HouseholdError.UNKNOWN, error)
        }
        val hid = invite.str("householdId") ?: throw HouseholdException(HouseholdError.CODE_NOT_FOUND)
        if (isMember(hid, actor.uid)) {
            if (hid !in currentIds) repairProfileMembership(hid, actor)
            AppLog.i(TAG, "Already a member, switching to the household")
            return hid
        }
        if (hid in currentIds) AppLog.w(TAG, "Profile lists the household but membership is missing, joining again")
        val batch = Fs.db.batch()
        batch.set(
            Fs.members(hid).document(actor.uid),
            mapOf("displayName" to actor.name, "joinedAt" to FieldValue.serverTimestamp(), "inviteCode" to code),
        )
        batch.update(Fs.user(actor.uid), mapOf("householdIds" to FieldValue.arrayUnion(hid), "joinHid" to hid))
        try {
            batch.commitOnline()
        } catch (error: FirebaseFirestoreException) {
            throw HouseholdException(if (error.isPermissionDenied()) HouseholdError.CODE_NOT_FOUND else HouseholdError.UNKNOWN, error)
        }
        val activity = Fs.db.batch()
        ActivityLog.add(activity, hid, actor, ActivityLog.MEMBER_JOINED, actor.name)
        activity.commitInBackground(TAG, "join activity")
        AppLog.i(TAG, "Joined household")
        return hid
    }

    private suspend fun repairProfileMembership(hid: String, actor: Actor) {
        val batch = Fs.db.batch()
        batch.update(Fs.user(actor.uid), mapOf("householdIds" to FieldValue.arrayUnion(hid), "joinHid" to hid))
        try {
            batch.commitOnline()
        } catch (error: FirebaseFirestoreException) {
            throw HouseholdException(HouseholdError.UNKNOWN, error)
        }
        AppLog.i(TAG, "Profile membership repaired")
    }

    private suspend fun inviteExists(code: String): Boolean = try {
        withTimeoutOrNull(INVITE_CHECK_TIMEOUT) { Fs.invite(code).get(Source.SERVER).await() }?.exists() ?: true
    } catch (error: FirebaseFirestoreException) {
        true
    }

    suspend fun regenerateCode(household: Household, actor: Actor): String {
        val oldInviteExists = household.inviteCode.isNotBlank() && inviteExists(household.inviteCode)
        repeat(3) {
            val code = InviteCode.generate()
            val batch = Fs.db.batch()
            if (oldInviteExists) batch.delete(Fs.invite(household.inviteCode))
            batch.set(Fs.invite(code), mapOf("householdId" to household.id))
            batch.update(Fs.household(household.id), mapOf("inviteCode" to code, "updated" to FieldValue.serverTimestamp()))
            ActivityLog.add(batch, household.id, actor, ActivityLog.CODE_REGENERATED, "")
            try {
                batch.commitOnline()
                AppLog.i(TAG, "Invite code regenerated")
                return code
            } catch (error: FirebaseFirestoreException) {
                if (!error.isPermissionDenied()) throw HouseholdException(HouseholdError.UNKNOWN, error)
            }
        }
        throw HouseholdException(HouseholdError.UNKNOWN)
    }

    private suspend fun isMember(hid: String, uid: String): Boolean = try {
        withTimeout(TIMEOUT) { Fs.members(hid).document(uid).get(Source.SERVER).await() }.exists()
    } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
        throw HouseholdException(HouseholdError.OFFLINE, error)
    } catch (error: FirebaseFirestoreException) {
        when {
            error.isPermissionDenied() -> false
            error.code == FirebaseFirestoreException.Code.UNAVAILABLE -> throw HouseholdException(HouseholdError.OFFLINE, error)
            else -> throw HouseholdException(HouseholdError.UNKNOWN, error)
        }
    }

    suspend fun handOver(hid: String, newOwner: Member, actor: Actor) {
        val batch = Fs.db.batch()
        batch.update(Fs.household(hid), mapOf("ownerId" to newOwner.uid, "updated" to FieldValue.serverTimestamp()))
        ActivityLog.add(batch, hid, actor, ActivityLog.OWNER_CHANGED, newOwner.displayName)
        runOnline { batch.commitOnline() }
        AppLog.i(TAG, "Ownership handed over")
    }

    suspend fun removeMember(hid: String, member: Member, actor: Actor) {
        val batch = Fs.db.batch()
        batch.delete(Fs.members(hid).document(member.uid))
        ActivityLog.add(batch, hid, actor, ActivityLog.MEMBER_REMOVED, member.displayName)
        runOnline { batch.commitOnline() }
        AppLog.i(TAG, "Member removed")
    }

    suspend fun updateSettings(
        hid: String,
        name: String? = null,
        monthlyBudget: Double? = null,
        recycleBinDays: Int? = null,
        billImageMonths: Int? = null,
        actor: Actor,
    ) {
        val data = hashMapOf<String, Any>("updated" to FieldValue.serverTimestamp())
        name?.let { data["name"] = it.trim() }
        monthlyBudget?.let { data["monthlyBudget"] = it }
        recycleBinDays?.let { data["recycleBinDays"] = it }
        billImageMonths?.let { data["billImageMonths"] = it }
        val batch = Fs.db.batch()
        batch.update(Fs.household(hid), data)
        ActivityLog.add(batch, hid, actor, ActivityLog.SETTINGS_CHANGED, data.keys.filter { it != "updated" }.joinToString())
        batch.commitInBackground(TAG, "household settings")
    }

    suspend fun leave(household: Household, actor: Actor) {
        val members = fetchMembers(household.id)
        val others = members.filter { it.uid != actor.uid }
        if (others.isEmpty()) {
            deleteEverything(household)
            return
        }
        val batch = Fs.db.batch()
        if (household.ownerId == actor.uid) {
            val heir = others.minByOrNull { it.joinedAt ?: java.time.Instant.MAX } ?: others.first()
            batch.update(Fs.household(household.id), mapOf("ownerId" to heir.uid, "updated" to FieldValue.serverTimestamp()))
            ActivityLog.add(batch, household.id, actor, ActivityLog.OWNER_CHANGED, heir.displayName)
        }
        ActivityLog.add(batch, household.id, actor, ActivityLog.MEMBER_LEFT, actor.name)
        batch.delete(Fs.members(household.id).document(actor.uid))
        runOnline { batch.commitConfirmed() }
        AppLog.i(TAG, "Left household")
    }

    suspend fun deleteEverything(household: Household) {
        val hid = household.id
        runOnline {
            val items = serverRead { Fs.items(hid).get(Source.SERVER).await().documents }
            for (item in items) {
                deleteCollection(Fs.history(hid, item.id))
                deleteCollection(Fs.comments(hid, item.id))
            }
            for (name in Fs.householdDataCollections) {
                deleteCollection(Fs.household(hid).collection(name))
            }
            val others = serverRead { Fs.members(hid).get(Source.SERVER).await().documents }.filter { it.id != household.ownerId }
            if (others.isNotEmpty()) {
                val batch = Fs.db.batch()
                others.forEach { batch.delete(it.reference) }
                batch.commitConfirmed()
            }
            val final = Fs.db.batch()
            final.delete(Fs.invite(household.inviteCode))
            final.delete(Fs.household(hid))
            final.delete(Fs.members(hid).document(household.ownerId))
            final.commitConfirmed()
        }
        AppLog.i(TAG, "Household and its data deleted")
    }

    private suspend fun deleteCollection(collection: CollectionReference) {
        while (true) {
            val docs = serverRead { collection.limit(400).get(Source.SERVER).await().documents }
            if (docs.isEmpty()) return
            val batch = Fs.db.batch()
            docs.forEach { batch.delete(it.reference) }
            batch.commitConfirmed(60_000)
            if (docs.size < 400) return
        }
    }

    private suspend fun seedCategories(hid: String) {
        val names = appContext.resources.getStringArray(R.array.starter_categories)
        val batch = Fs.db.batch()
        names.forEachIndexed { index, entry ->
            val parts = entry.split("|")
            val id = parts[0]
            val name = parts.getOrElse(1) { id }
            val subs = parts.drop(2).filter { it.isNotBlank() }.mapIndexed { subIndex, subName ->
                mapOf("id" to "${id}_$subIndex", "name" to subName)
            }
            batch.set(
                Fs.categories(hid).document(id),
                mapOf("name" to name, "sortOrder" to index, "subcategories" to subs),
            )
        }
        if (names.none { it.startsWith("${Category.OTHER_ID}|") }) {
            batch.set(
                Fs.categories(hid).document(Category.OTHER_ID),
                mapOf("name" to appContext.getString(R.string.category_other), "sortOrder" to names.size, "subcategories" to emptyList<Any>()),
            )
        }
        batch.commitInBackground(TAG, "seed categories")
    }

    private suspend fun com.google.firebase.firestore.WriteBatch.commitConfirmed(timeoutMs: Long = 20_000) {
        if (!commitOnline(timeoutMs)) throw HouseholdException(HouseholdError.OFFLINE)
    }

    private suspend fun <T> serverRead(block: suspend () -> T): T = try {
        withTimeout(TIMEOUT) { block() }
    } catch (error: kotlinx.coroutines.TimeoutCancellationException) {
        throw HouseholdException(HouseholdError.OFFLINE, error)
    }

    private suspend fun <T> runOnline(block: suspend () -> T): T = try {
        block()
    } catch (error: FirebaseFirestoreException) {
        val kind = when {
            error.isPermissionDenied() -> HouseholdError.NOT_ALLOWED
            error.code == FirebaseFirestoreException.Code.UNAVAILABLE -> HouseholdError.OFFLINE
            else -> HouseholdError.UNKNOWN
        }
        throw HouseholdException(kind, error)
    }

    private companion object {
        const val TAG = "Household"
        const val TIMEOUT = 20_000L
        const val INVITE_CHECK_TIMEOUT = 5_000L
    }
}
