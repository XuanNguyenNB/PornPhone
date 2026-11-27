package com.xuannguyen.phonewarranty.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.logic.ScanCodes
import com.xuannguyen.phonewarranty.logic.imeiDisplay
import com.xuannguyen.phonewarranty.logic.today
import com.xuannguyen.phonewarranty.logic.warrantyStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Exact IMEI/serial first; only if nothing matches, try serial suffixes (shorter S/N on screen than in the record). */
suspend fun AppDatabase.lookup(codes: ScanCodes): List<Device> {
    val exact = devices().findByKeys(codes.keys)
    if (exact.isNotEmpty()) return exact.distinctBy { it.id }
    return codes.serials.flatMap { devices().findBySerialSuffix(it) }.distinctBy { it.id }
}

sealed interface ScanResult {
    data class Found(val device: Device) : ScanResult
    data class NotFound(val codes: ScanCodes) : ScanResult
    data class Several(val devices: List<Device>) : ScanResult
}

private fun Device.status() = warrantyStatus(activatedOn, warrantyDays, revokedAt != null, today())

/** How long "found" stays on screen before opening the device, so the shop sees it hit the right phone. */
private const val FOUND_PAUSE_MS = 650L

@Composable
fun ScanScreen(open: (NavKey) -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ScanResult?>(null) }
    // Codes already handled; ignored until they leave the frame, so coming back from the detail screen
    // with the same phone still in view doesn't reopen it.
    var handled by rememberSaveable { mutableStateOf(listOf<String>()) }

    fun onCodes(codes: ScanCodes) {
        if (codes.isEmpty()) { handled = emptyList(); return }
        if (handled.containsAll(codes.keys)) return
        busy = true
        scope.launch {
            val found = db.lookup(codes)
            handled = codes.keys
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            result = when (found.size) {
                0 -> ScanResult.NotFound(codes)
                1 -> ScanResult.Found(found.single())
                else -> ScanResult.Several(found)
            }
            busy = false
        }
    }

    LaunchedEffect(result) {
        val r = result as? ScanResult.Found ?: return@LaunchedEffect
        delay(FOUND_PAUSE_MS)
        result = null
        open(DeviceDetail(r.device.id))
    }

    Box(Modifier.fillMaxSize()) {
        CameraScanner(active = !busy && result == null, onCodes = ::onCodes, modifier = Modifier.fillMaxSize())
        Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))).statusBarsPadding().padding(20.dp)) {
            Text("Quét máy", style = MaterialTheme.typography.headlineSmall, color = Color.White)
            Text(if (busy) "Đang tìm trong kho…" else "Tự nhận IMEI ở màn *#06#, tem hộp, mã QR", color = Color.White.copy(alpha = 0.85f))
        }
        // Keep the last result while the sheet slides away, so it doesn't go blank mid-animation.
        var shown by remember { mutableStateOf<ScanResult?>(null) }
        result?.let { shown = it }
        AnimatedVisibility(
            visible = result != null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            shown?.let { r ->
                ScanResultContent(
                    r,
                    onAdd = { codes -> result = null; open(DeviceForm(serial = codes.imeis.firstOrNull() ?: codes.serials.first(), imei2 = codes.imeis.getOrNull(1).orEmpty())) },
                    onRescan = { result = null },
                    onPick = { d -> result = null; open(DeviceDetail(d.id)) },
                )
            }
        }
    }
}

/** Bottom sheet over the camera; stateless so each case can be screenshot-tested. */
@Composable
fun ScanResultContent(r: ScanResult, onAdd: (ScanCodes) -> Unit, onRescan: () -> Unit, onPick: (Device) -> Unit) =
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 12.dp) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(width = 36.dp, height = 4.dp).background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(2.dp)))
            when (r) {
                is ScanResult.Found -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, Modifier.size(36.dp), tint = Color(0xFF2E9D4F))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(r.device.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(imeiDisplay(r.device.serial), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusBadge(r.device.status())
                    }
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Đang mở chi tiết máy…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                is ScanResult.NotFound -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.SearchOff, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("Máy chưa có trong kho", style = MaterialTheme.typography.titleLarge)
                            Text("Thêm mới với mã vừa đọc được?", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Panel(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        r.codes.imeis.forEachIndexed { i, imei -> LabeledCode("IMEI ${i + 1}", imei) }
                        if (r.codes.imeis.isEmpty()) r.codes.serials.take(2).forEach { LabeledCode("Mã", it) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onRescan, Modifier.weight(1f).height(52.dp)) { Text("Quét tiếp") }
                        PrimaryButton(onClick = { onAdd(r.codes) }, Modifier.weight(1.6f).height(52.dp)) {
                            Icon(Icons.Default.AddCircle, null, Modifier.size(18.dp)); Text("  Thêm máy mới")
                        }
                    }
                }
                is ScanResult.Several -> {
                    Text("Khớp ${r.devices.size} máy · chọn một", style = MaterialTheme.typography.titleLarge)
                    r.devices.forEach { d ->
                        Panel(Modifier.fillMaxWidth(), onClick = { onPick(d) }, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(d.name, style = MaterialTheme.typography.titleSmall)
                                    Text(imeiDisplay(d.serial), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusBadge(d.status())
                            }
                        }
                    }
                    OutlinedButton(onClick = onRescan, Modifier.fillMaxWidth().height(52.dp)) { Text("Quét tiếp") }
                }
            }
            Box(Modifier.height(8.dp).width(1.dp))
        }
    }

@Composable
private fun LabeledCode(label: String, code: String) = Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.width(64.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(imeiDisplay(code), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
}
