package com.xuannguyen.phonewarranty.backup

import android.content.Context
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.xuannguyen.phonewarranty.sync.RemoteFile
import com.xuannguyen.phonewarranty.sync.SyncStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Fixed name, independent of the app's display name, so old backups stay findable after a rename. */
const val DRIVE_FOLDER = "PhoneWarranty Backup"
const val KEEP_BACKUPS = 10

/** drive.file: the app only sees files it created itself, and Google doesn't require an app review for it. */
private val DRIVE_FILE = Scope("https://www.googleapis.com/auth/drive.file")

object DriveAuth {
    fun request(): AuthorizationRequest = AuthorizationRequest.builder().setRequestedScopes(listOf(DRIVE_FILE)).build()

    suspend fun authorize(context: Context): AuthorizationResult {
        val client = Identity.getAuthorizationClient(context)
        val r = client.authorize(request()).await()
        val token = r.accessToken ?: return r
        // Play services keeps handing out its cached token after Google revoked/expired it (401 forever); drop it and ask again.
        val stale = try { Drive(token).email(); false } catch (e: DriveException) { e.code == 401 } catch (_: IOException) { false }
        if (!stale) return r
        client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
        return client.authorize(request()).await()
    }

    /** Token without UI, for the nightly worker. Null when the user must approve again in the app. */
    suspend fun silentToken(context: Context): String? = authorize(context).takeIf { !it.hasResolution() }?.accessToken
}

class DriveException(val code: Int, message: String) : IOException(message)

data class DriveFile(val id: String, val name: String, val size: Long, val createdTime: String)

/** Minimal Drive v3 REST client over HttpURLConnection; the official client library is several MB for 5 calls. */
class Drive(private val token: String) {
    private val api = "https://www.googleapis.com/drive/v3"

