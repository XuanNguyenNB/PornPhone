package com.xuannguyen.phonewarranty.backup

import androidx.test.core.app.ApplicationProvider
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.data.Customer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Restore replaces the shop's only copy of its data, so the round trip must give back exactly what was backed up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupTest {
    private val app = ApplicationProvider.getApplicationContext<App>()

    @Test fun restoreBringsBackTheBackedUpData() = runBlocking {
        val kept = app.realDb().customers().insert(Customer(name = "Anh Minh", phone = "0901234567"))
        val zip = Backup.create(app, app.realDb(), File(app.cacheDir, "b.zip"))
        val later = app.realDb().customers().insert(Customer(name = "Chị Lan", phone = "0907654321"))

        Backup.restore(app, zip)

        val db = app.realDb()
        assertEquals("Anh Minh", db.customers().get(kept)?.name)
        assertEquals(null, db.customers().get(later))
        assertTrue("old data kept for undo", File(app.filesDir, "before-restore.db").exists())
        assertFalse("staging file cleaned up", File(app.getDatabasePath("warranty.db").path + ".restore").exists())
    }

    /** A half-downloaded backup must be refused before the live data is touched, not crash into the restart path. */
    @Test fun truncatedBackupIsRejectedAndDataKept() = runBlocking {
        val kept = app.realDb().customers().insert(Customer(name = "Anh Minh", phone = "0901234567"))
        val zip = Backup.create(app, app.realDb(), File(app.cacheDir, "full.zip"))
        val cut = File(app.cacheDir, "cut.zip").apply { writeBytes(zip.readBytes().copyOf(zip.length().toInt() / 2)) }

        val error = runCatching { Backup.restore(app, cut) }.exceptionOrNull()

        assertTrue("got $error", error is BackupException)
        assertEquals("Anh Minh", app.realDb().customers().get(kept)?.name)
    }

    @Test(expected = BackupException::class) fun rejectsAFileThatIsNotABackup() = runBlocking<Unit> {
        val junk = File(app.cacheDir, "junk.zip").apply { writeText("not a zip") }
        Backup.restore(app, junk)
    }
}
