@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.xuannguyen.phonewarranty.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.logic.cashEntry
import com.xuannguyen.phonewarranty.data.RepairItem
import com.xuannguyen.phonewarranty.data.RepairTicket
import com.xuannguyen.phonewarranty.data.TicketRow
import com.xuannguyen.phonewarranty.logic.RECEIVE_METHODS
import com.xuannguyen.phonewarranty.logic.RepairStatus
import com.xuannguyen.phonewarranty.logic.WarrantyStatus
import com.xuannguyen.phonewarranty.logic.chargeEntries
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.imeiDisplay
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.overdueDays
import com.xuannguyen.phonewarranty.logic.phoneDisplay
import com.xuannguyen.phonewarranty.logic.moneyShort
import com.xuannguyen.phonewarranty.logic.parseMoney
import com.xuannguyen.phonewarranty.logic.repairCharge
import com.xuannguyen.phonewarranty.logic.repairCode
import com.xuannguyen.phonewarranty.logic.repairProfit
import com.xuannguyen.phonewarranty.logic.today
import com.xuannguyen.phonewarranty.logic.warrantyStatus
import kotlinx.coroutines.launch

fun RepairStatus.color(): Color = when (this) {
    RepairStatus.RECEIVED -> Color(0xFF3D7BD9)
    RepairStatus.REPAIRING -> Color(0xFFE08A00)
    RepairStatus.SENT_TO_BRAND -> Color(0xFF8E5CC9)
    RepairStatus.READY -> Color(0xFF2E9D4F)
    RepairStatus.RETURNED, RepairStatus.RETURNED_UNFIXED -> Color(0xFF8A7F78)
    RepairStatus.CANCELLED -> Color(0xFFD93025)
}

val TicketRow.charge get() = repairCharge(ticket.laborFee, itemsPrice, ticket.underWarranty)

private enum class TicketFilter(val label: String) { OPEN("Đang mở"), OVERDUE("Quá hẹn"), READY("Chờ trả"), CLOSED("Đã đóng"), ALL("Tất cả") }

val TicketRow.overdue get() = overdueDays(ticket.expectedReturn, RepairStatus.of(ticket.status).closed, today())

@Composable
fun RepairsScreen(open: (NavKey) -> Unit) {
    val rows by dbState(emptyList()) { repairs().observeRows() }
    RepairsContent(rows, open)
}

@Composable
fun RepairsContent(rows: List<TicketRow>, open: (NavKey) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(TicketFilter.OPEN) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    fun TicketRow.matches(f: TicketFilter) = when (f) {
        TicketFilter.OPEN -> !RepairStatus.of(ticket.status).closed
        TicketFilter.OVERDUE -> overdue > 0
        TicketFilter.READY -> ticket.status == RepairStatus.READY.label
        TicketFilter.CLOSED -> RepairStatus.of(ticket.status).closed
        TicketFilter.ALL -> true
    }
    val searched = rows.filter { r ->
        query.isBlank() || listOfNotNull(r.ticket.code, r.ticket.serial, r.deviceName, r.customerName, r.customerPhone).any { it.contains(query, true) }
    }
    val shown = searched.filter { it.matches(filter) }
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            val openCount = rows.count { !RepairStatus.of(it.ticket.status).closed }
            val ready = rows.count { it.ticket.status == RepairStatus.READY.label }
            ScreenTopBar("Sửa chữa", "$openCount phiếu đang mở" + if (ready > 0) " · $ready máy chờ trả" else "", scroll)
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { open(RepairForm()) }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Tiếp nhận máy") }, expanded = scroll.state.collapsedFraction < 0.5f)
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SearchField(query, { query = it }, "Mã phiếu, IMEI, khách...") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TicketFilter.entries.forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text("${f.label} · ${searched.count { it.matches(f) }}") }) }
                }
            }
            if (shown.isEmpty()) item {
                EmptyState(if (rows.isEmpty()) "Chưa có phiếu sửa nào." else "Không có phiếu trong mục này", icon = Icons.Default.Build,
                    action = if (rows.isEmpty()) "Tiếp nhận máy đầu tiên" else null) { open(RepairForm()) }
            }
            items(shown, key = { it.ticket.id }) { t -> TicketCard(t, Modifier.animateItem()) { open(RepairDetail(t.ticket.id)) } }
        }
    }
}

