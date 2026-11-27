@file:OptIn(ExperimentalMaterial3Api::class)

package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.Customer
import com.xuannguyen.phonewarranty.logic.Open
import com.xuannguyen.phonewarranty.logic.cashEntry
import com.xuannguyen.phonewarranty.logic.debtPaymentToInstallments
import com.xuannguyen.phonewarranty.data.CustomerRow
import com.xuannguyen.phonewarranty.data.DebtEntry
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.InstallmentRow
import com.xuannguyen.phonewarranty.logic.InstallmentState
import com.xuannguyen.phonewarranty.data.TicketRow
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.moneyShort
import com.xuannguyen.phonewarranty.logic.parseMoney
import com.xuannguyen.phonewarranty.logic.phoneDisplay
import com.xuannguyen.phonewarranty.logic.paymentEntry
import com.xuannguyen.phonewarranty.logic.today
import kotlinx.coroutines.launch

val CUSTOMER_TYPES = listOf("Khách lẻ", "Thân thiết", "Tiềm năng", "Vãng lai")
const val TRANSFER = "Chuyển khoản"
val PAY_METHODS = listOf("Tiền mặt", TRANSFER)

private enum class CustomerFilter(val label: String) { ALL("Tất cả"), OWING("Còn nợ"), LOYAL("Thân thiết") }

@Composable
fun CustomersScreen(open: (NavKey) -> Unit, onBack: () -> Unit) {
    val rows by dbState(emptyList()) { customerRows().observeRows() }
    CustomersContent(rows, open, onBack)
}

@Composable
fun CustomersContent(rows: List<CustomerRow>, open: (NavKey) -> Unit, onBack: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(CustomerFilter.ALL) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val shown = rows.filter { r ->
        (query.isBlank() || r.customer.name.contains(query, true) || r.customer.phone.contains(query)) &&
            when (filter) {
                CustomerFilter.ALL -> true
                CustomerFilter.OWING -> r.balance > 0
                CustomerFilter.LOYAL -> r.customer.type == "Thân thiết"
            }
    }
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            ScreenTopBar("Khách hàng", "${rows.size} khách · ${rows.count { it.balance > 0 }} đang nợ", scroll, onBack)
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { open(CustomerForm()) }, icon = { Icon(Icons.Default.PersonAdd, null) }, text = { Text("Thêm khách") }, expanded = !scroll.state.collapsedFraction.let { it > 0.5f })
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SearchField(query, { query = it }, "Tìm tên hoặc số điện thoại") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CustomerFilter.entries.forEach { f ->
                        val n = when (f) { CustomerFilter.ALL -> rows.size; CustomerFilter.OWING -> rows.count { it.balance > 0 }; CustomerFilter.LOYAL -> rows.count { it.customer.type == "Thân thiết" } }
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text("${f.label} · $n") })
                    }
                }
            }
            if (shown.isEmpty()) item { EmptyState(if (rows.isEmpty()) "Chưa có khách hàng. Khách sẽ tự được tạo khi bạn bán máy." else "Không tìm thấy khách nào", icon = Icons.Default.People) }
            items(shown, key = { it.customer.id }) { r -> CustomerCard(r, Modifier.animateItem()) { open(CustomerDetail(r.customer.id)) } }
        }
    }
}

@Composable
fun SearchField(value: String, onValue: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) = OutlinedTextField(
    value = value,
    onValueChange = onValue,
    placeholder = { Text(placeholder) },
    leadingIcon = { Icon(Icons.Default.Search, null) },
    trailingIcon = trailing ?: { if (value.isNotEmpty()) IconButton(onClick = { onValue("") }) { Icon(Icons.Default.Clear, "Xóa") } },
    singleLine = true,
    shape = MaterialTheme.shapes.extraLarge,
    modifier = modifier.fillMaxWidth(),
)

@Composable
private fun CustomerCard(r: CustomerRow, modifier: Modifier, onClick: () -> Unit) = Panel(modifier.fillMaxWidth(), onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(r.customer.name)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(r.customer.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(phoneDisplay(r.customer.phone), "${r.deviceCount} máy").filter(String::isNotBlank).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (r.balance > 0) Pill("Nợ ${moneyShort(r.balance)}", MaterialTheme.colorScheme.error)
    }
}

// ---------- Detail ----------

