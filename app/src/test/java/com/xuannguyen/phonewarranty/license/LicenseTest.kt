package com.xuannguyen.phonewarranty.license

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.time.LocalDate
import java.util.Base64

class LicenseTest {
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val pub = Base64.getEncoder().encodeToString(keys.public.encoded)
    private val url = Base64.getUrlEncoder().withoutPadding()

    /** Same format as tools/license.sh issue. */
    private fun issue(payload: String): String {
        val sig = Signature.getInstance("SHA256withECDSA").run { initSign(keys.private); update(payload.toByteArray()); sign() }
        return "PP1-${url.encodeToString(payload.toByteArray())}.${url.encodeToString(sig)}"
    }

    private val today = LocalDate.of(2027, 3, 1)
    private val before = EARLY_SHOP_CUTOFF - 1
    private val after = EARLY_SHOP_CUTOFF + 1

    @Test fun validCode() {
        val l = parseLicense(issue("1|shop@gmail.com|2027-10-22"), pub)!!
        assertEquals(License("shop@gmail.com", LocalDate.of(2027, 10, 22)), l)
        // Pasted from Zalo with line breaks.
        assertNotNull(parseLicense(issue("1|shop@gmail.com|2027-10-22").chunked(40).joinToString("\n "), pub))
    }

    @Test fun tamperedOrForeignCodesFail() {
        val code = issue("1|shop@gmail.com|2027-10-22")
        val forged = "PP1-" + url.encodeToString("1|shop@gmail.com|2099-10-22".toByteArray()) + "." + code.substringAfter('.')
        assertNull(parseLicense(forged, pub))
        val otherKey = Base64.getEncoder().encodeToString(KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair().public.encoded)
        assertNull(parseLicense(code, otherKey))
        assertNull(parseLicense("PP1-abc", pub))
        assertNull(parseLicense("hello", pub))
        assertNull(parseLicense(issue("2|shop@gmail.com|2027-10-22"), pub))
        assertNull(parseLicense(issue("1|shop@gmail.com|ngày mai"), pub))
    }

    /** A code made by tools/license.sh with the real key: proves openssl and the app agree on the format. */
    @Test fun codeFromToolVerifiesWithShippedKey() = assertEquals(
        License("test@example.com", LocalDate.of(2027, 10, 22)),
        parseLicense("PP1-MXx0ZXN0QGV4YW1wbGUuY29tfDIwMjctMTAtMjI.MEYCIQDTmnZ4zpw16Wt2x6Q-W0NCV3nwaHI-xURqpCEXRqc5vQIhAOIl5DLloz6-ATqod_j83LbxEZmiyoK-UvpxBnNmHcjr"),
    )

    @Test fun licenseNeedsMatchingDriveAndDate() {
        val l = License("shop@gmail.com", LocalDate.of(2027, 10, 22))
        assertEquals(Plan.Pro(l.expires, early = false), planFor(l, "Shop@Gmail.com", after, today))
        assertEquals(Plan.Free, planFor(l, "other@gmail.com", after, today))
        assertEquals(Plan.Free, planFor(l, "", after, today))
        assertTrue(planFor(l, "shop@gmail.com", after, l.expires).isPro) // last day still counts
        assertEquals(Plan.Free, planFor(l, "shop@gmail.com", after, l.expires.plusDays(1)))
    }

    @Test fun earlyShopsGetProUntilYearEnd() {
        val dec = LocalDate.of(2026, 12, 31)
        assertEquals(Plan.Pro(EARLY_SHOP_UNTIL, early = true), planFor(null, "", before, LocalDate.of(2026, 11, 1)))
        assertTrue(planFor(null, "", before, dec).isPro)
        assertEquals(Plan.Free, planFor(null, "", before, dec.plusDays(1)))
        assertEquals(Plan.Free, planFor(null, "", after, LocalDate.of(2026, 11, 1))) // new shop
        assertEquals(Plan.Free, planFor(null, "", null, LocalDate.of(2026, 11, 1))) // no phones yet
        // A bought licence running past the gift wins.
        val l = License("shop@gmail.com", LocalDate.of(2027, 10, 22))
        assertEquals(Plan.Pro(l.expires, early = false), planFor(l, "shop@gmail.com", before, LocalDate.of(2026, 11, 1)))
    }

    @Test fun stockLimit() {
        assertTrue(canAddToStock(Plan.Free, 19))
        assertFalse(canAddToStock(Plan.Free, 20))
        assertFalse(canAddToStock(Plan.Free, 21))
        assertTrue(canAddToStock(Plan.Free, 15, adding = 5))
        assertFalse(canAddToStock(Plan.Free, 15, adding = 6))
        assertTrue(canAddToStock(Plan.Pro(today, early = false), 500, adding = 50))
        assertEquals(0, freeSlots(25))
        assertEquals(5, freeSlots(15))
    }

    @Test fun activationErrors() {
        val code = issue("1|shop@gmail.com|2027-10-22")
        assertNull(activationError(code, "shop@gmail.com", today, pub))
        assertTrue(activationError(code, "", today, pub)!!.contains("Kết nối Google Drive"))
        assertTrue(activationError(code, "x@gmail.com", today, pub)!!.contains("shop@gmail.com"))
        assertTrue(activationError(code, "shop@gmail.com", LocalDate.of(2027, 10, 23), pub)!!.contains("hết hạn"))
        assertTrue(activationError("rác", "shop@gmail.com", today, pub)!!.contains("PP1-"))
    }
}