@Composable
fun TicketCard(t: TicketRow, modifier: Modifier = Modifier, onClick: () -> Unit) = Panel(modifier.fillMaxWidth(), onClick = onClick) {
    val status = RepairStatus.of(t.ticket.status)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t.ticket.code, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Pill(status.label, status.color())
    }
    Text(t.deviceName ?: t.ticket.serial.ifBlank { "Máy không rõ" }, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (t.ticket.issue.isNotBlank()) Text(t.ticket.issue, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    // Own line: next to the price it squeezed the customer name into "Lê Hoàng Nam · N…".
    val late = t.overdue
    if (late > 0) Pill("Quá hẹn trả $late ngày", MaterialTheme.colorScheme.error, Modifier.padding(top = 8.dp))
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(listOfNotNull(t.customerName, "Nhận ${day(t.ticket.receivedOn)}").joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (t.ticket.underWarranty) Pill("Bảo hành", WarrantyStatus.ACTIVE.color())
        else if (t.charge > 0) Text(money(t.charge), style = MaterialTheme.typography.titleSmall)
    }
}

// ---------- Intake ----------

private val CONDITIONS = listOf("Trầy xước", "Móp cạnh", "Vỡ màn", "Nứt lưng", "Vào nước", "Không lên nguồn")
private val ACCESSORIES = listOf("Sạc", "Cáp", "Ốp lưng", "Hộp", "Sim", "Thẻ nhớ")

@Composable
fun RepairFormScreen(deviceId: Long?, onCreated: (Long) -> Unit, onBack: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    var device by remember { mutableStateOf<Device?>(null) }
    var serial by remember { mutableStateOf("") }
    val customer = remember { CustomerChoice() }
    var issue by remember { mutableStateOf("") }
    var condition by remember { mutableStateOf(setOf<String>()) }
    var accessories by remember { mutableStateOf(setOf<String>()) }
    var method by remember { mutableStateOf(RECEIVE_METHODS.first()) }
    var expected by remember { mutableStateOf<Long?>(today().plusDays(3).toEpochDay()) }
    var labor by remember { mutableStateOf("") }
    var warranty by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val snack = rememberSnack()

    suspend fun useDevice(d: Device) {
        device = d; serial = d.serial
        warranty = warrantyStatus(d.activatedOn, d.warrantyDays, d.revokedAt != null, today()).let { it == WarrantyStatus.ACTIVE || it == WarrantyStatus.EXPIRING }
        d.customerId?.let { customer.picked = db.customers().get(it) }
    }
    LaunchedEffect(deviceId) { deviceId?.let { db.devices().get(it) }?.let { useDevice(it) } }

    fun save() = scope.launch {
        if (serial.isBlank() && device == null) { error = "Chọn máy hoặc nhập IMEI"; return@launch }
        if (issue.isBlank()) { error = "Nhập lỗi khách báo"; return@launch }
        val received = today()
        var code = ""
        val id = db.withWriteTransaction {
            val customerId = customer.resolve(db)
            db.repairs().insert(
                RepairTicket(
                    code = repairCode(received, db.repairs().countOn(received.toEpochDay())).also { code = it },
                    deviceId = device?.id, serial = serial.trim(), customerId = customerId,
                    receivedOn = received.toEpochDay(), receiveMethod = method, issue = issue.trim(),
                    condition = condition.joinToString(", "), accessories = accessories.joinToString(", "),
                    expectedReturn = expected, laborFee = parseMoney(labor) ?: 0, underWarranty = warranty, note = note.trim(),
                ),
            )
        }
        snack("Đã tạo phiếu $code")
        onCreated(id)
    }
    val leave = rememberLeaveGuard(serial, device?.id, customer.picked?.id, customer.newName, customer.newPhone, issue, condition, accessories, labor, note, ready = deviceId == null || device != null, onLeave = onBack)

    Scaffold(topBar = { BackBar("Tiếp nhận máy sửa", leave) }, bottomBar = { SaveBar(error, "Tạo phiếu") { save() } }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FormSection("Máy") {
                val d = device
                if (d != null) Panel(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Smartphone, null)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(d.name, style = MaterialTheme.typography.titleSmall)
                            Text(imeiDisplay(d.serial), style = MaterialTheme.typography.bodySmall)
                        }
                        if (warranty) Pill("Còn BH", WarrantyStatus.ACTIVE.color())
                        IconButton(onClick = { device = null; serial = "" }) { Icon(Icons.Default.Close, "Bỏ chọn máy") }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { scanning = true }, Modifier.weight(1f)) { Icon(Icons.Default.QrCodeScanner, null, Modifier.size(18.dp)); Text("  Quét *#06#") }
                        OutlinedButton(onClick = { picking = true }, Modifier.weight(1f)) { Text("Chọn máy đã bán") }
                    }
                    TextInput("hoặc nhập IMEI / tên máy khách mang tới", serial, { serial = it })
                }
            }
            FormSection("Khách hàng") { CustomerPicker(customer) }
            FormSection("Tình trạng máy") {
                TextInput("Khách báo lỗi gì? *", issue, { issue = it }, singleLine = false, minLines = 2, placeholder = "Màn hình sọc, hao pin…")
                ChipGroup("Ngoại quan", CONDITIONS, condition) { condition = it }
                ChipGroup("Phụ kiện kèm theo", ACCESSORIES, accessories) { accessories = it }
            }
            FormSection("Hẹn trả & chi phí") {
                Text("Hình thức nhận", style = MaterialTheme.typography.labelLarge)
                QuickChips(RECEIVE_METHODS.map { it to it }, method) { method = it }
                DateField("Hẹn trả máy", expected, { expected = it }, Modifier.fillMaxWidth(), clearable = true)
                QuickChips(listOf("Trong ngày" to 0L, "1 ngày" to 1L, "3 ngày" to 3L, "1 tuần" to 7L).map { (l, n) -> l to today().plusDays(n).toEpochDay() }, expected) { expected = it }
                MoneyField("Tiền công dự kiến", labor, { labor = it }, Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Sửa theo bảo hành", style = MaterialTheme.typography.titleSmall)
                        Text("Linh kiện miễn phí, chỉ tính tiền công", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = warranty, onCheckedChange = { warranty = it })
                }
            }
            FormSection("Ghi chú") { TextInput("Mật khẩu màn hình, lưu ý của khách…", note, { note = it }, singleLine = false, minLines = 2) }
        }
    }

    if (scanning) ScanDialog("Quét máy khách mang tới", onClose = { scanning = false }, onCodes = { codes ->
        scanning = false
        scope.launch {
            val found = db.lookup(codes).firstOrNull()
            if (found != null) useDevice(found) else serial = codes.imeis.firstOrNull() ?: codes.serials.first()
        }
    })
    if (picking) {
        val all by dbState(emptyList()) { devices().observeRows() }
        PickerDialog("Chọn máy", all.filter { it.device.activatedOn != null }, { "${it.device.name} · ${it.device.serial}" + (it.customerName?.let { n -> " · $n" } ?: "") }, { picking = false }) {
            picking = false
            scope.launch { useDevice(it.device) }
        }
    }
}

