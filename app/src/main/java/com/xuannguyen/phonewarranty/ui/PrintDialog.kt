package com.xuannguyen.phonewarranty.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.print.PrintAttributes
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xuannguyen.phonewarranty.data.ShopRepo
import com.xuannguyen.phonewarranty.print.BILL_SIZES
import com.xuannguyen.phonewarranty.print.DirectPrinter
import com.xuannguyen.phonewarranty.print.LABEL_PRINTER_NAME
import com.xuannguyen.phonewarranty.print.LABEL_SIZES
import com.xuannguyen.phonewarranty.print.labelSizeName
import com.xuannguyen.phonewarranty.print.Lang
import com.xuannguyen.phonewarranty.print.PrintJob
import com.xuannguyen.phonewarranty.print.PrinterPrefs
import com.xuannguyen.phonewarranty.print.printDirect
import com.xuannguyen.phonewarranty.print.printPages
import com.xuannguyen.phonewarranty.print.renders
import com.xuannguyen.phonewarranty.print.systemPages
import com.xuannguyen.phonewarranty.print.testJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Returns "print this". Opens a dialog for the saved thermal printer (Bluetooth or Wi-Fi/LAN; ESC/POS, TSPL or ZPL),
 * its setup sheet, or the Android print system for office printers. [media] is the system dialog's default paper.
 */
@Composable
fun rememberPrint(media: PrintAttributes.MediaSize): (PrintJob) -> Unit {
    var job by remember { mutableStateOf<PrintJob?>(null) }
    // Saveable: pairing in Bluetooth settings can get the app recreated, and the shop must land back on setup, not the screen below.
    var setup by rememberSaveable { mutableStateOf(false) }
    if (setup) PrinterSetupSheet { setup = false } else job?.let { PrintDialog(it, media, onSetup = { setup = true }) { job = null } }
    return remember { { job = it } }
}

private val draftSaver = listSaver<DirectPrinter, Any>(
    save = { listOf(it.lang.name, it.widthMm, it.heightMm, it.density) },
    restore = { DirectPrinter("", "", Lang.valueOf(it[0] as String), it[1] as Int, it[2] as Int, it[3] as Int) },
)

private fun hasBtPermission(context: Context) =
    Build.VERSION.SDK_INT < 31 || ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

/** Paired devices, printers (imaging class) first. Pairing itself happens in Android's Bluetooth settings. */
@SuppressLint("MissingPermission")
private fun pairedDevices(context: Context): List<Pair<String, String>> {
    if (!hasBtPermission(context)) return emptyList()
    val bonded = context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
    return bonded.sortedBy { if (it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.IMAGING) 0 else 1 }
        .map { (it.name ?: it.address) to it.address }
}

private fun errorText(e: Throwable) = when (e) {
    is SecurityException -> "Chưa cho phép app dùng Bluetooth."
    is IllegalArgumentException -> e.message.orEmpty()
    else -> (e.message ?: "Không in được") + "\nKiểm tra: máy in đã bật, còn giấy, đã ghép đôi (hoặc cùng Wi-Fi), không đang kết nối với điện thoại khác, và đúng loại máy in trong Cài đặt máy in."
}

private fun DirectPrinter.summary() = "${if (isNetwork) "Wi-Fi/LAN" else "Bluetooth"} · ${lang.label} · ${sizeLabel}"

@Composable
private fun PrintDialog(job: PrintJob, media: PrintAttributes.MediaSize, onSetup: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { PrinterPrefs.load(context) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("In") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (saved == null) Text("Chưa cài máy in Bluetooth / Wi-Fi. Bấm Cài đặt máy in để chọn máy, loại máy và khổ giấy.")
                else {
                    Text(saved.name, style = MaterialTheme.typography.titleMedium)
                    Text(saved.summary(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = { onDismiss(); printPages(context, job.name, media, job.systemPages(context)) }, enabled = !busy) {
                    Text("Máy in văn phòng (in qua Android)")
                }
            }
        },
        confirmButton = {
            if (saved == null) TextButton(onClick = onSetup) { Text("Cài đặt máy in") }
            else TextButton(onClick = {
                scope.launch {
                    busy = true; error = null
                    val failure = runCatching { printDirect(context, saved, job) }.exceptionOrNull()
                    busy = false
                    if (failure == null) onDismiss() else error = errorText(failure)
                }
            }, enabled = !busy) { Text(if (error != null) "Thử lại" else "In") }
        },
        dismissButton = { if (saved != null) TextButton(onClick = onSetup, enabled = !busy) { Text("Cài đặt máy in") } },
    )
}

