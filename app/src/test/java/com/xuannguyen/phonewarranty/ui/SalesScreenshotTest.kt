package com.xuannguyen.phonewarranty.ui

import androidx.compose.runtime.Composable
import com.github.takahirom.roborazzi.captureRoboImage
import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.Customer
import com.xuannguyen.phonewarranty.data.Deposit
import com.xuannguyen.phonewarranty.data.DepositRow
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.Installment
import com.xuannguyen.phonewarranty.data.InstallmentRow
import com.xuannguyen.phonewarranty.data.LineRow
import com.xuannguyen.phonewarranty.data.Part
import com.xuannguyen.phonewarranty.data.PartRow
import com.xuannguyen.phonewarranty.data.SaleLine
import com.xuannguyen.phonewarranty.logic.CASH
import com.xuannguyen.phonewarranty.logic.DepositStatus
import com.xuannguyen.phonewarranty.logic.INSPECTION_ITEMS
import com.xuannguyen.phonewarranty.logic.LineKind
import com.xuannguyen.phonewarranty.logic.codeKey
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

/** Screens of the v2 sales features with sample data, for design review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h880dp-xhdpi")
class SalesScreenshotTest {
    private val today = LocalDate.now()
    private val ms = { d: LocalDate -> d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) =
        captureRoboImage("screenshots/$name${if (dark) "_dark" else ""}.png") { AppTheme(dark) { content() } }

    private fun dev(id: Long, name: String, serial: String, cost: Long, price: Long, created: LocalDate, sold: LocalDate? = null, cat: Long? = null) =
        DeviceRow(Device(id, serial, codeKey(serial), name = name, categoryId = cat, importPrice = cost, salePrice = price, createdAt = ms(created), activatedOn = sold?.toEpochDay()), null, null, null)

    @Test fun order() {
        Cart.clear()
        Cart.customer.picked = Customer(1, "Nguyễn Văn Phúc", "0912345678")
        Cart.addDevice(Device(1, "866024089231891", "866024089231891", name = "Oppo Find X9 Ultra 16/512", importPrice = 23_500_000, salePrice = 26_900_000, createdAt = 0))
        Cart.addPart(1, "Cường lực Oppo X9", 150_000, 40_000, 12)
        Cart.addPart(1, "Cường lực Oppo X9", 150_000, 40_000, 12)
        Cart.add(CartLine(0, LineKind.PLAN, "Gia hạn bảo hành +12 tháng", 1, 500_000, 0, device = Cart.lines.first().device, extraDays = 365))
        Cart.add(CartLine(0, LineKind.TRADE_IN, "iPhone 13 128GB", 1, 6_500_000, 6_500_000, device = Device(serial = "352906111234565", serialKey = "352906111234565", name = "iPhone 13", createdAt = 0)))
        Cart.discount = "200000"
        Cart.mode = PayMode.INSTALLMENT
        Cart.paid = "5000000"
        shot("20_order") { OrderContent(null, {}, {}, {}, {}, {}) }
        Cart.clear()
    }

    @Test fun tradeIn() {
        val d = TradeInDraft().apply {
            serial = "352906111234565"; name = "iPhone 13 128GB"; battery = "86"; accountRemoved = true; price = "6500000"; salePrice = "8200000"
            INSPECTION_ITEMS.forEach { checks[it] = true }; checks["Face ID / Vân tay"] = false
        }
        shot("21_trade_in") { TradeInContent(d, forOrder = true, onBack = {}, onSave = {}, onScan = {}) {} }
    }

    @Test fun installments() {
        fun row(id: Long, seq: Int, due: LocalDate, paid: Long, name: String) = InstallmentRow(
            Installment(id, 1, 1, seq, 6, due.toEpochDay(), 3_334_000, paid, if (paid > 0) due.toEpochDay() else null), name, "0912345678", "DH261021001", "Oppo Find X9 Ultra",
        )
        val rows = listOf(row(1, 1, today.minusDays(3), 0, "Trần Thị Mai"), row(2, 2, today.plusDays(1), 0, "Nguyễn Văn Phúc"), row(3, 3, today.plusDays(30), 0, "Lê Hoàng Nam"))
        shot("22_installments") { InstallmentsContent(rows, {}, {}, {}) }
    }

    @Test fun deposits() {
        val rows = listOf(
            DepositRow(Deposit(1, 1, 1, 2_000_000, CASH, today.toEpochDay(), today.plusDays(2).toEpochDay(), DepositStatus.HOLDING.name), "Trần Thị Mai", "0987654321", "iPhone 17 Pro 256GB", "358470312345674"),
            DepositRow(Deposit(2, 2, 2, 1_000_000, CASH, today.minusDays(5).toEpochDay(), today.minusDays(2).toEpochDay(), DepositStatus.HOLDING.name), "Lê Hoàng Nam", "0901112233", "Redmi K90", "70139/R5XN12206"),
        )
        shot("23_deposits") { DepositsContent(rows, {}) {} }
    }

    @Test fun reports() {
        val devices = listOf(
            dev(1, "Oppo X9 đen", "1", 20_000_000, 23_000_000, today.minusDays(10), today, cat = 1),
            dev(2, "Oppo X9 trắng", "2", 20_000_000, 22_500_000, today.minusDays(9), today, cat = 1),
            dev(3, "Redmi K90", "3", 6_900_000, 7_500_000, today.minusDays(40), today),
            dev(4, "iPhone 13", "4", 6_500_000, 0, today.minusDays(75)),
            dev(5, "Samsung A56", "5", 7_000_000, 0, today.minusDays(130)),
        )
        val lines = listOf(LineRow(SaleLine(1, 1, LineKind.ACCESSORY.name, "Cường lực Oppo X9", 3, 150_000, 40_000), today.toEpochDay(), 200_000))
        val data = reportData(devices, emptyList(), lines, mapOf(1L to "Oppo Find X9"), ReportPeriod.MONTH, today)
        shot("24_reports") { ReportsContent(data, ReportPeriod.MONTH, {}, today, {}, {}) }
    }

    @Test fun dayClose() {
        val now = System.currentTimeMillis()
        val e = listOf(
            CashEntry(1, today.toEpochDay(), now, 27_000_000, CASH, CashEntry.SALE, note = "DH261021001"),
            CashEntry(2, today.toEpochDay(), now - 3_600_000, 2_000_000, "Chuyển khoản", CashEntry.DEPOSIT, note = "iPhone 17 Pro"),
            CashEntry(3, today.toEpochDay(), now - 7_200_000, -6_500_000, CASH, CashEntry.TRADE_IN, note = "iPhone 13"),
        )
        shot("25_day_close") { DayCloseContent(today.toEpochDay(), {}, e, null, today.toEpochDay(), "20000000", {}, {}, {}, {}) }
    }

    @Test fun parts() {
        val rows = listOf(
            PartRow(Part(1, "Cường lực Oppo X9", "8936000000011", 150_000, 40_000, 5), 12),
            PartRow(Part(2, "Sạc nhanh 33W", "", 290_000, 120_000, 3), 2),
            PartRow(Part(3, "Màn hình iPhone 13", "", 2_500_000, 1_800_000, 1, Part.KIND_SPARE), 1),
        )
        shot("26_parts") { PartsContent(rows, {}, {}, {}, {}, {}) }
    }
}
