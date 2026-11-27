package com.xuannguyen.phonewarranty.sync

import androidx.room3.immediateTransaction
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.logic.newId
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RemoteFile(val id: String, val name: String, val modified: String)

/** The shared folder on the shop's Drive. A fake in tests. */
interface SyncStore {
    suspend fun list(): List<RemoteFile>
    suspend fun read(file: RemoteFile): String
    /** Creates the file, or overwrites [existing] in place. Returns it with its new modified stamp. */
    suspend fun write(name: String, text: String, existing: RemoteFile?): RemoteFile
    suspend fun delete(file: RemoteFile)
}

data class PeerDevice(val id: String, val label: String, val user: String, val lastSeen: Long)

data class SyncResult(val pulled: Int, val pushed: Int, val devices: List<PeerDevice>)

/**
 * Each phone owns one file per day on Drive, `c-<device>-<epochDay>.json`, holding the latest version of every row it
 * changed that day; it rewrites only its own files, so phones never write over each other. Pulling re-applies whole
 * files whenever they changed; that is safe because applying is idempotent under last-writer-wins. This phone's own
 * files are read too, but only after [reset]: they bring back its own edits made after the backup it restored.
 * A joining phone restores a recent full backup and then applies all change files still on Drive ([KEEP_DAYS]).
 *
 * [dir] holds this phone's bookkeeping: today's outgoing file and which remote file versions were applied.
 */
class SyncEngine(private val db: AppDatabase, private val store: SyncStore, private val device: String, private val dir: File) {
    private val seenFile get() = File(dir, "seen.json")

    suspend fun sync(today: Long, label: String, user: String, now: Long = System.currentTimeMillis()): SyncResult {
        dir.mkdirs()
        val files = store.list()
        val seen = loadSeen()
        val pulled = pull(files, seen)
        val pushed = push(today, files, seen)
        store.write("d-$device.json", JSONObject().put("label", label).put("user", user).put("at", now).toString(), files.find { it.name == "d-$device.json" })
            .let { seen[it.name] = it.modified }
        val devices = devices(files, seen)
        files.filter { it.name.startsWith("c-$device-") && it.name.dayOf() < today - KEEP_DAYS }.forEach { runCatching { store.delete(it) } }
        seen.keys.retainAll(files.map { it.name }.toSet())
        saveSeen(seen)
        return SyncResult(pulled, pushed, devices)
    }

    /** After a restore the local file is another state: send nothing from before it and re-read every remote file. */
    fun reset() {
        dir.deleteRecursively()
    }

    private suspend fun pull(files: List<RemoteFile>, seen: MutableMap<String, String>): Int {
        var applied = 0
        for (f in files.filter { it.name.startsWith("c-") && seen[it.name] != it.modified }.sortedBy { it.name.dayOf() }) {
            val array = JSONArray(store.read(f))
            applied += apply((0 until array.length()).map { Change.from(array.getJSONObject(it)) })
            seen[f.name] = f.modified
            saveSeen(seen) // a crash mid-pull then redoes only the files not yet applied
        }
        return applied
    }

    suspend fun apply(changes: List<Change>): Int {
        val n = db.useWriterConnection { c ->
            c.immediateTransaction {
                usePrepared("UPDATE SyncFlag SET applying = 1 WHERE id = 1") { it.step() }
                val known = mutableMapOf<String, Set<String>>()
                var n = 0
                for (ch in changes) {
                    val pk = SYNCED_TABLES[ch.table] ?: continue // a table from a newer app version
                    val local = usePrepared("SELECT at, device FROM RowVersion WHERE tbl = ? AND rowId = ?") { st ->
                        st.bindText(1, ch.table); st.bindLong(2, ch.id)
                        if (st.step()) st.getLong(0) to st.getText(1) else null
                    }
                    if (!wins(ch.at, ch.device, local?.first, local?.second)) continue
                    if (ch.row == null) {
                        usePrepared("DELETE FROM `${ch.table}` WHERE `$pk` = ?") { it.bindLong(1, ch.id); it.step() }
                    } else {
                        val clash = runCatching { upsertRow(ch.table, pk, ch.row, known.getOrPut(ch.table) { columns(ch.table) }) }.exceptionOrNull()
                        if (clash != null) {
                            usePrepared("DELETE FROM SyncConflict WHERE tbl = ? AND rowId = ?") { it.bindText(1, ch.table); it.bindLong(2, ch.id); it.step() }
                            usePrepared("INSERT INTO SyncConflict(id, tbl, rowId, row, fromDevice, reason, at) VALUES (?, ?, ?, ?, ?, ?, ?)") {
                                it.bindLong(1, newId()); it.bindText(2, ch.table); it.bindLong(3, ch.id); it.bindText(4, ch.row.toString())
                                it.bindText(5, ch.device); it.bindText(6, clash.message.orEmpty().take(300)); it.bindLong(7, System.currentTimeMillis()); it.step()
                            }
                            continue
                        }
                    }
                    usePrepared("INSERT OR REPLACE INTO RowVersion(tbl, rowId, at, device) VALUES (?, ?, ?, ?)") {
                        it.bindText(1, ch.table); it.bindLong(2, ch.id); it.bindLong(3, ch.at); it.bindText(4, ch.device); it.step()
                    }
                    // The newer remote version replaces any local edit still waiting to go up, and settles an old conflict.
                    for (t in listOf("SyncChange", "SyncConflict")) usePrepared("DELETE FROM $t WHERE tbl = ? AND rowId = ?") { it.bindText(1, ch.table); it.bindLong(2, ch.id); it.step() }
                    n++
                }
                usePrepared("UPDATE SyncFlag SET applying = 0 WHERE id = 1") { it.step() }
                n
            }
        }
        if (n > 0) db.invalidationTracker.refreshAsync()
        return n
    }