@Composable
private fun ChipGroup(label: String, options: List<String>, selected: Set<String>, onChange: (Set<String>) -> Unit) = Column {
    Text(label, style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = o in selected, onClick = { onChange(if (o in selected) selected - o else selected + o) }, label = { Text(o) }) }
    }
}

// ---------- Detail ----------

@Composable
fun RepairDetailScreen(id: Long, open: (NavKey) -> Unit, onBack: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val row by dbState(null, id) { repairs().observeRow(id) }
    val items by dbState(emptyList(), id) { repairs().observeItems(id) }
    var sheet by remember { mutableStateOf<String?>(null) }
    val haptic = LocalHapticFeedback.current
    val snack = rememberSnack()
    val undoSnack = rememberUndoSnack()
    val t = row ?: return LoadingScreen("Phiếu sửa", onBack)
    fun setStatus(s: RepairStatus) = scope.launch {
        db.repairs().update(t.ticket.copy(status = s.label, closedOn = if (s.closed) today().toEpochDay() else null))
    }

    RepairDetailContent(
        t, items, open, onBack,
        onStatus = { sheet = "status" },
        onReady = { setStatus(RepairStatus.READY) },
        onReturn = { sheet = "return" },
        onAddItem = { sheet = "item" },
        onDeleteItem = { item ->
            scope.launch { db.repairs().deleteItem(item) }
            undoSnack("Đã xóa ${item.description}") { db.repairs().insertItem(item) }
        },
        onLabor = { sheet = "labor" },
        onCancel = { setStatus(RepairStatus.CANCELLED) },
    )

    when (sheet) {
        "status" -> StatusSheet(RepairStatus.of(t.ticket.status), { sheet = null }) { s ->
            sheet = if (s == RepairStatus.RETURNED) "return" else { setStatus(s); null }
        }
        "item" -> ItemSheet({ sheet = null }) { item -> scope.launch { db.repairs().insertItem(item.copy(ticketId = t.ticket.id)) }; sheet = null }
        "labor" -> LaborSheet(t.ticket.laborFee, { sheet = null }) { fee -> scope.launch { db.repairs().update(t.ticket.copy(laborFee = fee)) }; sheet = null }
        "return" -> ReturnSheet(t, { sheet = null }) { paid, method ->
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            scope.launch {
                val now = today().toEpochDay()
                db.withWriteTransaction {
                    t.ticket.customerId?.let { cid ->
                        chargeEntries(cid, t.charge, paid, method, now, "Sửa chữa ${t.ticket.code}", deviceId = t.ticket.deviceId, ticketId = t.ticket.id).forEach { db.debts().insert(it) }
                    }
                    db.repairs().update(t.ticket.copy(status = RepairStatus.RETURNED.label, closedOn = now))
                    if (paid > 0) db.cash().insert(cashEntry(paid, method, CashEntry.REPAIR, ticketId = t.ticket.id, customerId = t.ticket.customerId, deviceId = t.ticket.deviceId, note = t.ticket.code))
                }
            }
            snack(if (paid < t.charge) "Đã trả máy · ghi nợ ${money(t.charge - paid)}" else "Đã trả máy · thu ${money(paid)}")
            sheet = null
        }
    }
}

