package com.xuannguyen.phonewarranty.sync

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Tables shared between the shop's phones, with their primary key. Sync bookkeeping tables are not in here. */
val SYNCED_TABLES = linkedMapOf(
    "Category" to "id", "Supplier" to "id", "Customer" to "id", "Device" to "id", "Part" to "id",
    "RepairTicket" to "id", "RepairItem" to "id", "StockMove" to "id", "DebtEntry" to "id", "MessageTemplate" to "id",
    "SaleOrder" to "id", "SaleLine" to "id", "Installment" to "id", "Deposit" to "id", "CashEntry" to "id",
    "DayClose" to "day", "AppUser" to "id",
)

private const val NOW = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"

/**
 * Every local insert/update/delete marks the row for upload and stamps its version, unless a pull is applying it.
 * Upsert, not INSERT OR REPLACE: inside a trigger the outer statement's OR ABORT (Room's inserts) would override REPLACE.
 */
fun triggerSql(table: String, pk: String): List<String> = listOf("INSERT" to "NEW", "UPDATE" to "NEW", "DELETE" to "OLD").map { (op, ref) ->
    """CREATE TRIGGER IF NOT EXISTS sync_${table}_${op.lowercase()} AFTER $op ON `$table`
       WHEN IFNULL((SELECT applying FROM SyncFlag WHERE id = 1), 0) = 0 BEGIN
         INSERT INTO SyncChange(tbl, rowId, at) VALUES ('$table', $ref.`$pk`, $NOW)
           ON CONFLICT(tbl, rowId) DO UPDATE SET at = excluded.at;
         INSERT INTO RowVersion(tbl, rowId, at, device) VALUES ('$table', $ref.`$pk`, $NOW, IFNULL((SELECT device FROM SyncFlag WHERE id = 1), ''))
           ON CONFLICT(tbl, rowId) DO UPDATE SET at = excluded.at, device = excluded.device;
       END"""
}

/**
 * Runs on every open, so upgraded, fresh, restored and blank databases all get the triggers.
 * [device] is this install's id; a restored file still carries the id of the phone that made it.
 */
class SyncCallback(private val device: String) : RoomDatabase.Callback() {
    override suspend fun onOpen(connection: SQLiteConnection) {
        SYNCED_TABLES.forEach { (t, pk) -> triggerSql(t, pk).forEach(connection::execSQL) }
        connection.execSQL("INSERT OR IGNORE INTO SyncFlag(id, applying, device) VALUES (1, 0, '')")
        // applying is reset in case the app died mid-pull; that pull is redone next time anyway.
        connection.prepare("UPDATE SyncFlag SET applying = 0, device = ? WHERE id = 1").use { it.bindText(1, device); it.step() }
    }
}
