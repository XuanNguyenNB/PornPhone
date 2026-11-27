package com.xuannguyen.phonewarranty.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VietQrTest {
    @Test fun crcMatchesCcittFalseCheckValue() = assertEquals(0x29B1, crc16("123456789"))

    @Test fun payloadWithAmountAndNote() {
        val qr = vietQr("970436", "0123456789", 150_000, "ĐH261021001")
        val body = "000201010212" + "3854" + "0010A000000727" + "0124" + "0006970436" + "01100123456789" + "0208QRIBFTTA" +
            "5303704" + "5406150000" + "5802VN" + "6215" + "0811DH261021001" + "6304"
        assertTrue(qr.startsWith(body))
        assertEquals(crc16(body).toString(16).uppercase().padStart(4, '0'), qr.removePrefix(body))
    }

    @Test fun noAmountIsStaticQr() {
        val qr = vietQr("970422", "999", 0, "")
        assertTrue(qr.startsWith("000201010211"))
        assertTrue("54" !in qr.substringAfter("5303704").take(2))
    }

    @Test fun noteDropsAccentsAndSymbols() {
        assertEquals("Coc Tran Mai Oppo X9", transferNote("Cọc · Trần Mai / Oppo X9"))
        assertEquals("Tra gop ky 1 Nguyen Van P", transferNote("Trả góp kỳ 1 Nguyễn Văn Phúc Samsung"))
    }
}
