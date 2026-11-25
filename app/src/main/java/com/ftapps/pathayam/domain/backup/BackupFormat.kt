package com.ftapps.pathayam.domain.backup

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object BackupFormat {
    const val FORMAT_VERSION = 1

    private const val MANIFEST_ENTRY = "manifest.json"
    private const val DATA_ENTRY = "data.json"
    private const val THUMB_PREFIX = "thumbs/"
    private const val THUMB_SUFFIX = ".webp"
    private const val TIMESTAMP_TAG = "\$ts"
    private const val DOUBLE_TAG = "\$d"
    private const val MAP_TAG = "\$m"
    private const val FILE_PREFIX = "pathayam-"
    private const val FILE_SUFFIX = ".zip"
    private const val FALLBACK_SLUG = "household"
    private const val MAX_SLUG_LENGTH = 30

    private val fileTimeFormat: DateTimeFormatter = DateTimeFormatter
        .ofPattern("uuuuMMdd-HHmmss", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)
    private val fileNamePattern = Regex("^pathayam-([a-z0-9-]+)-(\\d{8}-\\d{6})\\.zip$")

    fun write(archive: BackupArchive, out: OutputStream) {
        val zip = ZipOutputStream(out)
        zip.putNextEntry(ZipEntry(MANIFEST_ENTRY))
        zip.write(manifestToJson(archive.manifest).toString().toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        zip.putNextEntry(ZipEntry(DATA_ENTRY))
        zip.write(dataToJson(archive).toString().toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        for ((itemId, bytes) in archive.thumbs) {
            require(itemId.isNotEmpty() && !itemId.contains('/')) { "Bad thumbnail id: $itemId" }
            zip.putNextEntry(ZipEntry(THUMB_PREFIX + itemId + THUMB_SUFFIX))
            zip.write(bytes)
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
    }

    fun read(input: InputStream): BackupArchive {
        var manifest: BackupManifest? = null
        var dataText: String? = null
        val thumbs = LinkedHashMap<String, ByteArray>()
        guarded {
            val zip = ZipInputStream(input)
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                val name = entry.name
                when {
                    name == MANIFEST_ENTRY -> manifest = parseManifest(zip.readBytes().toString(Charsets.UTF_8))
                    name == DATA_ENTRY -> dataText = zip.readBytes().toString(Charsets.UTF_8)
                    name.startsWith(THUMB_PREFIX) && name.endsWith(THUMB_SUFFIX) -> {
                        val id = name.substring(THUMB_PREFIX.length, name.length - THUMB_SUFFIX.length)
                        if (id.isNotEmpty() && !id.contains('/')) thumbs[id] = zip.readBytes()
                    }
                }
                zip.closeEntry()
            }
        }
        val foundManifest = manifest ?: throw BackupFormatException(BackupProblem.NOT_A_BACKUP)
        val data = dataText ?: throw BackupFormatException(BackupProblem.CORRUPT)
        return guarded { parseData(foundManifest, data, thumbs) }
    }

    fun readManifest(input: InputStream): BackupManifest {
        return guarded {
            val zip = ZipInputStream(input)
            var found: BackupManifest? = null
            while (found == null) {
                val entry = zip.nextEntry ?: break
                if (entry.name == MANIFEST_ENTRY) {
                    found = parseManifest(zip.readBytes().toString(Charsets.UTF_8))
                }
                zip.closeEntry()
            }
            found
        } ?: throw BackupFormatException(BackupProblem.NOT_A_BACKUP)
    }

    fun fileName(householdName: String, createdAt: Instant): String {
        val time = LocalDateTime.ofInstant(createdAt, ZoneOffset.UTC).format(fileTimeFormat)
        return FILE_PREFIX + slug(householdName) + "-" + time + FILE_SUFFIX
    }

    fun timeFromFileName(name: String): Instant? {
        val match = fileNamePattern.matchEntire(name) ?: return null
        return try {
            LocalDateTime.parse(match.groupValues[2], fileTimeFormat).toInstant(ZoneOffset.UTC)
        } catch (e: DateTimeParseException) {
            null
        }
    }

    private fun slug(name: String): String {
        val mapped = buildString {
            for (c in name.lowercase(Locale.ROOT)) {
                append(if (c in 'a'..'z' || c in '0'..'9') c else '-')
            }
        }
        val collapsed = mapped.replace(Regex("-+"), "-").trim('-')
        val cut = collapsed.take(MAX_SLUG_LENGTH).trim('-')
        return cut.ifEmpty { FALLBACK_SLUG }
    }

    private inline fun <T> guarded(block: () -> T): T {
        try {
            return block()
        } catch (e: BackupFormatException) {
            throw e
        } catch (e: IOException) {
            throw BackupFormatException(BackupProblem.CORRUPT)
        } catch (e: JSONException) {
            throw BackupFormatException(BackupProblem.CORRUPT)
        } catch (e: IllegalArgumentException) {
            throw BackupFormatException(BackupProblem.CORRUPT)
        } catch (e: ClassCastException) {
            throw BackupFormatException(BackupProblem.CORRUPT)
        } catch (e: ArithmeticException) {
            throw BackupFormatException(BackupProblem.CORRUPT)
        } catch (e: java.time.DateTimeException) {
            throw BackupFormatException(BackupProblem.CORRUPT)
        }
    }

    private fun manifestToJson(manifest: BackupManifest): JSONObject = JSONObject()
        .put("formatVersion", manifest.formatVersion)
        .put("createdAt", manifest.createdAt.toEpochMilli())
        .put("householdName", manifest.householdName)
        .put("itemCount", manifest.itemCount)
        .put("appVersion", manifest.appVersion)

    private fun parseManifest(text: String): BackupManifest {
        val json = guarded { JSONObject(text) }
        val version = guarded { json.getInt("formatVersion") }
        if (version > FORMAT_VERSION) throw BackupFormatException(BackupProblem.NEWER_VERSION)
        if (version < 1) throw BackupFormatException(BackupProblem.CORRUPT)
        return guarded {
            BackupManifest(
                formatVersion = version,
                createdAt = Instant.ofEpochMilli(json.getLong("createdAt")),
                householdName = json.getString("householdName"),
                itemCount = json.getInt("itemCount"),
                appVersion = json.getString("appVersion"),
            )
        }
    }

    private fun dataToJson(archive: BackupArchive): JSONObject {
        val collections = JSONObject()
        for ((name, docs) in archive.collections) {
            val array = JSONArray()
            for (doc in docs) {
                array.put(JSONObject().put("id", doc.id).put("fields", encodeMap(doc.fields)))
            }
            collections.put(name, array)
        }
        return JSONObject()
            .put("household", encodeMap(archive.household))
            .put("collections", collections)
    }

    private fun parseData(
        manifest: BackupManifest,
        text: String,
        thumbs: Map<String, ByteArray>,
    ): BackupArchive {
        val json = JSONObject(text)
        val household = decodeFieldMap(json.getJSONObject("household"))
        val collectionsJson = json.getJSONObject("collections")
        val collections = LinkedHashMap<String, List<BackupDoc>>()
        for (name in collectionsJson.keys()) {
            val array = collectionsJson.getJSONArray(name)
            val docs = ArrayList<BackupDoc>(array.length())
            for (i in 0 until array.length()) {
                val docJson = array.getJSONObject(i)
                docs.add(BackupDoc(docJson.getString("id"), decodeFieldMap(docJson.getJSONObject("fields"))))
            }
            collections[name] = docs
        }
        return BackupArchive(manifest, household, collections, thumbs)
    }

    private fun encodeMap(map: Map<String, Any?>): JSONObject {
        val json = JSONObject()
        for ((key, value) in map) json.put(key, encodeValue(value))
        return json
    }

    private fun encodeValue(value: Any?): Any = when (value) {
        null -> JSONObject.NULL
        is Boolean -> value
        is Int -> value.toLong()
        is Long -> value
        is Double -> JSONObject().put(DOUBLE_TAG, if (value.isFinite()) value else value.toString())
        is String -> value
        is Instant -> JSONObject().put(TIMESTAMP_TAG, value.toEpochMilli())
        is List<*> -> JSONArray().also { array -> value.forEach { array.put(encodeValue(it)) } }
        is Map<*, *> -> {
            val inner = JSONObject()
            var needsWrap = false
            for ((key, item) in value) {
                require(key is String) { "Map keys must be strings" }
                if (key.startsWith("$")) needsWrap = true
                inner.put(key, encodeValue(item))
            }
            if (needsWrap) JSONObject().put(MAP_TAG, inner) else inner
        }
        else -> throw IllegalArgumentException("Unsupported backup value: ${value::class.java.name}")
    }

    private fun decodeFieldMap(json: JSONObject): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        for (key in json.keys()) result[key] = decodeValue(json.get(key))
        return result
    }

    private fun decodeValue(raw: Any?): Any? = when (raw) {
        null, JSONObject.NULL -> null
        is Boolean -> raw
        is String -> raw
        is Int -> raw.toLong()
        is Long -> raw
        is java.math.BigInteger -> raw.longValueExact()
        is Number -> throw IllegalArgumentException("Untagged decimal")
        is JSONArray -> (0 until raw.length()).map { decodeValue(raw.get(it)) }
        is JSONObject -> decodeObject(raw)
        else -> throw IllegalArgumentException("Unexpected json value")
    }

    private fun decodeObject(json: JSONObject): Any? {
        if (json.length() == 1) {
            when {
                json.has(TIMESTAMP_TAG) -> return Instant.ofEpochMilli(json.getLong(TIMESTAMP_TAG))
                json.has(DOUBLE_TAG) -> return when (val raw = json.get(DOUBLE_TAG)) {
                    is Number -> raw.toDouble()
                    is String -> raw.toDouble()
                    else -> throw IllegalArgumentException("Bad double")
                }
                json.has(MAP_TAG) -> return decodeFieldMap(json.getJSONObject(MAP_TAG))
            }
        }
        return decodeFieldMap(json)
    }
}
