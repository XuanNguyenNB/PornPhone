package com.xuannguyen.phonewarranty.ui

import java.time.temporal.ChronoUnit
import androidx.compose.material.icons.filled.WorkspacePremium
import com.xuannguyen.phonewarranty.license.Plan
import com.xuannguyen.phonewarranty.license.Licensing
import com.xuannguyen.phonewarranty.logic.partsStockValue
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.SystemUpdate
import com.xuannguyen.phonewarranty.update.Updater
import com.xuannguyen.phonewarranty.sync.Sync
import androidx.compose.runtime.getValue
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.backup.BackupManager
import com.xuannguyen.phonewarranty.backup.Todo
import com.xuannguyen.phonewarranty.logic.InstallmentState
import com.xuannguyen.phonewarranty.data.ShopRepo
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.TicketRow
import com.xuannguyen.phonewarranty.logic.Dashboard
import com.xuannguyen.phonewarranty.logic.WarrantyStatus
import com.xuannguyen.phonewarranty.logic.daysLeft
import com.xuannguyen.phonewarranty.logic.dashboard
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.moneyShort
import com.xuannguyen.phonewarranty.logic.today
import java.time.LocalDate
import java.time.LocalTime

data class RecentEvent(val icon: ImageVector, val title: String, val subtitle: String, val day: Long, val target: NavKey)

fun recentEvents(devices: List<DeviceRow>, tickets: List<TicketRow>, limit: Int = 6): List<RecentEvent> {
    val sales = devices.filter { it.device.activatedOn != null && it.device.revokedAt == null }.map {
        RecentEvent(Icons.Default.PointOfSale, "Bán ${it.device.name}", listOfNotNull(it.customerName, money(it.device.salePrice)).joinToString(" · "), it.device.activatedOn!!, DeviceDetail(it.device.id))
    }
    val repairs = tickets.map {
        RecentEvent(Icons.Default.Build, "Phiếu ${it.ticket.code} · ${it.ticket.status}", listOfNotNull(it.deviceName ?: it.ticket.serial, it.customerName).joinToString(" · "), it.ticket.closedOn ?: it.ticket.receivedOn, RepairDetail(it.ticket.id))
    }
    return (sales + repairs).sortedByDescending { it.day }.take(limit)
}

fun greeting(now: LocalTime = LocalTime.now()) = when (now.hour) {
    in 4..10 -> "Chào buổi sáng"
    in 11..13 -> "Chào buổi trưa"
    in 14..17 -> "Chào buổi chiều"
    else -> "Chào buổi tối"
}

@Composable
fun HomeScreen(open: (NavKey) -> Unit) {
    val devices by dbState(emptyList()) { devices().observeRows() }
    val tickets by dbState(emptyList()) { repairs().observeRows() }
    val receivable by dbState(0L) { stats().observeReceivable() }
    val lines by dbState(emptyList()) { orders().observeLines() }
    val installments by dbState(emptyList()) { installments().observeRows() }
    val deposits by dbState(emptyList()) { deposits().observeRows() }
    val parts by dbState(emptyList()) { parts().observeRows() }
    // Cost prices are the owner's: staff see stock counts, not the money in them.
    val partsValue = if (canSeeCost()) partsStockValue(parts) else null
    val dash = remember(devices, tickets, lines) { dashboard(devices, tickets, today(), lines) }
    val recent = remember(devices, tickets) { recentEvents(devices, tickets) }
    val context = LocalContext.current
    val app = context.applicationContext as App
    val backup by remember { BackupManager.state(context) }.collectAsStateWithLifecycle(null)
    // Not in blank mode: a "not backed up" nag there would hint that real data exists somewhere. Staff can't act on it.
    val warning = backup?.takeIf { !app.decoy && devices.isNotEmpty() && isOwner() }?.let { b ->
        when {
            !b.connected -> "Dữ liệu chưa được sao lưu. Kết nối Google Drive để không mất khi hỏng máy."
            b.syncing && b.syncError.isNotEmpty() -> "Lỗi đồng bộ: ${b.syncError}"
            System.currentTimeMillis() - b.lastBackupAt > 3 * 86_400_000L -> "Đã hơn 3 ngày chưa sao lưu Drive" + if (b.lastError.isNotEmpty()) " · ${b.lastError}" else ""
            else -> null
        }
    }
    val shop by remember { ShopRepo.flow(context) }.collectAsStateWithLifecycle(null)
    val todo = Todo(
        installments.count { it.state == InstallmentState.DUE_SOON }, installments.count { it.state == InstallmentState.OVERDUE },
        deposits.count { it.expired },
    ).takeIf { !it.isEmpty && !app.decoy }
    val synced = backup?.takeIf { it.syncing && !app.decoy }?.let { b ->
        if (Sync.running) "Đang đồng bộ…" else if (b.lastSyncAt > 0) "Đã đồng bộ ${backupTime(b.lastSyncAt).substringBefore(' ')}" else null
    }
    val update by Updater.state.collectAsStateWithLifecycle()
    val plan by remember { Licensing.observe(app) }.collectAsStateWithLifecycle(null)
    // Owner only, last 30 days: a nudge to renew before sync and the stock cap come back.
    val proEnding = (plan as? Plan.Pro)?.takeIf { isOwner() && !app.decoy && ChronoUnit.DAYS.between(today(), it.until) <= 30 }?.let { p ->
        (if (p.early) "Pro tặng shop cũ" else "Gói Pro") + " hết hạn ${p.until.dayOfMonth}/${p.until.monthValue}/${p.until.year} · chạm để gia hạn"
    }
    var updating by rememberSaveable { mutableStateOf(false) }
    if (updating) UpdateSheet { updating = false }
    HomeContent(dash, receivable, recent, greeting(), today(), warning, shop?.name.orEmpty(), todo, synced, update.available?.versionName, { updating = true }, partsValue, proEnding, { ProGate.sheet = true }, open)
}

