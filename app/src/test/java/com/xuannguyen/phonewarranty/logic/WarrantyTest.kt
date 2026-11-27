package com.xuannguyen.phonewarranty.logic

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WarrantyTest {
    private val sold = LocalDate.of(2026, 1, 1)
    private fun status(today: LocalDate, days: Int = 180) = warrantyStatus(sold.toEpochDay(), days, false, today)

    @Test fun boundaries() {
        // 180 days from 1/1 covers through 29/6; 30/6 is the first uncovered day.
        assertEquals(LocalDate.of(2026, 6, 30), expiresOn(sold.toEpochDay(), 180))
        assertEquals(WarrantyStatus.ACTIVE, status(sold))
        assertEquals(WarrantyStatus.ACTIVE, status(LocalDate.of(2026, 6, 22)))   // 8 days left
        assertEquals(WarrantyStatus.EXPIRING, status(LocalDate.of(2026, 6, 23))) // 7 days left
        assertEquals(WarrantyStatus.EXPIRING, status(LocalDate.of(2026, 6, 29))) // last covered day
        assertEquals(WarrantyStatus.EXPIRED, status(LocalDate.of(2026, 6, 30)))
        assertEquals(WarrantyStatus.EXPIRED, status(LocalDate.of(2027, 1, 1)))
        assertEquals(0, daysLeft(sold.toEpochDay(), 180, LocalDate.of(2027, 1, 1)))
    }

    @Test fun zeroDaysMeansNoWarranty() = assertEquals(WarrantyStatus.EXPIRED, status(sold, days = 0))

    @Test fun inactiveAndRevoked() {
        assertEquals(WarrantyStatus.INACTIVE, warrantyStatus(null, 180, false, sold))
        assertEquals(WarrantyStatus.REVOKED, warrantyStatus(sold.toEpochDay(), 180, true, sold))
    }

    @Test fun codeKeyIgnoresSeparatorsAndCase() {
        assertEquals("70139R5XN12206", codeKey("70139/r5xn 12206"))
        assertEquals("866024089231891", codeKey("86602408 923189 1"))
    }

    @Test fun moneyFormatAndParse() {
        assertEquals("23.500.000đ", money(23_500_000))
        assertEquals("0đ", money(0))
        assertEquals("-500đ", money(-500))
        assertEquals(23_500_000L, parseMoney("23.500.000đ"))
        assertEquals(null, parseMoney("abc"))
    }

    @Test fun displayFormats() {
        assertEquals("23.500.000", groupDigits("23500000"))
        assertEquals("500", groupDigits("500"))
        assertEquals("", groupDigits(""))
        assertEquals("0912 345 678", phoneDisplay("0912345678"))
        assertEquals("+84912345678", phoneDisplay("+84912345678"))
        assertEquals("86 602408 923189 1", imeiDisplay("866024089231891"))
        assertEquals("70139/R5XN12206", imeiDisplay("70139/R5XN12206"))
    }

    @Test fun overdue() {
        val today = LocalDate.of(2026, 10, 21)
        assertEquals(3L, overdueDays(today.minusDays(3).toEpochDay(), closed = false, today = today))
        assertEquals(0L, overdueDays(today.toEpochDay(), closed = false, today = today))
        assertEquals(0L, overdueDays(today.minusDays(3).toEpochDay(), closed = true, today = today))
        assertEquals(0L, overdueDays(null, closed = false, today = today))
    }

    @Test fun moneyShortForm() {
        assertEquals("23,5 tr", moneyShort(23_500_000))
        assertEquals("16 tr", moneyShort(16_000_000))
        assertEquals("1,2 tỷ", moneyShort(1_200_000_000))
        assertEquals("500k", moneyShort(500_000))
        assertEquals("-2 tr", moneyShort(-2_000_000))
    }
}
