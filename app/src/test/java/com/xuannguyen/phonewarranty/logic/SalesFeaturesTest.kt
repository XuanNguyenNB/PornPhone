package com.xuannguyen.phonewarranty.logic

import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.LineRow
import com.xuannguyen.phonewarranty.data.SaleLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SalesFeaturesTest {
    private val today = LocalDate.of(2026, 10, 21)

    // ---------- order ----------

    @Test fun orderWithTradeInDiscountAndDeposit() {
        val t = orderTotals(
            listOf(
                LineAmount(LineKind.DEVICE, 1, 26_900_000, 23_500_000),
                LineAmount(LineKind.ACCESSORY, 2, 150_000, 40_000),
                LineAmount(LineKind.PLAN, 1, 500_000, 0),
                LineAmount(LineKind.TRADE_IN, 1, 8_000_000, 8_000_000),
            ),
            discount = 200_000, deposit = 1_000_000,
        )
        assertEquals(27_700_000L, t.subtotal)
        assertEquals(8_000_000L, t.tradeIn)
        assertEquals(27_700_000L - 8_000_000 - 200_000 - 1_000_000, t.due)
        assertEquals(27_500_000L, t.revenue)          // trade-in is a purchase, not revenue
        assertEquals(23_580_000L, t.cost)
        assertEquals(3_920_000L, t.profit)
    }

    @Test fun tradeInWorthMoreMeansShopPays() =
        assertEquals(-1_000_000L, orderTotals(listOf(LineAmount(LineKind.DEVICE, 1, 5_000_000, 4_000_000), LineAmount(LineKind.TRADE_IN, 1, 6_000_000, 6_000_000)), 0, 0).due)

    @Test fun orderCodeIsDailySequence() = assertEquals("DH261021012", orderCode(today, 11))

    // ---------- installments ----------

    @Test fun scheduleRoundsUpAndLastTakesRest() {
        val s = installmentSchedule(10_000_000, 3, today.plusMonths(1))
        assertEquals(listOf(3_334_000L, 3_334_000L, 3_332_000L), s.map { it.amount })
        assertEquals(10_000_000L, s.sumOf { it.amount })
        assertEquals(listOf(LocalDate.of(2026, 11, 21), LocalDate.of(2026, 12, 21), LocalDate.of(2027, 1, 21)), s.map { it.dueOn })
    }

    @Test fun scheduleWithFee() {
        val s = installmentSchedule(12_000_000, 6, today, feePercent = 5.0)
        assertEquals(12_600_000L, s.sumOf { it.amount })
        assertTrue(s.all { it.amount > 0 })
    }

    @Test fun tinyAmountNeverLeavesEmptyLastPeriod() {
        val s = installmentSchedule(2_500, 3, today)
        assertEquals(2_500L, s.sumOf { it.amount })
        assertTrue(s.all { it.amount >= 0 })
        assertTrue(s.last().amount > 0)
    }

    @Test fun paymentFillsOldestFirst() {
        val (applied, left) = allocatePayment(listOf(Open(1, 1_000_000), Open(2, 1_000_000), Open(3, 1_000_000)), 1_500_000)
        assertEquals(mapOf(1L to 1_000_000L, 2L to 500_000L), applied)
        assertEquals(0L, left)
        assertEquals(500_000L, allocatePayment(listOf(Open(1, 100_000)), 600_000).second)
    }

    @Test fun installmentStates() {
        val d = today.toEpochDay()
        assertEquals(InstallmentState.PAID, installmentState(d - 5, 100, 100, today))
        assertEquals(InstallmentState.OVERDUE, installmentState(d - 1, 100, 50, today))
        assertEquals(InstallmentState.DUE_SOON, installmentState(d + 2, 100, 0, today))
        assertEquals(InstallmentState.UPCOMING, installmentState(d + 3, 100, 0, today))
    }

    @Test fun reminderText() = assertTrue(installmentMessage("Mai", "OnePlus 15", 2, 6, 2_700_000, today.toEpochDay(), "Phúc Mobile").contains("kỳ 2/6"))

    // ---------- deposit ----------

    @Test fun depositExpiry() {
        assertFalse(depositExpired(DepositStatus.HOLDING, today.toEpochDay(), today))
        assertTrue(depositExpired(DepositStatus.HOLDING, today.toEpochDay() - 1, today))
        assertFalse(depositExpired(DepositStatus.USED, today.toEpochDay() - 9, today))
    }

    // ---------- inspection ----------

    @Test fun inspectionRoundTripAndGrade() {
        val r = INSPECTION_ITEMS.associateWith { true } + ("Face ID / Vân tay" to false)
        assertEquals(r, decodeInspection(encodeInspection(r)))
        assertEquals("95%", suggestGrade(r, 95))
        assertEquals("99%", suggestGrade(INSPECTION_ITEMS.associateWith { true }, 92))
        assertEquals("97%", suggestGrade(INSPECTION_ITEMS.associateWith { true }, 82))
        assertEquals("Máy lỗi", suggestGrade(r + ("Loa / Mic" to false), 100))
    }

    // ---------- reports ----------

    private fun millis(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun dev(id: Long, name: String, cat: Long?, cost: Long, price: Long, sold: LocalDate?, created: LocalDate = today) =
        DeviceRow(Device(id = id, serial = "S$id", serialKey = "S$id", name = name, categoryId = cat, importPrice = cost, salePrice = price, createdAt = millis(created), activatedOn = sold?.toEpochDay()), null, null, null)

    @Test fun profitGroupedByCategoryThenName() {
        val ds = listOf(
            dev(1, "Oppo X9 đen", 1, 20_000_000, 23_000_000, today),
            dev(2, "Oppo X9 trắng", 1, 20_000_000, 22_000_000, today),
            dev(3, "Redmi K90", null, 6_000_000, 6_500_000, today),
            dev(4, "Redmi K90", null, 6_000_000, 0, null),
        )
        val r = profitByModel(ds, mapOf(1L to "Oppo Find X9"), today.withDayOfMonth(1), today.plusDays(1))
        assertEquals(listOf("Oppo Find X9", "Redmi K90"), r.map { it.name })
        assertEquals(2, r[0].sold); assertEquals(5_000_000L, r[0].profit); assertEquals(11, r[0].marginPercent)
    }

    @Test fun agingBuckets() {
        val ds = listOf(
            dev(1, "A", null, 1_000_000, 0, null, today.minusDays(5)),
            dev(2, "B", null, 2_000_000, 0, null, today.minusDays(45)),
            dev(3, "C", null, 3_000_000, 0, null, today.minusDays(120)),
            dev(4, "D", null, 9_000_000, 9_500_000, today, today.minusDays(200)),   // sold: not stock
        )
        val (buckets, oldest) = stockAging(ds, today)
        assertEquals(listOf(1, 1, 0, 1), buckets.map { it.count })
        assertEquals(3_000_000L, buckets.last().capital)
        assertEquals(listOf(3L, 2L, 1L), oldest.map { it.device.id })
    }

    @Test fun accessoriesAndDiscountInPeriodReport() {
        val line = { id: Long, order: Long, kind: LineKind, qty: Int, price: Long, cost: Long, disc: Long ->
            LineRow(SaleLine(id, order, kind.name, "x", qty, price, cost), today.toEpochDay(), disc)
        }
        val lines = listOf(
            line(1, 1, LineKind.DEVICE, 1, 10_000_000, 8_000_000, 100_000),
            line(2, 1, LineKind.ACCESSORY, 2, 100_000, 30_000, 100_000),
            line(3, 1, LineKind.PLAN, 1, 300_000, 0, 100_000),
        )
        val r = periodReport(listOf(dev(1, "M", null, 8_000_000, 10_000_000, today)), emptyList(), today, today.plusDays(1), lines)
        assertEquals(200_000L, r.accessoryRevenue); assertEquals(60_000L, r.accessoryCost)
        assertEquals(300_000L, r.otherRevenue); assertEquals(100_000L, r.discount)
        assertEquals(10_400_000L, r.revenue)
        assertEquals(2_340_000L, r.profit)
        assertEquals(listOf(TopItem("x", 2, 200_000)), topAccessories(lines, today, today.plusDays(1)))
    }

    @Test fun dayClose() {
        fun e(amount: Long, method: String, kind: String) = CashEntry(day = 0, at = 0, amount = amount, method = method, kind = kind)
        val s = dayCloseSummary(listOf(
            e(5_000_000, CASH, CashEntry.SALE), e(2_000_000, "Chuyển khoản", CashEntry.SALE),
            e(-3_000_000, CASH, CashEntry.TRADE_IN), e(500_000, CASH, CashEntry.DEBT),
        ))
        assertEquals(5_500_000L, s.cashIn); assertEquals(3_000_000L, s.cashOut); assertEquals(2_500_000L, s.cashNet)
        assertEquals(2_000_000L, s.transferNet)
        assertEquals(CashEntry.SALE to 7_000_000L, s.byKind.first())
    }

    @Test fun dayCloseMessage() {
        val s = dayCloseSummary(listOf(CashEntry(day = 0, at = 0, amount = 1_000_000, method = CASH, kind = CashEntry.SALE)))
        val text = dayCloseText("Phúc Mobile", today.toEpochDay(), s, 900_000)
        assertTrue(text.startsWith("CHỐT SỔ 21/10/2026 · Phúc Mobile"))
        assertTrue(text.endsWith("chênh lệch -100.000đ"))
    }
}

class DebtPaymentInstallmentsTest {
    private val open = listOf(Open(1, 2_000_000), Open(2, 2_000_000))

    @Test fun otherDebtIsPaidFirst() =
        org.junit.Assert.assertEquals(mapOf(1L to 500_000L), debtPaymentToInstallments(4_500_000, open, 1_000_000))

    @Test fun onlyOtherDebtLeavesInstallmentsAlone() =
        org.junit.Assert.assertEquals(emptyMap<Long, Long>(), debtPaymentToInstallments(4_500_000, open, 500_000))

    @Test fun payingEverythingClosesAllPeriods() =
        org.junit.Assert.assertEquals(mapOf(1L to 2_000_000L, 2L to 2_000_000L), debtPaymentToInstallments(4_000_000, open, 4_000_000))
}
