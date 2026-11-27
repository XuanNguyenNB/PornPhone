@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.xuannguyen.phonewarranty.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.data.PartRow
import com.xuannguyen.phonewarranty.logic.LineKind
import com.xuannguyen.phonewarranty.logic.WARRANTY_PLANS
import com.xuannguyen.phonewarranty.logic.WarrantyPlan
import com.xuannguyen.phonewarranty.logic.WarrantyStatus
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.imeiDisplay
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.parseMoney
import kotlinx.coroutines.launch

enum class OrderSheet { DEVICE, PART, PLAN }

@Composable
fun OrderScreen(initialDeviceId: Long?, open: (NavKey) -> Unit, onBack: () -> Unit, onSaved: (Long) -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    var sheet by remember { mutableStateOf<OrderSheet?>(null) }
    var editing by remember { mutableStateOf<CartLine?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var heldWarning by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(initialDeviceId) { initialDeviceId?.let { db.devices().get(it) }?.let { Cart.addDevice(it) } }

    // A phone on deposit: auto-apply when the right customer buys it, warn when someone else does.
    val deviceIds = Cart.lines.filter { it.kind == LineKind.DEVICE }.mapNotNull { it.device?.id }
    LaunchedEffect(deviceIds, Cart.customer.picked?.id) {
        heldWarning = null
        Cart.deposit = null
        for (id in deviceIds) {
            val dep = db.deposits().holding(id) ?: continue
            if (Cart.customer.isEmpty) Cart.customer.picked = db.customers().get(dep.customerId)
            if (Cart.customer.picked?.id == dep.customerId) Cart.deposit = dep
            else heldWarning = "Máy ${Cart.lines.first { it.device?.id == id }.description} đang được khách khác đặt cọc. Kiểm tra trước khi bán."
        }
    }

    val leave = { if (Cart.isEmpty) onBack() else confirmLeave = true }
    BackHandler(enabled = !Cart.isEmpty) { confirmLeave = true }

    fun save() {
        if (Cart.error() != null || saving) return
        saving = true
        scope.launch {
            val id = Cart.save(db)
            snack("Đã tạo đơn · ${money(Cart.totals().due)}")
            Cart.clear()
            saving = false
            onSaved(id)
        }
    }

    OrderContent(heldWarning, { sheet = it }, { open(TradeIn(forOrder = true)) }, { editing = it }, leave, ::save)

    when (sheet) {
        OrderSheet.DEVICE -> DevicePickerSheet({ sheet = null }) { Cart.addDevice(it); sheet = null }
        OrderSheet.PART -> PartPickerSheet { sheet = null }
        OrderSheet.PLAN -> PlanSheet { sheet = null }
        null -> {}
    }
    editing?.let { l ->
        PriceSheet(l.description, l.price, { editing = null }) { Cart.setPrice(l.key, it); editing = null }
    }
    if (confirmLeave) ConfirmDialog("Bỏ đơn đang tạo?", "Các sản phẩm đã chọn sẽ bị xóa khỏi đơn.", "Bỏ đơn", { confirmLeave = false }) { Cart.clear(); onBack() }
}

/** Stateless body of the order screen; the cart itself lives in [Cart]. */
@Composable
fun OrderContent(heldWarning: String?, onSheet: (OrderSheet) -> Unit, onTradeIn: () -> Unit, onEdit: (CartLine) -> Unit, onLeave: () -> Unit, onSave: () -> Unit) {
    val t = Cart.totals()
    val saveLabel = when {
        t.due < 0 -> "Hoàn tất · trả khách ${money(-t.due)}"
        Cart.mode == PayMode.FULL -> "Thu ${money(t.due)} · hoàn tất"
        else -> "Thu ${money(Cart.paidNow())} · hoàn tất"
    }
    Scaffold(topBar = { BackBar("Đơn bán hàng", onLeave) }, bottomBar = { SaveBar(Cart.error(), saveLabel) { onSave() } }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { FormSection("Khách hàng") { CustomerPicker(Cart.customer) } }
            heldWarning?.let { w -> item { Panel(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer) { Text(w, color = MaterialTheme.colorScheme.onErrorContainer) } } }
            item {
                FormSection("Sản phẩm · ${Cart.lines.size}") {
                    Cart.lines.forEach { l -> CartLineRow(l, onPrice = { onEdit(l) }, onQty = { Cart.setQty(l.key, it) }, onRemove = { Cart.remove(l.key) }) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AddButton("Máy", Icons.Default.Smartphone) { onSheet(OrderSheet.DEVICE) }
                        AddButton("Phụ kiện", Icons.Default.Headphones) { onSheet(OrderSheet.PART) }
                        if (Cart.lines.any { it.kind == LineKind.DEVICE }) AddButton("Gói BH", Icons.Default.VerifiedUser) { onSheet(OrderSheet.PLAN) }
                        AddButton("Thu máy cũ", Icons.Default.SwapHoriz) { onTradeIn() }
                    }
                }
            }
            item {
                FormSection("Giảm giá") {
                    MoneyField("Giảm cho khách", Cart.discount, { Cart.discount = it }, Modifier.fillMaxWidth())
                    QuickChips(listOf("100k" to "100000", "200k" to "200000", "500k" to "500000"), Cart.discount) { Cart.discount = if (Cart.discount == it) "" else it }
                }
            }
            item { PaymentSection() }
        }
    }

}

