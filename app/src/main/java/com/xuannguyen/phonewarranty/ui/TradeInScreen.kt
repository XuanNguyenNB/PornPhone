package com.xuannguyen.phonewarranty.ui

import androidx.compose.ui.platform.LocalContext
import com.xuannguyen.phonewarranty.App
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.logic.GRADES
import com.xuannguyen.phonewarranty.logic.INSPECTION_ITEMS
import com.xuannguyen.phonewarranty.logic.LineKind
import com.xuannguyen.phonewarranty.logic.cashEntry
import com.xuannguyen.phonewarranty.logic.codeKey
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.encodeInspection
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.parseMoney
import com.xuannguyen.phonewarranty.logic.suggestGrade
import kotlinx.coroutines.launch

/** Inspection answers and prices typed so far; plain holder so the form can be screenshot-tested. */
class TradeInDraft {
    var serial by mutableStateOf("")
    var imei2 by mutableStateOf("")
    var name by mutableStateOf("")
    val checks = mutableStateMapOf<String, Boolean>()
    var battery by mutableStateOf("")
    var accountRemoved by mutableStateOf(false)
    var grade by mutableStateOf<String?>(null)
    var price by mutableStateOf("")
    var salePrice by mutableStateOf("")
    var note by mutableStateOf("")
    /** Set when the scanned phone is already in the database (usually one the shop sold before). */
    var existing by mutableStateOf<Device?>(null)

    val suggested get() = suggestGrade(checks, battery.toIntOrNull())
    val finalGrade get() = grade ?: suggested

    fun error(): String? = when {
        codeKey(serial).isEmpty() -> "Nhập hoặc quét IMEI máy thu"
        name.isBlank() -> "Nhập tên máy"
        checks.size < INSPECTION_ITEMS.size -> "Kiểm tra đủ ${INSPECTION_ITEMS.size} mục (còn ${INSPECTION_ITEMS.size - checks.size})"
        !accountRemoved -> "Máy phải thoát iCloud / tài khoản Google trước khi thu"
        (parseMoney(price) ?: 0) <= 0 -> "Nhập giá thu"
        else -> null
    }

    /** Re-uses the old record for a phone the shop sold before, so its repair history stays attached. */
    fun toDevice(): Device = (existing ?: Device(serial = "", serialKey = "", name = "", createdAt = System.currentTimeMillis())).copy(
        serial = serial.trim(), serialKey = codeKey(serial), imei2 = imei2.trim(), imei2Key = codeKey(imei2), name = name.trim(),
        importPrice = parseMoney(price) ?: 0, salePrice = parseMoney(salePrice) ?: 0,
        activatedOn = null, customerId = null, revokedAt = null, createdAt = System.currentTimeMillis(),
        source = Device.SOURCE_TRADE_IN, grade = finalGrade, battery = battery.toIntOrNull(), inspection = encodeInspection(checks), coverage = "",
        note = note.trim(),
    )
}

