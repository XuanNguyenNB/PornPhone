package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.backup.BackupManager
import com.xuannguyen.phonewarranty.backup.BackupState
import com.xuannguyen.phonewarranty.license.FREE_STOCK_LIMIT
import com.xuannguyen.phonewarranty.license.Licensing
import com.xuannguyen.phonewarranty.license.Plan
import com.xuannguyen.phonewarranty.license.activationError
import com.xuannguyen.phonewarranty.license.canAddToStock
import com.xuannguyen.phonewarranty.license.freeSlots
import com.xuannguyen.phonewarranty.logic.today
import java.time.LocalDate

/** Free-plan limits met while adding phones; [Host] in the app root explains them and offers Pro. */
object ProGate {
    var refusal by mutableStateOf<String?>(null)
    var sheet by mutableStateOf(false)

    /** True when [adding] more phones fit this shop's plan; otherwise shows why. Never blocks restores or sync. */
    suspend fun allowsStock(app: App, adding: Int = 1): Boolean {
        val stock = app.db.devices().stockCount()
        if (canAddToStock(Licensing.current(app), stock, adding)) return true
        refusal = if (adding == 1 || freeSlots(stock) == 0) "Bản miễn phí giữ tối đa $FREE_STOCK_LIMIT máy trong kho, đang có $stock máy. Bán bớt máy hoặc nâng cấp Pro để nhập thêm."
        else "Bản miễn phí giữ tối đa $FREE_STOCK_LIMIT máy trong kho: còn ${freeSlots(stock)} chỗ, đang nhập $adding máy. Bớt máy trong lô hoặc nâng cấp Pro."
        return false
    }

    @Composable
    fun Host() {
        val owner = isOwner()
        refusal?.let { text ->
            AlertDialog(
                onDismissRequest = { refusal = null },
                title = { Text("Đã đủ $FREE_STOCK_LIMIT máy trong kho") },
                text = { Text(if (owner) text else "$text Liên hệ chủ shop để nâng cấp.") },
                confirmButton = { if (owner) TextButton(onClick = { refusal = null; sheet = true }) { Text("Xem gói Pro") } },
                dismissButton = { TextButton(onClick = { refusal = null }) { Text("Đóng") } },
            )
        }
        if (sheet) ProSheet { sheet = false }
    }
}

fun planLabel(plan: Plan, stock: Int) = when (plan) {
    Plan.Free -> "Miễn phí · $stock/$FREE_STOCK_LIMIT máy trong kho"
    is Plan.Pro -> "Pro" + (if (plan.early) " tặng shop cũ" else "") + " · đến ${dmy(plan.until)}"
}

private fun dmy(d: LocalDate) = "%02d/%02d/%d".format(d.dayOfMonth, d.monthValue, d.year)

/** Plan, usage, what Pro adds, and where the owner pastes the code bought for the shop's Drive account. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProSheet(onDone: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val plan by remember { Licensing.observe(app) }.collectAsStateWithLifecycle(Plan.Free)
    val stock by dbState(0) { devices().observeStockCount() }
    val backup by remember { BackupManager.state(context) }.collectAsState(BackupState())
    val owner = isOwner()
    var code by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val snack = rememberSnack()

    // No drag-to-dismiss: a long pasted code and an error message make this sheet scroll.
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetGesturesEnabled = false) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Gói PornPhone", style = MaterialTheme.typography.titleLarge)
            Text(planLabel(plan, stock), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                "Miễn phí: 1 máy, tối đa $FREE_STOCK_LIMIT máy trong kho. Pro: không giới hạn máy trong kho, đồng bộ nhiều điện thoại trong shop. " +
                    "Sao lưu Google Drive, in, khách hàng, sửa chữa, bảo hành dùng được ở cả hai gói. Hết Pro không mất dữ liệu.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (owner) {
                Text("Kích hoạt Pro", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
                Text(
                    if (backup.email.isNotEmpty()) "Mã gắn với tài khoản Drive của shop: ${backup.email}. Mua Pro: gửi email này tới nguyen03092003@gmail.com, nhận mã rồi dán vào đây. Mọi máy đăng nhập cùng tài khoản dùng chung một mã."
                    else "Mã gắn với tài khoản Google Drive của shop: kết nối Drive ở Thêm → Sao lưu & đồng bộ trước, rồi gửi email đó tới nguyen03092003@gmail.com để mua.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextInput("Mã kích hoạt", code, { code = it; error = null }, placeholder = "PP1-…")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                PrimaryButton(onClick = {
                    error = activationError(code, backup.email, today())
                    if (error == null) { Licensing.save(context, code); code = ""; snack("Đã kích hoạt Pro") }
                }, Modifier.fillMaxWidth().height(52.dp), enabled = code.isNotBlank()) { Text("Kích hoạt") }
            } else Text("Chủ shop quản lý gói và mã kích hoạt.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
