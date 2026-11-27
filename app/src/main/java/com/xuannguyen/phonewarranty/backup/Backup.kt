package com.xuannguyen.phonewarranty.backup

import android.content.Context
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.data.Shop
import com.xuannguyen.phonewarranty.data.ShopRepo
import com.xuannguyen.phonewarranty.sync.Sync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupException(message: String) : Exception(message)

/**
 * A backup is a zip: a consistent copy of the database (VACUUM INTO), the shop logo and shop info.
 * The PIN is deliberately left out: it belongs to the phone, not to the data.
 */
object Backup {
    private const val DB = "warranty.db"
    private const val LOGO = "logo.png"
    private const val SHOP = "shop.json"
    private const val MANIFEST = "manifest.json"
    private val known = setOf(DB, LOGO, SHOP, MANIFEST)

    fun fileName(now: LocalDateTime = LocalDateTime.now()) = "PhoneWarranty-" + now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm")) + ".zip"

    /** [db] is the real database normally; in blank mode callers pass the blank one so nothing real leaks out. */
    suspend fun create(context: Context, db: AppDatabase, out: File): File = withContext(Dispatchers.IO) {
        val snapshot = File(context.cacheDir, "snapshot.db").apply { delete() }
        // VACUUM INTO gives a compact, consistent copy even while the app keeps writing (WAL mode).
        db.useWriterConnection { it.usePrepared("VACUUM INTO ?") { st -> st.bindText(1, snapshot.path); st.step() } }
        val shop = ShopRepo.flow(context).first()
        val logo = ShopRepo.logoFile(context)
        ZipOutputStream(out.outputStream().buffered()).use { zip ->
            fun put(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            put(DB, snapshot.readBytes())
            if (logo.exists()) put(LOGO, logo.readBytes())
            put(SHOP, JSONObject().put("name", shop.name).put("phone", shop.phone).put("address", shop.address).put("terms", shop.terms)
                .put("bankBin", shop.bankBin).put("bankAccount", shop.bankAccount).put("bankHolder", shop.bankHolder).toString().toByteArray())
            put(MANIFEST, JSONObject().put("format", 1).put("dbVersion", AppDatabase.VERSION).put("createdAt", System.currentTimeMillis()).toString().toByteArray())
        }
        snapshot.delete()
        out
    }

    /**
     * Replaces all data with the backup. The current database is copied to before-restore.db first, so a wrong
     * pick can be undone by hand. Caller must restart the process afterwards (the database was closed).
     */
    suspend fun restore(app: App, zip: File) = withContext(Dispatchers.IO) {
        val dir = File(app.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            ZipInputStream(zip.inputStream().buffered()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    // Only our own fixed names: never trust paths from a file the user picked (zip-slip).
                    if (entry.name in known) File(dir, entry.name).outputStream().use { input.copyTo(it) }
                }
            }
        } catch (e: IOException) {
            // Truncated or damaged download: nothing has been replaced yet, so the app can carry on.
            throw BackupException("File sao lưu bị hỏng hoặc chưa tải xong")
        }
        val db = File(dir, DB)
        if (!db.exists()) throw BackupException("File không phải bản sao lưu của app")
        val version = check(db)
        if (version > AppDatabase.VERSION) throw BackupException("Bản sao lưu từ phiên bản app mới hơn. Hãy cập nhật app trước.")

        val live = app.getDatabasePath(AppDatabase.NAME)
        if (live.exists()) {
            val safety = File(app.filesDir, "before-restore.db").apply { delete() }
            app.realDb().useWriterConnection { it.usePrepared("VACUUM INTO ?") { st -> st.bindText(1, safety.path); st.step() } }
        }
        live.parentFile?.mkdirs()
        // Staged next to the live file so a failed copy (e.g. disk full) leaves the shop's data untouched; the rename is atomic.
        val staged = File(live.path + ".restore")
        try { db.copyTo(staged, overwrite = true) } catch (e: Exception) { staged.delete(); throw BackupException("Không đủ bộ nhớ để khôi phục") }
        app.closeRealDb() // checkpoints the WAL into the main file, so the sidecars below hold nothing unsaved
        listOf("-wal", "-shm", "-journal").forEach { File(live.path + it).delete() }
        // Not a BackupException: the database is closed now, so the caller must restart rather than carry on.
        check(staged.renameTo(live)) { "dữ liệu cũ vẫn còn" }

        val logo = File(dir, LOGO)
        val shopFile = File(dir, SHOP)
        if (shopFile.exists()) {
            val j = JSONObject(shopFile.readText())
            ShopRepo.save(app, Shop(j.optString("name"), j.optString("phone"), j.optString("address"), j.optString("terms"),
                bankBin = j.optString("bankBin"), bankAccount = j.optString("bankAccount"), bankHolder = j.optString("bankHolder")))
        }
        if (logo.exists()) logo.copyTo(ShopRepo.logoFile(app), overwrite = true) else ShopRepo.logoFile(app).delete()
        dir.deleteRecursively()
        Sync.afterRestore(app)
    }

    /** Opens the file on its own connection: integrity check plus the schema version Room wrote (user_version). */
    private fun check(file: File): Int {
        val conn = try { BundledSQLiteDriver().open(file.path) } catch (e: Exception) { throw BackupException("File sao lưu bị hỏng") }
        try {
            val ok = conn.prepare("PRAGMA integrity_check").use { it.step() && it.getText(0) == "ok" }
            if (!ok) throw BackupException("File sao lưu bị hỏng")
            val hasDevices = conn.prepare("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = 'Device'").use { it.step() && it.getLong(0) > 0 }
            if (!hasDevices) throw BackupException("File không phải bản sao lưu của app")
            return conn.prepare("PRAGMA user_version").use { it.step(); it.getLong(0).toInt() }
        } finally {
            conn.close()
        }
    }
}

