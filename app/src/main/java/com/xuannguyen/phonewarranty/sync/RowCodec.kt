package com.xuannguyen.phonewarranty.sync

import androidx.room3.PooledConnection
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLiteStatement
import org.json.JSONObject

/** One row change as it travels between phones. row == null means the row was deleted. */
data class Change(val table: String, val id: Long, val at: Long, val device: String, val row: JSONObject?) {
    fun toJson(): JSONObject = JSONObject().put("t", table).put("id", id).put("at", at).put("d", device).put("r", row ?: JSONObject.NULL)

    companion object {
        fun from(j: JSONObject) = Change(j.getString("t"), j.getLong("id"), j.getLong("at"), j.getString("d"), j.optJSONObject("r"))
    }
}

/** Last writer wins; on the same millisecond the larger device id wins, so every phone picks the same side. */
fun wins(at: Long, device: String, localAt: Long?, localDevice: String?): Boolean =
    localAt == null || at > localAt || (at == localAt && device > localDevice.orEmpty())

/** Generic over tables (SELECT *), so a new column syncs without touching this file. */
suspend fun PooledConnection.readRow(table: String, pk: String, id: Long): JSONObject? = usePrepared("SELECT * FROM `$table` WHERE `$pk` = ?") { st ->
    st.bindLong(1, id)
    if (!st.step()) return@usePrepared null
    JSONObject().apply {
        for (i in 0 until st.getColumnCount()) put(st.getColumnName(i), when (st.getColumnType(i)) {
            SQLITE_DATA_INTEGER -> st.getLong(i)
            SQLITE_DATA_FLOAT -> st.getDouble(i)
            SQLITE_DATA_NULL -> JSONObject.NULL
            else -> st.getText(i) // the schema has no BLOB columns
        })
    }
}

suspend fun PooledConnection.columns(table: String): Set<String> =
    usePrepared("PRAGMA table_info(`$table`)") { st -> buildSet { while (st.step()) add(st.getText(1)) } }

/**
 * Insert or update in place. Not INSERT OR REPLACE: that would silently delete another row holding the same IMEI;
 * here a clash throws instead and the caller records a conflict. Columns this app version doesn't know are dropped.
 */
suspend fun PooledConnection.upsertRow(table: String, pk: String, row: JSONObject, known: Set<String>) {
    val cols = row.keys().asSequence().filter { it in known }.toList()
    val set = cols.filter { it != pk }.joinToString { "`$it` = excluded.`$it`" }
    val sql = "INSERT INTO `$table` (${cols.joinToString { "`$it`" }}) VALUES (${cols.joinToString { "?" }}) ON CONFLICT(`$pk`) DO " +
        if (set.isEmpty()) "NOTHING" else "UPDATE SET $set"
    usePrepared(sql) { st -> cols.forEachIndexed { i, c -> st.bindAny(i + 1, row.get(c)) }; st.step() }
}

private fun SQLiteStatement.bindAny(i: Int, v: Any?) = when (v) {
    null, JSONObject.NULL -> bindNull(i)
    is Double, is Float -> bindDouble(i, (v as Number).toDouble())
    is Number -> bindLong(i, v.toLong())
    is Boolean -> bindLong(i, if (v) 1 else 0)
    else -> bindText(i, v.toString())
}
