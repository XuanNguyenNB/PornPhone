package com.xuannguyen.phonewarranty.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.DayClose
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.LineRow
import com.xuannguyen.phonewarranty.data.ShopRepo
import com.xuannguyen.phonewarranty.data.TicketRow
import com.xuannguyen.phonewarranty.logic.AgingBucket
import com.xuannguyen.phonewarranty.logic.ModelProfit
import com.xuannguyen.phonewarranty.logic.PeriodReport
import com.xuannguyen.phonewarranty.logic.TopItem
import com.xuannguyen.phonewarranty.logic.dayCloseSummary
import com.xuannguyen.phonewarranty.logic.dayCloseText
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.moneyShort
import com.xuannguyen.phonewarranty.logic.parseMoney
import com.xuannguyen.phonewarranty.logic.periodReport
import com.xuannguyen.phonewarranty.logic.profitByModel
import com.xuannguyen.phonewarranty.logic.stockAgeDays
import com.xuannguyen.phonewarranty.logic.stockAging
import com.xuannguyen.phonewarranty.logic.today
import com.xuannguyen.phonewarranty.logic.topAccessories
import com.xuannguyen.phonewarranty.print.ZALO_PACKAGE
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

enum class ReportPeriod(val label: String) { TODAY("Hôm nay"), WEEK("7 ngày"), MONTH("Tháng này"), LAST_MONTH("Tháng trước") }

fun ReportPeriod.range(today: LocalDate): Pair<LocalDate, LocalDate> = when (this) {
    ReportPeriod.TODAY -> today to today.plusDays(1)
    ReportPeriod.WEEK -> today.minusDays(6) to today.plusDays(1)
    ReportPeriod.MONTH -> today.withDayOfMonth(1) to today.withDayOfMonth(1).plusMonths(1)
    ReportPeriod.LAST_MONTH -> today.withDayOfMonth(1).minusMonths(1) to today.withDayOfMonth(1)
}

data class ReportData(
    val report: PeriodReport, val models: List<ModelProfit>, val accessories: List<TopItem>,
    val aging: List<AgingBucket>, val oldest: List<DeviceRow>,
)

fun reportData(devices: List<DeviceRow>, tickets: List<TicketRow>, lines: List<LineRow>, categories: Map<Long, String>, period: ReportPeriod, today: LocalDate): ReportData {
    val (from, to) = period.range(today)
    val (aging, oldest) = stockAging(devices, today)
    return ReportData(periodReport(devices, tickets, from, to, lines), profitByModel(devices, categories, from, to), topAccessories(lines, from, to), aging, oldest)
}

@Composable
fun ReportsScreen(open: (NavKey) -> Unit, onBack: () -> Unit) {
    val devices by dbState(emptyList()) { devices().observeRows() }
    val tickets by dbState(emptyList()) { repairs().observeRows() }
    val lines by dbState(emptyList()) { orders().observeLines() }
    val categories by dbState(emptyList()) { categories().observeAll() }
    var period by rememberSaveable { mutableStateOf(ReportPeriod.MONTH) }
    val data = remember(devices, tickets, lines, categories, period) { reportData(devices, tickets, lines, categories.associate { it.id to it.name }, period, today()) }
    ReportsContent(data, period, { period = it }, today(), open, onBack)
}