    private fun call(method: String, url: String, body: ByteArray? = null, contentType: String? = null, headers: Map<String, String> = emptyMap(), out: File? = null): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method // Android's HttpURLConnection (OkHttp) accepts PATCH, unlike the desktop JDK's
        c.connectTimeout = 20_000; c.readTimeout = 60_000
        c.setRequestProperty("Authorization", "Bearer $token")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (body != null) {
            c.doOutput = true
            contentType?.let { c.setRequestProperty("Content-Type", it) }
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
        }
        if (c.responseCode >= 400) {
            val msg = c.errorStream?.bufferedReader()?.readText().orEmpty()
            val reason = runCatching { JSONObject(msg).getJSONObject("error").getString("message") }.getOrDefault(msg.take(200))
            throw DriveException(c.responseCode, reason)
        }
        out?.outputStream()?.use { c.inputStream.copyTo(it) }
        return c
    }

    private fun json(c: HttpURLConnection) = JSONObject(c.inputStream.bufferedReader().readText())
    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    suspend fun email(): String = withContext(Dispatchers.IO) { json(call("GET", "$api/about?fields=user(emailAddress)")).getJSONObject("user").getString("emailAddress") }

    suspend fun folderId(): String = folder(DRIVE_FOLDER, null)

    /** Where the phones of a shop exchange their changes (see SyncEngine). */
    suspend fun syncFolderId(): String = folder("sync", folderId())

    /** Oldest match wins, so two phones creating the folder at the same moment still settle on the same one. */
    private suspend fun folder(name: String, parent: String?): String = withContext(Dispatchers.IO) {
        val query = "name = '$name' and mimeType = '$FOLDER' and trashed = false" + (parent?.let { " and '$it' in parents" } ?: "")
        val found = json(call("GET", "$api/files?q=${q(query)}&orderBy=createdTime&fields=files(id)&spaces=drive")).getJSONArray("files")
        if (found.length() > 0) found.getJSONObject(0).getString("id")
        else {
            val meta = JSONObject().put("name", name).put("mimeType", FOLDER).apply { parent?.let { put("parents", JSONArray().put(it)) } }
            json(call("POST", "$api/files?fields=id", meta.toString().toByteArray(), JSON_TYPE)).getString("id")
        }
    }

    /** Backup zips only; the sync subfolder sits in the same folder and must never be pruned with old backups. */
    suspend fun list(folderId: String): List<DriveFile> = withContext(Dispatchers.IO) {
        val query = "'$folderId' in parents and trashed = false and mimeType != '$FOLDER'"
        val files = json(call("GET", "$api/files?q=${q(query)}&orderBy=createdTime%20desc&pageSize=50&fields=files(id,name,size,createdTime)")).getJSONArray("files")
        (0 until files.length()).map { files.getJSONObject(it).let { f -> DriveFile(f.getString("id"), f.getString("name"), f.optLong("size"), f.optString("createdTime")) } }
    }

    /** Resumable upload: one request for metadata, one for the bytes; works for any size, unlike multipart (5 MB). */
    suspend fun upload(folderId: String, file: File): DriveFile = withContext(Dispatchers.IO) {
        val meta = JSONObject().put("name", file.name).put("parents", JSONArray().put(folderId)).toString().toByteArray()
        val session = call("POST", "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable", meta, "application/json; charset=UTF-8",
            mapOf("X-Upload-Content-Type" to "application/zip", "X-Upload-Content-Length" to file.length().toString()))
        val location = session.getHeaderField("Location") ?: throw DriveException(0, "Drive không trả về địa chỉ tải lên")
        val f = json(call("PUT", "$location&fields=id,name,size,createdTime", file.readBytes(), "application/zip"))
        DriveFile(f.getString("id"), f.getString("name"), f.optLong("size"), f.optString("createdTime"))
    }

    suspend fun download(id: String, out: File) = withContext(Dispatchers.IO) { call("GET", "$api/files/$id?alt=media", out = out); out }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) { call("DELETE", "$api/files/$id").responseCode }

    /** Every file in [folderId], following pages. */
    suspend fun listAll(folderId: String): List<RemoteFile> = withContext(Dispatchers.IO) {
        val query = q("'$folderId' in parents and trashed = false")
        buildList {
            var page: String? = null
            do {
                val r = json(call("GET", "$api/files?q=$query&pageSize=1000&fields=nextPageToken,files(id,name,modifiedTime)" + (page?.let { "&pageToken=${q(it)}" } ?: "")))
                val files = r.getJSONArray("files")
                for (i in 0 until files.length()) files.getJSONObject(i).let { add(RemoteFile(it.getString("id"), it.getString("name"), it.getString("modifiedTime"))) }
                page = r.optString("nextPageToken").ifEmpty { null }
            } while (page != null)
        }
    }

    suspend fun readText(id: String): String = withContext(Dispatchers.IO) { call("GET", "$api/files/$id?alt=media").inputStream.bufferedReader().readText() }

    /** Small text file: create it (metadata, then content) or overwrite [existingId] in place. */
    suspend fun putText(folderId: String, name: String, text: String, existingId: String?): RemoteFile = withContext(Dispatchers.IO) {
        val id = existingId ?: json(call("POST", "$api/files?fields=id", JSONObject().put("name", name).put("parents", JSONArray().put(folderId)).toString().toByteArray(), JSON_TYPE)).getString("id")
        val f = json(call("PATCH", "https://www.googleapis.com/upload/drive/v3/files/$id?uploadType=media&fields=id,name,modifiedTime", text.toByteArray(), JSON_TYPE))
        RemoteFile(f.getString("id"), f.getString("name"), f.getString("modifiedTime"))
    }

    private companion object {
        const val FOLDER = "application/vnd.google-apps.folder"
        const val JSON_TYPE = "application/json; charset=UTF-8"
    }
}

class DriveSyncStore(private val drive: Drive, private val folderId: String) : SyncStore {
    override suspend fun list() = drive.listAll(folderId)
    override suspend fun read(file: RemoteFile) = drive.readText(file.id)
    override suspend fun write(name: String, text: String, existing: RemoteFile?) = drive.putText(folderId, name, text, existing?.id)
    override suspend fun delete(file: RemoteFile) { drive.delete(file.id) }
}
