package com.xuannguyen.phonewarranty.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaleTest {
    private fun entries(price: Long, paid: Long) = saleDebtEntries(1, 2, "IMEI", price, paid, "Tiền mặt", 0)

    @Test fun fullyPaidHasNoDebt() = assertTrue(entries(16_200_000, 16_200_000).isEmpty())

    @Test fun partialPaymentLeavesRemainder() {
        val rows = entries(16_200_000, 5_000_000)
        assertEquals(2, rows.size)
        assertEquals(11_200_000L, rows.sumOf { it.amount })
    }

    @Test fun nothingPaidIsWholeDebt() = assertEquals(listOf(16_200_000L), entries(16_200_000, 0).map { it.amount })

    @Test(expected = IllegalArgumentException::class)
    fun overpaymentRejected() { entries(100, 200) }
}