@Composable
fun CustomerDetailScreen(id: Long, open: (NavKey) -> Unit, onBack: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val row by dbState(null, id) { customerRows().observeRow(id) }
    val devices by dbState(emptyList(), id) { customerRows().observeDevices(id) }
    val tickets by dbState(emptyList(), id) { repairs().observeForCustomer(id) }
    val ledger by dbState(emptyList(), id) { customerRows().observeLedger(id) }
    var paying by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val snack = rememberSnack()
    val r = row ?: return LoadingScreen("Khách hàng", onBack)

    val installments by dbState(emptyList(), id) { installments().observeForCustomer(id) }
    CustomerDetailContent(r, devices, tickets, ledger, open, onBack, onPay = { paying = true }, onDelete = { confirmDelete = true }, installments = installments)

    if (paying) PaymentSheet(r.customer.name, r.balance, onDismiss = { paying = false }) { amount, method, note ->
        scope.launch {
            db.withWriteTransaction {
                db.debts().insert(paymentEntry(r.customer.id, r.balance, amount, method, today().toEpochDay(), note))
                db.cash().insert(cashEntry(amount, method, CashEntry.DEBT, customerId = r.customer.id, note = note))
                val open = db.installments().openForCustomer(r.customer.id)
                applyToInstallments(db, open, debtPaymentToInstallments(r.balance, open.map { Open(it.id, it.amount - it.paid) }, amount))
            }
        }
        snack("Đã thu ${money(amount)} · ${method.lowercase()}")
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        paying = false
    }
    if (confirmDelete) ConfirmDialog("Xóa khách hàng?", "Xóa ${r.customer.name} khỏi danh sách.", "Xóa", { confirmDelete = false }) {
        scope.launch {
            if (db.customerRows().linkCount(r.customer.id) > 0) blocked = true
            else { db.customerRows().delete(r.customer); onBack() }
        }
    }
    if (blocked) ConfirmDialog("Không thể xóa", "Khách đã có máy, phiếu sửa hoặc công nợ. Hãy giữ lại để không mất lịch sử.", "OK", { blocked = false }) {}
}

