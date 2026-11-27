@file:OptIn(ExperimentalMaterial3Api::class)

package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.DebtEntry
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.data.DepositRow
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.TicketRow
import com.xuannguyen.phonewarranty.logic.WarrantyStatus
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.decodeInspection
import com.xuannguyen.phonewarranty.logic.daysLeft
import com.xuannguyen.phonewarranty.logic.expiresOn
import com.xuannguyen.phonewarranty.logic.millisToDay
import com.xuannguyen.phonewarranty.logic.imeiDisplay
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.phoneDisplay
import com.xuannguyen.phonewarranty.logic.text
import com.xuannguyen.phonewarranty.logic.today
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun DeviceDetailScreen(id: Long, open: (NavKey) -> Unit, onBack: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val row by dbState(null, id) { devices().observeRow(id) }
    val tickets by dbState(emptyList(), id) { repairs().observeForDevice(id) }
    val customerId = row?.device?.customerId
    val balance by dbState(0L, customerId) { customerId?.let { debts().observeBalance(DebtEntry.CUSTOMER, it) } ?: flowOf(0L) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val undoSnack = rememberUndoSnack()
    val r = row ?: return LoadingScreen("Chi tiết máy", onBack)
    val d = r.device
    fun update(change: (Device) -> Device) = scope.launch { db.devices().update(change(d)) }

    val held by dbState(null, id) { deposits().observeHolding(id) }
    var depositing by remember { mutableStateOf(false) }
    DeviceDetailContent(r, r.status(), balance, tickets, today(), open, onBack, onConfirm = { confirm = it }, deposit = held, onDeposit = { depositing = true })
    if (depositing) DepositSheet(d) { depositing = false }

    when (confirm) {
        // Reversible, so no dialog: do it and offer "Hoàn tác".
        "revoke" -> {
            confirm = null
            update { it.copy(revokedAt = System.currentTimeMillis()) }
            undoSnack("Đã thu hồi bảo hành ${d.name}") { db.devices().update(d) }
        }
        "restock" -> ConfirmDialog("Đưa về kho?", "Xóa thông tin bán và khách của máy này để bán lại. Công nợ cũ của khách vẫn giữ.", "Đưa về kho", { confirm = null }) {
            update { it.copy(activatedOn = null, customerId = null, revokedAt = null) }
        }
        "delete" -> ConfirmDialog("Xóa máy?", "Xóa vĩnh viễn ${d.serial} khỏi kho.", "Xóa", { confirm = null }) {
            scope.launch {
                if (db.devices().repairCount(d.id) > 0) message = "Máy đã có phiếu sửa chữa nên không xóa được. Dùng Thu hồi thay thế."
                else { db.devices().delete(d); onBack() }
            }
        }
    }
    message?.let { ConfirmDialog("Không thể xóa", it, "OK", { message = null }) {} }
}

@Composable
fun DeviceDetailContent(
    r: DeviceRow, status: WarrantyStatus, balance: Long, tickets: List<TicketRow>, today: LocalDate,
    open: (NavKey) -> Unit, onBack: () -> Unit, onConfirm: (String) -> Unit,
    deposit: DepositRow? = null, onDeposit: () -> Unit = {},
) {
    val d = r.device
    val list = rememberLazyListState()
    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    Scaffold(
        topBar = {
            BackBar(if (scrolled) d.name else "Chi tiết máy", onBack) {
                IconButton(onClick = { open(DeviceForm(d.id)) }) { Icon(Icons.Default.Edit, "Sửa") }
                if (isOwner()) IconButton(onClick = { onConfirm("delete") }) { Icon(Icons.Default.Delete, "Xóa") }
            }
        },
        bottomBar = {
            if (status == WarrantyStatus.INACTIVE) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                PrimaryButton(onClick = { open(NewOrder(d.id)) }, Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp)) { Text("Bán máy · kích hoạt bảo hành") }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { WarrantyHero(d, status, today) }
            deposit?.let { dp -> item { DepositPanel(dp) } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (status == WarrantyStatus.INACTIVE) {
                        ActionButton("In tem QR", Icons.Default.QrCode2, Modifier.weight(1f)) { open(PrintSlip(d.id)) }
                        if (deposit == null) ActionButton("Nhận cọc", Icons.Default.Savings, Modifier.weight(1f)) { onDeposit() }
                    }
                    else if (status == WarrantyStatus.REVOKED) ActionButton("Đưa về kho", Icons.Default.Undo, Modifier.weight(1f)) { onConfirm("restock") }
                    else {
                        ActionButton("Phiếu BH", Icons.Default.ReceiptLong, Modifier.weight(1f)) { open(PrintSlip(d.id)) }
                        ActionButton("Phiếu sửa", Icons.Default.Build, Modifier.weight(1f)) { open(RepairForm(d.id)) }
                        ActionButton("Đổi máy", Icons.Default.SwapHoriz, Modifier.weight(1f)) { open(Swap(d.id)) }
                        ActionButton("Thu hồi", Icons.Default.Block, Modifier.weight(1f)) { onConfirm("revoke") }
                    }
                }
            }
            if (r.customerName != null) item {
                Panel(Modifier.fillMaxWidth(), onClick = d.customerId?.let { { open(CustomerDetail(it)) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.customerName, 44)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(r.customerName, style = MaterialTheme.typography.titleMedium)
                            if (!r.customerPhone.isNullOrBlank()) Text(phoneDisplay(r.customerPhone), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (balance > 0) Pill("Nợ ${money(balance)}", MaterialTheme.colorScheme.error)
                    }
                    if (!r.customerPhone.isNullOrBlank()) ContactButtons(r.customerPhone, Modifier.fillMaxWidth().padding(top = 12.dp))
                }
            }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    Text("Thông tin", style = MaterialTheme.typography.titleSmall)
                    if (d.imei2.isNotBlank()) InfoRow("IMEI 2", imeiDisplay(d.imei2))
                    r.brand?.takeIf(String::isNotBlank)?.let { InfoRow("Thương hiệu", it) }
                    val cost = canSeeCost()
                    if (cost) InfoRow("Giá nhập", money(d.importPrice))
                    InfoRow("Giá bán", if (d.salePrice > 0) money(d.salePrice) else "Chưa đặt")
                    if (cost && d.salePrice > 0) InfoRow("Lời", money(d.salePrice - d.importPrice), MaterialTheme.colorScheme.tertiary)
                    InfoRow(if (d.source == Device.SOURCE_TRADE_IN) "Ngày thu" else "Ngày nhập kho", millisToDay(d.createdAt))
                    d.usedInfo()?.let { InfoRow("Tình trạng", it) }
                    decodeInspection(d.inspection).filterValues { !it }.keys.takeIf { it.isNotEmpty() }?.let { InfoRow("Lỗi khi kiểm tra", it.joinToString(", "), MaterialTheme.colorScheme.error) }
                    if (d.coverage.isNotBlank()) InfoRow("Gói bảo hành thêm", d.coverage)
                    d.activatedOn?.let { InfoRow("Ngày bán", day(it)) }
                    d.revokedAt?.let { InfoRow("Thu hồi ngày", millisToDay(it)) }
                    if (d.note.isNotBlank()) InfoRow("Ghi chú", d.note)
                }
            }
            if (tickets.isNotEmpty()) {
                item { SectionHeader("Lịch sử sửa chữa (${tickets.size})") }
                items(tickets, key = { it.ticket.id }) { t -> TicketCard(t) { open(RepairDetail(t.ticket.id)) } }
            }
        }
    }
}

