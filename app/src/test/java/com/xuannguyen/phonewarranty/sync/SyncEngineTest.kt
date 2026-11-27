package com.xuannguyen.phonewarranty.sync

import androidx.room3.Room
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.data.Customer
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.logic.newId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

/** In-memory stand-in for the Drive folder; `modified` bumps on every write like Drive's modifiedTime. */
private class FakeStore : SyncStore {
    val files = linkedMapOf<String, Pair<String, Int>>()
    override suspend fun list() = files.map { (n, v) -> RemoteFile(n, n, v.second.toString()) }
    override suspend fun read(file: RemoteFile) = files.getValue(file.name).first
    override suspend fun write(name: String, text: String, existing: RemoteFile?): RemoteFile {
        files[name] = text to ((files[name]?.second ?: 0) + 1)
        return RemoteFile(name, name, files.getValue(name).second.toString())
    }
    override suspend fun delete(file: RemoteFile) { files.remove(file.name) }
}

/** Real triggers, codec and engine on SQLite, with two phones sharing one fake Drive folder. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SyncEngineTest {
    private val store = FakeStore()
    private val tmp = Files.createTempDirectory("sync").toFile()
    private val dbs = mutableListOf<AppDatabase>()
    private val today = 20_747L

    private fun phone(id: String): Pair<AppDatabase, SyncEngine> {
        val db = Room.inMemoryDatabaseBuilder<AppDatabase>(ApplicationProvider.getApplicationContext<android.content.Context>())
            .setDriver(AndroidSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .addCallback(SyncCallback(id))
            .build().also(dbs::add)
        return db to SyncEngine(db, store, id, File(tmp, id))
    }

    @After fun close() { dbs.forEach { it.close() }; tmp.deleteRecursively() }

    private fun device(serial: String, name: String = "iPhone 17") = Device(serial = serial, serialKey = serial, name = name, createdAt = 1)

    @Test fun rowsTravelBothWaysAndDeletesFollow() = runBlocking {
        val (a, sa) = phone("aaaaaaaaaa")
        val (b, sb) = phone("bbbbbbbbbb")
        val phoneId = a.devices().insert(device("111"))
        a.customers().insert(Customer(name = "Lan", phone = "0901"))
        assertEquals(2, sa.sync(today, "A", "Chủ").pushed)

        assertEquals(2, sb.sync(today, "B", "NV").pulled)
        assertEquals("iPhone 17", b.devices().get(phoneId)!!.name)
        assertEquals(0, sb.sync(today, "B", "NV").pushed) // applied rows are not echoed back

        b.devices().update(b.devices().get(phoneId)!!.copy(name = "iPhone 17 Pro", salePrice = 25_000_000))
        sb.sync(today, "B", "NV")
        sa.sync(today, "A", "Chủ")
        assertEquals("iPhone 17 Pro", a.devices().get(phoneId)!!.name)
        assertEquals(25_000_000L, a.devices().get(phoneId)!!.salePrice)

        a.devices().delete(a.devices().get(phoneId)!!)
        sa.sync(today, "A", "Chủ")
        sb.sync(today, "B", "NV")
        assertNull(b.devices().get(phoneId))
        assertEquals(setOf("aaaaaaaaaa", "bbbbbbbbbb"), sb.sync(today, "B", "NV").devices.map { it.id }.toSet())
    }

    @Test fun sameImeiOnTwoPhonesBecomesConflictNotLoss() = runBlocking {
        val (a, sa) = phone("aaaaaaaaaa")
        val (b, sb) = phone("bbbbbbbbbb")
        a.devices().insert(device("999", "Máy của A"))
        b.devices().insert(device("999", "Máy của B"))
        sa.sync(today, "A", "x")
        sb.sync(today, "B", "x")
        assertEquals("Máy của B", b.devices().findByKeys(listOf("999")).single().name)
        val conflicts = b.useCount("SyncConflict")
        assertEquals(1, conflicts)
    }

    @Test fun afterResetOwnEditsComeBackFromDrive() = runBlocking {
        val (a, sa) = phone("aaaaaaaaaa")
        val id = a.devices().insert(device("333"))
        sa.sync(today, "A", "x")
        // Simulates restoring a backup taken before the insert: the row is gone locally and nothing is pending.
        a.useWriterConnection { c -> c.usePrepared("UPDATE SyncFlag SET applying = 1") { it.step() }; c.usePrepared("DELETE FROM Device") { it.step() }; c.usePrepared("DELETE FROM RowVersion") { it.step() }; c.usePrepared("UPDATE SyncFlag SET applying = 0") { it.step() } }
        sa.reset()
        sa.sync(today, "A", "x")
        assertEquals("iPhone 17", a.devices().get(id)!!.name)
        a.devices().insert(device("444"))
        sa.sync(today, "A", "x")
        assertEquals(2, org.json.JSONArray(store.files.getValue("c-aaaaaaaaaa-$today.json").first).length()) // earlier entry kept
    }

    @Test fun lastWriterWinsAndTieIsDeterministic() {
        assertTrue(wins(2, "a", 1, "z"))
        assertTrue(!wins(1, "z", 2, "a"))
        assertTrue(wins(5, "b", 5, "a"))
        assertTrue(!wins(5, "a", 5, "b"))
        assertTrue(wins(1, "a", null, null))
    }

    @Test fun olderRemoteEditLosesToNewerLocal() = runBlocking {
        val (a, sa) = phone("aaaaaaaaaa")
        val id = a.devices().insert(device("222"))
        val row = org.json.JSONObject().put("id", id).put("serial", "222").put("serialKey", "222").put("name", "cũ").put("createdAt", 1)
        assertEquals(0, sa.apply(listOf(Change("Device", id, 1, "zzzzzzzzzz", row))))
        assertEquals("iPhone 17", a.devices().get(id)!!.name)
    }

    @Test fun idsAreUniqueAndIncreasing() {
        val ids = List(200_000) { newId() }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(newId() > ids.first())
    }

    private suspend fun AppDatabase.useCount(table: String) =
        useReaderConnection { c -> c.usePrepared("SELECT COUNT(*) FROM $table") { it.step(); it.getLong(0).toInt() } }
}
