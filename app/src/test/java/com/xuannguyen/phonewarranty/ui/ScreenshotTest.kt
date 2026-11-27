package com.xuannguyen.phonewarranty.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import com.xuannguyen.phonewarranty.data.Customer
import com.xuannguyen.phonewarranty.data.CustomerRow
import com.xuannguyen.phonewarranty.data.DebtEntry
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.RepairItem
import com.xuannguyen.phonewarranty.data.RepairTicket
import com.xuannguyen.phonewarranty.data.TicketRow
import com.xuannguyen.phonewarranty.logic.RepairStatus
import com.xuannguyen.phonewarranty.logic.codeKey
import com.xuannguyen.phonewarranty.logic.dashboard
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneId

/**
 * Renders key screens with realistic sample data for design review (no device needed).
 * Record with: ./gradlew recordRoborazziDebug — images land in app/build/outputs/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h880dp-xhdpi")
class ScreenshotTest {
    private val today = LocalDate.now()
    private val millis = { d: LocalDate -> d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }

    private val customers = listOf(
        Customer(1, "Nguyễn Văn Phúc", "0912345678", type = "Thân thiết", address = "12 Lê Lợi, Q.1"),
        Customer(2, "Trần Thị Mai", "0987654321"),
        Customer(3, "Lê Hoàng Nam", "0901112233"),
    )

    private fun dev(id: Long, name: String, serial: String, cost: Long, price: Long, soldDaysAgo: Long?, customer: Customer?, brand: String, days: Int = 180, revoked: Boolean = false) = DeviceRow(
        Device(id, serial, codeKey(serial), "", "", null, name, cost, price, days, millis(today.minusDays((soldDaysAgo ?: 3) + 5)), null,
            soldDaysAgo?.let { today.minusDays(it).toEpochDay() }, customer?.id, if (revoked) 1 else null),
        customer?.name, customer?.phone, brand,
    )

    private val devices = listOf(
        dev(1, "Oppo Find X9 Ultra", "866024089231891", 23_500_000, 26_900_000, 0, customers[0], "Oppo"),
        dev(2, "OnePlus 15", "860517088449675", 15_550_000, 16_200_000, 176, customers[1], "OnePlus"),
        dev(3, "Redmi K90", "70139/R5XN12206", 6_900_000, 0, null, null, "Xiaomi"),
        dev(4, "Redmi K90", "70139/R5YV00502", 6_900_000, 7_500_000, 40, customers[2], "Xiaomi"),
        dev(5, "Samsung S26 Ultra", "352906111234565", 24_000_000, 27_500_000, 200, customers[0], "Samsung"),
        dev(6, "iPhone 17 Pro", "358470312345674", 27_000_000, 0, null, null, "Apple"),
    )

    private val tickets = listOf(
        TicketRow(RepairTicket(1, "SC261021001", 2, "860517088449675", 2, today.toEpochDay(), issue = "Màn hình sọc xanh, cảm ứng chập chờn", condition = "Trầy xước", accessories = "Sạc, Ốp lưng", status = RepairStatus.REPAIRING.label, expectedReturn = today.plusDays(2).toEpochDay(), laborFee = 200_000, underWarranty = true), customers[1].name, customers[1].phone, "OnePlus 15", 3_200_000, 2_400_000),
        TicketRow(RepairTicket(2, "SC261020002", 5, "352906111234565", 1, today.minusDays(1).toEpochDay(), issue = "Hao pin nhanh", status = RepairStatus.READY.label, laborFee = 150_000), customers[0].name, customers[0].phone, "Samsung S26 Ultra", 650_000, 420_000),
        TicketRow(RepairTicket(4, "SC261016004", null, "Redmi Note 14", 3, today.minusDays(5).toEpochDay(), issue = "Không nhận sạc", status = RepairStatus.SENT_TO_BRAND.label, expectedReturn = today.minusDays(3).toEpochDay(), laborFee = 150_000), customers[2].name, customers[2].phone, null, 0, 0),
        TicketRow(RepairTicket(3, "SC261015001", null, "iPhone 13", 3, today.minusDays(6).toEpochDay(), issue = "Thay pin", status = RepairStatus.RETURNED.label, closedOn = today.minusDays(5).toEpochDay(), laborFee = 100_000), customers[2].name, customers[2].phone, null, 550_000, 300_000),
    )

    private val customerRows = listOf(
        CustomerRow(customers[0], 6_900_000, 2, 54_400_000, today.toEpochDay()),
        CustomerRow(customers[1], 0, 1, 16_200_000, today.minusDays(176).toEpochDay()),
        CustomerRow(customers[2], 2_500_000, 1, 7_500_000, today.minusDays(40).toEpochDay()),
    )

    private fun shot(name: String, dark: Boolean = false, tabs: Boolean = false, content: @Composable () -> Unit) =
        captureRoboImage("screenshots/$name${if (dark) "_dark" else ""}.png") {
            AppTheme(dark) { if (tabs) WithTabs(content) else content() }
        }

    @Composable
    private fun WithTabs(content: @Composable () -> Unit) = NavigationSuiteScaffold(navigationSuiteItems = {
        listOf("Tổng quan" to Icons.Default.Home, "Kho máy" to Icons.Default.Inventory2, "Quét" to Icons.Default.QrCodeScanner, "Sửa chữa" to Icons.Default.Build, "Thêm" to Icons.Default.MoreHoriz)
            .forEachIndexed { i, (label, icon) -> item(selected = i == 0, onClick = {}, icon = { Icon(icon, null) }, label = { Text(label) }) }
    }) { content() }

    @Test fun home() {
        val dash = dashboard(devices, tickets, today)
        val recent = recentEvents(devices, tickets)
        shot("01_home", tabs = true) { HomeContent(dash, 9_400_000, recent, "Chào buổi sáng", today, partsValue = 2_300_000) {} }
        shot("01_home", dark = true, tabs = true) { HomeContent(dash, 9_400_000, recent, "Chào buổi sáng", today) {} }
    }

    @Test fun devices() {
        shot("02_devices", tabs = true) { DevicesContent(devices, {}) }
        shot("02_devices", dark = true, tabs = true) { DevicesContent(devices, {}) }
    }

    @Test fun deviceDetail() {
        shot("03_device_detail") { DeviceDetailContent(devices[1], devices[1].status(), 2_000_000, tickets.take(1), today, {}, {}, {}) }
        shot("03_device_detail_stock", dark = true) { DeviceDetailContent(devices[2], devices[2].status(), 0, emptyList(), today, {}, {}, {}) }
    }

    @Test fun customers() {
        shot("04_customers") { CustomersContent(customerRows, {}, {}) }
        val ledger = listOf(
            DebtEntry(1, DebtEntry.CUSTOMER, 1, -20_000_000, "Chuyển khoản", 1, null, today.toEpochDay(), "Trả trước"),
            DebtEntry(2, DebtEntry.CUSTOMER, 1, 26_900_000, "", 1, null, today.toEpochDay(), "Mua máy 866024089231891"),
        )
        shot("05_customer_detail") { CustomerDetailContent(customerRows[0], devices.filter { it.device.customerId == 1L }, tickets.filter { it.ticket.customerId == 1L }, ledger, {}, {}, {}, {}) }
    }

    @Test fun repairs() {
        shot("06_repairs", tabs = true) { RepairsContent(tickets, {}) }
        val items = listOf(RepairItem(1, 1, "Thay màn hình AMOLED", null, 1, 3_200_000, 2_400_000))
        shot("07_repair_detail") { RepairDetailContent(tickets[0], items, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
        shot("07_repair_detail", dark = true) { RepairDetailContent(tickets[0], items, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
    }

    @Test fun backup() {
        shot("12_backup") { BackupScreen {} }
        val dash = dashboard(devices, tickets, today)
        shot("01_home_backup_warning", tabs = true) { HomeContent(dash, 9_400_000, recentEvents(devices, tickets), "Chào buổi tối", today, "Dữ liệu chưa được sao lưu. Kết nối Google Drive để không mất khi hỏng máy.") {} }
    }

    @Test fun forms() {
        val t = DeviceTemplate().apply { name = "Oppo Find X9 Ultra 16/512"; importPrice = "23500000"; salePrice = "26900000" }
        shot("13_device_form") { DeviceFormContent("Thêm máy", "866024089231891", {}, "", {}, t, emptyList(), null, {}, {}, {}) }
        val c = CustomerDraft().apply { name = "Nguyễn Văn Phúc"; phone = "0912345678"; type = "Thân thiết" }
        shot("14_customer_form", dark = true) { CustomerFormContent("Khách hàng mới", c, "Tên khách cần ít nhất 2 ký tự", {}, {}) }
    }

    @Test fun scanResults() {
        val found = ScanResult.Found(devices[1].device)
        val missing = ScanResult.NotFound(com.xuannguyen.phonewarranty.logic.ScanCodes(listOf("490154203237518", "490154203237526"), emptyList()))
        val several = ScanResult.Several(listOf(devices[2].device, devices[3].device))
        shot("15_scan_found") { ScanResultContent(found, {}, {}, {}) }
        shot("15_scan_notfound") { ScanResultContent(missing, {}, {}, {}) }
        shot("15_scan_notfound", dark = true) { ScanResultContent(missing, {}, {}, {}) }
        shot("15_scan_several") { ScanResultContent(several, {}, {}, {}) }
    }

    @Test fun largeFont() {
        val dash = dashboard(devices, tickets, today)
        shot("16_home_font130", tabs = true) {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                HomeContent(dash, 1_250_000_000, recentEvents(devices, tickets), "Chào buổi sáng", today, null, "Phúc Mobile") {}
            }
        }
    }

    @Test fun lock() {
        shot("08_lock") { LockContent("Nhập mã PIN", "123", "", false, 0) {} }
        shot("08_lock", dark = true) { LockContent("Nhập mã PIN", "", "Sai mã PIN", false, 0) {} }
    }
}
