package com.xuannguyen.phonewarranty

import android.app.Application
import android.content.Context
import com.xuannguyen.phonewarranty.backup.BackupScheduler
import com.xuannguyen.phonewarranty.backup.ReminderWorker
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.data.AppUser
import com.xuannguyen.phonewarranty.data.Session
import com.xuannguyen.phonewarranty.license.Licensing
import com.xuannguyen.phonewarranty.logic.MAX_WRONG_PINS
import com.xuannguyen.phonewarranty.logic.legacyOwner
import com.xuannguyen.phonewarranty.logic.newUser
import com.xuannguyen.phonewarranty.logic.userForPin
import com.xuannguyen.phonewarranty.sync.Sync
import com.xuannguyen.phonewarranty.update.UpdateWorker
import com.xuannguyen.phonewarranty.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

class App : Application() {
    private val prefs by lazy { getSharedPreferences("lock", Context.MODE_PRIVATE) }

    /** Database the UI shows. Only valid after [unlock] returned; screens are not composed before that. */
    lateinit var db: AppDatabase
        private set

    /**
     * True after [MAX_WRONG_PINS] wrong PINs: the UI runs on an empty in-memory database while the real
     * one stays untouched on disk. Drive backup must skip while this is true, or it would overwrite the
     * shop's real backup with nothing.
     */
    var decoy = false
        private set

    /** Who unlocked the app; decides what they may see (see logic/Roles.kt). */
    var user: AppUser? = null
        private set

    /** Blocking, call off the main thread. Users are synced, so a phone that joined a shop has its staff's PINs. */
    fun hasPin(): Boolean = prefs.contains("hash") || runBlocking { realDb().users().active().isNotEmpty() }

    /** First start of a new shop: the PIN becomes the owner's. */
    fun createOwner(pin: String) = runBlocking { realDb().users().upsert(newUser("Chủ shop", AppUser.OWNER, pin)) }

    enum class Unlock { OK, WRONG, DECOY }

    fun unlock(pin: String): Unlock {
        val match = runBlocking {
            prefs.getString("hash", null)?.let { hash ->
                realDb().users().upsert(legacyOwner(prefs.getString("salt", "")!!, hash))
                prefs.edit().remove("salt").remove("hash").commit()
            }
            userForPin(realDb().users().active(), pin)
        }
        val fails = if (match != null) 0 else prefs.getInt("fails", 0) + 1
        // Counter is persisted so killing the app between tries doesn't reset it.
        prefs.edit().putInt("fails", if (fails >= MAX_WRONG_PINS) 0 else fails).commit()
        return when {
            match != null -> { user = match; Session.userName = match.name; switchTo(decoy = false); Sync.watch(this); Unlock.OK }
            fails >= MAX_WRONG_PINS -> { user = legacyOwner("", ""); switchTo(decoy = true); Unlock.DECOY }
            else -> Unlock.WRONG
        }
    }

    private fun switchTo(decoy: Boolean) {
        if (::db.isInitialized && this.decoy == decoy) return
        if (::db.isInitialized && this.decoy) db.close() // drop the blank in-memory db
        this.decoy = decoy
        db = if (decoy) AppDatabase.openEmpty(this) else realDb()
    }

    /** Outlives screens: a restore must keep running after the UI that started it is torn down. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var real: AppDatabase? = null

    /** The on-disk database. Backup, restore and the nightly worker use this, never the blank decoy. */
    @Synchronized fun realDb(): AppDatabase = real ?: AppDatabase.open(this).also { real = it }

    /** Before swapping the database file during a restore. The process restarts right after. */
    @Synchronized fun closeRealDb() { real?.close(); real = null }

    override fun onCreate() {
        super.onCreate()
        if (getProcessName().endsWith(":restart")) return // RestartActivity's short-lived process: nothing to schedule
        BackupScheduler.sync(this)
        ReminderWorker.schedule(this)
        Updater.load(this)
        Licensing.load(this)
        UpdateWorker.schedule(this)
    }
}