@Composable
fun RepairDetailContent(
    t: TicketRow, items: List<RepairItem>, open: (NavKey) -> Unit, onBack: () -> Unit,
    onStatus: () -> Unit, onReady: () -> Unit, onReturn: () -> Unit, onAddItem: () -> Unit,
    onDeleteItem: (RepairItem) -> Unit, onLabor: () -> Unit, onCancel: () -> Unit,
) {
    val tk = t.ticket
    val status = RepairStatus.of(tk.status)
    var menu by remember { mutableStateOf(false) }
    Scaffold(
        topBar = {
            BackBar("Phiếu ${tk.code}", onBack) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Thêm") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("Đổi trạng thái") }, onClick = { menu = false; onStatus() })
                        if (!status.closed) DropdownMenuItem(text = { Text("Hủy phiếu") }, onClick = { menu = false; onCancel() })
                    }
                }
            }
        },
        bottomBar = {
            if (!status.closed) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onStatus, Modifier.weight(1f).height(52.dp)) { Text("Trạng thái") }
                    if (status == RepairStatus.READY) PrimaryButton(onClick = onReturn, Modifier.weight(1.6f).height(52.dp)) { Text("Trả máy & thu tiền") }
                    else PrimaryButton(onClick = onReady, Modifier.weight(1.6f).height(52.dp)) { Text("Báo sửa xong") }
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { StatusTrack(status) }
            item {
                Panel(Modifier.fillMaxWidth(), onClick = tk.deviceId?.let { { open(DeviceDetail(it)) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Smartphone, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(t.deviceName ?: "Máy ngoài", style = MaterialTheme.typography.titleSmall)
                            CopyableCode(tk.serial, MaterialTheme.typography.bodySmall)
                        }
                        if (tk.underWarranty) Pill("Bảo hành", WarrantyStatus.ACTIVE.color())
                    }
                    if (tk.issue.isNotBlank()) {
                        Text("Khách báo lỗi", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(tk.issue, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Hạng mục sửa chữa", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        if (!status.closed) IconButton(onClick = onAddItem) { Icon(Icons.Default.Add, "Thêm hạng mục") }
                    }
                    if (items.isEmpty()) Text("Chưa có hạng mục. Thêm linh kiện thay hoặc công việc đã làm.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    items.forEach { item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.description, style = MaterialTheme.typography.bodyMedium)
                                Text((if (item.qty > 1) "${item.qty} × ${moneyShort(item.price)} · " else "") + if (canSeeCost()) "vốn ${moneyShort(item.cost)}" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(money(item.price * item.qty), fontWeight = FontWeight.SemiBold)
                            if (!status.closed) IconButton(onClick = { onDeleteItem(item) }) { Icon(Icons.Default.Close, "Xóa ${item.description}", Modifier.size(18.dp)) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(onClick = { if (!status.closed) onLabor() }, color = Color.Transparent, shape = MaterialTheme.shapes.small) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Tiền công", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!status.closed) Icon(Icons.Default.Edit, "Sửa tiền công", Modifier.padding(start = 6.dp).size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.weight(1f))
                            Text(money(tk.laborFee), fontWeight = FontWeight.Medium)
                        }
                    }
                    if (tk.underWarranty && t.itemsPrice > 0) InfoRow("Linh kiện (bảo hành)", "−" + money(t.itemsPrice), WarrantyStatus.ACTIVE.color())
                    InfoRow("Khách trả", money(t.charge))
                    val profit = repairProfit(tk.laborFee, t.itemsPrice, t.itemsCost, tk.underWarranty)
                    if (canSeeCost()) InfoRow(if (profit < 0) "Chi phí bảo hành" else "Lời", money(profit), if (profit < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                }
            }
            if (t.customerName != null) item {
                Panel(Modifier.fillMaxWidth(), onClick = tk.customerId?.let { { open(CustomerDetail(it)) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(t.customerName, 40)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(t.customerName, style = MaterialTheme.typography.titleSmall)
                            t.customerPhone?.let { Text(phoneDisplay(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    if (!t.customerPhone.isNullOrBlank()) ContactButtons(t.customerPhone, Modifier.fillMaxWidth().padding(top = 12.dp))
                }
            }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    Text("Thông tin tiếp nhận", style = MaterialTheme.typography.titleSmall)
                    if (tk.condition.isNotBlank()) InfoRow("Ngoại quan", tk.condition)
                    if (tk.accessories.isNotBlank()) InfoRow("Phụ kiện", tk.accessories)
                    InfoRow("Hình thức", tk.receiveMethod)
                    InfoRow("Ngày nhận", day(tk.receivedOn))
                    tk.byUser?.let { InfoRow("Người nhận máy", it) }
                    tk.expectedReturn?.let { InfoRow("Hẹn trả", day(it)) }
                    tk.closedOn?.let { InfoRow("Đóng phiếu", day(it)) }
                    if (tk.note.isNotBlank()) InfoRow("Ghi chú", tk.note)
                }
            }
        }
    }
}

/** Horizontal progress of the main path; side states (sent to brand, cancelled) show as their own pill. */
@Composable
private fun StatusTrack(current: RepairStatus) {
    val path = listOf(RepairStatus.RECEIVED, RepairStatus.REPAIRING, RepairStatus.READY, RepairStatus.RETURNED)
    val reached = when (current) {
        RepairStatus.SENT_TO_BRAND -> 1
        RepairStatus.RETURNED_UNFIXED, RepairStatus.CANCELLED -> -1
        else -> path.indexOf(current)
    }
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tiến độ", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Pill(current.label, current.color())
        }
        if (reached >= 0) Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.Top) {
            path.forEachIndexed { i, s ->
                val done = i <= reached
                val color by animateColorAsState(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest, label = "step")
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(6.dp).padding(horizontal = 2.dp).background(color, CircleShape))
                    Text(s.label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun StatusSheet(current: RepairStatus, onDismiss: () -> Unit, onPick: (RepairStatus) -> Unit) =
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Chuyển trạng thái", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            RepairStatus.entries.forEach { s ->
                Surface(onClick = { onPick(s) }, shape = MaterialTheme.shapes.medium, color = if (s == current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).background(s.color(), CircleShape))
                        Text(s.label, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }

@Composable
private fun ItemSheet(onDismiss: () -> Unit, onAdd: (RepairItem) -> Unit) {
    var description by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Thêm hạng mục", style = MaterialTheme.typography.titleLarge)
            TextInput("Linh kiện / công việc *", description, { description = it }, placeholder = "Thay màn hình, thay pin...")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField("Giá thu khách", price, { price = it }, Modifier.weight(1f))
                if (canSeeCost()) MoneyField("Giá vốn", cost, { cost = it }, Modifier.weight(1f))
            }
            NumberField("Số lượng", qty, { qty = it }, Modifier.fillMaxWidth())
            PrimaryButton(
                onClick = { onAdd(RepairItem(ticketId = 0, description = description.trim(), qty = qty.toIntOrNull()?.coerceAtLeast(1) ?: 1, price = parseMoney(price) ?: 0, cost = parseMoney(cost) ?: 0)) },
                enabled = description.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Thêm") }
        }
    }
}

@Composable
private fun LaborSheet(current: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var fee by remember { mutableStateOf(current.takeIf { it > 0 }?.toString() ?: "") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Tiền công", style = MaterialTheme.typography.titleLarge)
            MoneyField("Tiền công", fee, { fee = it }, Modifier.fillMaxWidth())
            PrimaryButton(onClick = { onSave(parseMoney(fee) ?: 0) }, Modifier.fillMaxWidth().height(52.dp)) { Text("Lưu") }
        }
    }
}

/** Hand the phone back and take the money; anything unpaid goes on the customer's tab. */
@Composable
private fun ReturnSheet(t: TicketRow, onDismiss: () -> Unit, onConfirm: (paid: Long, method: String) -> Unit) {
    val charge = t.charge
    var paid by remember { mutableStateOf(charge.toString()) }
    var method by remember { mutableStateOf(PAY_METHODS.first()) }
    val value = parseMoney(paid) ?: 0
    val canOwe = t.ticket.customerId != null
    val error = when {
        value > charge -> "Nhiều hơn số phải trả"
        value < charge && !canOwe -> "Phiếu chưa có khách nên không ghi nợ được, hãy thu đủ"
        else -> null
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Trả máy · ${t.ticket.code}", style = MaterialTheme.typography.titleLarge)
            Text("Khách phải trả", color = MaterialTheme.colorScheme.onSurfaceVariant)
            AutoSizeMoney(money(charge), MaterialTheme.typography.displaySmall, MaterialTheme.colorScheme.onSurface)
            if (charge > 0) {
                MoneyField("Khách đưa", paid, { paid = it }, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PAY_METHODS.forEach { m -> FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) }) }
                }
                if (value < charge && canOwe) Text("Ghi nợ ${money(charge - value)}", color = MaterialTheme.colorScheme.error)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PrimaryButton(onClick = { onConfirm(value, method) }, enabled = error == null, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Xác nhận trả máy") }
        }
    }
}
