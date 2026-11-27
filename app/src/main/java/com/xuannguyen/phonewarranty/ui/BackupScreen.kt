@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.xuannguyen.phonewarranty.ui

import com.xuannguyen.phonewarranty.license.isPro
import com.xuannguyen.phonewarranty.license.Licensing
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.backup.Backup
import com.xuannguyen.phonewarranty.backup.BackupManager
import com.xuannguyen.phonewarranty.backup.BackupState
import com.xuannguyen.phonewarranty.backup.DriveFile
import com.xuannguyen.phonewarranty.backup.RestoreGate
import com.xuannguyen.phonewarranty.backup.exportDevicesCsv
import com.xuannguyen.phonewarranty.backup.importDevices
import com.xuannguyen.phonewarranty.backup.newInStock
import com.xuannguyen.phonewarranty.backup.readText
import com.xuannguyen.phonewarranty.logic.CsvImport
import com.xuannguyen.phonewarranty.logic.imeiDisplay
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.readDevicesCsv
import com.xuannguyen.phonewarranty.print.shareDir
import com.xuannguyen.phonewarranty.print.shareFile
import com.xuannguyen.phonewarranty.data.SyncConflict
import com.xuannguyen.phonewarranty.sync.Link
import com.xuannguyen.phonewarranty.sync.PeerDevice
import com.xuannguyen.phonewarranty.sync.Sync
import com.xuannguyen.phonewarranty.sync.SyncEngine
import com.xuannguyen.phonewarranty.sync.deviceId
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val stamp = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")
fun backupTime(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(stamp)

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    // Blank (decoy) mode shows Drive as never connected and touches nothing real.
    val state by remember { if (app.decoy) flowOf(BackupState()) else BackupManager.state(context) }.collectAsStateWithLifecycle(BackupState())
    var backups by remember { mutableStateOf<List<DriveFile>?>(null) }
    var confirmRestore by remember { mutableStateOf<DriveFile?>(null) }
    var csv by remember { mutableStateOf<CsvImport?>(null) }
    var replace by remember { mutableStateOf<Pair<String, Link.Replace>?>(null) }
    fun say(text: String) = snack(text)
    val drive = rememberDriveAccess(::say)
    val busy = drive.busy
    val pendingChanges by dbState(0) { sync().observePending() }
    val conflicts by dbState(emptyList()) { sync().observeConflicts() }
    var devices by remember { mutableStateOf(Sync.devices(context)) }

    val plan by remember { Licensing.observe(app) }.collectAsStateWithLifecycle(null)

    /** Connect, then share this phone's data with the shop's Drive or take the shop's data over. Multi-phone sync is Pro. */
    fun startLink() = drive.run("connect") { token ->
        when (val r = Sync.link(app, token, seed = true)) {
            Link.Shared -> { devices = Sync.devices(context); say("Đã bật đồng bộ · dữ liệu máy này dùng chung cho cả shop") }
            is Link.Replace -> if (app.db.sync().dataCount() == 0) RestoreGate.run(app) { Sync.join(app, token, r.latest, r.email) } else replace = token to r
            Link.NoShop -> Unit
        }
    }

    fun link() {
        if (plan?.isPro == true) startLink() else ProGate.sheet = true
    }

    fun syncNow() = drive.run("sync") { token ->
        val r = Sync.run(app, token)
        devices = Sync.devices(context)
        say(if (r == null) "Chưa bật đồng bộ" else "Đã đồng bộ · nhận ${r.pulled}, gửi ${r.pushed} thay đổi")
    }

    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (app.decoy) { say("File không hợp lệ"); return@rememberLauncherForActivityResult }
        val file = File(context.cacheDir, "picked.zip")
        context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
        RestoreGate.run(app) { Backup.restore(app, file) }
    }
    val pickCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) csv = readDevicesCsv(readText(context, uri))
    }

    Scaffold(topBar = { BackBar("Sao lưu & đồng bộ", onBack) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Free plan: Drive for backup only. Sync.link would also start sharing the data between phones.
            item { DriveCard(state, busy, onConnect = {
                if (plan?.isPro == true) startLink() else drive.run("connect") { token -> BackupManager.connected(app, token); say("Đã kết nối Google Drive · sao lưu tự động đã bật") }
            }, onBackup = {
                drive.run("backup") { token -> val f = BackupManager.backupNow(app, token); backups = null; say("Đã sao lưu ${f.name}") }
            }, onDisconnect = {
                scope.launch { BackupManager.disconnect(context); backups = null }
            }, onAuto = { on -> scope.launch { BackupManager.setAuto(context, on) } }) }

            if (state.syncing) {
                item { SyncCard(state, busy, pendingChanges, Sync.running, onSync = ::syncNow) }
                // Change files older than KEEP_DAYS are gone from Drive, so a long-offline phone must reload the shop's backup.
                if (state.lastSyncAt > 0 && System.currentTimeMillis() - state.lastSyncAt > (SyncEngine.KEEP_DAYS - 5) * 86_400_000L) item {
                    Panel(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.errorContainer, onClick = {
                        drive.run("sync") { token ->
                            runCatching { Sync.run(app, token) } // send what this phone still has before replacing it
                            val latest = BackupManager.list(token).firstOrNull() ?: return@run say("Drive chưa có bản sao lưu nào")
                            RestoreGate.run(app) { Sync.join(app, token, latest, state.email) }
                        }
                    }) {
                        Text("Máy này lâu chưa đồng bộ", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        Text("Chạm để tải lại dữ liệu shop từ Drive. Thay đổi chưa gửi trên máy này sẽ được gửi trước.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
                if (devices.isNotEmpty()) {
                    item { SectionHeader("Các máy trong shop") }
                    item { DevicesPanel(devices, deviceId(context)) }
                }
                if (conflicts.isNotEmpty()) {
                    item { SectionHeader("Cần xem lại (${conflicts.size})", action = "Thử lại") { Sync.retryAll(context); syncNow() } }
                    items(conflicts, key = { it.id }) { c -> ConflictRow(c) { scope.launch { app.db.sync().dismissConflict(c.id) } } }
                }
            } else if (state.connected) item {
                Panel(Modifier.fillMaxWidth(), onClick = ::link) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Sync, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text("Bật đồng bộ nhiều máy", style = MaterialTheme.typography.titleSmall)
                            Text("Các máy đăng nhập cùng tài khoản Google này sẽ dùng chung dữ liệu", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            // While syncing, restoring an old backup would only be overwritten again by newer changes from other phones.
            if (state.connected && !state.syncing) {
                item { SectionHeader("Bản sao lưu trên Drive", action = if (backups == null) "Xem danh sách" else "Tải lại") { drive.run("list") { backups = BackupManager.list(it) } } }
                val list = backups
                if (busy == "list") item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingIndicator() } }
                else if (list != null && list.isEmpty()) item { EmptyState("Chưa có bản sao lưu nào trên Drive") }
                else if (list != null) items(list, key = { it.id }) { f ->
                    Panel(Modifier.fillMaxWidth(), onClick = { confirmRestore = f }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Restore, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(runCatching { backupTime(Instant.parse(f.createdTime).toEpochMilli()) }.getOrDefault(f.name), style = MaterialTheme.typography.titleSmall)
                                Text("${f.size / 1024} KB · chạm để khôi phục", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            item { SectionHeader("File sao lưu trên máy") }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    ActionRow("Xuất file sao lưu (.zip)", "Gửi qua Zalo, lưu USB… để cất giữ thêm", Icons.Default.Unarchive) {
                        scope.launch {
                            val zip = Backup.create(context, app.db, File(shareDir(context), Backup.fileName()))
                            shareFile(context, zip, "application/zip", "Sao lưu dữ liệu bảo hành")
                        }
                    }
                    ActionRow("Khôi phục từ file", "Chọn file .zip đã xuất trước đó", Icons.Default.Restore) { pickBackup.launch(arrayOf("application/zip", "application/octet-stream")) }
                }
            }

            item { SectionHeader("Excel / CSV") }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    ActionRow("Xuất danh sách máy (.csv)", "Mở bằng Excel hoặc Google Sheets", Icons.Default.FileUpload) {
                        scope.launch {
                            val file = exportDevicesCsv(app.db, File(shareDir(context), "danh-sach-may.csv"))
                            shareFile(context, file, "text/csv", "Danh sách máy")
                        }
                    }
                    ActionRow("Nhập máy từ CSV", "Chuyển dữ liệu từ Qranty hoặc file Excel", Icons.Default.FileDownload) {
                        pickCsv.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel"))
                    }
                    Text(
                        "File cần dòng đầu là tên cột: Serial/IMEI, Tên máy, Giá nhập, Giá bán, Bảo hành, Ngày tạo, Ngày bán, Khách hàng, SĐT. Excel: Lưu thành → CSV UTF-8.",
                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    confirmRestore?.let { f ->
        ConfirmDialog(
            "Khôi phục bản này?",
            "Toàn bộ dữ liệu hiện tại trên máy sẽ được thay bằng bản sao lưu lúc ${runCatching { backupTime(Instant.parse(f.createdTime).toEpochMilli()) }.getOrDefault(f.name)}. App sẽ tự khởi động lại.",
            "Khôi phục", { confirmRestore = null },
        ) { drive.run("restore") { token -> RestoreGate.run(app) { BackupManager.restoreFromDrive(app, token, f) } } }
    }
    replace?.let { (token, r) ->
        ReplaceDialog(r, onDismiss = { replace = null }, onUseShop = {
            replace = null
            RestoreGate.run(app) { Sync.join(app, token, r.latest, r.email) }
        }, onKeepLocal = {
            replace = null
            drive.run("connect") { Sync.share(app, token, r.email); devices = Sync.devices(context); say("Đã bật đồng bộ · dữ liệu máy này dùng chung cho cả shop") }
        })
    }
    csv?.let { result -> CsvSheet(result, onDismiss = { csv = null }) {
        scope.launch {
            if (!ProGate.allowsStock(app, newInStock(app.db, result.devices))) { csv = null; return@launch }
            val r = importDevices(app.db, result.devices)
            csv = null
            say("Đã thêm ${r.added} máy" + if (r.skipped > 0) ", bỏ qua ${r.skipped} máy đã có trong kho" else "")
        }
    } }
}

@Composable
private fun DriveCard(state: BackupState, busy: String?, onConnect: () -> Unit, onBackup: () -> Unit, onDisconnect: () -> Unit, onAuto: (Boolean) -> Unit) {
    val stale = state.connected && System.currentTimeMillis() - state.lastBackupAt > 3 * 86_400_000L
    val (icon, tint) = when {
        !state.connected -> Icons.Default.CloudOff to MaterialTheme.colorScheme.onSurfaceVariant
        stale || state.lastError.isNotEmpty() -> Icons.Default.Cloud to MaterialTheme.colorScheme.error
        else -> Icons.Default.CloudDone to Color(0xFF2E9D4F)
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(36.dp), tint = tint)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text("Google Drive", style = MaterialTheme.typography.titleLarge)
                    Text(if (state.connected) state.email else "Chưa kết nối", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                when {
                    !state.connected -> "Dữ liệu chỉ nằm trên máy này. Kết nối Drive của shop để mất máy vẫn khôi phục được."
                    state.lastBackupAt == 0L -> "Chưa sao lưu lần nào"
                    else -> "Sao lưu gần nhất: ${backupTime(state.lastBackupAt)}"
                },
                color = if (stale) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (state.lastError.isNotEmpty()) Text(state.lastError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            PrivacyLink()
            Spacer(Modifier.height(16.dp))
            if (!state.connected) PrimaryButton(onClick = onConnect, Modifier.fillMaxWidth().height(52.dp), enabled = busy == null) {
                if (busy == "connect") LoadingIndicator(Modifier.size(24.dp)) else Text("Kết nối Google Drive")
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(onClick = onBackup, Modifier.weight(1f).height(52.dp), enabled = busy == null) {
                        if (busy == "backup") LoadingIndicator(Modifier.size(24.dp)) else Text("Sao lưu ngay")
                    }
                    OutlinedButton(onClick = onDisconnect, Modifier.height(52.dp), enabled = busy == null) { Text("Ngắt") }
                }
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Tự sao lưu mỗi đêm", style = MaterialTheme.typography.titleSmall)
                        Text("Khoảng 2 giờ sáng khi có mạng · giữ 10 bản mới nhất", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = state.auto, onCheckedChange = onAuto)
                }
            }
        }
    }
}

@Composable
private fun ActionRow(title: String, hint: String, icon: ImageVector, onClick: () -> Unit) =
    Surface(onClick = onClick, color = Color.Transparent, shape = MaterialTheme.shapes.medium) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

/** Preview before import: what was understood from the file, so a wrong column mapping is caught early. */
@Composable
private fun CsvSheet(result: CsvImport, onDismiss: () -> Unit, onImport: () -> Unit) =
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.TableChart, null, tint = MaterialTheme.colorScheme.primary)
                Text("  Đọc được ${result.devices.size} máy", style = MaterialTheme.typography.titleLarge)
            }
            if (result.columns.isNotEmpty()) Text(
                "Cột nhận ra: " + result.columns.keys.joinToString(", ") { it.label },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            result.devices.take(4).forEach { d ->
                Panel(Modifier.fillMaxWidth()) {
                    Text(d.name, style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull(d.serial, money(d.importPrice).takeIf { d.importPrice > 0 }, "BH ${d.warrantyDays} ngày", d.customer.takeIf(String::isNotBlank)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (result.devices.size > 4) Text("… và ${result.devices.size - 4} máy nữa", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (result.errors.isNotEmpty()) {
                Text("${result.errors.size} dòng bỏ qua", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                result.errors.take(5).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
            Text("Máy đã có trong kho (trùng IMEI) sẽ được giữ nguyên, không ghi đè.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDismiss, Modifier.height(52.dp)) { Text("Hủy") }
                PrimaryButton(onClick = onImport, Modifier.weight(1f).height(52.dp), enabled = result.devices.isNotEmpty()) { Text("Nhập ${result.devices.size} máy") }
            }
        }
    }

/** Shown instead of the whole app while a restore swaps the database file. */
@Composable
fun RestoringScreen() = Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    // Not active but an error: the backup was rejected before anything was replaced. The screens behind were
    // torn down for the restore, so the message has to be read here, not in a snackbar on a screen that is gone.
    val rejected = !RestoreGate.active
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (rejected) Icon(Icons.Default.Warning, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.error)
        else LoadingIndicator(Modifier.size(64.dp))
        Text(if (rejected) "Không khôi phục được" else "Đang khôi phục dữ liệu…", Modifier.padding(top = 24.dp), style = MaterialTheme.typography.titleLarge)
        Text(RestoreGate.error ?: "Đừng tắt app. App sẽ tự mở lại khi xong.", Modifier.padding(top = 8.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (rejected) {
            Text("Dữ liệu hiện có trên máy không bị thay đổi.", Modifier.padding(top = 8.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            PrimaryButton(onClick = { RestoreGate.error = null }, Modifier.padding(top = 24.dp)) { Text("Đóng") }
        }
    }
}


@Composable
fun SyncCard(state: BackupState, busy: String?, pending: Int, running: Boolean, onSync: () -> Unit) =
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Sync, null, Modifier.size(32.dp), tint = if (state.syncError.isEmpty()) Color(0xFF2E9D4F) else MaterialTheme.colorScheme.error)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text("Đồng bộ nhiều máy", style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            running || busy == "sync" -> "Đang đồng bộ…"
                            state.lastSyncAt == 0L -> "Chưa đồng bộ lần nào"
                            else -> "Lần cuối: ${backupTime(state.lastSyncAt)}"
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                if (pending == 0) "Mọi thay đổi trên máy này đã lên Drive." else "$pending thay đổi đang chờ gửi lên Drive.",
                Modifier.padding(top = 12.dp),
            )
            Text("Tự đồng bộ khi mở app, sau mỗi lần lưu và 15 phút một lần khi có mạng.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.syncError.isNotEmpty()) Text(state.syncError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            PrimaryButton(onClick = onSync, Modifier.fillMaxWidth().padding(top = 16.dp).height(52.dp), enabled = busy == null && !running) {
                if (busy == "sync") LoadingIndicator(Modifier.size(24.dp)) else Text("Đồng bộ ngay")
            }
        }
    }

@Composable
fun DevicesPanel(devices: List<PeerDevice>, me: String) = Panel(Modifier.fillMaxWidth()) {
    devices.forEach { d ->
        Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.PhoneAndroid, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(d.label + if (d.id == me) " (máy này)" else "", style = MaterialTheme.typography.titleSmall)
                Text(listOf(d.user, "đồng bộ ${backupTime(d.lastSeen)}").filter(String::isNotBlank).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** A row another phone sent that clashed here, almost always the same IMEI entered on two phones. */
@Composable
fun ConflictRow(c: SyncConflict, onDismiss: () -> Unit) = Panel(Modifier.fillMaxWidth()) {
    val row = runCatching { org.json.JSONObject(c.row) }.getOrNull()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error)
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(row?.optString("name")?.takeIf(String::isNotBlank) ?: c.tbl, style = MaterialTheme.typography.titleSmall)
            row?.optString("serial")?.takeIf(String::isNotBlank)?.let { Text(imeiDisplay(it), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")) }
            Text(
                if (c.tbl == "Device") "Máy này đã được nhập ở 2 điện thoại khác nhau. Xóa bản trùng ở một máy rồi bấm Thử lại."
                else "Không áp được thay đổi từ máy khác: ${c.reason}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onDismiss) { Text("Bỏ qua") }
    }
}

@Composable
private fun ReplaceDialog(r: Link.Replace, onDismiss: () -> Unit, onUseShop: () -> Unit, onKeepLocal: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Drive này đã có dữ liệu") },
    text = {
        Text(
            "Tài khoản ${r.email} đã có dữ liệu shop (sao lưu lúc ${runCatching { backupTime(Instant.parse(r.latest.createdTime).toEpochMilli()) }.getOrDefault(r.latest.name)}).\n\n" +
                "Dùng dữ liệu đó thì dữ liệu đang có trên máy này được thay thế (app vẫn giữ 1 bản dự phòng trong máy)." +
                if (r.canKeepLocal) "\n\nNếu đó chỉ là các bản sao lưu cũ của chính máy này, chọn Giữ dữ liệu máy này." else "",
        )
    },
    confirmButton = { TextButton(onClick = onUseShop) { Text("Dùng dữ liệu trên Drive") } },
    dismissButton = {
        Row {
            if (r.canKeepLocal) TextButton(onClick = onKeepLocal) { Text("Giữ dữ liệu máy này") }
            TextButton(onClick = onDismiss) { Text("Hủy") }
        }
    },
)
