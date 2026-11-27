@file:OptIn(ExperimentalMaterial3Api::class)

package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.Deposit
import com.xuannguyen.phonewarranty.data.DepositRow
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.logic.DepositStatus
import com.xuannguyen.phonewarranty.logic.cashEntry
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.depositExpired
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.parseMoney
import com.xuannguyen.phonewarranty.logic.relativeDays
import com.xuannguyen.phonewarranty.logic.today
import kotlinx.coroutines.launch

val DepositRow.status get() = DepositStatus.valueOf(deposit.status)
val DepositRow.expired get() = depositExpired(status, deposit.holdUntil, today())

private val HOLD_CHIPS = listOf("1 ngày" to 1L, "3 ngày" to 3L, "7 ngày" to 7L)

/** Take a deposit to hold an in-stock phone for a customer. The money goes into the cash book right away. */
@Composable
fun DepositSheet(device: Device, onDone: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    val customer = remember { CustomerChoice() }
    var amount by remember { mutableStateOf("") }
    var holdDays by remember { mutableStateOf(3L) }
    var method by remember { mutableStateOf(PAY_METHODS.first()) }
    var note by remember { mutableStateOf("") }
    var qr by remember { mutableStateOf(false) }
    val value = parseMoney(amount) ?: 0
    val who = customer.picked?.name ?: customer.newName.trim()
    if (qr) PayQrSheet("Phiếu đặt cọc", listOf(who, "Cọc giữ máy ${device.name}", "Giữ đến ${day(today().plusDays(holdDays).toEpochDay())}").filter(String::isNotBlank).joinToString("\n"),
        value, "Coc $who") { qr = false }
    val error = when { customer.isEmpty -> "Chọn khách đặt cọc"; value <= 0 -> "Nhập tiền cọc"; else -> null }
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetGesturesEnabled = false) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Nhận cọc · ${device.name}", style = MaterialTheme.typography.titleLarge)
            CustomerPicker(customer)
            MoneyField("Tiền cọc", amount, { amount = it }, Modifier.fillMaxWidth())
            QuickChips(listOf("500k" to "500000", "1 tr" to "1000000", "2 tr" to "2000000"), amount) { amount = it }
            Text("Giữ máy trong · đến ${day(today().plusDays(holdDays).toEpochDay())}", style = MaterialTheme.typography.labelLarge)
            QuickChips(HOLD_CHIPS, holdDays) { holdDays = it }
            QuickChips(PAY_METHODS.map { it to it }, method) { method = it }
            if (method == TRANSFER && value > 0) FilledTonalButton(onClick = { qr = true }, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.QrCode2, null, Modifier.size(18.dp)); Text(" Mã QR chuyển khoản ${money(value)}")
            }
            TextInput("Ghi chú", note, { note = it })
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PrimaryButton(onClick = {
                scope.launch {
                    db.withWriteTransaction {
                        val cid = customer.resolve(db)!!
                        val d = today().toEpochDay()
                        db.deposits().insert(Deposit(deviceId = device.id, customerId = cid, amount = value, method = method, day = d, holdUntil = d + holdDays, status = DepositStatus.HOLDING.name, note = note.trim()))
                        db.cash().insert(cashEntry(value, method, CashEntry.DEPOSIT, customerId = cid, deviceId = device.id, note = device.name))
                    }
                    snack("Đã nhận cọc ${money(value)} · giữ máy $holdDays ngày")
                    onDone()
                }
            }, Modifier.fillMaxWidth().height(52.dp), enabled = error == null) { Text("Nhận cọc ${money(value)}") }
        }
    }
}

