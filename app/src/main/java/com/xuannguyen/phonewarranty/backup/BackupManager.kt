package com.xuannguyen.phonewarranty.backup

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.sync.Sync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** [joined] is the Google account whose shop data this phone shares; empty while the phone keeps its data to itself. */
data class BackupState(
    val email: String = "", val lastBackupAt: Long = 0, val lastError: String = "", val auto: Boolean = true,
    val joined: String = "", val lastSyncAt: Long = 0, val syncError: String = "",
) {
    val connected get() = email.isNotEmpty()
    val syncing get() = connected && joined == email
}

internal val Context.backupStore by preferencesDataStore("backup")
private val EMAIL = stringPreferencesKey("email")
private val LAST = longPreferencesKey("lastBackupAt")
private val ERROR = stringPreferencesKey("lastError")
private val AUTO = booleanPreferencesKey("auto")
internal val JOINED = stringPreferencesKey("joined")
internal val LAST_SYNC = longPreferencesKey("lastSyncAt")
internal val SYNC_ERROR = stringPreferencesKey("syncError")

object BackupManager {
    fun state(context: Context): Flow<BackupState> = context.backupStore.data.map {
        BackupState(it[EMAIL].orEmpty(), it[LAST] ?: 0, it[ERROR].orEmpty(), it[AUTO] ?: true, it[JOINED].orEmpty(), it[LAST_SYNC] ?: 0, it[SYNC_ERROR].orEmpty())
    }

    suspend fun connected(context: Context, token: String): String {
        val email = Drive(token).email()
        context.backupStore.edit { it[EMAIL] = email; it[ERROR] = "" }
        BackupScheduler.sync(context)
        return email
    }

    suspend fun disconnect(context: Context) {
        context.backupStore.edit { it.remove(EMAIL); it.remove(ERROR) }
        BackupScheduler.sync(context)
    }

    suspend fun setAuto(context: Context, on: Boolean) {
        context.backupStore.edit { it[AUTO] = on }
        BackupScheduler.sync(context)
    }

    /** Upload a fresh backup and keep only the newest [KEEP_BACKUPS]. Never runs in blank (decoy) mode. */
    suspend fun backupNow(app: App, token: String): DriveFile {
        check(!app.decoy)
        val drive = Drive(token)
        try {
            val folder = drive.folderId()
            val zip = Backup.create(app, app.realDb(), File(app.cacheDir, Backup.fileName()))
            val uploaded = drive.upload(folder, zip).also { zip.delete() }
            drive.list(folder).drop(KEEP_BACKUPS).forEach { runCatching { drive.delete(it.id) } }
            app.backupStore.edit { it[LAST] = System.currentTimeMillis(); it[ERROR] = "" }
            return uploaded
        } catch (e: IOException) {
            app.backupStore.edit { it[ERROR] = e.message ?: "Lỗi mạng" }
            throw e
        }
    }

    suspend fun list(token: String): List<DriveFile> = Drive(token).let { it.list(it.folderId()) }

    suspend fun restoreFromDrive(app: App, token: String, file: DriveFile) {
        val zip = Drive(token).download(file.id, File(app.cacheDir, "download.zip"))
        try { Backup.restore(app, zip) } finally { zip.delete() }
    }
}

/** Nightly backup while charging-friendly conditions hold; WorkManager retries on network errors. */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        val state = BackupManager.state(app).first()
        if (app.decoy || !state.connected || !state.auto) return Result.success()
        val token = runCatching { DriveAuth.silentToken(app) }.getOrNull()
            ?: return Result.success().also { app.backupStore.edit { it[ERROR] = "Cần mở app để đăng nhập lại Google Drive" } }
        return try {
            runCatching { Sync.run(app, token) }
            BackupManager.backupNow(app, token)
            Result.success()
        } catch (_: IOException) {
            Result.retry()
        }
    }
}

object BackupScheduler {
    private const val WORK = "drive-backup"

    /** Schedules or cancels the nightly job to match the saved state. Safe to call often. */
    fun sync(context: Context) {
        Sync.schedule(context)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { // WorkManager isn't initialized in JVM tests; nothing to schedule there.
                val state = BackupManager.state(context).first()
                val wm = WorkManager.getInstance(context)
                if (!state.connected || !state.auto) return@runCatching wm.cancelUniqueWork(WORK)
                val now = LocalDateTime.now()
                var next = now.withHour(2).withMinute(0).withSecond(0)
                if (!next.isAfter(now)) next = next.plusDays(1)
                val request = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                    .build()
                wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
            }
        }
    }
}
