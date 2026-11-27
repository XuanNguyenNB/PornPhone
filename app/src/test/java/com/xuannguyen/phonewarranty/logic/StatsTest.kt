package com.xuannguyen.phonewarranty.logic

import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.Part
import com.xuannguyen.phonewarranty.data.PartRow
import com.xuannguyen.phonewarranty.data.RepairTicket
import com.xuannguyen.phonewarranty.data.TicketRow
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class StatsTest {
    private val today = LocalDate.of(2026, 10, 21)
    private fun device(id: Long, sold: LocalDate?, price: Long = 10_000_000, cost: Long = 8_000_000, revoked: Boolean = false, days: Int = 180) =
        DeviceRow(Device(id = id, serial = "S$id", serialKey = "S$id", name = "M", importPrice = cost, salePrice = price, warrantyDays = days,
            createdAt = 0, activatedOn = sold?.toEpochDay(), revokedAt = if (revoked) 1 else null), null, null, null)
    private fun ticket(status: RepairStatus, closed: LocalDate?, labor: Long, price: Long, cost: Long, warranty: Boolean = false) =
        TicketRow(RepairTicket(code = "x", receivedOn = 0, status = status.label, closedOn = closed?.toEpochDay(), laborFee = labor, underWarranty = warranty), null, null, null, price, cost)

    @Test fun monthReportCountsSalesAndReturnedRepairs() {
        val devices = listOf(
            device(1, today),
            device(2, today.withDayOfMonth(1)),
            device(3, today.minusMonths(1)),          // last month
            device(4, today, revoked = true),         // swapped away: not a sale
            device(5, null),                          // in stock
        )
        val tickets = listOf(
            ticket(RepairStatus.RETURNED, today, labor = 200_000, price = 500_000, cost = 300_000),
            ticket(RepairStatus.RETURNED, today, labor = 100_000, price = 900_000, cost = 600_000, warranty = true), // parts free
            ticket(RepairStatus.READY, null, labor = 999, price = 999, cost = 1),               // not returned yet
            ticket(RepairStatus.CANCELLED, today, labor = 999, price = 999, cost = 1),
        )
        val d = dashboard(devices, tickets, today)
        assertEquals(2, d.month.sold)
        assertEquals(20_000_000L, d.month.saleRevenue)
        assertEquals(800_000L, d.month.repairRevenue)               // 200k+500k, then 100k labor only
        assertEquals(4_000_000L + 800_000L - 900_000L, d.month.profit)
        assertEquals(1, d.today.sold)
        assertEquals(1, d.lastMonth.sold)
        assertEquals(1, d.stockCount)
        assertEquals(8_000_000L, d.stockValue)
        assertEquals(1, d.openRepairs)
        assertEquals(1, d.readyRepairs)
    }

    @Test fun expiringSortedBySoonest() {
        val a = device(1, today.minusDays(178))  // 2 days left
        val b = device(2, today.minusDays(175))  // 5 days left
        val c = device(3, today.minusDays(10))   // plenty left
        assertEquals(listOf(1L, 2L), dashboard(listOf(b, c, a), emptyList(), today).expiringSoon.map { it.device.id })
    }

    @Test fun repairCodeIsDailySequence() = assertEquals("SC261021003", repairCode(today, 2))

    @Test fun paymentCannotExceedBalance() {
        assertEquals(-300L, paymentEntry(1, 500, 300, "Tiền mặt", 0, "").amount)
        runCatching { paymentEntry(1, 500, 600, "Tiền mặt", 0, "") }.let { assert(it.isFailure) }
    }

    @Test fun partsStockValueCountsShelfStockAtCost() {
        val parts = listOf(
            PartRow(Part(name = "Sạc", cost = 50_000), stock = 10),
            PartRow(Part(name = "Màn hình", cost = 900_000, kind = Part.KIND_SPARE), stock = 2),
            PartRow(Part(name = "Ốp", cost = 20_000), stock = -3), // sold before stock-in was entered
        )
        assertEquals(2_300_000L, partsStockValue(parts))
    }
}
