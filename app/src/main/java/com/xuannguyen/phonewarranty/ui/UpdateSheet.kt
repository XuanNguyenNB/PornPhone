package com.xuannguyen.phonewarranty.ui

import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xuannguyen.phonewarranty.update.Updater
import kotlinx.coroutines.launch

/** Version, what's new, "Tải & cài", and the daily-check switch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Updater.state.collectAsStateWithLifecycle()
    var auto by remember { mutableStateOf(Updater.enabled(context)) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val info = state.available

    fun run(block: suspend () -> Unit) = scope.launch {
        busy = true; error = null
        runCatching { block() }.onFailure { error = it.message ?: "Không thành công. Thử lại." }
        busy = false
    }

    fun install() {
        val i = info ?: return
        // First self-update: Android wants the shop to allow installs from this app once.
        if (!context.packageManager.canRequestPackageInstalls()) {
            error = "Cho phép PornPhone cài ứng dụng (chỉ cần một lần), rồi quay lại bấm Cài."
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
            return
        }
        run { Updater.download(context, i); Updater.install(context, i) }
    }

    // No drag-to-dismiss: like the printer sheet, this one is left for Settings and must still be here on return.
    ModalBottomSheet(onDismissRequest = { if (!busy) onDone() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetGesturesEnabled = false) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Cập nhật ứng dụng", style = MaterialTheme.typography.titleLarge)
            Text("Đang dùng: phiên bản ${Updater.installedName(context)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (info == null) Text(
                if (state.checkedAt > 0) "Đã là bản mới nhất · kiểm tra lúc ${backupTime(state.checkedAt)}" else "Chưa kiểm tra bản mới.",
                style = MaterialTheme.typography.titleSmall,
            ) else {
                Text("Có bản mới ${info.versionName} · ${"%.1f".format(info.size / 1_048_576.0)} MB", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                if (info.notes.isNotEmpty()) Text(info.notes)
            }
            state.progress?.let { p -> LinearProgressIndicator({ p }, Modifier.fillMaxWidth()) }
            (error ?: state.message)?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            if (info != null) PrimaryButton(onClick = ::install, Modifier.fillMaxWidth().height(52.dp), enabled = !busy) {
                Text(if (state.ready) "Cài bản ${info.versionName}" else "Tải & cài")
            }
            FilledTonalButton(onClick = { run { Updater.check(context) } }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Kiểm tra ngay") }

            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Tự kiểm tra mỗi ngày", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Chỉ đọc tệp phiên bản công khai trên apk.choimaytau.com, không gửi dữ liệu của shop. Có Wi-Fi thì tải sẵn bản mới.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(auto, { auto = it; Updater.setEnabled(context, it) })
            }
        }
    }
}
