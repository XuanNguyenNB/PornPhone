package com.xuannguyen.phonewarranty.update

import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class) // org.json is an Android class
@Config(sdk = [36])
class UpdatesTest {
    private val hash = "0bdb52394607dc638b3f79d794054908decad152b32966b6297f54aa78cdb232"

    private fun json(url: String = RELEASES + "PornPhone-0.9.1-release.apk", sha: String = hash, size: Long = 26_899_034, code: Long = 12) =
        """{"versionCode":$code,"versionName":"0.9.1","url":"$url","sha256":"$sha","size":$size,"notes":"Sửa lỗi in"}"""

    @Test fun validRelease() {
        val info = parseUpdate(json())!!
        assertEquals(12L, info.versionCode)
        assertEquals("0.9.1", info.versionName)
        assertEquals("Sửa lỗi in", info.notes)
        assertTrue(isNewer(info, 11))
        assertFalse(isNewer(info, 12))
    }

    @Test fun onlyApksFromOurBucket() {
        assertNull(parseUpdate(json(url = "http://apk.choimaytau.com/com.xuannguyen.phonewarranty/a.apk")))
        assertNull(parseUpdate(json(url = "https://apk.choimaytau.com.evil.com/com.xuannguyen.phonewarranty/a.apk")))
        assertNull(parseUpdate(json(url = "https://evil.com/com.xuannguyen.phonewarranty/a.apk")))
        assertNull(parseUpdate(json(url = "https://apk.choimaytau.com/other.app/a.apk")))
        assertNull(parseUpdate(json(url = RELEASES + "../other.app/a.apk")))
        assertNull(parseUpdate(json(url = RELEASES + "a.apk?x=1")))
        assertNull(parseUpdate(json(url = RELEASES + "a.zip")))
    }

    @Test fun rejectsBadFields() {
        assertNull(parseUpdate(json(sha = "abc")))
        assertNull(parseUpdate(json(sha = hash.replace('0', 'g'))))
        assertNull(parseUpdate(json(size = 0)))
        assertNull(parseUpdate(json(size = 500L * 1024 * 1024)))
        assertNull(parseUpdate(json(code = 0)))
        assertNull(parseUpdate("""{"versionCode":12}"""))
        assertNull(parseUpdate("<html>404</html>"))
    }

    @Test fun uppercaseHashIsAccepted() = assertEquals(hash, parseUpdate(json(sha = hash.uppercase()))!!.sha256)

    @Test fun fileHash() {
        val f = File.createTempFile("upd", ".apk").apply { writeText("abc"); deleteOnExit() }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256(f))
        f.writeText("abd")
        assertNotEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256(f))
    }

    @Test fun installErrorsAreActionable() {
        assertTrue(installError(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE).contains("chữ ký"))
        assertTrue(installError(PackageInstaller.STATUS_FAILURE_ABORTED).contains("huỷ"))
        assertTrue(installError(-999).isNotBlank())
    }
}