@Composable
fun CustomerDetailContent(
    r: CustomerRow, devices: List<DeviceRow>, tickets: List<TicketRow>, ledger: List<DebtEntry>,
    open: (NavKey) -> Unit, onBack: () -> Unit, onPay: () -> Unit, onDelete: () -> Unit,
    installments: List<InstallmentRow> = emptyList(),
) {
    val c = r.customer
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            BackBar("", onBack, scroll) {
                IconButton(onClick = { open(CustomerForm(c.id)) }) { Icon(Icons.Default.Edit, "Sửa") }
                if (isOwner()) IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Xóa") }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(c.name, 72)
                    Text(c.name, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Pill(c.type, MaterialTheme.colorScheme.primary)
                        if (c.phone.isNotBlank()) Text(phoneDisplay(c.phone), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (c.address.isNotBlank()) Text(c.address, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            if (c.phone.isNotBlank()) item { ContactButtons(c.phone, Modifier.fillMaxWidth()) }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    Row {
                        LabeledValue("Đã mua", moneyShort(r.spent), Modifier.weight(1f))
                        LabeledValue("Số máy", "${r.deviceCount}", Modifier.weight(1f))
                        LabeledValue("Còn nợ", money(r.balance), Modifier.weight(1.3f), valueColor = if (r.balance > 0) MaterialTheme.colorScheme.error else Color.Unspecified)
                    }
                    if (r.balance > 0) PrimaryButton(onClick = onPay, Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        Icon(Icons.Default.Payments, null, Modifier.size(18.dp)); Text("  Thu tiền")
                    }
                }
            }
            if (devices.isNotEmpty()) {
                item { SectionHeader("Máy đã mua (${devices.size})") }
                items(devices, key = { "d${it.device.id}" }) { d ->
                    Panel(Modifier.fillMaxWidth(), onClick = { open(DeviceDetail(d.device.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.device.name, style = MaterialTheme.typography.titleSmall)
                                Text("${d.device.serial} · ${d.device.activatedOn?.let(::day) ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            StatusBadge(d.status())
                        }
                    }
                }
            }
            if (tickets.isNotEmpty()) {
                item { SectionHeader("Phiếu sửa chữa (${tickets.size})") }
                items(tickets, key = { "t${it.ticket.id}" }) { t -> TicketCard(t) { open(RepairDetail(t.ticket.id)) } }
            }
            if (installments.isNotEmpty()) {
                item { SectionHeader("Trả góp · còn ${money(installments.filter { it.state != InstallmentState.PAID }.sumOf { it.remaining })}", action = "Mở") { open(Installments) } }
                item {
                    Panel(Modifier.fillMaxWidth()) {
                        installments.forEach { i ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Kỳ ${i.item.seq}/${i.item.periods} · ${day(i.item.dueOn)}", Modifier.weight(1f))
                                Text(money(i.item.amount), Modifier.padding(end = 8.dp), fontWeight = FontWeight.SemiBold)
                                Pill(i.state.label, i.state.color())
                            }
                        }
                    }
                }
            }
            if (ledger.isNotEmpty()) {
                item { SectionHeader("Lịch sử công nợ") }
                item { Panel(Modifier.fillMaxWidth()) { ledger.forEachIndexed { i, e -> if (i > 0) Spacer(Modifier.height(6.dp)); LedgerRow(e) } } }
            }
            if (c.note.isNotBlank()) item { Panel(Modifier.fillMaxWidth()) { Text("Ghi chú", style = MaterialTheme.typography.labelLarge); Text(c.note) } }
        }
    }
}

@Composable
private fun LedgerRow(e: DebtEntry) = Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(e.note.ifBlank { if (e.amount > 0) "Ghi nợ" else "Thanh toán" }, style = MaterialTheme.typography.bodyMedium)
        Text(listOf(day(e.date), e.method).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(
        (if (e.amount > 0) "+" else "−") + money(kotlin.math.abs(e.amount)),
        fontWeight = FontWeight.SemiBold,
        color = if (e.amount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
    )
}

/** Bottom sheet to record money received. Quick chips cover the two common cases: all of it, or half. */
@Composable
fun PaymentSheet(name: String, balance: Long, onDismiss: () -> Unit, onConfirm: (amount: Long, method: String, note: String) -> Unit) {
    var amount by remember { mutableStateOf(balance.toString()) }
    var method by remember { mutableStateOf(PAY_METHODS.first()) }
    var note by remember { mutableStateOf("") }
    val value = parseMoney(amount) ?: 0
    val error = when { value <= 0 -> "Nhập số tiền"; value > balance -> "Vượt quá số nợ ${money(balance)}"; else -> null }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetGesturesEnabled = false) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Thu tiền · $name", style = MaterialTheme.typography.titleLarge)
            Text("Còn nợ ${money(balance)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyField("Số tiền khách trả", amount, { amount = it }, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = value == balance, onClick = { amount = balance.toString() }, label = { Text("Trả hết") })
                FilterChip(selected = value == balance / 2, onClick = { amount = (balance / 2).toString() }, label = { Text("Một nửa") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PAY_METHODS.forEach { m -> FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) }) }
            }
            TextInput("Ghi chú", note, { note = it })
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PrimaryButton(onClick = { onConfirm(value, method, note) }, enabled = error == null, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (error == null) "Xác nhận thu ${money(value)}" else "Xác nhận")
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ---------- Form ----------

/** Editable customer fields; plain state holder so the form body can be screenshot-tested. */
class CustomerDraft {
    var name by mutableStateOf("")
    var phone by mutableStateOf("")
    var gender by mutableStateOf("")
    var birthday by mutableStateOf<Long?>(null)
    var address by mutableStateOf("")
    var type by mutableStateOf(CUSTOMER_TYPES.first())
    var note by mutableStateOf("")
    val values get() = listOf(name, phone, gender, birthday, address, type, note)

    fun load(c: Customer) { name = c.name; phone = c.phone; gender = c.gender; birthday = c.birthday; address = c.address; type = c.type; note = c.note }
    fun applyTo(c: Customer) = c.copy(name = name.trim(), phone = phone.trim(), gender = gender, birthday = birthday, address = address.trim(), type = type, note = note.trim())
}

@Composable
fun CustomerFormContent(title: String, d: CustomerDraft, error: String?, onBack: () -> Unit, onSave: () -> Unit) =
    Scaffold(topBar = { BackBar(title, onBack) }, bottomBar = { SaveBar(error, "Lưu") { onSave() } }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FormSection("Liên hệ") {
                TextInput("Họ và tên *", d.name, { d.name = it }, capitalization = KeyboardCapitalization.Words)
                TextInput("Số điện thoại / Zalo", d.phone, { d.phone = it.filter { ch -> ch.isDigit() || ch == '+' } }, keyboardType = KeyboardType.Phone)
                TextInput("Địa chỉ", d.address, { d.address = it })
            }
            FormSection("Hồ sơ") {
                Text("Phân loại", style = MaterialTheme.typography.labelLarge)
                QuickChips(CUSTOMER_TYPES.map { it to it }, d.type) { d.type = it }
                Text("Giới tính", style = MaterialTheme.typography.labelLarge)
                QuickChips(listOf("Nam" to "Nam", "Nữ" to "Nữ", "Khác" to "Khác"), d.gender) { d.gender = if (d.gender == it) "" else it }
                DateField("Sinh nhật (để nhắc chúc mừng)", d.birthday, { d.birthday = it }, Modifier.fillMaxWidth(), clearable = true)
            }
            FormSection("Ghi chú") { TextInput("Sở thích, lưu ý khi chăm sóc…", d.note, { d.note = it }, singleLine = false, minLines = 3) }
        }
    }

