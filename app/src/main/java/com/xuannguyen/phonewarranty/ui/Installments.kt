@file:OptIn(ExperimentalMaterial3Api::class)

package com.xuannguyen.phonewarranty.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.DebtEntry
import com.xuannguyen.phonewarranty.data.Installment
import com.xuannguyen.phonewarranty.data.InstallmentRow
import com.xuannguyen.phonewarranty.data.ShopRepo
import com.xuannguyen.phonewarranty.logic.InstallmentState
import com.xuannguyen.phonewarranty.logic.Open
import com.xuannguyen.phonewarranty.logic.allocatePayment
import com.xuannguyen.phonewarranty.logic.cashEntry
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.installmentMessage
import com.xuannguyen.phonewarranty.logic.installmentState
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.parseMoney
import com.xuannguyen.phonewarranty.logic.relativeDays
import com.xuannguyen.phonewarranty.logic.today
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

val InstallmentRow.state get() = installmentState(item.dueOn, item.amount, item.paid, today())
val InstallmentRow.remaining get() = item.amount - item.paid

fun InstallmentState.color(): Color = when (this) {
    InstallmentState.PAID -> Color(0xFF8A7F78)
    InstallmentState.OVERDUE -> Color(0xFFD93025)
    InstallmentState.DUE_SOON -> Color(0xFFE08A00)
    InstallmentState.UPCOMING -> Color(0xFF3D7BD9)
}

private enum class InstFilter(val label: String) { TODO("Cần thu"), OPEN("Đang góp"), DONE("Đã xong") }

/** Copies the reminder and opens the customer's Zalo chat; Zalo has no API to prefill a message. */
suspend fun remindInstallment(context: Context, r: InstallmentRow, snack: (String) -> Unit) {
    val shop = ShopRepo.flow(context).first()
    val text = installmentMessage(r.customerName.orEmpty(), r.deviceName ?: "máy", r.item.seq, r.item.periods, r.remaining, r.item.dueOn, shop.name)
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Nhắc trả góp", text))
    r.customerPhone?.takeIf(String::isNotBlank)?.let { context.zalo(it) }
    snack("Đã chép tin nhắc · dán vào Zalo")
}

/** Adds each [applied] amount to its installment, marking the ones now fully paid. */
suspend fun applyToInstallments(db: AppDatabase, open: List<Installment>, applied: Map<Long, Long>) {
    val day = today().toEpochDay()
    for (i in open) {
        val add = applied[i.id] ?: continue
        val paid = i.paid + add
        db.installments().update(i.copy(paid = paid, paidOn = if (paid >= i.amount) day else i.paidOn))
    }
}

/** Pays [amount] into the order's open installments, oldest first; books debt and cash in one go. */
suspend fun payInstallments(db: AppDatabase, orderId: Long, customerId: Long, amount: Long, method: String) = db.withWriteTransaction {
    val open = db.installments().openForOrder(orderId)
    applyToInstallments(db, open, allocatePayment(open.map { Open(it.id, it.amount - it.paid) }, amount).first)
    db.debts().insert(DebtEntry(partyType = DebtEntry.CUSTOMER, partyId = customerId, amount = -amount, method = method, date = today().toEpochDay(), note = "Trả góp"))
    db.cash().insert(cashEntry(amount, method, CashEntry.INSTALLMENT, orderId = orderId, customerId = customerId))
}

@Composable
fun InstallmentsScreen(open: (androidx.navigation3.runtime.NavKey) -> Unit, onBack: () -> Unit) {
    val rows by dbState(emptyList()) { installments().observeRows() }
    var paying by remember { mutableStateOf<InstallmentRow?>(null) }
    RequestNotificationPermission()
    InstallmentsContent(rows, onBack, onPay = { paying = it }, onCustomer = { open(CustomerDetail(it)) })
    paying?.let { r -> PayInstallmentSheet(r, rows.filter { it.item.orderId == r.item.orderId }) { paying = null } }
}

