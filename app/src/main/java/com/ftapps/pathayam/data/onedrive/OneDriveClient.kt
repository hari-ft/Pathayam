package com.ftapps.pathayam.data.onedrive

import android.app.Activity
import android.content.Context
import com.ftapps.pathayam.log.AppLog
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class OneDriveClient(context: Context) {
    private val session = MsalSession(context)

    suspend fun isConnected(): Boolean =
        try {
            session.currentAccount() != null
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            AppLog.w(TAG, "Connection check failed: ${exception.javaClass.simpleName}")
            false
        }

    suspend fun connect(activity: Activity, kind: MicrosoftAccountKind = MicrosoftAccountKind.ANY) {
        session.signIn(activity, kind)
    }

    suspend fun disconnect() {
        session.signOut()
    }

    suspend fun upload(folder: String, fileName: String, bytes: ByteArray): DriveFile {
        val header = session.authorizationHeader()
        return withContext(Dispatchers.IO) {
            val item = if (bytes.size <= SIMPLE_UPLOAD_LIMIT) {
                val response = send(
                    method = "PUT",
                    url = "$APP_ROOT:${itemPath(folder, fileName)}:/content",
                    authorization = header,
                    body = bytes,
                    contentType = "application/octet-stream",
                )
                JSONObject(String(response, Charsets.UTF_8))
            } else {
                uploadInSession(header, folder, fileName, bytes)
            }
            AppLog.i(TAG, "Uploaded backup of ${bytes.size} bytes")
            item.toDriveFile()
        }
    }

    suspend fun list(folder: String): List<DriveFile> {
        val header = session.authorizationHeader()
        return withContext(Dispatchers.IO) {
            val files = mutableListOf<DriveFile>()
            var next: String? = childrenUrl(folder) +
                "?\$select=id,name,size,lastModifiedDateTime,file&\$top=200"
            while (next != null) {
                val response = try {
                    send(method = "GET", url = next, authorization = header)
                } catch (exception: GraphStatusException) {
                    if (exception.status == HttpURLConnection.HTTP_NOT_FOUND) return@withContext emptyList()
                    throw exception.toOneDriveException()
                }
                val json = JSONObject(String(response, Charsets.UTF_8))
                val values = json.optJSONArray("value")
                if (values != null) {
                    for (index in 0 until values.length()) {
                        val entry = values.getJSONObject(index)
                        if (entry.has("file")) files += entry.toDriveFile()
                    }
                }
                next = json.optString("@odata.nextLink").takeIf { it.isNotBlank() }
            }
            files
        }
    }

    suspend fun download(fileId: String): ByteArray {
        val header = session.authorizationHeader()
        return withContext(Dispatchers.IO) {
            val connection = open("GET", "$GRAPH/me/drive/items/${encode(fileId)}/content", header)
            try {
                val status = connection.responseCode
                when {
                    status in 200..299 -> connection.inputStream.use { it.readBytes() }
                    status in 300..399 -> {
                        val location = connection.getHeaderField("Location")
                            ?: throw OneDriveException("Download redirect without location")
                        send(method = "GET", url = location, authorization = null)
                    }
                    else -> throw failure("GET", status)
                }
            } catch (exception: GraphStatusException) {
                throw exception.toOneDriveException()
            } catch (exception: IOException) {
                AppLog.w(TAG, "Graph download network error: ${exception.javaClass.simpleName}")
                throw OneDriveException("Network error during download", exception)
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun delete(fileId: String) {
        val header = session.authorizationHeader()
        withContext(Dispatchers.IO) {
            try {
                send(method = "DELETE", url = "$GRAPH/me/drive/items/${encode(fileId)}", authorization = header)
            } catch (exception: GraphStatusException) {
                if (exception.status != HttpURLConnection.HTTP_NOT_FOUND) throw exception.toOneDriveException()
            }
        }
    }

    private fun uploadInSession(header: String, folder: String, fileName: String, bytes: ByteArray): JSONObject {
        val request = JSONObject().put(
            "item",
            JSONObject().put("@microsoft.graph.conflictBehavior", "replace"),
        )
        val created = sendOrFail(
            method = "POST",
            url = "$APP_ROOT:${itemPath(folder, fileName)}:/createUploadSession",
            authorization = header,
            body = request.toString().toByteArray(Charsets.UTF_8),
            contentType = "application/json",
        )
        val uploadUrl = JSONObject(String(created, Charsets.UTF_8)).getString("uploadUrl")
        var offset = 0
        var finalResponse: ByteArray? = null
        while (offset < bytes.size) {
            val end = minOf(offset + UPLOAD_CHUNK_SIZE, bytes.size)
            val chunk = bytes.copyOfRange(offset, end)
            val response = sendOrFail(
                method = "PUT",
                url = uploadUrl,
                authorization = null,
                body = chunk,
                contentType = "application/octet-stream",
                extraHeaders = mapOf("Content-Range" to "bytes $offset-${end - 1}/${bytes.size}"),
            )
            if (end == bytes.size) finalResponse = response
            offset = end
        }
        val result = finalResponse ?: throw OneDriveException("Upload session ended without a result")
        return JSONObject(String(result, Charsets.UTF_8))
    }

    private fun sendOrFail(
        method: String,
        url: String,
        authorization: String?,
        body: ByteArray? = null,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): ByteArray =
        try {
            send(method, url, authorization, body, contentType, extraHeaders)
        } catch (exception: GraphStatusException) {
            throw exception.toOneDriveException()
        }

    private fun send(
        method: String,
        url: String,
        authorization: String?,
        body: ByteArray? = null,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): ByteArray {
        val connection = open(method, url, authorization)
        try {
            extraHeaders.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (body != null) {
                connection.doOutput = true
                if (contentType != null) connection.setRequestProperty("Content-Type", contentType)
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                drain(connection)
                throw failure(method, status)
            }
            return if (status == HttpURLConnection.HTTP_NO_CONTENT) {
                ByteArray(0)
            } else {
                connection.inputStream.use { stream ->
                    val output = ByteArrayOutputStream()
                    stream.copyTo(output)
                    output.toByteArray()
                }
            }
        } catch (exception: IOException) {
            AppLog.w(TAG, "Graph $method network error: ${exception.javaClass.simpleName}")
            throw OneDriveException("Network error during $method", exception)
        } finally {
            connection.disconnect()
        }
    }

    private fun open(method: String, url: String, authorization: String?): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = TIMEOUT_MILLIS
        connection.readTimeout = TIMEOUT_MILLIS
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.setRequestProperty("Accept", "application/json")
        if (authorization != null) connection.setRequestProperty("Authorization", authorization)
        return connection
    }

    private fun drain(connection: HttpURLConnection) {
        runCatching { connection.errorStream?.use { it.readBytes() } }
    }

    private fun failure(method: String, status: Int): GraphStatusException {
        AppLog.w(TAG, "Graph $method failed with status $status")
        return GraphStatusException(status, method)
    }

    private fun GraphStatusException.toOneDriveException(): Exception =
        if (status == HttpURLConnection.HTTP_UNAUTHORIZED) {
            OneDriveReconnectRequired()
        } else {
            OneDriveException("OneDrive $method failed with HTTP $status", this)
        }

    private class GraphStatusException(val status: Int, val method: String) :
        Exception("HTTP $status")

    private fun JSONObject.toDriveFile(): DriveFile =
        DriveFile(
            id = getString("id"),
            name = optString("name"),
            size = optLong("size", 0L),
            lastModified = optString("lastModifiedDateTime")
                .takeIf { it.isNotBlank() }
                ?.let { runCatching { Instant.parse(it) }.getOrNull() },
        )

    private fun childrenUrl(folder: String): String {
        val segments = segments(folder)
        return if (segments.isEmpty()) {
            "$APP_ROOT/children"
        } else {
            "$APP_ROOT:/" + segments.joinToString("/") { encode(it) } + ":/children"
        }
    }

    private fun itemPath(folder: String, fileName: String): String =
        "/" + (segments(folder) + fileName).joinToString("/") { encode(it) }

    private fun segments(path: String): List<String> =
        path.split('/').map { it.trim() }.filter { it.isNotEmpty() }

    private fun encode(segment: String): String =
        URLEncoder.encode(segment, Charsets.UTF_8.name()).replace("+", "%20")

    private companion object {
        const val TAG = "OneDrive"
        const val GRAPH = "https://graph.microsoft.com/v1.0"
        const val APP_ROOT = "$GRAPH/me/drive/special/approot"
        const val TIMEOUT_MILLIS = 30_000
        const val SIMPLE_UPLOAD_LIMIT = 4 * 1024 * 1024
        const val UPLOAD_CHUNK_SIZE = 12 * 320 * 1024
    }
}
