package com.ftapps.pathayam.data.backup

import kotlinx.coroutines.flow.first
import com.ftapps.pathayam.domain.backup.BackupSchedule
import com.ftapps.pathayam.data.onedrive.MicrosoftAccountKind
import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.ftapps.pathayam.BuildInfo
import com.ftapps.pathayam.PathayamApp
import com.ftapps.pathayam.data.Actor
import com.ftapps.pathayam.data.ActivityLog
import com.ftapps.pathayam.data.AppPrefs
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.PurchaseService
import com.ftapps.pathayam.data.model.Household
import com.ftapps.pathayam.data.blobBytes
import com.ftapps.pathayam.data.commitOnline
import com.ftapps.pathayam.data.lng
import com.ftapps.pathayam.data.dbl
import com.ftapps.pathayam.data.onedrive.DriveFile
import com.ftapps.pathayam.data.onedrive.OneDriveClient
import com.ftapps.pathayam.data.onedrive.OneDriveReconnectRequired
import com.ftapps.pathayam.data.strOr
import com.ftapps.pathayam.data.toTimestamp
import com.ftapps.pathayam.domain.backup.BackupArchive
import com.ftapps.pathayam.domain.backup.BackupDoc
import com.ftapps.pathayam.domain.backup.BackupFormat
import com.ftapps.pathayam.domain.backup.BackupManifest
import com.ftapps.pathayam.domain.backup.BackupRetention
import com.ftapps.pathayam.log.AppLog
import com.google.firebase.Timestamp
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class OneDriveBackup(val file: DriveFile, val createdAt: Instant)

class BackupNotOwnerException : Exception("Only the owner can restore")

data class SafetyBackup(val fileName: String, val createdAt: Instant, val size: Long)

data class SafetyBackupResult(val fileName: String, val oneDriveFolder: String?)

class RestoreFailedException(
    val reason: Exception,
    val safety: SafetyBackupResult?,
    val dataChanged: Boolean,
) : Exception("Restore failed", reason)

