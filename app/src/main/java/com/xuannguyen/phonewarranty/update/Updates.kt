package com.xuannguyen.phonewarranty.update

import android.content.pm.PackageInstaller
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** The R2 bucket behind apk.choimaytau.com. Only APKs directly under this prefix are ever downloaded. */
const val RELEASES = "https://apk.choimaytau.com/com.xuannguyen.phonewarranty/"
const val LATEST_URL = RELEASES + "latest.json"

/** One release as published in latest.json (see RELEASE_HANDOFF.md, section 7). */
data class UpdateInfo(val versionCode: Long, val versionName: String, val url: String, val sha256: String, val size: Long, val notes: String)

private val apkUrl = Regex(Regex.escape(RELEASES) + "[A-Za-z0-9._-]+\\.apk")
private val hex64 = Regex("[0-9a-f]{64}")
private const val MAX_SIZE = 200L * 1024 * 1024

/** latest.json comes off the network, so nothing in it is trusted: anything off and there is no update. */
fun parseUpdate(json: String): UpdateInfo? {
    val info = runCatching {
        val o = JSONObject(json)
        UpdateInfo(
            o.getLong("versionCode"), o.getString("versionName").trim(), o.getString("url"),
            o.getString("sha256").lowercase(), o.getLong("size"), o.optString("notes").trim().take(500),
        )
    }.getOrNull() ?: return null
    val ok = info.versionCode > 0 && info.versionName.length in 1..20 && apkUrl.matches(info.url) && !info.url.contains("..") &&
        hex64.matches(info.sha256) && info.size in 1..MAX_SIZE
    return info.takeIf { ok }
}

fun isNewer(info: UpdateInfo, installedCode: Long) = info.versionCode > installedCode

fun sha256(file: File): String = file.inputStream().use { input ->
    val digest = MessageDigest.getInstance("SHA-256")
    val buf = ByteArray(64 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        digest.update(buf, 0, n)
    }
    digest.digest().toHex()
}

fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

/** What the shop reads when Android's installer reports [status]. */
fun installError(status: Int): String = when (status) {
    PackageInstaller.STATUS_FAILURE_ABORTED -> "Đã huỷ cài đặt. Bấm Cài lại khi sẵn sàng."
    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, PackageInstaller.STATUS_FAILURE_CONFLICT ->
        "Android từ chối vì bản tải về không cùng chữ ký với app đang cài. Không cài bản này; liên hệ hỗ trợ."
    PackageInstaller.STATUS_FAILURE_STORAGE -> "Điện thoại không đủ dung lượng để cài. Xoá bớt dữ liệu rồi thử lại."
    PackageInstaller.STATUS_FAILURE_BLOCKED -> "Android chặn cài đặt. Cho phép PornPhone cài ứng dụng trong Cài đặt rồi thử lại."
    PackageInstaller.STATUS_FAILURE_INVALID -> "Tệp cập nhật bị hỏng. Bấm Tải lại."
    else -> "Cài đặt không thành công. Thử lại sau."
}