@Composable
fun InstallmentsContent(rows: List<InstallmentRow>, onBack: () -> Unit, onPay: (InstallmentRow) -> Unit, onCustomer: (Long) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    var filter by rememberSaveable { mutableStateOf(InstFilter.TODO) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    fun InstallmentRow.matches(f: InstFilter) = when (f) {
        InstFilter.TODO -> state == InstallmentState.OVERDUE || state == InstallmentState.DUE_SOON
        InstFilter.OPEN -> state != InstallmentState.PAID
        InstFilter.DONE -> state == InstallmentState.PAID
    }
    val shown = rows.filter { it.matches(filter) }.let { if (filter == InstFilter.DONE) it.sortedByDescending { r -> r.item.paidOn } else it }
    val owing = rows.filter { it.state != InstallmentState.PAID }.sumOf { it.remaining }
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { ScreenTopBar("Trả góp", "Còn phải thu ${money(owing)} · ${rows.count { it.state == InstallmentState.OVERDUE }} kỳ quá hạn", scroll, onBack) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { QuickChips(InstFilter.entries.map { "${it.label} · ${rows.count { r -> r.matches(it) }}" to it }, filter) { filter = it } }
            if (shown.isEmpty()) item {
                EmptyState(if (rows.isEmpty()) "Chưa có đơn trả góp. Chọn \"Trả góp\" khi tạo đơn bán." else "Không có kỳ nào trong mục này", icon = Icons.Default.CalendarMonth)
            }
            items(shown, key = { it.item.id }) { r ->
                Panel(Modifier.fillMaxWidth().animateItem(), onClick = { onCustomer(r.item.customerId) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.customerName ?: "?", 40)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(r.customerName ?: "Khách", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(r.deviceName, r.orderCode).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Pill(r.state.label, r.state.color())
                    }
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        LabeledValue("Kỳ ${r.item.seq}/${r.item.periods}", money(if (r.state == InstallmentState.PAID) r.item.amount else r.remaining), Modifier.weight(1f))
                        LabeledValue(if (r.state == InstallmentState.PAID) "Đã trả" else "Hạn", r.item.paidOn?.let(::day) ?: "${day(r.item.dueOn)} · ${relativeDays(r.item.dueOn, today())}", Modifier.weight(1.4f),
                            valueColor = if (r.state == InstallmentState.OVERDUE) MaterialTheme.colorScheme.error else Color.Unspecified)
                    }
                    if (r.state != InstallmentState.PAID) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { scope.launch { remindInstallment(context, r, snack) } }, Modifier.weight(1f)) {
                            Icon(Icons.AutoMirrored.Filled.Chat, null, Modifier.size(18.dp)); Text(" Nhắc Zalo")
                        }
                        PrimaryButton(onClick = { onPay(r) }, Modifier.weight(1f)) { Icon(Icons.Default.Payments, null, Modifier.size(18.dp)); Text(" Thu tiền") }
                    }
                }
            }
        }
    }
}

@Composable
private fun PayInstallmentSheet(r: InstallmentRow, sameOrder: List<InstallmentRow>, onDone: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    val openTotal = sameOrder.filter { it.state != InstallmentState.PAID }.sumOf { it.remaining }
    var amount by remember { mutableStateOf(r.remaining.toString()) }
    var method by remember { mutableStateOf(PAY_METHODS.first()) }
    var qr by remember { mutableStateOf(false) }
    val value = parseMoney(amount) ?: 0
    if (qr) PayQrSheet("Thu trả góp", listOfNotNull(r.customerName, listOfNotNull(r.deviceName, r.orderCode).joinToString(" · "),
        "Kỳ ${r.item.seq}/${r.item.periods} · hạn ${day(r.item.dueOn)}").filter(String::isNotBlank).joinToString("\n"),
        value, "${r.orderCode.orEmpty()} Ky ${r.item.seq}") { qr = false }
    val error = when { value <= 0 -> "Nhập số tiền"; value > openTotal -> "Vượt quá số còn góp ${money(openTotal)}"; else -> null }
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetGesturesEnabled = false) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Thu trả góp · ${r.customerName}", style = MaterialTheme.typography.titleLarge)
            Text("Kỳ ${r.item.seq}/${r.item.periods} còn ${money(r.remaining)} · cả đơn còn ${money(openTotal)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyField("Số tiền khách trả", amount, { amount = it }, Modifier.fillMaxWidth())
            QuickChips(listOf("Kỳ này" to r.remaining.toString(), "Trả hết" to openTotal.toString()), amount) { amount = it }
            Text("Trả dư sẽ trừ vào các kỳ sau; trả thiếu thì kỳ này còn lại phần chưa trả.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            QuickChips(PAY_METHODS.map { it to it }, method) { method = it }
            if (method == TRANSFER && value > 0) FilledTonalButton(onClick = { qr = true }, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.QrCode2, null, Modifier.size(18.dp)); Text(" Mã QR chuyển khoản ${money(value)}")
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PrimaryButton(onClick = {
                scope.launch {
                    payInstallments(db, r.item.orderId, r.item.customerId, value, method)
                    snack("Đã thu ${money(value)} trả góp")
                    onDone()
                }
            }, Modifier.fillMaxWidth().height(52.dp), enabled = error == null) { Text("Xác nhận thu ${money(value)}") }
        }
    }
}
