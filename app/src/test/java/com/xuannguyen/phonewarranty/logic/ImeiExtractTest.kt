package com.xuannguyen.phonewarranty.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImeiExtractTest {
    @Test fun luhn() {
        assertTrue(luhnValid("866024089231891")) // real IMEIs from the shop's Qranty list
        assertTrue(luhnValid("860517088449675"))
        assertFalse(luhnValid("866024089231892"))
    }

    @Test fun oppoStyleTwoLines() {
        val codes = extractCodes("IMEI1: 866024089231891\nIMEI2: 866024089231909\nMEID: A0000123456789")
        assertEquals(listOf("866024089231891", "866024089231909"), codes.imeis)
    }

    @Test fun samsungStyleWithSlashesAndSerial() {
        val codes = extractCodes("IMEI (slot 1)\n352906/11/123456/5\nIMEI (slot 2)\n35847031 234567 4\nS/N R5XN12206")
        assertEquals(listOf("352906111234565", "358470312345674"), codes.imeis)
        assertEquals(listOf("R5XN12206"), codes.serials)
    }

    @Test fun xiaomiStyleBothImeisOnOneLine() {
        assertEquals(listOf("490154203237518", "866024089231909"), extractCodes("490154203237518 866024089231909").imeis)
    }

    @Test fun boxLabelsFromShop() {
        // OCR of real box labels (OPPO Find X9, Honor Magic9, Xiaomi 17 Pro Max), Chinese text garbled as ML Kit Latin reads it.
        val oppo = extractCodes("OPPO Find X9\n12GB | 256GB\nIMEI1: 869098085194417\nCMIIT ID: 25C44PC2K473\nIMEI2: 869098085194409\nS/N: 3B161X004F700000\n6 932169 384209")
        assertEquals(listOf("869098085194417", "869098085194409"), oppo.imeis)
        val honor = extractCodes("6 942785 116115\nIMEI1:861711083474213\nIMEI2:861711083517284\nS/N:A57V026911003611\nCMIIT ID: 26C441RYV064")
        assertEquals(listOf("861711083474213", "861711083517284"), honor.imeis)
        val xiaomi = extractCodes("SN: 69698/F5WK00149\nIMEl1: 865221073388049\nIMEl2: 865221073388056\n6 9 3 2 5 5 4 4 5 9 1 0 9")
        assertEquals(listOf("865221073388049", "865221073388056"), xiaomi.imeis)
    }

    @Test fun labelsOrderBarcodesReadOutOfOrder() {
        // Barcodes come first in arbitrary order; only IMEI2's label was read, IMEI1 still lands first.
        val codes = extractCodes("869098085194409\n6932169384209\n869098085194417\nIMEI2: 869098085194409")
        assertEquals(listOf("869098085194417", "869098085194409"), codes.imeis)
        // Label on the line above the number, IMEI2 read before IMEI1.
        assertEquals(listOf("352906111234565", "358470312345674"), extractCodes("IMEI (slot 2)\n358470312345674\nIMEI (slot 1)\n352906111234565").imeis)
    }

    @Test fun lookAlikeLettersInsideNumbers() {
        assertEquals(listOf("869098085194417", "869098085194409"), extractCodes("IMEI1: 8690980851944l7\nIMEI2: 8690980851944O9").imeis)
        // Serials keep their letters.
        assertEquals(listOf("3B161X004F700000"), extractCodes("S/N: 3B161X004F700000").serials)
    }

    @Test fun iphoneLabels() = assertEquals(
        listOf("352906111234565", "358470312345674"),
        extractCodes("IMEI2 35847031 234567 4\nIMEI/MEID 35 290611 123456 5").imeis,
    )

    @Test fun loneImei2IsFlagged() {
        assertTrue(extractCodes("IMEI2: 869098085194409").imei2Only)
        assertFalse(extractCodes("IMEI1: 869098085194417\nIMEI2: 869098085194409").imei2Only)
        assertFalse(extractCodes("869098085194409").imei2Only) // unlabelled: may be a single-IMEI phone
    }

    @Test fun misreadDigitIsDropped() {
        // OCR read 1 as 7 in the last group: Luhn fails, so nothing is reported.
        assertTrue(extractCodes("IMEI1: 866024089231897").imeis.isEmpty())
    }

    @Test fun longNumbersAreNotImeis() {
        assertTrue(extractCodes("Mã đơn 8660240892318912345").imeis.isEmpty())
        assertTrue(extractCodes("0912345678").isEmpty())
    }

    @Test fun storedSerialFormat() = assertEquals(listOf("70139R5XN12206"), extractCodes("70139/R5XN12206").serials)

    @Test fun batchScanAppendsAndCompletesImei2() {
        val one = ScanCodes(listOf("866024089231891"), emptyList())
        val both = ScanCodes(listOf("866024089231891", "866024089231909"), emptyList())
        val other = ScanCodes(listOf("490154203237518"), emptyList())
        val a = appendScanLine("", one)!!
        assertEquals("866024089231891", a)
        assertEquals(null, appendScanLine(a, one)) // same phone still in view
        val b = appendScanLine(a, both)!!
        assertEquals("866024089231891 866024089231909", b)
        assertEquals(null, appendScanLine(b, both))
        assertEquals("866024089231891 866024089231909\n490154203237518", appendScanLine(b, other))
    }

    @Test fun batchScanFallsBackToSerial() =
        assertEquals("R5XN12206", appendScanLine("", ScanCodes(emptyList(), listOf("R5XN12206"))))

    @Test fun stableIntersection() {
        val a = ScanCodes(listOf("1", "2"), listOf("X"))
        val b = ScanCodes(listOf("2", "3"), listOf("X", "Y"))
        assertEquals(ScanCodes(listOf("2"), listOf("X")), a intersect b)
    }
}