@Composable
fun ReportsContent(d: ReportData, period: ReportPeriod, onPeriod: (ReportPeriod) -> Unit, today: LocalDate, open: (NavKey) -> Unit, onBack: () -> Unit) =
    Scaffold(topBar = { BackBar("Báo cáo", onBack) }) { pad ->
        val r = d.report
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { QuickChips(ReportPeriod.entries.map { it.label to it }, period, onPeriod) }
            item {
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Doanh thu · ${period.label.lowercase()}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        AutoSizeMoney(money(r.revenue), MaterialTheme.typography.displaySmall, MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            "Lời ${money(r.profit)}" + if (r.revenue > 0) " · ${r.profit * 100 / r.revenue}%" else "",
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    InfoRow("Bán máy · ${r.sold} máy", money(r.saleRevenue))
                    if (r.accessoryRevenue > 0) InfoRow("Phụ kiện", money(r.accessoryRevenue))
                    if (r.otherRevenue > 0) InfoRow("Gói bảo hành & dịch vụ", money(r.otherRevenue))
                    InfoRow("Sửa chữa · ${r.repairs} phiếu", money(r.repairRevenue))
                    if (r.discount > 0) InfoRow("Giảm giá", "−" + money(r.discount), MaterialTheme.colorScheme.error)
                    InfoRow("Giá vốn", (if (r.cost > 0) "−" else "") + money(r.cost))
                }
            }
            item { SectionHeader("Lời theo dòng máy") }
            if (d.models.isEmpty()) item { EmptyState("Chưa bán máy nào trong kỳ này") }
            else item {
                val top = d.models.maxOf { it.profit }.coerceAtLeast(1)
                Panel(Modifier.fillMaxWidth()) {
                    d.models.take(10).forEach { m ->
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(m.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(moneyShort(m.profit), fontWeight = FontWeight.SemiBold, color = if (m.profit >= 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error)
                            }
                            Bar(m.profit.toFloat() / top)
                            Text("${m.sold} máy · doanh thu ${moneyShort(m.revenue)} · lời ${m.marginPercent}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (d.accessories.isNotEmpty()) {
                item { SectionHeader("Phụ kiện bán chạy") }
                item { Panel(Modifier.fillMaxWidth()) { d.accessories.forEach { InfoRow("${it.name} · ${it.qty} cái", money(it.revenue)) } } }
            }
            item { SectionHeader("Máy tồn kho lâu") }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth()) {
                        d.aging.forEach { b ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${b.count}", style = MoneyStyle.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize),
                                    color = if (b == d.aging.last() && b.count > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                                Text(b.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                Text(moneyShort(b.capital), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            items(d.oldest.filter { stockAgeDays(it.device.createdAt, today) > 30 }.take(5), key = { it.device.id }) { row ->
                Panel(Modifier.fillMaxWidth(), onClick = { open(DeviceDetail(row.device.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(row.device.name, style = MaterialTheme.typography.titleSmall)
                            Text("Vốn ${money(row.device.importPrice)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill("${stockAgeDays(row.device.createdAt, today)} ngày", MaterialTheme.colorScheme.error)
                    }
                }
            }
            item {
                FilledTonalButton(onClick = { open(DayCloseKey()) }, Modifier.fillMaxWidth().height(52.dp)) { Text("Chốt sổ cuối ngày") }
            }
        }
    }

@Composable
private fun Bar(fraction: Float) = Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(6.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
    Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
}

// ---------- Day close ----------

private val time = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun DayCloseScreen(initialDay: Long?, onBack: () -> Unit) {
    val context = LocalContext.current
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    var dayValue by rememberSaveable { mutableStateOf(initialDay ?: today().toEpochDay()) }
    val entries by dbState(emptyList(), dayValue) { cash().observeDay(dayValue) }
    val closed by dbState(null, dayValue) { cash().observeClose(dayValue) }
    val firstDay by dbState(null) { cash().observeFirstDay() }
    val shop by remember { ShopRepo.flow(context) }.collectAsStateWithLifecycle(null)
    var counted by remember(dayValue, closed) { mutableStateOf(closed?.countedCash?.toString().orEmpty()) }
    val s = dayCloseSummary(entries)

    DayCloseContent(dayValue, { dayValue = it }, entries, closed, firstDay, counted, { counted = it }, onBack,
        onSave = {
            scope.launch {
                db.cash().close(DayClose(dayValue, s.cashNet, parseMoney(counted) ?: 0, System.currentTimeMillis()))
                snack("Đã chốt sổ")
            }
        },
        onShare = {
            val text = dayCloseText(shop?.name.orEmpty(), dayValue, s, parseMoney(counted))
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            runCatching { context.startActivity(Intent(send).setPackage(ZALO_PACKAGE)) }.onFailure { context.startActivity(Intent.createChooser(send, "Gửi chốt sổ")) }
        })
}

@Composable
fun DayCloseContent(
    dayValue: Long, onDay: (Long) -> Unit, entries: List<CashEntry>, closed: DayClose?, firstDay: Long?,
    counted: String, onCounted: (String) -> Unit, onBack: () -> Unit, onSave: () -> Unit, onShare: () -> Unit,
) {
    val s = dayCloseSummary(entries)
    Scaffold(topBar = { BackBar("Chốt sổ cuối ngày", onBack) }, bottomBar = {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onShare, Modifier.weight(1f).height(52.dp)) { Text("Gửi Zalo") }
                PrimaryButton(onClick = onSave, Modifier.weight(1.4f).height(52.dp)) { Text(if (closed != null) "Chốt lại" else "Chốt sổ") }
            }
        }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { DateField("Ngày", dayValue, { it?.let(onDay) }, Modifier.fillMaxWidth()) }
            if (firstDay == null || dayValue < firstDay) item {
                Text("Sổ thu chi chỉ ghi từ bản cập nhật này trở đi, nên ngày trước đó sẽ trống.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Panel(Modifier.weight(1f)) {
                        Text("Tiền mặt", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AutoSizeMoney(money(s.cashNet), MoneyStyle, MaterialTheme.colorScheme.onSurface)
                        Text("Thu ${moneyShort(s.cashIn)} · chi ${moneyShort(s.cashOut)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Panel(Modifier.weight(1f)) {
                        Text("Chuyển khoản", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        AutoSizeMoney(money(s.transferNet), MoneyStyle, MaterialTheme.colorScheme.onSurface)
                        Text("Thu ${moneyShort(s.transferIn)} · chi ${moneyShort(s.transferOut)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                FormSection("Đối chiếu tiền mặt") {
                    MoneyField("Tiền mặt đếm được", counted, onCounted, Modifier.fillMaxWidth())
                    parseMoney(counted)?.let { c ->
                        val diff = c - s.cashNet
                        Text(if (diff == 0L) "Khớp sổ" else "Chênh lệch ${money(diff)}", color = if (diff == 0L) Color(0xFF2E9D4F) else MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
                    }
                    closed?.let { Text("Đã chốt lúc ${Instant.ofEpochMilli(it.closedAt).atZone(ZoneId.systemDefault()).format(time)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (s.byKind.isNotEmpty()) item {
                Panel(Modifier.fillMaxWidth()) {
                    Text("Theo loại", style = MaterialTheme.typography.titleSmall)
                    s.byKind.forEach { (k, v) -> InfoRow(k, money(v), if (v < 0) MaterialTheme.colorScheme.error else Color.Unspecified) }
                }
            }
            if (entries.isNotEmpty()) item { SectionHeader("Các khoản · ${entries.size}") }
            items(entries, key = { it.id }) { e ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Instant.ofEpochMilli(e.at).atZone(ZoneId.systemDefault()).format(time), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(e.kind, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(listOfNotNull(e.method, e.note, e.byUser).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text((if (e.amount > 0) "+" else "−") + money(kotlin.math.abs(e.amount)), fontWeight = FontWeight.SemiBold,
                        color = if (e.amount > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error)
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