@Composable
private fun ActionButton(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) =
    FilledTonalButton(onClick = onClick, modifier = modifier.height(56.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, Modifier.size(20.dp))
            // "Phiếu sửa" didn't fit four-across and lost its second word; shrink instead of wrapping.
            Text(label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium,
                autoSize = TextAutoSize.StepBased(8.sp, MaterialTheme.typography.labelMedium.fontSize))
        }
    }

/** Serial, model and a bar that empties as the warranty runs out: the one thing a shop checks first. */
@Composable
private fun WarrantyHero(d: Device, status: WarrantyStatus, today: LocalDate) {
    val tint = status.color()
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = tint.copy(alpha = 0.12f)) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(d.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                StatusBadge(status)
            }
            CopyableCode(d.serial, MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            val sold = d.activatedOn
            if (sold == null) {
                Text("${d.warrantyDays} ngày bảo hành khi bán", style = MaterialTheme.typography.titleMedium)
            } else {
                val left = daysLeft(sold, d.warrantyDays, today)
                val fraction = if (d.warrantyDays > 0 && status != WarrantyStatus.REVOKED) left.toFloat() / d.warrantyDays else 0f
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(if (status == WarrantyStatus.REVOKED) "Đã thu hồi" else "$left", style = MoneyStyle, color = tint)
                    if (status != WarrantyStatus.REVOKED) Text(" / ${d.warrantyDays} ngày còn lại", Modifier.padding(bottom = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LinearProgressIndicator(progress = { fraction }, Modifier.fillMaxWidth().padding(vertical = 10.dp).height(8.dp), color = tint, trackColor = tint.copy(alpha = 0.2f), drawStopIndicator = {})
                Text("Bán ${day(sold)} · Hết hạn ${expiresOn(sold, d.warrantyDays).text()}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Replace a sold unit with one from stock: the new unit inherits customer and sale date, the old one is revoked. */
@Composable
fun SwapScreen(id: Long, onDone: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val stock by dbState(emptyList(), id) { devices().observeInStock(id) }
    var query by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<Device?>(null) }
    val shown = stock.filter { query.isBlank() || it.serial.contains(query, true) || it.name.contains(query, true) }

    Scaffold(topBar = { BackBar("Đổi sang máy khác", onDone) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SearchField(query, { query = it }, "Tìm máy trong kho") }
            if (shown.isEmpty()) item { EmptyState("Không có máy nào chưa bán trong kho") }
            items(shown, key = { it.id }) { d ->
                Panel(Modifier.fillMaxWidth(), onClick = { target = d }) {
                    Text(d.name, style = MaterialTheme.typography.titleSmall)
                    Text(d.serial, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    target?.let { t ->
        ConfirmDialog("Đổi máy?", "Máy cũ bị thu hồi bảo hành. ${t.serial} nhận khách và ngày bán của máy cũ (thời hạn bảo hành tính tiếp).", "Đổi", { target = null }) {
            scope.launch {
                val old = db.devices().get(id) ?: return@launch
                db.withWriteTransaction {
                    db.devices().update(t.copy(activatedOn = old.activatedOn, customerId = old.customerId, salePrice = old.salePrice, note = listOf(t.note, "Đổi từ ${old.serial}").filter(String::isNotBlank).joinToString("\n")))
                    db.devices().update(old.copy(revokedAt = System.currentTimeMillis(), note = listOf(old.note, "Đã đổi sang ${t.serial}").filter(String::isNotBlank).joinToString("\n")))
                }
                onDone()
            }
        }
    }
}

