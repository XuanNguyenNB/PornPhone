package com.xuannguyen.phonewarranty.ui

import androidx.compose.ui.platform.LocalContext
import com.xuannguyen.phonewarranty.App
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.Category
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.logic.appendScanLine
import com.xuannguyen.phonewarranty.logic.codeKey
import com.xuannguyen.phonewarranty.logic.parseMoney
import kotlinx.coroutines.launch

/** Fields shared by single add, edit and batch add, kept as typed text until save. */
class DeviceTemplate {
    var categoryId by mutableStateOf<Long?>(null)
    var name by mutableStateOf("")
    var importPrice by mutableStateOf("")
    var salePrice by mutableStateOf("")
    var warrantyDays by mutableStateOf("180")
    var note by mutableStateOf("")

    val values get() = listOf(categoryId, name, importPrice, salePrice, warrantyDays, note)

    fun applyCategory(c: Category) {
        categoryId = c.id
        name = listOf(c.brand, c.model).filter(String::isNotBlank).joinToString(" ").ifBlank { c.name }
        importPrice = c.defaultImportPrice.takeIf { it > 0 }?.toString() ?: ""
        salePrice = c.listPrice.takeIf { it > 0 }?.toString() ?: ""
        warrantyDays = c.warrantyDays.toString()
    }

    fun error(): String? = when {
        name.isBlank() -> "Nhập tên máy"
        warrantyDays.toIntOrNull() == null -> "Nhập số ngày bảo hành"
        else -> null
    }

    fun toDevice(serial: String, imei2: String, base: Device?) = (base ?: Device(serial = "", serialKey = "", name = "", createdAt = System.currentTimeMillis())).copy(
        serial = serial.trim(),
        serialKey = codeKey(serial),
        imei2 = imei2.trim(),
        imei2Key = codeKey(imei2),
        categoryId = categoryId,
        name = name.trim(),
        importPrice = parseMoney(importPrice) ?: 0,
        salePrice = parseMoney(salePrice) ?: 0,
        warrantyDays = warrantyDays.toInt(),
        note = note.trim(),
    )
}

val WARRANTY_CHIPS = listOf("1 tháng" to "30", "3 tháng" to "90", "6 tháng" to "180", "12 tháng" to "365")

@Composable
private fun ModelSection(t: DeviceTemplate, categories: List<Category>) = FormSection("Thông tin máy") {
    var picking by remember { mutableStateOf(false) }
    ClickableField("Danh mục · tự điền tên, giá, bảo hành", categories.firstOrNull { it.id == t.categoryId }?.name ?: "Không chọn", Modifier.fillMaxWidth()) { picking = true }
    if (picking) PickerDialog("Chọn danh mục", categories, { it.name }, { picking = false }) { t.applyCategory(it); picking = false }
    TextInput("Tên máy *", t.name, { t.name = it }, placeholder = "Ví dụ: Oppo Find X9 Ultra 16/512", capitalization = KeyboardCapitalization.Words)
}

@Composable
private fun PriceSection(t: DeviceTemplate) = FormSection("Giá & bảo hành") {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (canSeeCost()) MoneyField("Giá nhập", t.importPrice, { t.importPrice = it }, Modifier.weight(1f))
        MoneyField("Giá bán", t.salePrice, { t.salePrice = it }, Modifier.weight(1f))
    }
    NumberField("Bảo hành *", t.warrantyDays, { t.warrantyDays = it }, Modifier.fillMaxWidth(), suffix = "ngày")
    QuickChips(WARRANTY_CHIPS, t.warrantyDays) { t.warrantyDays = it }
}

@Composable
private fun NoteSection(t: DeviceTemplate) = FormSection("Ghi chú") {
    TextInput("Màu, dung lượng, tình trạng…", t.note, { t.note = it }, singleLine = false, minLines = 2)
}

/** Stateless body of "Thêm / Sửa máy", so it can be screenshot-tested without a database. */
@Composable
fun DeviceFormContent(
    title: String, serial: String, onSerial: (String) -> Unit, imei2: String, onImei2: (String) -> Unit,
    t: DeviceTemplate, categories: List<Category>, error: String?, onBack: () -> Unit, onSave: () -> Unit, onScan: () -> Unit,
) = Scaffold(topBar = { BackBar(title, onBack) }, bottomBar = { SaveBar(error, "Lưu") { onSave() } }) { pad ->
    Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FormSection("Mã máy") {
            TextInput("Serial / IMEI 1 *", serial, onSerial, capitalization = KeyboardCapitalization.Characters,
                trailing = { IconButton(onClick = onScan) { Icon(Icons.Default.QrCodeScanner, "Quét IMEI") } })
            TextInput("IMEI 2", imei2, onImei2, capitalization = KeyboardCapitalization.Characters)
            TextButton(onClick = { onSerial("SP" + System.currentTimeMillis().toString(36).uppercase()) }) {
                Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp)); Text("  Sinh mã cho phụ kiện")
            }
        }
        ModelSection(t, categories)
        PriceSection(t)
        NoteSection(t)
    }
}