/** Banner on the device screen while it's held, with the three ways a deposit ends early. */
@Composable
fun DepositPanel(r: DepositRow) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    var confirm by remember { mutableStateOf<DepositStatus?>(null) }
    val dp = r.deposit
    Panel(Modifier.fillMaxWidth(), color = if (r.expired) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer) {
        Text("Có cọc · ${r.customerName} · ${money(dp.amount)}", style = MaterialTheme.typography.titleSmall)
        Text(if (r.expired) "Hết hạn giữ từ ${day(dp.holdUntil)}" else "Giữ máy đến ${day(dp.holdUntil)} (${relativeDays(dp.holdUntil, today())})", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = {
                scope.launch { db.deposits().update(dp.copy(holdUntil = maxOf(dp.holdUntil, today().toEpochDay()) + 3)); snack("Đã gia hạn giữ máy thêm 3 ngày") }
            }, Modifier.weight(1f)) { Text("+3 ngày") }
            OutlinedButton(onClick = { confirm = DepositStatus.REFUNDED }, Modifier.weight(1f)) { Text("Hoàn cọc") }
            OutlinedButton(onClick = { confirm = DepositStatus.FORFEITED }, Modifier.weight(1f)) { Text("Mất cọc") }
        }
    }
    confirm?.let { s ->
        ConfirmDialog(
            if (s == DepositStatus.REFUNDED) "Hoàn ${money(dp.amount)} cho khách?" else "Khách bỏ cọc?",
            if (s == DepositStatus.REFUNDED) "Ghi chi ${money(dp.amount)} trả lại ${r.customerName}, máy hết giữ." else "Shop giữ ${money(dp.amount)}, máy hết giữ và bán cho người khác được.",
            if (s == DepositStatus.REFUNDED) "Hoàn cọc" else "Mất cọc", { confirm = null },
        ) {
            scope.launch {
                db.withWriteTransaction {
                    db.deposits().update(dp.copy(status = s.name))
                    if (s == DepositStatus.REFUNDED) db.cash().insert(cashEntry(-dp.amount, dp.method, CashEntry.DEPOSIT_REFUND, customerId = dp.customerId, deviceId = dp.deviceId, note = r.deviceName.orEmpty()))
                }
                snack(if (s == DepositStatus.REFUNDED) "Đã hoàn cọc" else "Đã ghi mất cọc")
            }
        }
    }
}

private enum class DepositFilter(val label: String) { HOLDING("Đang giữ"), EXPIRED("Hết hạn giữ"), DONE("Đã xong") }

@Composable
fun DepositsScreen(open: (NavKey) -> Unit, onBack: () -> Unit) {
    val rows by dbState(emptyList()) { deposits().observeRows() }
    DepositsContent(rows, onBack) { open(DeviceDetail(it)) }
}

@Composable
fun DepositsContent(rows: List<DepositRow>, onBack: () -> Unit, onDevice: (Long) -> Unit) {
    var filter by rememberSaveable { mutableStateOf(DepositFilter.HOLDING) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    fun DepositRow.matches(f: DepositFilter) = when (f) {
        DepositFilter.HOLDING -> status == DepositStatus.HOLDING && !expired
        DepositFilter.EXPIRED -> expired
        DepositFilter.DONE -> status != DepositStatus.HOLDING
    }
    val holding = rows.filter { it.status == DepositStatus.HOLDING }
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { ScreenTopBar("Đặt cọc", "${holding.size} máy đang giữ · ${money(holding.sumOf { it.deposit.amount })}", scroll, onBack) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { QuickChips(DepositFilter.entries.map { "${it.label} · ${rows.count { r -> r.matches(it) }}" to it }, filter) { filter = it } }
            val shown = rows.filter { it.matches(filter) }
            if (shown.isEmpty()) item { EmptyState(if (rows.isEmpty()) "Nhận cọc từ màn chi tiết của máy đang trong kho." else "Không có cọc nào trong mục này", icon = Icons.Default.Savings) }
            items(shown, key = { it.deposit.id }) { r ->
                Panel(Modifier.fillMaxWidth().animateItem(), onClick = { onDevice(r.deposit.deviceId) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.customerName ?: "?", 40)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(r.customerName ?: "Khách", style = MaterialTheme.typography.titleSmall)
                            Text(r.deviceName.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Pill(if (r.expired) "Hết hạn" else r.status.label, if (r.expired) MaterialTheme.colorScheme.error else if (r.status == DepositStatus.HOLDING) Color(0xFF2E9D4F) else Color(0xFF8A7F78))
                    }
                    Row(Modifier.padding(top = 10.dp)) {
                        LabeledValue("Tiền cọc", money(r.deposit.amount), Modifier.weight(1f))
                        LabeledValue("Giữ đến", "${day(r.deposit.holdUntil)} · ${relativeDays(r.deposit.holdUntil, today())}", Modifier.weight(1.4f))
                    }
                }
            }
        }
    }
}