@Composable
fun CustomerFormScreen(id: Long?, onDone: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    val d = remember { CustomerDraft() }
    var base by remember { mutableStateOf<Customer?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(id) { id?.let { db.customers().get(it) }?.let { d.load(it); base = it } }
    val leave = rememberLeaveGuard(*d.values.toTypedArray(), ready = id == null || base != null, onLeave = onDone)

    fun save() = scope.launch {
        if (d.name.trim().length < 2) { error = "Tên khách cần ít nhất 2 ký tự"; return@launch }
        val c = d.applyTo(base ?: Customer(name = ""))
        if (base == null) db.customers().insert(c) else db.customerRows().update(c)
        snack(if (base == null) "Đã thêm khách ${c.name}" else "Đã lưu thông tin khách")
        onDone()
    }

    CustomerFormContent(if (id == null) "Khách hàng mới" else "Sửa khách hàng", d, error, leave) { save() }
}

// ---------- Debts overview ----------

@Composable
fun DebtsScreen(open: (NavKey) -> Unit, onBack: () -> Unit) {
    val rows by dbState(emptyList()) { customerRows().observeRows() }
    val owing = rows.filter { it.balance > 0 }.sortedByDescending { it.balance }
    Scaffold(topBar = { BackBar("Công nợ", onBack) }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.errorContainer) {
                    Column(Modifier.padding(20.dp)) {
                        Text("Tổng phải thu", color = MaterialTheme.colorScheme.onErrorContainer)
                        Text(money(owing.sumOf { it.balance }), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        Text("${owing.size} khách đang nợ", color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
            }
            if (owing.isEmpty()) item { EmptyState("Không ai nợ tiền. Tuyệt!", icon = Icons.Default.Payments) }
            items(owing, key = { it.customer.id }) { r -> CustomerCard(r, Modifier.animateItem()) { open(CustomerDetail(r.customer.id)) } }
        }
    }
}

/** "Pick an existing customer or type a new one" used by sale and repair intake. */
class CustomerChoice {
    var picked by mutableStateOf<Customer?>(null)
    var query by mutableStateOf("")
    var newName by mutableStateOf("")
    var newPhone by mutableStateOf("")
    val isEmpty get() = picked == null && newName.isBlank()

    /** Existing id, or inserts the new customer. Null when nothing was entered. */
    suspend fun resolve(db: com.xuannguyen.phonewarranty.data.AppDatabase): Long? =
        picked?.id ?: newName.trim().takeIf { it.isNotEmpty() }?.let { db.customers().insert(Customer(name = it, phone = newPhone.trim())) }
}

@Composable
fun CustomerPicker(choice: CustomerChoice) {
    // Only touch the database once the user types, so an idle picker costs nothing (and renders in previews).
    val matches = if (choice.query.isBlank()) emptyList() else dbState(emptyList(), choice.query) { customers().search(choice.query.trim()) }.value
    val chosen = choice.picked
    if (chosen != null) {
        Panel(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.secondaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(chosen.name, 40)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(chosen.name, style = MaterialTheme.typography.titleSmall)
                    if (chosen.phone.isNotBlank()) Text(phoneDisplay(chosen.phone), style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { choice.picked = null }) { Icon(Icons.Default.Clear, "Bỏ chọn") }
            }
        }
        return
    }
    SearchField(choice.query, { choice.query = it }, "Tìm khách cũ: tên, SĐT")
    if (choice.query.isNotBlank()) matches.take(4).forEach { c ->
        Surface(onClick = { choice.picked = c; choice.query = "" }, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(c.name, 36)
                Column(Modifier.padding(start = 12.dp)) { Text(c.name, style = MaterialTheme.typography.titleSmall); Text(phoneDisplay(c.phone), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    Text("hoặc khách mới", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextInput("Họ tên", choice.newName, { choice.newName = it }, Modifier.weight(1f))
        TextInput("SĐT", choice.newPhone, { choice.newPhone = it.filter { ch -> ch.isDigit() || ch == '+' } }, Modifier.weight(1f), keyboardType = KeyboardType.Phone)
    }
}