class BackupService(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: AppPrefs = (appContext as PathayamApp).container.prefs
    private val oneDrive: OneDriveClient = sharedClient(appContext)

    suspend fun export(hid: String): BackupArchive = coroutineScope {
        val householdTask = async { Fs.household(hid).get(Source.SERVER).await() }
        val membersTask = async { Fs.members(hid).get(Source.SERVER).await() }
        val thumbsTask = async { Fs.thumbs(hid).get(Source.SERVER).await() }
        val collectionTasks = DATA_COLLECTIONS.map { name ->
            async { name to Fs.household(hid).collection(name).get(Source.SERVER).await().documents.map(::toBackupDoc) }
        }
        val householdDoc = householdTask.await()
        val memberNames = membersTask.await().documents.map { doc ->
            BackupDoc(doc.id, mapOf("displayName" to doc.strOr("displayName")))
        }
        val collections = LinkedHashMap<String, List<BackupDoc>>()
        collectionTasks.awaitAll().forEach { (name, docs) -> collections[name] = docs }
        collections[MEMBER_NAMES] = memberNames
        val thumbs = LinkedHashMap<String, ByteArray>()
        thumbsTask.await().documents.forEach { doc ->
            val bytes = doc.blobBytes("data")
            if (bytes != null && BackupValues.isSafeId(doc.id)) thumbs[doc.id] = bytes
        }
        val name = householdDoc.strOr("name")
        val household = linkedMapOf<String, Any?>(
            "name" to name,
            "monthlyBudget" to (householdDoc.dbl("monthlyBudget") ?: 0.0),
            "recycleBinDays" to (householdDoc.lng("recycleBinDays") ?: DEFAULT_BIN_DAYS),
            "billImageMonths" to (householdDoc.lng("billImageMonths") ?: Household.DEFAULT_BILL_MONTHS.toLong()),
        )
        val itemCount = collections["items"].orEmpty().count { it.fields["deletedAt"] == null }
        val manifest = BackupManifest(
            formatVersion = BackupFormat.FORMAT_VERSION,
            createdAt = Instant.now(),
            householdName = name,
            itemCount = itemCount,
            appVersion = BuildInfo.versionName(appContext),
        )
        AppLog.i(TAG, "Exported household with $itemCount items and ${thumbs.size} thumbnails")
        BackupArchive(manifest, household, collections, thumbs)
    }

    suspend fun toBytes(archive: BackupArchive): ByteArray = withContext(Dispatchers.Default) {
        val out = ByteArrayOutputStream()
        BackupFormat.write(archive, out)
        out.toByteArray()
    }

    fun fileName(archive: BackupArchive): String =
        BackupFormat.fileName(archive.manifest.householdName, archive.manifest.createdAt)

    suspend fun fromBytes(bytes: ByteArray): BackupArchive = withContext(Dispatchers.Default) {
        BackupFormat.read(ByteArrayInputStream(bytes))
    }

    suspend fun restore(hid: String, archive: BackupArchive, actor: Actor, onProgress: (Float) -> Unit = {}) {
        val householdDoc = Fs.household(hid).get(Source.SERVER).await()
        if (householdDoc.strOr("ownerId") != actor.uid) throw BackupNotOwnerException()
        onProgress(0f)
        var safety: SafetyBackupResult? = null
        val progress = RestoreProgress()
        try {
            safety = takeSafetyBackup(hid)
            onProgress(PROGRESS_AFTER_SAFETY)
            replaceData(hid, archive, actor, householdDoc, progress, onProgress)
        } catch (exception: Exception) {
            if (exception is CancellationException && exception !is TimeoutCancellationException) throw exception
            throw RestoreFailedException(exception, safety, progress.dataChanged)
        }
    }

    private class RestoreProgress {
        var dataChanged = false
    }

    private suspend fun replaceData(
        hid: String,
        archive: BackupArchive,
        actor: Actor,
        householdDoc: DocumentSnapshot,
        progress: RestoreProgress,
        onProgress: (Float) -> Unit,
    ) {
        val operations = ArrayList<WriteOp>()
        val existingBillPages = HashMap<String, Int>()
        val existing = coroutineScope {
            (DATA_COLLECTIONS + THUMBS).map { name ->
                async {
                    val docs = Fs.household(hid).collection(name).get(Source.SERVER).await().documents
                    if (name == PURCHASES) {
                        synchronized(existingBillPages) {
                            docs.forEach { existingBillPages[it.id] = (it.getLong("billPages") ?: 0L).toInt().coerceIn(0, PurchaseService.MAX_BILL_PAGES) }
                        }
                    }
                    name to docs.map { it.id }.toSet()
                }
            }.awaitAll().toMap()
        }
        for (name in DATA_COLLECTIONS) {
            val docs = archive.collections[name].orEmpty().filter { BackupValues.isSafeId(it.id) }
            val keep = HashSet<String>()
            for (doc in docs) {
                val data = BackupValues.toStore(doc.fields) { it.toTimestamp() }
                operations += WriteOp.Put(Fs.household(hid).collection(name).document(doc.id), data, BackupValues.estimateSize(doc.fields))
                keep += doc.id
            }
            val removed = existing[name].orEmpty().filter { it !in keep }
            if (name == ITEMS) {
                commentRefs(hid, removed).forEach { operations += WriteOp.Remove(it) }
            }
            removed.forEach { id ->
                operations += WriteOp.Remove(Fs.household(hid).collection(name).document(id))
            }
            if (name == PURCHASES) {
                removed.forEach { id ->
                    (0 until (existingBillPages[id] ?: 0)).forEach { page ->
                        operations += WriteOp.Remove(Fs.billImages(hid).document(PurchaseService.billImageId(id, page)))
                    }
                }
            }
        }
        val keptThumbs = HashSet<String>()
        for ((itemId, bytes) in archive.thumbs) {
            if (!BackupValues.isSafeId(itemId) || bytes.isEmpty() || bytes.size > MAX_THUMB_BYTES) continue
            operations += WriteOp.Put(
                Fs.thumbs(hid).document(itemId),
                mapOf("data" to Blob.fromBytes(bytes), "updated" to FieldValue.serverTimestamp()),
                bytes.size + 64,
            )
            keptThumbs += itemId
        }
        existing[THUMBS].orEmpty().filter { it !in keptThumbs }.forEach { id ->
            operations += WriteOp.Remove(Fs.thumbs(hid).document(id))
        }

        val ordered = operations.filterIsInstance<WriteOp.Put>() + operations.filterIsInstance<WriteOp.Remove>()
        val chunks = BackupValues.chunk(ordered, MAX_BATCH_OPS, MAX_BATCH_BYTES) { it.size }
        chunks.forEachIndexed { index, chunk ->
            val batch = Fs.db.batch()
            chunk.forEach { op ->
                when (op) {
                    is WriteOp.Put -> batch.set(op.ref, op.data)
                    is WriteOp.Remove -> batch.delete(op.ref)
                }
            }
            progress.dataChanged = true
            commitRestoreBatch(batch, index + 1, chunks.size + 1)
            onProgress(PROGRESS_AFTER_SAFETY + (1f - PROGRESS_AFTER_SAFETY) * (index + 1) / (chunks.size + 1))
        }

        val final = Fs.db.batch()
        final.update(Fs.household(hid), householdUpdate(archive.household, householdDoc))
        ActivityLog.add(final, hid, actor, ActivityLog.BACKUP_RESTORED, archive.manifest.householdName)
        progress.dataChanged = true
        commitRestoreBatch(final, chunks.size + 1, chunks.size + 1)
        onProgress(1f)
        AppLog.i(TAG, "Restored backup with ${ordered.size} writes in ${chunks.size + 1} batches")
    }

    private suspend fun commitRestoreBatch(batch: WriteBatch, number: Int, total: Int) {
        try {
            batch.commitOnline(BATCH_TIMEOUT_MS)
        } catch (exception: Exception) {
            if (exception is CancellationException && exception !is TimeoutCancellationException) throw exception
            AppLog.e(TAG, "Restore batch $number of $total failed: ${exception.javaClass.simpleName}")
            throw exception
        }
    }

    private suspend fun commentRefs(hid: String, itemIds: List<String>): List<DocumentReference> {
        val refs = ArrayList<DocumentReference>()
        for (group in itemIds.chunked(COMMENT_QUERIES_AT_ONCE)) {
            refs += coroutineScope {
                group.map { id ->
                    async { Fs.comments(hid, id).get(Source.SERVER).await().documents.map { it.reference } }
                }.awaitAll().flatten()
            }
        }
        return refs
    }

    suspend fun safetyBackups(hid: String): List<SafetyBackup> = withContext(Dispatchers.IO) {
        if (!BackupValues.isSafeId(hid)) return@withContext emptyList()
        safetyDir(hid).listFiles().orEmpty()
            .filter { it.isFile }
            .mapNotNull { file -> BackupFormat.timeFromFileName(file.name)?.let { SafetyBackup(file.name, it, file.length()) } }
            .sortedByDescending { it.createdAt }
    }

    suspend fun readSafetyBackup(hid: String, fileName: String): BackupArchive {
        val bytes = withContext(Dispatchers.IO) {
            if (!BackupValues.isSafeId(hid) || fileName.contains('\\') || fileName.contains('/') || BackupFormat.timeFromFileName(fileName) == null) {
                throw IOException("Not a safety backup name")
            }
            val file = File(safetyDir(hid), fileName)
            if (!file.isFile) throw IOException("Safety backup missing")
            file.readBytes()
        }
        return fromBytes(bytes)
    }

    private fun safetyDir(hid: String): File = File(File(appContext.filesDir, SAFETY_DIR), hid)

    suspend fun takeSafetyBackup(hid: String): SafetyBackupResult {
        require(BackupValues.isSafeId(hid))
        val archive = export(hid)
        val bytes = toBytes(archive)
        val name = fileName(archive)
        val safetyKeep = prefs.safetyKeep.first()
        val file = withContext(Dispatchers.IO) {
            val dir = safetyDir(hid).apply { mkdirs() }
            val target = File(dir, name)
            target.writeBytes(bytes)
            val names = dir.list()?.toList().orEmpty()
            BackupRetention.namesToDelete(names, keep = safetyKeep).forEach { File(dir, it).delete() }
            target
        }
        AppLog.i(TAG, "Saved safety backup of ${bytes.size} bytes")
        var uploaded = false
        try {
            if (oneDrive.isConnected()) {
                val folder = safetyFolder(hid)
                oneDrive.upload(folder, name, bytes)
                uploaded = true
                val files = oneDrive.list(folder)
                val stale = BackupRetention.namesToDelete(files.map { it.name }, keep = safetyKeep).toSet()
                files.filter { it.name in stale }.forEach { oneDrive.delete(it.id) }
            }
        } catch (exception: Exception) {
            if (exception is CancellationException && exception !is TimeoutCancellationException) throw exception
            AppLog.w(TAG, "Safety backup upload skipped: ${exception.javaClass.simpleName}")
        }
        return SafetyBackupResult(file.name, safetyFolder(hid).takeIf { uploaded })
    }

    suspend fun isOneDriveConnected(): Boolean = oneDrive.isConnected()

    suspend fun connectOneDrive(activity: Activity, kind: MicrosoftAccountKind = MicrosoftAccountKind.ANY) {
        oneDrive.connect(activity, kind)
        prefs.setOneDriveNeedsReconnect(false)
    }

    suspend fun disconnectOneDrive() {
        oneDrive.disconnect()
        prefs.setOneDriveNeedsReconnect(false)
    }

    suspend fun backupToOneDrive(hid: String): DriveFile = oneDriveCall {
        val archive = export(hid)
        val bytes = toBytes(archive)
        val folder = folder(hid)
        val uploaded = oneDrive.upload(folder, fileName(archive), bytes)
        try {
            val files = oneDrive.list(folder)
            val stale = BackupSchedule.namesOlderThan(files.map { it.name }, Instant.now(), prefs.backupKeepDays.first()).toSet()
            files.filter { it.name in stale }.forEach { oneDrive.delete(it.id) }
        } catch (exception: OneDriveReconnectRequired) {
            throw exception
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            AppLog.w(TAG, "Old backup clean-up failed: ${exception.javaClass.simpleName}")
        }
        prefs.setLastBackup(hid, System.currentTimeMillis())
        prefs.setOneDriveNeedsReconnect(false)
        uploaded
    }

    suspend fun listOneDrive(hid: String): List<OneDriveBackup> = oneDriveCall {
        oneDrive.list(folder(hid))
            .mapNotNull { file -> BackupFormat.timeFromFileName(file.name)?.let { OneDriveBackup(file, it) } }
            .sortedByDescending { it.createdAt }
    }

    suspend fun downloadOneDrive(fileId: String): BackupArchive {
        val bytes = oneDriveCall { oneDrive.download(fileId) }
        return fromBytes(bytes)
    }

    suspend fun lastBackup(hid: String): Instant? = prefs.lastBackup(hid)?.let(Instant::ofEpochMilli)

    suspend fun writeTo(uri: Uri, archive: BackupArchive) {
        val bytes = toBytes(archive)
        withContext(Dispatchers.IO) {
            val stream = appContext.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output stream")
            stream.use { it.write(bytes) }
        }
    }

    suspend fun readFrom(uri: Uri): BackupArchive {
        val bytes = withContext(Dispatchers.IO) {
            val stream = appContext.contentResolver.openInputStream(uri) ?: throw IOException("No input stream")
            stream.use { it.readBytes() }
        }
        return fromBytes(bytes)
    }

    suspend fun shareableFile(archive: BackupArchive): Uri {
        val bytes = toBytes(archive)
        val file = withContext(Dispatchers.IO) {
            val dir = File(appContext.cacheDir, EXPORT_DIR).apply { mkdirs() }
            dir.listFiles()?.filter { BackupFormat.timeFromFileName(it.name) != null }?.forEach { it.delete() }
            File(dir, fileName(archive)).apply { writeBytes(bytes) }
        }
        return FileProvider.getUriForFile(appContext, "${appContext.packageName}.files", file)
    }

    private suspend fun <T> oneDriveCall(block: suspend () -> T): T =
        try {
            block()
        } catch (exception: OneDriveReconnectRequired) {
            prefs.setOneDriveNeedsReconnect(true)
            throw exception
        }

    private fun householdUpdate(fields: Map<String, Any?>, current: DocumentSnapshot): Map<String, Any> {
        val name = (fields["name"] as? String)?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() } ?: current.strOr("name")
        val budget = ((fields["monthlyBudget"] as? Number)?.toDouble() ?: current.dbl("monthlyBudget") ?: 0.0)
            .takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val binDays = ((fields["recycleBinDays"] as? Number)?.toLong() ?: current.lng("recycleBinDays") ?: DEFAULT_BIN_DAYS)
            .coerceIn(1L, 365L)
        val billMonths = ((fields["billImageMonths"] as? Number)?.toLong() ?: current.lng("billImageMonths") ?: Household.DEFAULT_BILL_MONTHS.toLong())
            .coerceIn(0L, MAX_BILL_MONTHS)
        return mapOf(
            "name" to name,
            "monthlyBudget" to budget,
            "recycleBinDays" to binDays,
            "billImageMonths" to billMonths,
            "updated" to FieldValue.serverTimestamp(),
        )
    }

    private fun toBackupDoc(doc: DocumentSnapshot): BackupDoc {
        val raw = doc.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE).orEmpty()
        return BackupDoc(doc.id, BackupValues.fromStore(raw, ::platformValue))
    }

    private fun platformValue(value: Any): Any? = when (value) {
        is Timestamp -> value.toInstant()
        else -> BackupValues.Skip
    }

    private sealed interface WriteOp {
        val size: Int

        class Put(val ref: DocumentReference, val data: Map<String, Any?>, override val size: Int) : WriteOp
        class Remove(val ref: DocumentReference) : WriteOp {
            override val size: Int get() = 64
        }
    }

    companion object {
        private const val TAG = "Backup"
        private const val MEMBER_NAMES = "memberNames"
        private const val THUMBS = "thumbs"
        private const val ITEMS = "items"
        private const val PURCHASES = "purchases"
        private const val COMMENT_QUERIES_AT_ONCE = 20
        private const val SAFETY_DIR = "safety"
        private const val EXPORT_DIR = "exports"
        private const val MAX_BATCH_OPS = 400
        private const val MAX_BATCH_BYTES = 4_000_000
        private const val BATCH_TIMEOUT_MS = 60_000L
        private const val MAX_THUMB_BYTES = 40_000
        private const val MAX_NAME = 60
        private const val DEFAULT_BIN_DAYS = 30L
        private const val MAX_BILL_MONTHS = 120L
        private const val PROGRESS_AFTER_SAFETY = 0.2f

        val DATA_COLLECTIONS = listOf(
            "categories", "shops", "items", "templates", "dishes", "purchases",
            "prices", "billMatches", "refills", "appliances", "loans",
        )

        fun folder(hid: String): String = "Pathayam-$hid"

        fun safetyFolder(hid: String): String = "${folder(hid)}/safety"

        @Volatile
        private var client: OneDriveClient? = null

        private fun sharedClient(context: Context): OneDriveClient =
            client ?: synchronized(this) { client ?: OneDriveClient(context).also { client = it } }
    }
}
