package com.xuannguyen.phonewarranty.sync

import com.xuannguyen.phonewarranty.license.isPro
import com.xuannguyen.phonewarranty.license.Licensing
import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.backup.BackupManager
import com.xuannguyen.phonewarranty.backup.Drive
import com.xuannguyen.phonewarranty.backup.DriveAuth
import com.xuannguyen.phonewarranty.backup.DriveFile
import com.xuannguyen.phonewarranty.backup.DriveSyncStore
import com.xuannguyen.phonewarranty.backup.JOINED
import com.xuannguyen.phonewarranty.backup.LAST_SYNC
import com.xuannguyen.phonewarranty.backup.SYNC_ERROR
import com.xuannguyen.phonewarranty.backup.backupStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** What linking a Google account found on its Drive. */
sealed interface Link {
    /** This phone now shares the shop's data (it was the first phone, or had joined this account before). */
    data object Shared : Link
    /** Drive already holds shop data; this phone has data of its own that would be replaced. */
    data class Replace(val latest: DriveFile, val email: String, val canKeepLocal: Boolean) : Link
    /** "Use the shop's data" was picked, but this Drive has none. */
    data object NoShop : Link
}

object Sync {
    private val mutex = Mutex()

    /** For the status dot; the worker and the UI share this process. */
    var running by mutableStateOf(false)
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private fun dir(context: Context) = File(context.filesDir, "sync")

    fun label() = "${Build.MANUFACTURER.replaceFirstChar(Char::uppercase)} ${Build.MODEL}"

    /** One round with Drive: pull, push, heartbeat. Null when sync is off. Never touches anything in blank mode. */
    suspend fun run(app: App, token: String? = null): SyncResult? = mutex.withLock {
        val state = BackupManager.state(app).first()
        if (app.decoy || !state.syncing) return null
        // Multi-phone sync is Pro. Data on each phone stays; the message shows on Tổng quan and the backup screen.
        if (!Licensing.current(app).isPro) return null.also { app.backupStore.edit { it[SYNC_ERROR] = "Đồng bộ nhiều máy tạm dừng: cần bản Pro" } }
        val t = token ?: DriveAuth.silentToken(app)
            ?: return null.also { app.backupStore.edit { it[SYNC_ERROR] = "Cần mở app để đăng nhập lại Google Drive" } }
        running = true
        try {
            val drive = Drive(t)
            val engine = SyncEngine(app.realDb(), DriveSyncStore(drive, drive.syncFolderId()), deviceId(app), dir(app))
            if (prefs(app).getBoolean("reset", false)) {
                app.realDb().sync().clearOutbox()
                engine.reset()
                prefs(app).edit().remove("reset").commit()
            }
            val result = engine.sync(LocalDate.now().toEpochDay(), label(), app.user?.name.orEmpty())
            app.backupStore.edit { it[LAST_SYNC] = System.currentTimeMillis(); it[SYNC_ERROR] = "" }
            result
        } catch (e: IOException) {
            app.backupStore.edit { it[SYNC_ERROR] = e.message ?: "Lỗi mạng" }
            throw e
        } finally {
            running = false
        }
    }

    /** Phones of the shop as last seen by this phone's sync, newest first. */
    fun devices(context: Context): List<PeerDevice> = runCatching {
        val j = JSONObject(File(dir(context), "devices.json").readText())
        j.keys().asSequence().map { k -> j.getJSONObject(k).let { PeerDevice(k.removePrefix("d-").removeSuffix(".json"), it.optString("label"), it.optString("user"), it.optLong("at")) } }
            .sortedByDescending { it.lastSeen }.toList()
    }.getOrDefault(emptyList())

    /** Re-read every change file on the next run, e.g. after the owner removed a duplicate that caused a conflict. */
    fun retryAll(context: Context) = dir(context).deleteRecursively()

    /** The file was swapped: what was pending belongs to the old data, and every remote change must be read again. */
    fun afterRestore(context: Context) = prefs(context).edit().putBoolean("reset", true).commit()

    /** [seed] false means the user asked for the shop's existing data, so an empty Drive is not taken over. */
    suspend fun link(app: App, token: String, seed: Boolean): Link {
        val email = BackupManager.connected(app, token)
        if (BackupManager.state(app).first().joined == email) { soon(app, 0); return Link.Shared }
        val drive = Drive(token)
        val latest = drive.list(drive.folderId()).firstOrNull()
        if (latest == null) {
            if (!seed) return Link.NoShop
            share(app, token, email)
            return Link.Shared
        }
        // Backups but no phone syncing yet: they can only be this shop's own older backups, so keeping local is safe.
        val peers = drive.listAll(drive.syncFolderId()).any { it.name.startsWith("d-") }
        return Link.Replace(latest, email, canKeepLocal = !peers)
    }

    /** First phone of the shop: its data becomes the shop's, starting with a full backup others can join from. */
    suspend fun share(app: App, token: String, email: String) {
        app.backupStore.edit { it[JOINED] = email }
        BackupManager.backupNow(app, token)
        runCatching { run(app, token) }
        schedule(app)
    }

    /** Replaces this phone's data with the shop's. Runs inside RestoreGate, which restarts the app afterwards. */
    suspend fun join(app: App, token: String, latest: DriveFile, email: String) {
        BackupManager.restoreFromDrive(app, token, latest)
        app.backupStore.edit { it[JOINED] = email }
    }

    private var watching = false

    /** After the real data is unlocked: sync now, then 10 s after the last local change. */
    fun watch(app: App) {
        if (watching || app.decoy) return
        watching = true
        soon(app, 0)
        app.appScope.launch { app.realDb().sync().observePending().collect { if (it > 0) soon(app, 10) } }
    }

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Debounced: each call pushes the run back, so a burst of edits goes up in one file write. */
    fun soon(context: Context, delaySeconds: Long) = runCatching {
        WorkManager.getInstance(context).enqueueUniqueWork(
            "sync-soon", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setInitialDelay(delaySeconds, TimeUnit.SECONDS).setConstraints(network).build(),
        )
    }

    /** Every 15 minutes (Android's minimum) while this phone shares a shop's data; cancelled otherwise. */
    fun schedule(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { // WorkManager isn't initialized in JVM tests
                val wm = WorkManager.getInstance(context)
                if (!BackupManager.state(context).first().syncing) return@runCatching wm.cancelUniqueWork("sync-periodic")
                wm.enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).setConstraints(network).build())
            }
        }
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        Sync.run(applicationContext as App)
        Result.success()
    } catch (_: IOException) {
        Result.retry()
    }
}