@Composable
private fun AddButton(label: String, icon: ImageVector, onClick: () -> Unit) =
    FilledTonalButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 14.dp)) {
        Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Icon(icon, null, Modifier.size(18.dp)); Text(" $label")
    }

private fun LineKind.icon() = when (this) {
    LineKind.DEVICE -> Icons.Default.Smartphone
    LineKind.ACCESSORY -> Icons.Default.Headphones
    LineKind.PLAN -> Icons.Default.VerifiedUser
    LineKind.SERVICE -> Icons.Default.Build
    LineKind.TRADE_IN -> Icons.Default.SwapHoriz
}

/** Name and IMEI get the full width; price sits under them so long model names and IMEIs never get cut. */
@Composable
private fun CartLineRow(l: CartLine, onPrice: () -> Unit, onQty: (Int) -> Unit, onRemove: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 4.dp).size(36.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
            Icon(l.kind.icon(), l.kind.label, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(l.description, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = when (l.kind) {
                LineKind.DEVICE, LineKind.TRADE_IN -> l.device?.serial?.let(::imeiDisplay)
                LineKind.PLAN -> "cho ${l.device?.name}"
                LineKind.ACCESSORY -> if (l.qty > l.stock) "Chỉ còn ${l.stock} trong kho" else null
                LineKind.SERVICE -> null
            }
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (l.qty > l.stock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (l.kind == LineKind.ACCESSORY) {
                    IconButton(onClick = { onQty(l.qty - 1) }) { Icon(Icons.Default.Remove, "Bớt 1") }
                    Text("${l.qty}", style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { onQty(l.qty + 1) }) { Icon(Icons.Default.Add, "Thêm 1") }
                }
                Spacer(Modifier.weight(1f))
                Surface(onClick = onPrice, color = Color.Transparent, shape = MaterialTheme.shapes.small) {
                    Text(
                        (if (l.kind == LineKind.TRADE_IN) "−" else "") + money(l.price * l.qty),
                        Modifier.padding(6.dp), style = MaterialTheme.typography.titleSmall,
                        color = if (l.kind == LineKind.TRADE_IN) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        IconButton(onClick = onRemove) { Icon(Icons.Default.Close, "Bỏ ${l.description}", Modifier.size(18.dp)) }
    }

@Composable
private fun PaymentSection() = FormSection("Thanh toán") {
    val t = Cart.totals()
    InfoRow("Tạm tính", money(t.subtotal))
    if (t.tradeIn > 0) InfoRow("Trừ máy thu cũ", "−" + money(t.tradeIn), MaterialTheme.colorScheme.tertiary)
    if (t.discount > 0) InfoRow("Giảm giá", "−" + money(t.discount), MaterialTheme.colorScheme.tertiary)
    if (t.deposit > 0) InfoRow("Trừ tiền cọc", "−" + money(t.deposit), MaterialTheme.colorScheme.tertiary)
    Text(if (t.due < 0) "Shop trả lại khách" else "Khách phải trả", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    AutoSizeMoney(money(kotlin.math.abs(t.due)), MoneyStyle, MaterialTheme.colorScheme.onSurface)
    if (t.due > 0) {
        QuickChips(PayMode.entries.map { it.label to it }, Cart.mode) { Cart.mode = it; if (it == PayMode.FULL) Cart.paid = "" }
        when (Cart.mode) {
            PayMode.FULL -> {}
            PayMode.PARTIAL -> {
                MoneyField("Khách đưa", Cart.paid, { Cart.paid = it }, Modifier.fillMaxWidth())
                val owe = t.due - Cart.paidNow()
                if (owe > 0) Text("Ghi nợ ${money(owe)}", color = MaterialTheme.colorScheme.error)
            }
            PayMode.INSTALLMENT -> InstallmentFields()
        }
    }
    Text("Hình thức", style = MaterialTheme.typography.labelLarge)
    QuickChips(PAY_METHODS.map { it to it }, Cart.method) { Cart.method = it }
}

@Composable
private fun InstallmentFields() {
    MoneyField("Trả trước", Cart.paid, { Cart.paid = it }, Modifier.fillMaxWidth())
    Text("Số kỳ (tháng)", style = MaterialTheme.typography.labelLarge)
    QuickChips(listOf(3, 6, 9, 12).map { "$it kỳ" to it }, Cart.months) { Cart.months = it }
    Text("Phí trả góp (tính trên số còn lại)", style = MaterialTheme.typography.labelLarge)
    QuickChips(listOf(0.0, 3.0, 5.0, 10.0).map { (if (it == 0.0) "Không phí" else "${it.toInt()}%") to it }, Cart.feePercent) { Cart.feePercent = it }
    DateField("Ngày trả kỳ đầu", Cart.firstDue, { Cart.firstDue = it ?: Cart.firstDue }, Modifier.fillMaxWidth())
    val plan = Cart.schedule()
    if (plan.isNotEmpty()) Panel(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Text("Lịch trả · ${plan.size} kỳ · tổng ${money(plan.sumOf { it.amount })}", style = MaterialTheme.typography.titleSmall)
        plan.forEach { p -> InfoRow("Kỳ ${p.seq} · ${day(p.dueOn.toEpochDay())}", money(p.amount)) }
    }
}

@Composable
private fun DevicePickerSheet(onDismiss: () -> Unit, onPick: (Device) -> Unit) {
    val rows by dbState(emptyList()) { devices().observeRows() }
    val held by dbState(emptyList()) { deposits().observeHeldDeviceIds() }
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    var query by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    val inCart = Cart.lines.mapNotNull { it.device?.id }.toSet()
    val stock = rows.filter { it.status() == WarrantyStatus.INACTIVE && it.device.id !in inCart }
        .filter { query.isBlank() || it.device.name.contains(query, true) || it.device.serial.contains(query, true) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Chọn máy trong kho", style = MaterialTheme.typography.titleLarge)
            SearchField(query, { query = it }, "Tên máy, IMEI", trailing = { IconButton(onClick = { scanning = true }) { Icon(Icons.Default.QrCodeScanner, "Quét IMEI") } })
            LazyColumn(Modifier.height(420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (stock.isEmpty()) item { EmptyState("Không có máy nào trong kho khớp") }
                items(stock, key = { it.device.id }) { r ->
                    Panel(Modifier.fillMaxWidth(), onClick = { onPick(r.device) }, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(r.device.name, style = MaterialTheme.typography.titleSmall)
                                Text(imeiDisplay(r.device.serial) + if (r.device.grade.isNotBlank()) " · ${r.device.grade}" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (r.device.id in held) Pill("Có cọc", MaterialTheme.colorScheme.error)
                            Text(" " + money(r.device.salePrice), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
    }
    if (scanning) ScanDialog("Quét máy cần bán", onClose = { scanning = false }, onCodes = { codes ->
        scanning = false
        scope.launch {
            val d = db.lookup(codes).firstOrNull()
            when {
                d == null -> snack("Máy chưa có trong kho")
                d.activatedOn != null || d.revokedAt != null -> snack("Máy ${d.name} đã bán rồi")
                else -> onPick(d)
            }
        }
    })
}

@Composable
private fun PartPickerSheet(onDismiss: () -> Unit) {
    val rows by dbState(emptyList()) { parts().observeRows() }
    var query by remember { mutableStateOf("") }
    val shown = rows.filter { it.part.kind == com.xuannguyen.phonewarranty.data.Part.KIND_ACCESSORY }
        .filter { query.isBlank() || it.part.name.contains(query, true) || it.part.code.contains(query, true) }
        .sortedByDescending { it.stock > 0 }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Thêm phụ kiện", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                PrimaryButton(onClick = onDismiss) { Text("Xong") }
            }
            SearchField(query, { query = it }, "Tìm phụ kiện")
            LazyColumn(Modifier.height(420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (shown.isEmpty()) item { EmptyState("Chưa có phụ kiện. Thêm ở Thêm → Phụ kiện & linh kiện.") }
                items(shown, key = { it.part.id }) { r -> PartPickRow(r) }
            }
        }
    }
}

@Composable
private fun PartPickRow(r: PartRow) {
    val inCart = Cart.lines.firstOrNull { it.partId == r.part.id }?.qty ?: 0
    Panel(Modifier.fillMaxWidth(), onClick = { if (r.stock > inCart) Cart.addPart(r.part.id, r.part.name, r.part.price, r.part.cost, r.stock) },
        color = if (inCart > 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.part.name, style = MaterialTheme.typography.titleSmall)
                Text("${money(r.part.price)} · tồn ${r.stock}", style = MaterialTheme.typography.bodySmall, color = if (r.stock <= 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (inCart > 0) Pill("× $inCart", MaterialTheme.colorScheme.primary)
            else FilledTonalIconButton(onClick = { Cart.addPart(r.part.id, r.part.name, r.part.price, r.part.cost, r.stock) }, enabled = r.stock > 0) { Icon(Icons.Default.Add, "Thêm ${r.part.name}") }
        }
    }
}

@Composable
private fun PlanSheet(onDismiss: () -> Unit) {
    val phones = Cart.lines.filter { it.kind == LineKind.DEVICE }
    var target by remember { mutableStateOf(phones.firstOrNull()?.device) }
    var plan by remember { mutableStateOf<WarrantyPlan?>(null) }
    var price by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetGesturesEnabled = false) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Gói bảo hành mở rộng", style = MaterialTheme.typography.titleLarge)
            if (phones.size > 1) QuickChips(phones.map { it.description to it.device }, target) { target = it }
            WARRANTY_PLANS.forEach { p ->
                Panel(Modifier.fillMaxWidth(), onClick = { plan = p; price = p.suggestedPrice.toString() },
                    color = if (plan == p) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(p.name, style = MaterialTheme.typography.titleSmall)
                    Text(if (p.extraDays > 0) "Cộng thêm ${p.extraDays} ngày vào thời hạn bảo hành" else p.coverage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            MoneyField("Giá bán gói", price, { price = it }, Modifier.fillMaxWidth())
            PrimaryButton(onClick = {
                val p = plan ?: return@PrimaryButton
                Cart.add(CartLine(0, LineKind.PLAN, p.name, 1, parseMoney(price) ?: 0, 0, device = target, extraDays = p.extraDays, coverage = p.coverage))
                onDismiss()
            }, Modifier.fillMaxWidth().height(52.dp), enabled = plan != null && target != null) { Text("Thêm vào đơn") }
        }
    }
}

@Composable
private fun PriceSheet(title: String, current: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var price by remember { mutableStateOf(current.takeIf { it > 0 }?.toString().orEmpty()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetGesturesEnabled = false) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Giá · $title", style = MaterialTheme.typography.titleLarge, maxLines = 2)
            MoneyField("Giá", price, { price = it }, Modifier.fillMaxWidth())
            PrimaryButton(onClick = { onSave(parseMoney(price) ?: 0) }, Modifier.fillMaxWidth().height(52.dp)) { Text("Lưu giá") }
        }
    }
}