@Composable
fun DeviceFormScreen(id: Long?, prefillSerial: String, prefillImei2: String, onDone: () -> Unit) {
    val db = rememberDb()
    val app = LocalContext.current.applicationContext as App
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    val t = remember { DeviceTemplate() }
    val categories by dbState(emptyList()) { categories().observeAll() }
    var serial by rememberSaveable { mutableStateOf(prefillSerial) }
    var imei2 by rememberSaveable { mutableStateOf(prefillImei2) }
    var scanning by remember { mutableStateOf(false) }
    var existing by remember { mutableStateOf<Device?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(id) {
        val d = id?.let { db.devices().get(it) } ?: return@LaunchedEffect
        serial = d.serial; imei2 = d.imei2
        t.categoryId = d.categoryId; t.name = d.name; t.importPrice = d.importPrice.toString()
        t.salePrice = d.salePrice.toString(); t.warrantyDays = d.warrantyDays.toString(); t.note = d.note
        existing = d
    }
    val leave = rememberLeaveGuard(serial, imei2, *t.values.toTypedArray(), ready = id == null || existing != null, onLeave = onDone)

    fun save() = scope.launch {
        error = when {
            codeKey(serial).isEmpty() -> "Nhập serial hoặc IMEI"
            else -> t.error()
        } ?: run {
            val device = t.toDevice(serial, imei2, existing)
            val keys = listOf(device.serialKey, device.imei2Key).filter(String::isNotEmpty)
            val clash = db.devices().findByKeys(keys).firstOrNull { it.id != device.id }
            if (clash != null) return@run "Mã này đã có ở máy ${clash.name} (${clash.serial})"
            // Editing never hits the free-plan stock cap; only a new phone does.
            if (existing == null && !ProGate.allowsStock(app)) return@run null
            if (existing == null) db.devices().insert(device) else db.devices().update(device)
            snack(if (existing == null) "Đã thêm ${device.name}" else "Đã lưu thay đổi")
            onDone()
            null
        }
    }

    DeviceFormContent(if (id == null) "Thêm máy" else "Sửa máy", serial, { serial = it }, imei2, { imei2 = it }, t, categories, error, leave, { save() }) { scanning = true }
    if (scanning) ScanDialog("Quét IMEI / serial", onClose = { scanning = false }, onCodes = { codes ->
        serial = codes.imeis.firstOrNull() ?: codes.serials.first()
        codes.imeis.getOrNull(1)?.let { imei2 = it }
        scanning = false
    })
}

@Composable
fun BatchAddScreen(onDone: () -> Unit) {
    val db = rememberDb()
    val app = LocalContext.current.applicationContext as App
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    val t = remember { DeviceTemplate() }
    val categories by dbState(emptyList()) { categories().observeAll() }
    var serials by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    // One device per line: "IMEI1 [IMEI2]".
    val rows = serials.lines().map { it.trim().split(Regex("\\s+")) }.filter { codeKey(it[0]).isNotEmpty() }.distinctBy { codeKey(it[0]) }
    val leave = rememberLeaveGuard(serials, *t.values.toTypedArray(), onLeave = onDone)

    fun save() = scope.launch {
        error = t.error() ?: if (rows.isEmpty()) "Nhập hoặc quét ít nhất 1 máy" else null
        if (error != null) return@launch
        val allKeys = rows.flatMap { it.take(2).map(::codeKey) }
        val existingKeys = db.devices().findByKeys(allKeys).flatMap { listOf(it.serialKey, it.imei2Key) }.toSet()
        val fresh = rows.filter { row -> row.take(2).none { codeKey(it) in existingKeys } }
        if (!ProGate.allowsStock(app, fresh.size)) return@launch
        db.withWriteTransaction { fresh.forEach { db.devices().insert(t.toDevice(it[0], it.getOrNull(1).orEmpty(), null)) } }
        snack("Đã thêm ${fresh.size} máy" + if (fresh.size < rows.size) ", bỏ qua ${rows.size - fresh.size} máy đã có" else "")
        onDone()
    }

    Scaffold(topBar = { BackBar("Nhập theo lô", leave) }, bottomBar = { SaveBar(error, if (rows.isEmpty()) "Lưu" else "Lưu ${rows.size} máy") { save() } }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ModelSection(t, categories)
            PriceSection(t)
            FormSection("Danh sách máy · ${rows.size}") {
                FilledTonalButton(onClick = { scanning = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.QrCodeScanner, null, Modifier.size(18.dp)); Text("  Quét liên tục từng máy")
                }
                TextInput("Mỗi dòng 1 máy: IMEI1 [IMEI2]", serials, { serials = it }, singleLine = false, minLines = 5)
                Text("Máy đã có trong kho sẽ tự bỏ qua khi lưu.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (scanning) ScanDialog("Quét liên tục", status = "Đã quét ${rows.size} máy", onClose = { scanning = false }, onCodes = { codes ->
        appendScanLine(serials, codes)?.let { serials = it; haptic.performHapticFeedback(HapticFeedbackType.Confirm) }
    })
}
