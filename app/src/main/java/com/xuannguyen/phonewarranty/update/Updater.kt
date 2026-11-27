package com.xuannguyen.phonewarranty.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** [available]: a newer release than the one installed. [ready]: its APK is downloaded and its hash checked. */
data class UpdateState(
    val available: UpdateInfo? = null,
    val ready: Boolean = false,
    val progress: Float? = null,
    val message: String? = null,
    val checkedAt: Long = 0,
)

/**
 * Self-update from apk.choimaytau.com: reads latest.json, downloads the APK, hands it to Android's installer, which
 * asks the shop to confirm. Sends nothing about the shop: one GET for a public file, one for the APK.
 */
object Updater {
    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state

    private fun prefs(context: Context) = context.getSharedPreferences("update", Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean("enabled", true)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("enabled", on) }
        if (on) UpdateWorker.schedule(context) else UpdateWorker.cancel(context)
    }

    private fun packageInfo(context: Context) = context.packageManager.getPackageInfo(context.packageName, 0)
    fun installedCode(context: Context) = packageInfo(context).longVersionCode
    fun installedName(context: Context): String = packageInfo(context).versionName.orEmpty()

    private fun dir(context: Context) = File(context.cacheDir, "update").apply { mkdirs() }
    private fun apkFile(context: Context, info: UpdateInfo) = File(dir(context), "PornPhone-${info.versionCode}.apk")

    /** Restores the last answer from latest.json so the banner shows without going online. */
    fun load(context: Context) {
        val p = prefs(context)
        val info = p.getString("latest", null)?.let(::parseUpdate)?.takeIf { isNewer(it, installedCode(context)) }
        if (info == null) dir(context).listFiles()?.forEach { it.delete() } // installed already: drop the old APK
        val ready = info != null && apkFile(context, info).isFile
        _state.update { it.copy(available = info, ready = ready, checkedAt = p.getLong("checkedAt", 0)) }
    }

    /** Asks apk.choimaytau.com for the latest release; returns it only when newer than this app. */
    suspend fun check(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        val c = URL(LATEST_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 60_000
        c.setRequestProperty("Cache-Control", "no-cache") // a stale latest.json would hide a release for hours
        val body = try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
            c.inputStream.bufferedReader().readText()
        } catch (e: IOException) {
            throw IOException("Không kiểm tra được bản cập nhật. Kiểm tra kết nối mạng rồi thử lại.", e)
        } finally { c.disconnect() }
        val info = parseUpdate(body) ?: throw IOException("Thông tin bản cập nhật không hợp lệ. Thử lại sau.")
        val now = System.currentTimeMillis()
        prefs(context).edit { putString("latest", body); putLong("checkedAt", now) }
        val newer = info.takeIf { isNewer(it, installedCode(context)) }
        _state.update { it.copy(available = newer, ready = newer != null && apkFile(context, newer).isFile, message = null, checkedAt = now) }
        newer
    }

    fun onUnmeteredNetwork(context: Context) = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == false

    /** Downloads [info]'s APK, checking size and SHA-256; a file that doesn't match is deleted, never installed. */
    suspend fun download(context: Context, info: UpdateInfo): File = withContext(Dispatchers.IO) {
        val target = apkFile(context, info)
        if (target.isFile && sha256(target) == info.sha256) return@withContext target.also { markReady(info) }
        dir(context).listFiles()?.forEach { it.delete() } // older downloads and half-done ones
        val part = File(dir(context), target.name + ".part")
        val digest = MessageDigest.getInstance("SHA-256")
        _state.update { it.copy(progress = 0f, message = null) }
        try {
            val c = URL(info.url).openConnection() as HttpURLConnection
            c.connectTimeout = 20_000; c.readTimeout = 60_000
            try {
                if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
                var done = 0L
                c.inputStream.use { input ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            done += n
                            if (done > info.size) throw IOException("Tệp lớn hơn công bố")
                            out.write(buf, 0, n); digest.update(buf, 0, n)
                            _state.update { it.copy(progress = done.toFloat() / info.size) }
                        }
                    }
                }
                if (done != info.size || digest.digest().toHex() != info.sha256) throw IOException("Tệp tải về không khớp mã kiểm tra")
            } finally { c.disconnect() }
            if (!part.renameTo(target)) throw IOException("Không lưu được tệp cập nhật")
            markReady(info)
            target
        } catch (e: IOException) {
            part.delete()
            _state.update { it.copy(progress = null) }
            throw IOException("Tải bản cập nhật không thành công (${e.message}). Thử lại khi có mạng ổn định.", e)
        }
    }

    private fun markReady(info: UpdateInfo) = _state.update { if (it.available == info) it.copy(ready = true, progress = null) else it.copy(progress = null) }

    /** Hands the verified APK to Android's installer; [InstallResultReceiver] shows Android's confirmation. */
    suspend fun install(context: Context, info: UpdateInfo) = withContext(Dispatchers.IO) {
        val file = apkFile(context, info)
        // Checked again here: the file sat in cache since the background download.
        if (!file.isFile || sha256(file) != info.sha256) {
            file.delete(); _state.update { it.copy(ready = false) }
            throw IOException("Tệp cập nhật bị hỏng. Bấm Tải & cài để tải lại.")
        }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(context.packageName) }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val result = Intent(context, InstallResultReceiver::class.java).setPackage(context.packageName)
                // Mutable: the installer adds the status extras; the intent is explicit, so nothing else can receive it.
                val pending = PendingIntent.getBroadcast(context, id, result, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw IOException("Không mở được trình cài đặt của Android. Thử lại.", e)
        }
        _state.update { it.copy(message = null) }
    }

    fun fail(message: String) = _state.update { it.copy(message = message) }
}