/** Printer setup: device (Bluetooth or IP), printer type, paper size, darkness, with a preview and a test print. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrinterSetupSheet(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { PrinterPrefs.load(context) }
    val shop by remember { ShopRepo.flow(context) }.collectAsStateWithLifecycle(null)
    // Saveable for the same reason as rememberPrint: a choice made before pairing another device must survive the trip.
    var cfg by rememberSaveable(stateSaver = draftSaver) { mutableStateOf(saved ?: DirectPrinter("", "")) }
    var network by rememberSaveable { mutableStateOf(saved?.isNetwork ?: false) }
    var ip by rememberSaveable { mutableStateOf(saved?.takeIf { it.isNetwork }?.address.orEmpty()) }
    var bt by rememberSaveable { mutableStateOf(saved?.takeIf { !it.isNetwork }?.let { it.name to it.address }) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // text, isError
    var permissionTick by remember { mutableIntStateOf(0) }
    val askBt = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }
    // Re-read paired devices on return from Bluetooth settings or the permission prompt.
    LifecycleResumeEffect(Unit) { permissionTick++; onPauseOrDispose {} }
    val devices = remember(permissionTick) { pairedDevices(context) }

    val chosen = (if (network) ip.trim().takeIf(String::isNotEmpty)?.let { it to it } else bt)?.let { (name, address) -> cfg.copy(address = address, name = name) }
    val shopName = shop?.name.orEmpty()
    val preview by produceState<Bitmap?>(null, cfg.lang, cfg.widthMm, cfg.heightMm, cfg.density, shopName) {
        value = if (cfg.sizeError() != null) null else withContext(Dispatchers.Default) { testJob(shopName, cfg).renders(context, cfg).first() }
    }

    fun check(): DirectPrinter? {
        val p = chosen ?: return null.also { message = "Chọn máy in Bluetooth hoặc nhập địa chỉ IP" to true }
        return p.sizeError()?.let { message = it to true; null } ?: p
    }
    fun mm(text: String) = text.filter(Char::isDigit).take(3).toIntOrNull() ?: 0
    fun pick(d: Pair<String, String>) {
        bt = d; message = null
        // Shipping-label printers only understand TSPL; left on the bill default they print nothing.
        if (cfg.lang == Lang.ESCPOS && LABEL_PRINTER_NAME.containsMatchIn(d.first)) cfg = cfg.copy(lang = Lang.TSPL, widthMm = 100, heightMm = 150)
    }

    // No drag-to-dismiss: on a long form (large font) scrolling past the top closed the sheet and lost the choice.
    ModalBottomSheet(onDismissRequest = { if (!busy) onDone() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetGesturesEnabled = false) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Cài đặt máy in", style = MaterialTheme.typography.titleLarge)
            Text("Thiết bị: ${chosen?.name ?: "chưa chọn"}", color = MaterialTheme.colorScheme.onSurfaceVariant)

            Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium).padding(12.dp), contentAlignment = Alignment.Center) {
                preview?.let { Image(it.asImageBitmap(), "Mẫu in thử", Modifier.height(180.dp), contentScale = ContentScale.Fit) }
                    ?: Text("Nhập khổ giấy để xem mẫu", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Text("Kết nối", style = MaterialTheme.typography.titleSmall)
            QuickChips(listOf("Bluetooth" to false, "Wi-Fi / LAN" to true), network) { network = it; message = null }
            if (network) TextInput("Địa chỉ IP máy in", ip, { ip = it }, placeholder = "192.168.1.100 (cổng mặc định 9100)", keyboardType = KeyboardType.Uri)
            else if (!hasBtPermission(context)) {
                Text("Cần cho phép Bluetooth để thấy máy in đã ghép đôi.")
                TextButton(onClick = { askBt.launch(Manifest.permission.BLUETOOTH_CONNECT) }) { Text("Cho phép Bluetooth") }
            } else {
                if (devices.isEmpty()) Text("Chưa có thiết bị ghép đôi. Bật máy in, ghép đôi trong cài đặt Bluetooth (PIN thường là 0000 hoặc 1234) rồi quay lại.")
                devices.forEach { d ->
                    Row(Modifier.fillMaxWidth().clickable { pick(d) }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = bt?.second == d.second, onClick = { pick(d) })
                        Column { Text(d.first); Text(d.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }) { Text("Mở cài đặt Bluetooth") }
            }

            Text("Loại máy in", style = MaterialTheme.typography.titleSmall)
            Lang.entries.forEach { l ->
                Row(Modifier.fillMaxWidth().clickable {
                    // Switching between bill and label rolls changes what a sensible size is.
                    cfg = if (l == cfg.lang) cfg else if (l == Lang.ESCPOS) cfg.copy(lang = l, widthMm = 58, heightMm = 0)
                    else cfg.copy(lang = l, widthMm = if (cfg.isLabel) cfg.widthMm else 50, heightMm = if (cfg.isLabel) cfg.heightMm else 30)
                    message = null
                }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = cfg.lang == l, onClick = null)
                    Column(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) {
                        Text(l.label); Text(l.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Text("Khổ giấy", style = MaterialTheme.typography.titleSmall)
            if (cfg.isLabel) {
                QuickChips(LABEL_SIZES.map { (w, h) -> labelSizeName(w, h) to (w to h) }, cfg.widthMm to cfg.heightMm) { (w, h) -> cfg = cfg.copy(widthMm = w, heightMm = h) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Rộng", cfg.widthMm.takeIf { it > 0 }?.toString().orEmpty(), { cfg = cfg.copy(widthMm = mm(it)) }, Modifier.weight(1f), suffix = "mm")
                    NumberField("Cao", cfg.heightMm.takeIf { it > 0 }?.toString().orEmpty(), { cfg = cfg.copy(heightMm = mm(it)) }, Modifier.weight(1f), suffix = "mm")
                }
                Text("Độ đậm: ${cfg.density}", style = MaterialTheme.typography.titleSmall)
                Slider(cfg.density.toFloat(), { cfg = cfg.copy(density = it.toInt()) }, valueRange = 1f..15f, steps = 13)
            } else {
                QuickChips(BILL_SIZES.map { "$it mm" to it }, cfg.widthMm) { cfg = cfg.copy(widthMm = it) }
            }

            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            message?.let { (text, isError) -> Text(text, color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = {
                    val p = check() ?: return@FilledTonalButton
                    scope.launch {
                        busy = true; message = null
                        val failure = runCatching { printDirect(context, p, testJob(shopName, p)) }.exceptionOrNull()
                        busy = false
                        message = failure?.let { errorText(it) to true } ?: ("Đã gửi bản in thử. Nếu ra chữ lạ hoặc không ra gì, đổi Loại máy in rồi thử lại." to false)
                    }
                }, Modifier.weight(1f).height(52.dp), enabled = !busy) { Text("In thử") }
                PrimaryButton(onClick = {
                    val p = check() ?: return@PrimaryButton
                    PrinterPrefs.save(context, p); onDone()
                }, Modifier.weight(1f).height(52.dp), enabled = !busy) { Text("Lưu cài đặt") }
            }
            if (saved != null) TextButton(onClick = { PrinterPrefs.forget(context); onDone() }, Modifier.align(Alignment.CenterHorizontally), enabled = !busy) { Text("Quên thiết bị") }
        }
    }
}
