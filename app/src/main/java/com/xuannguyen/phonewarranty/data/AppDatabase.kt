package com.xuannguyen.phonewarranty.data

import android.content.Context
import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.xuannguyen.phonewarranty.sync.SyncCallback
import com.xuannguyen.phonewarranty.sync.deviceId
import kotlinx.coroutines.Dispatchers
import java.io.File

@Database(
    version = AppDatabase.VERSION,
    entities = [
        Category::class, Device::class, Customer::class, Supplier::class, RepairTicket::class,
        RepairItem::class, Part::class, StockMove::class, DebtEntry::class, MessageTemplate::class,
        CashEntry::class, SaleOrder::class, SaleLine::class, Installment::class, Deposit::class, DayClose::class,
        SyncChange::class, RowVersion::class, SyncFlag::class, SyncConflict::class, AppUser::class,
    ],
    // v2 and v3 only add tables and defaulted/nullable columns, which Room can migrate from the exported schemas.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun devices(): DeviceDao
    abstract fun categories(): CategoryDao
    abstract fun customers(): CustomerDao
    abstract fun debts(): DebtDao
    abstract fun customerRows(): CustomerRowDao
    abstract fun repairs(): RepairDao
    abstract fun stats(): StatsDao
    abstract fun cash(): CashDao
    abstract fun orders(): OrderDao
    abstract fun parts(): PartDao
    abstract fun installments(): InstallmentDao
    abstract fun deposits(): DepositDao
    abstract fun sync(): SyncDao
    abstract fun users(): UserDao

    companion object {
        const val NAME = "warranty.db"
        const val VERSION = 3

        // Bundled SQLite: same engine on every phone, and VACUUM INTO (backup) needs SQLite 3.27+, newer than API 29 ships.
        fun open(context: Context): AppDatabase {
            snapshotBeforeUpgrade(context)
            return Room.databaseBuilder<AppDatabase>(context, NAME)
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .addCallback(SyncCallback(deviceId(context)))
                .build()
        }

        /**
         * Before Room migrates an older file, keep a copy as files/pre-v{VERSION}.db. Real shop data lives in this
         * file, so a failed migration must never be the only copy left.
         */
        private fun snapshotBeforeUpgrade(context: Context) {
            val file = context.getDatabasePath(NAME)
            if (!file.exists()) return
            val target = File(context.filesDir, "pre-v$VERSION.db")
            if (target.exists()) return
            runCatching {
                val conn = BundledSQLiteDriver().open(file.path)
                try {
                    val version = conn.prepare("PRAGMA user_version").use { it.step(); it.getLong(0).toInt() }
                    // VACUUM INTO reads through the WAL, so the copy has every committed write.
                    if (version in 1 until VERSION) conn.prepare("VACUUM INTO ?").use { it.bindText(1, target.path); it.step() }
                } finally {
                    conn.close()
                }
            }
        }

        /** Blank database shown after too many wrong PINs; lives in memory only, nothing touches the real file. */
        fun openEmpty(context: Context): AppDatabase =
            Room.inMemoryDatabaseBuilder<AppDatabase>(context)
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(Dispatchers.IO)
                .addCallback(SyncCallback(""))
                .build()
    }
}
