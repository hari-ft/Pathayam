package com.ftapps.pathayam.data

import com.ftapps.pathayam.domain.bill.MatchSource
import com.ftapps.pathayam.log.AppLog
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

object DraftCodec {
    private const val FORMAT = 1

    fun encode(draft: BillDraft): String = JSONObject().apply {
        put("format", FORMAT)
        put("hid", draft.hid)
        put("source", draft.source)
        putOrNull("shopId", draft.shopId)
        put("shopName", draft.shopName)
        putOrNull("printedShopName", draft.printedShopName)
        put("date", draft.date.toString())
        putOrNull("total", draft.total)
        put("lines", JSONArray().apply { draft.lines.forEach { put(encodeLine(it)) } })
        put("imagePaths", JSONArray().apply { draft.imagePaths.forEach { put(it) } })
    }.toString()

    fun decode(text: String): BillDraft? = try {
        val json = JSONObject(text)
        if (json.optInt("format") != FORMAT) {
            null
        } else {
            val lines = json.getJSONArray("lines")
            BillDraft(
                hid = json.getString("hid"),
                source = json.getString("source"),
                shopId = json.stringOrNull("shopId"),
                shopName = json.getString("shopName"),
                printedShopName = json.stringOrNull("printedShopName"),
                date = LocalDate.parse(json.getString("date")),
                total = json.doubleOrNull("total"),
                lines = (0 until lines.length()).map { decodeLine(lines.getJSONObject(it)) },
                imagePaths = json.optJSONArray("imagePaths")?.let { paths -> (0 until paths.length()).map { paths.getString(it) } }.orEmpty(),
            )
        }
    } catch (error: JSONException) {
        null
    } catch (error: RuntimeException) {
        null
    }

    private fun encodeLine(line: DraftLine): JSONObject = JSONObject().apply {
        put("key", line.key)
        put("text", line.text)
        putOrNull("itemId", line.itemId)
        putOrNull("suggestedItemId", line.suggestedItemId)
        put("confidence", line.confidence)
        put("source", line.source.name)
        put("quantity", line.quantity)
        put("unit", line.unit)
        put("price", line.price)
        putOrNull("mrp", line.mrp)
        putOrNull("newName", line.newName)
        put("newCategoryId", line.newCategoryId)
        put("skip", line.skip)
        put("unitFromBill", line.unitFromBill)
    }

    private fun decodeLine(json: JSONObject): DraftLine = DraftLine(
        key = json.getLong("key"),
        text = json.getString("text"),
        itemId = json.stringOrNull("itemId"),
        suggestedItemId = json.stringOrNull("suggestedItemId"),
        confidence = json.getDouble("confidence"),
        source = MatchSource.entries.firstOrNull { it.name == json.optString("source") } ?: MatchSource.NONE,
        quantity = json.getDouble("quantity"),
        unit = json.getString("unit"),
        price = json.getDouble("price"),
        mrp = json.doubleOrNull("mrp"),
        newName = json.stringOrNull("newName"),
        newCategoryId = json.getString("newCategoryId"),
        skip = json.optBoolean("skip"),
        unitFromBill = json.optBoolean("unitFromBill"),
    )

    private fun JSONObject.putOrNull(name: String, value: Any?) {
        put(name, value ?: JSONObject.NULL)
    }

    private fun JSONObject.stringOrNull(name: String): String? = if (isNull(name)) null else getString(name)

    private fun JSONObject.doubleOrNull(name: String): Double? = if (isNull(name)) null else getDouble(name)
}

class BillDraftStore(private val file: File, val imageDir: File, private val scope: CoroutineScope) {
    private val state = MutableStateFlow<BillDraft?>(null)
    private val fileLock = Mutex()

    @Volatile
    private var changedInThisProcess = false

    val draft: StateFlow<BillDraft?> = state

    fun set(draft: BillDraft) {
        changedInThisProcess = true
        val dropped = state.value?.imagePaths.orEmpty() - draft.imagePaths.toSet()
        state.value = draft
        persist(dropped)
    }

    fun update(transform: (BillDraft) -> BillDraft) {
        val current = state.value ?: return
        changedInThisProcess = true
        state.value = transform(current)
        persist()
    }

    fun clear() {
        changedInThisProcess = true
        val dropped = state.value?.imagePaths.orEmpty()
        state.value = null
        persist(dropped)
    }

    fun newImageFile(): File {
        imageDir.mkdirs()
        return File(imageDir, "bill_${System.currentTimeMillis()}_${(0..Int.MAX_VALUE).random()}.webp")
    }

    suspend fun restore(hid: String): BillDraft? {
        if (!changedInThisProcess) {
            val loaded = fileLock.withLock {
                withContext(Dispatchers.IO) { if (file.exists()) readQuietly()?.let(DraftCodec::decode) else null }
            }
            if (loaded != null && !changedInThisProcess) {
                changedInThisProcess = true
                state.value = loaded
            }
        }
        return state.value?.takeIf { it.hid == hid }
    }

    private fun readQuietly(): String? = try {
        file.readText()
    } catch (error: IOException) {
        AppLog.w(TAG, "Saved bill draft could not be read", error)
        null
    }

    private fun persist(dropped: List<String> = emptyList()) {
        scope.launch(Dispatchers.IO) {
            fileLock.withLock {
                val latest = state.value
                deleteUnusedImages(latest, dropped)
                try {
                    if (latest == null) {
                        file.delete()
                    } else {
                        val temp = File(file.parentFile, file.name + ".tmp")
                        temp.writeText(DraftCodec.encode(latest))
                        if (!temp.renameTo(file)) {
                            file.delete()
                            temp.renameTo(file)
                        }
                    }
                } catch (error: IOException) {
                    AppLog.w(TAG, "Bill draft could not be kept", error)
                }
            }
        }
    }

    private fun deleteUnusedImages(latest: BillDraft?, dropped: List<String>) {
        val keep = latest?.imagePaths.orEmpty().toSet()
        dropped.filter { it !in keep }.forEach { File(it).delete() }
        val staleBefore = System.currentTimeMillis() - STALE_IMAGE_MS
        imageDir.listFiles()?.filter { it.absolutePath !in keep && it.lastModified() < staleBefore }?.forEach { it.delete() }
    }

    private companion object {
        const val TAG = "BillDraft"
        const val STALE_IMAGE_MS = 10 * 60 * 1000L
    }
}