@Composable
fun HomeContent(dash: Dashboard, receivable: Long, recent: List<RecentEvent>, greeting: String, today: LocalDate, backupWarning: String? = null, shopName: String = "", todo: Todo? = null, synced: String? = null, update: String? = null, onUpdate: () -> Unit = {}, partsValue: Long? = null, proEnding: String? = null, onPro: () -> Unit = {}, open: (NavKey) -> Unit) {
    val context = LocalContext.current
    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(Modifier.padding(vertical = 8.dp)) {
                Text("$greeting 👋", style = MaterialTheme.typography.headlineSmall)
                Text(listOf(shopName, "Hôm nay ${day(today.toEpochDay())}").filter(String::isNotBlank).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                synced?.let {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(Color(0xFF2E9D4F), CircleShape))
                        Text("  $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (backupWarning != null) item {
            Panel(Modifier.fillMaxWidth(), onClick = { open(DataBackup) }, color = MaterialTheme.colorScheme.errorContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CloudOff, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                    Text(backupWarning, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
        item { RevenueHero(dash, today) { open(Reports) } }
        item {
            Row(Modifier.fillMaxWidth()) {
                QuickAction("Quét", Icons.Default.QrCodeScanner, Modifier.weight(1f)) { open(Scan) }
                QuickAction("Bán hàng", Icons.Default.PointOfSale, Modifier.weight(1f)) { open(NewOrder()) }
                QuickAction("Phiếu sửa", Icons.Default.Build, Modifier.weight(1f)) { open(RepairForm()) }
                QuickAction("Khách hàng", Icons.Default.People, Modifier.weight(1f)) { open(Customers) }
            }
        }
        if (proEnding != null) item {
            Panel(Modifier.fillMaxWidth(), onClick = onPro, color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.WorkspacePremium, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(proEnding, Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
        if (update != null) item {
            Panel(Modifier.fillMaxWidth(), onClick = onUpdate, color = MaterialTheme.colorScheme.primaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.SystemUpdate, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("Có bản cập nhật $update · chạm để cài", Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
        if (todo != null) item {
            Panel(Modifier.fillMaxWidth(), onClick = { open(if (todo.dueSoon + todo.overdue > 0) Installments else Deposits) }, color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CalendarMonth, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(todo.text(), Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
        if (dash.readyRepairs > 0) item {
            Panel(Modifier.fillMaxWidth(), onClick = { open(Repairs) }, color = MaterialTheme.colorScheme.tertiaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Build, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Text("${dash.readyRepairs} máy đã sửa xong, chờ khách lấy", Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                }
            }
        }
        if (dash.expiringSoon.isNotEmpty()) {
            item { SectionHeader("Sắp hết bảo hành", action = "Xem tất cả") { open(DeviceList(WarrantyStatus.EXPIRING.name)) } }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    dash.expiringSoon.take(5).forEachIndexed { i, row ->
                        if (i > 0) Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(row.customerName ?: row.device.name, 40)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(row.customerName ?: "Khách lẻ", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${row.device.name} · còn ${daysLeft(row.device.activatedOn!!, row.device.warrantyDays, today)} ngày", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            val phone = row.customerPhone
                            if (!phone.isNullOrBlank()) FilledTonalIconButton(onClick = { context.dial(phone) }) { Icon(Icons.Default.Call, "Gọi ${row.customerName}") }
                        }
                    }
                }
            }
        }
        item { SectionHeader("Tình trạng máy") }
        item {
            Panel(Modifier.fillMaxWidth()) {
                // Short labels: four columns on a 360dp phone leave ~70dp each. With large system fonts, 2×2 instead.
                val cells = listOf(WarrantyStatus.INACTIVE to "Trong kho", WarrantyStatus.ACTIVE to "Còn BH", WarrantyStatus.EXPIRING to "Sắp hết", WarrantyStatus.EXPIRED to "Hết hạn")
                val perRow = if (LocalDensity.current.fontScale > 1.15f) 2 else 4
                cells.chunked(perRow).forEach { rowCells ->
                    Row(Modifier.fillMaxWidth()) {
                        rowCells.forEach { (s, short) ->
                            Surface(onClick = { open(DeviceList(s.name)) }, color = Color.Transparent, shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f)) {
                                Column(Modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("${dash.statusCounts[s] ?: 0}", style = MoneyStyle.copy(fontSize = MaterialTheme.typography.headlineSmall.fontSize))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(8.dp).background(s.color(), CircleShape))
                                        Text(" $short", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // Null for staff: [partsValue] is only computed for those who may see cost prices.
        if (partsValue != null) item {
            Panel(Modifier.fillMaxWidth(), onClick = { open(DeviceList(WarrantyStatus.INACTIVE.name)) }) {
                TileHeader("Vốn trong kho", Icons.Default.Inventory2, MaterialTheme.colorScheme.primary)
                Text(money(dash.stockValue + partsValue), style = MoneyStyle)
                Text(
                    "${dash.stockCount} máy: ${moneyShort(dash.stockValue)} · Phụ kiện, linh kiện: ${moneyShort(partsValue)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Panel(Modifier.weight(1f), onClick = { open(Debts) }) {
                    TileHeader("Khách còn nợ", Icons.Default.People, MaterialTheme.colorScheme.error)
                    Text(moneyShort(receivable), style = MoneyStyle)
                }
                Panel(Modifier.weight(1f), onClick = { open(Repairs) }) {
                    TileHeader("Đang sửa", Icons.Default.Build, MaterialTheme.colorScheme.tertiary)
                    Text("${dash.openRepairs} phiếu", style = MoneyStyle)
                }
            }
        }
        item { SectionHeader("Hoạt động gần đây") }
        if (recent.isEmpty()) item { EmptyState("Bán máy hoặc tạo phiếu sửa, hoạt động sẽ hiện ở đây.", icon = Icons.Default.Verified) }
        else item {
            Panel(Modifier.fillMaxWidth()) {
                recent.forEachIndexed { i, e ->
                    if (i > 0) Spacer(Modifier.height(4.dp))
                    Surface(onClick = { open(e.target) }, color = Color.Transparent, shape = MaterialTheme.shapes.small) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(e.icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(e.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(e.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(relativeDay(e.day, today), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

fun relativeDay(epochDay: Long, today: LocalDate): String = when (val diff = today.toEpochDay() - epochDay) {
    0L -> "Hôm nay"
    1L -> "Hôm qua"
    in 2..6 -> "$diff ngày trước"
    else -> day(epochDay)
}

@Composable
private fun RevenueHero(dash: Dashboard, today: LocalDate, onOpen: () -> Unit) {
    val month = dash.month
    val last = dash.lastMonth.revenue
    val owner = canSeeCost()
    Surface(onClick = onOpen, enabled = owner, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(20.dp)) {
            Text("Doanh thu tháng ${today.monthValue}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            AutoSizeMoney(money(month.revenue), MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"), MaterialTheme.colorScheme.onPrimaryContainer)
            if (last > 0) {
                val pct = ((month.revenue - last) * 100 / last).toInt()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (pct >= 0) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(" ${if (pct >= 0) "+" else ""}$pct% so với tháng trước", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Spacer(Modifier.height(16.dp))
            Row {
                if (owner) HeroFigure("Lời", moneyShort(month.profit), Modifier.weight(1f))
                HeroFigure("Máy bán", "${month.sold}", Modifier.weight(1f))
                HeroFigure("Hôm nay", moneyShort(dash.today.revenue), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun HeroFigure(label: String, value: String, modifier: Modifier) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
    Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) = Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
    FilledTonalIconButton(
        onClick = onClick, modifier = Modifier.size(60.dp), shape = MaterialTheme.shapes.large,
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.primary),
    ) { Icon(icon, label, Modifier.size(26.dp)) }
    // Two lines allowed: with large system fonts "Khách hàng" must wrap, not get clipped.
    Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center)
}

@Composable
private fun TileHeader(label: String, icon: ImageVector, tint: Color) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(18.dp), tint = tint)
    Text(" $label", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}