@Composable
fun TradeInContent(d: TradeInDraft, forOrder: Boolean, onBack: () -> Unit, onSave: () -> Unit, onScan: () -> Unit, seller: @Composable () -> Unit) =
    Scaffold(topBar = { BackBar(if (forOrder) "Thu máy cũ · trừ vào đơn" else "Thu máy cũ", onBack) }, bottomBar = {
        SaveBar(d.error(), if (forOrder) "Trừ ${money(parseMoney(d.price) ?: 0)} vào đơn" else "Thu máy · chi ${money(parseMoney(d.price) ?: 0)}") { onSave() }
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FormSection("Máy khách bán") {
                TextInput("IMEI / Serial *", d.serial, { d.serial = it }, capitalization = KeyboardCapitalization.Characters,
                    trailing = { IconButton(onClick = onScan) { Icon(Icons.Default.QrCodeScanner, "Quét *#06#") } })
                TextInput("Tên máy *", d.name, { d.name = it }, placeholder = "iPhone 15 Pro Max 256GB", capitalization = KeyboardCapitalization.Words)
                d.existing?.let { e ->
                    Text(
                        "Máy này đã có trong dữ liệu" + (e.activatedOn?.let { " · shop bán ngày ${day(it)}" } ?: "") + ". Lịch sử sửa chữa được giữ lại.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            FormSection("Kiểm tra máy · ${d.checks.size}/${INSPECTION_ITEMS.size}") {
                TextButton(onClick = { INSPECTION_ITEMS.forEach { d.checks[it] = true } }) { Text("Đánh dấu tất cả đạt") }
                INSPECTION_ITEMS.forEach { item ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(item, Modifier.weight(1f))
                        FilterChip(selected = d.checks[item] == true, onClick = { d.checks[item] = true }, label = { Text("Đạt") }, modifier = Modifier.padding(end = 8.dp),
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer, selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer))
                        FilterChip(selected = d.checks[item] == false, onClick = { d.checks[item] = false }, label = { Text("Lỗi") },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.errorContainer, selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer))
                    }
                }
                NumberField("Pin còn", d.battery, { d.battery = it.take(3) }, Modifier.fillMaxWidth(), suffix = "%")
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Đã thoát iCloud / Google *", style = MaterialTheme.typography.titleSmall)
                        Text("Máy còn khóa tài khoản thì không bán lại được", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(d.accountRemoved, { d.accountRemoved = it })
                }
                Text("Hạng máy · gợi ý ${d.suggested}", style = MaterialTheme.typography.labelLarge)
                QuickChips(GRADES.map { it to it }, d.finalGrade) { d.grade = it }
            }
            FormSection("Giá") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyField("Giá thu *", d.price, { d.price = it }, Modifier.weight(1f))
                    MoneyField("Giá bán dự kiến", d.salePrice, { d.salePrice = it }, Modifier.weight(1f))
                }
                val margin = (parseMoney(d.salePrice) ?: 0) - (parseMoney(d.price) ?: 0)
                if (canSeeCost() && (parseMoney(d.salePrice) ?: 0) > 0) Text("Lời dự kiến ${money(margin)}", color = if (margin >= 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error)
            }
            seller()
            FormSection("Ghi chú") { TextInput("Trầy xước, thay linh kiện, phụ kiện kèm…", d.note, { d.note = it }, singleLine = false, minLines = 2) }
        }
    }

@Composable
fun TradeInScreen(forOrder: Boolean, onDone: () -> Unit) {
    val db = rememberDb()
    val app = LocalContext.current.applicationContext as App
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    val d = remember { TradeInDraft() }
    val seller = remember { CustomerChoice() }
    var method by remember { mutableStateOf(PAY_METHODS.first()) }
    var scanning by remember { mutableStateOf(false) }
    val leave = rememberLeaveGuard(d.serial, d.name, d.checks.toMap(), d.battery, d.price, d.salePrice, d.note, onLeave = onDone)

    fun save() = scope.launch {
        if (d.error() != null) return@launch
        // Typed (not scanned) IMEI of a phone already on file: reuse that record instead of hitting the unique key.
        val match = db.devices().findByKeys(listOf(codeKey(d.serial))).firstOrNull()
        if (match != null && match.activatedOn == null && match.revokedAt == null) { snack("Máy ${match.name} đang có trong kho rồi"); return@launch }
        if (match != null) d.existing = match
        val device = d.toDevice()
        if (forOrder) {
            // Not saved yet: the phone enters stock only if the order is completed.
            Cart.add(CartLine(0, LineKind.TRADE_IN, device.name, 1, device.importPrice, device.importPrice, device = device))
            snack("Đã thêm máy thu cũ vào đơn")
            onDone()
            return@launch
        }
        // shortcut: a trade-in inside an order (above) is not capped, as blocking a sale at checkout is worse; it is usually one phone for one.
        if (!ProGate.allowsStock(app)) return@launch
        db.withWriteTransaction {
            val id = if (d.existing != null) device.id.also { db.devices().update(device) } else db.devices().insert(device)
            val sellerId = seller.resolve(db)
            db.cash().insert(cashEntry(-device.importPrice, method, CashEntry.TRADE_IN, customerId = sellerId, deviceId = id, note = device.name))
        }
        snack("Đã thu ${device.name} · chi ${money(device.importPrice)}")
        onDone()
    }

    TradeInContent(d, forOrder, leave, { save() }, { scanning = true }) {
        if (!forOrder) FormSection("Người bán & trả tiền") {
            CustomerPicker(seller)
            QuickChips(PAY_METHODS.map { it to it }, method) { method = it }
        }
    }
    if (scanning) ScanDialog("Quét *#06# máy khách bán", onClose = { scanning = false }, onCodes = { codes ->
        scanning = false
        d.serial = codes.imeis.firstOrNull() ?: codes.serials.first()
        codes.imeis.getOrNull(1)?.let { d.imei2 = it }
        scope.launch {
            db.lookup(codes).firstOrNull()?.let { e -> d.existing = e; if (d.name.isBlank()) d.name = e.name }
        }
    })
}