    private suspend fun push(today: Long, files: List<RemoteFile>, seen: MutableMap<String, String>): Int {
        data class Pending(val change: Change, val markedAt: Long)
        val pending = db.useReaderConnection { c ->
            val marks = c.usePrepared("SELECT c.tbl, c.rowId, c.at, v.at, v.device FROM SyncChange c LEFT JOIN RowVersion v ON v.tbl = c.tbl AND v.rowId = c.rowId") { st ->
                buildList { while (st.step()) add(listOf(st.getText(0), st.getLong(1), st.getLong(2), if (st.isNull(3)) st.getLong(2) else st.getLong(3), if (st.isNull(4)) device else st.getText(4))) }
            }
            marks.mapNotNull { m ->
                val table = m[0] as String
                val pk = SYNCED_TABLES[table] ?: return@mapNotNull null
                Pending(Change(table, m[1] as Long, m[3] as Long, m[4] as String, c.readRow(table, pk, m[1] as Long)), m[2] as Long)
            }
        }
        if (pending.isEmpty()) return 0
        val out = File(dir, "out-$today.json")
        val name = "c-$device-$today.json"
        val remote = files.find { it.name == name }
        val entries = LinkedHashMap<String, JSONObject>()
        // Today's file is rewritten whole; without the local copy (after a reset) start from what Drive has.
        (if (out.exists()) out.readText() else remote?.let { store.read(it) })?.let { JSONArray(it) }?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.forEach { entries["${it.getString("t")}:${it.getLong("id")}"] = it } }
        pending.forEach { entries["${it.change.table}:${it.change.id}"] = it.change.toJson() }
        val text = JSONArray(entries.values).toString()
        out.writeText(text)
        dir.listFiles { f -> f.name.startsWith("out-") && f.name != out.name }?.forEach { it.delete() }
        store.write(name, text, remote).let { seen[it.name] = it.modified }
        // Only clear marks that weren't renewed during the upload; a row edited meanwhile goes up next time.
        db.useWriterConnection { c ->
            c.immediateTransaction {
                pending.forEach { p ->
                    usePrepared("DELETE FROM SyncChange WHERE tbl = ? AND rowId = ? AND at = ?") { it.bindText(1, p.change.table); it.bindLong(2, p.change.id); it.bindLong(3, p.markedAt); it.step() }
                }
            }
        }
        return pending.size
    }

    private suspend fun devices(files: List<RemoteFile>, seen: MutableMap<String, String>): List<PeerDevice> {
        val cache = File(dir, "devices.json").let { f -> if (f.exists()) JSONObject(f.readText()) else JSONObject() }
        for (f in files.filter { it.name.startsWith("d-") }) {
            if (seen[f.name] == f.modified && cache.has(f.name)) continue
            runCatching { cache.put(f.name, JSONObject(store.read(f))); seen[f.name] = f.modified }
        }
        cache.keys().asSequence().toList().filter { k -> files.none { it.name == k } }.forEach(cache::remove)
        File(dir, "devices.json").writeText(cache.toString())
        return cache.keys().asSequence().map { k ->
            val j = cache.getJSONObject(k)
            PeerDevice(k.removePrefix("d-").removeSuffix(".json"), j.optString("label"), j.optString("user"), j.optLong("at"))
        }.sortedByDescending { it.lastSeen }.toList()
    }

    private fun loadSeen(): MutableMap<String, String> =
        if (!seenFile.exists()) mutableMapOf() else JSONObject(seenFile.readText()).let { j -> j.keys().asSequence().associateWith { j.getString(it) }.toMutableMap() }

    private fun saveSeen(seen: Map<String, String>) = seenFile.writeText(JSONObject(seen).toString())

    private fun String.dayOf() = substringAfterLast('-').removeSuffix(".json").toLongOrNull() ?: 0

    companion object {
        /** Change files live this long; a phone that has been offline longer must reload a full backup. */
        const val KEEP_DAYS = 30
    }
}
