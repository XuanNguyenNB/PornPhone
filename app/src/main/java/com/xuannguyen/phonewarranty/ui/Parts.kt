@file:OptIn(ExperimentalMaterial3Api::class)

package com.xuannguyen.phonewarranty.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.CashEntry
import com.xuannguyen.phonewarranty.data.Part
import com.xuannguyen.phonewarranty.data.PartRow
import com.xuannguyen.phonewarranty.data.StockMove
import com.xuannguyen.phonewarranty.logic.cashEntry
import com.xuannguyen.phonewarranty.logic.codeKey
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.parseMoney
import com.xuannguyen.phonewarranty.logic.today
import kotlinx.coroutines.launch

private enum class PartFilter(val label: String) { ALL("Tất cả"), ACCESSORY("Phụ kiện"), SPARE("Linh kiện"), LOW("Sắp hết") }

val PartRow.low get() = part.lowStock > 0 && stock <= part.lowStock

@Composable
fun PartsScreen(onBack: () -> Unit) {
    val rows by dbState(emptyList()) { parts().observeRows() }
    var editing by remember { mutableStateOf<Part?>(null) }
    var stockIn by remember { mutableStateOf<PartRow?>(null) }
    var scanning by remember { mutableStateOf(false) }
    PartsContent(rows, onBack, onAdd = { editing = Part(name = "") }, onEdit = { editing = it.part }, onStockIn = { stockIn = it }, onScan = { scanning = true })
    editing?.let { p -> PartSheet(p, isNew = rows.none { it.part.id == p.id }) { editing = null } }
    stockIn?.let { r -> StockInSheet(r) { stockIn = null } }
    if (scanning) {
        val db = rememberDb()
        val scope = rememberCoroutineScope()
        val snack = rememberSnack()
        ScanDialog("Quét mã vạch phụ kiện", onClose = { scanning = false }, onCodes = { codes ->
            scanning = false
            val code = codes.serials.firstOrNull() ?: codes.imeis.firstOrNull() ?: return@ScanDialog
            scope.launch {
                val found = db.parts().byCode(code)
                // Unknown barcode: start a new accessory with the code filled in.
                if (found != null) stockIn = db.parts().row(found.id) else { editing = Part(name = "", code = code); snack("Mã mới, nhập thông tin phụ kiện") }
            }
        })
    }
}

@Composable
fun PartsContent(rows: List<PartRow>, onBack: () -> Unit, onAdd: () -> Unit, onEdit: (PartRow) -> Unit, onStockIn: (PartRow) -> Unit, onScan: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(PartFilter.ALL) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    fun PartRow.matches(f: PartFilter) = when (f) {
        PartFilter.ALL -> true
        PartFilter.ACCESSORY -> part.kind == Part.KIND_ACCESSORY
        PartFilter.SPARE -> part.kind == Part.KIND_SPARE
        PartFilter.LOW -> low
    }
    val searched = rows.filter { query.isBlank() || it.part.name.contains(query, true) || codeKey(it.part.code).contains(codeKey(query)) }
    val shown = searched.filter { it.matches(filter) }
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { ScreenTopBar("Phụ kiện & linh kiện", "${rows.size} mặt hàng · ${rows.count { it.low }} sắp hết", scroll, onBack) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Thêm hàng") }, expanded = scroll.state.collapsedFraction < 0.5f) },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SearchField(query, { query = it }, "Tên hoặc mã vạch", trailing = { IconButton(onClick = onScan) { Icon(Icons.Default.QrCodeScanner, "Quét mã vạch") } }) }
            item { QuickChips(PartFilter.entries.map { "${it.label} · ${searched.count { r -> r.matches(it) }}" to it }, filter) { filter = it } }
            if (shown.isEmpty()) item {
                EmptyState(if (rows.isEmpty()) "Thêm ốp, cường lực, sạc… để bán kèm máy và theo dõi tồn kho." else "Không có mặt hàng nào", icon = Icons.Default.Headphones,
                    action = if (rows.isEmpty()) "Thêm mặt hàng đầu tiên" else null, onAction = onAdd)
            }
            items(shown, key = { it.part.id }) { r -> PartCard(r, Modifier.animateItem(), { onEdit(r) }) { onStockIn(r) } }
        }
    }
}

@Composable
private fun PartCard(r: PartRow, modifier: Modifier, onClick: () -> Unit, onStockIn: () -> Unit) = Panel(modifier.fillMaxWidth(), onClick = onClick) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(r.part.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOf(r.part.kind, r.part.code).filter(String::isNotBlank).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Pill("Tồn ${r.stock}", if (r.low || r.stock <= 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
    }
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        LabeledValue("Giá bán", money(r.part.price), Modifier.weight(1f))
        if (canSeeCost()) LabeledValue("Giá vốn", money(r.part.cost), Modifier.weight(1f))
        FilledTonalButton(onClick = onStockIn) { Icon(Icons.Default.Add, null); Text("Nhập") }
    }
}

@Composable
private fun PartSheet(base: Part, isNew: Boolean, onDone: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    var kind by remember { mutableStateOf(base.kind) }
    var name by remember { mutableStateOf(base.name) }
    var code by remember { mutableStateOf(base.code) }
    var price by remember { mutableStateOf(base.price.takeIf { it > 0 }?.toString().orEmpty()) }
    var cost by remember { mutableStateOf(base.cost.takeIf { it > 0 }?.toString().orEmpty()) }
    var low by remember { mutableStateOf(base.lowStock.takeIf { it > 0 }?.toString().orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (isNew) "Thêm mặt hàng" else "Sửa mặt hàng", style = MaterialTheme.typography.titleLarge)
            QuickChips(listOf(Part.KIND_ACCESSORY to Part.KIND_ACCESSORY, Part.KIND_SPARE to Part.KIND_SPARE), kind) { kind = it }
            TextInput("Tên *", name, { name = it }, placeholder = "Cường lực iPhone 17 Pro, sạc nhanh 33W…")
            TextInput("Mã vạch / SKU", code, { code = it }, capitalization = KeyboardCapitalization.Characters)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField("Giá bán", price, { price = it }, Modifier.weight(1f))
                if (canSeeCost()) MoneyField("Giá vốn", cost, { cost = it }, Modifier.weight(1f))
            }
            NumberField("Báo sắp hết khi còn", low, { low = it }, Modifier.fillMaxWidth(), suffix = "cái")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isNew && isOwner()) TextButton(onClick = {
                    scope.launch {
                        if (db.parts().linkCount(base.id) > 0) error = "Mặt hàng đã có lịch sử nhập/bán, không xóa được"
                        else { db.parts().delete(base); snack("Đã xóa ${base.name}"); onDone() }
                    }
                }, Modifier.height(52.dp)) { Text("Xóa") }
                PrimaryButton(onClick = {
                    if (name.isBlank()) { error = "Nhập tên mặt hàng"; return@PrimaryButton }
                    scope.launch {
                        db.parts().upsert(base.copy(kind = kind, name = name.trim(), code = code.trim(), price = parseMoney(price) ?: 0, cost = parseMoney(cost) ?: 0, lowStock = low.toIntOrNull() ?: 0))
                        snack(if (isNew) "Đã thêm ${name.trim()} · bấm Nhập để thêm tồn kho" else "Đã lưu")
                        onDone()
                    }
                }, Modifier.weight(1f).height(52.dp)) { Text("Lưu") }
            }
        }
    }
}

/** Receiving goods: stock goes up, the latest unit cost becomes the item's cost, and the money out is booked. */
@Composable
private fun StockInSheet(r: PartRow, onDone: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    var qty by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf(r.part.cost.takeIf { it > 0 }?.toString().orEmpty()) }
    var method by remember { mutableStateOf(PAY_METHODS.first()) }
    var paid by remember { mutableStateOf(true) }
    val n = qty.toIntOrNull() ?: 0
    val unit = parseMoney(cost) ?: 0
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Nhập kho · ${r.part.name}", style = MaterialTheme.typography.titleLarge)
            Text("Đang tồn ${r.stock}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Số lượng", qty, { qty = it }, Modifier.weight(1f), suffix = "cái")
                if (canSeeCost()) MoneyField("Giá vốn / cái", cost, { cost = it }, Modifier.weight(1.4f))
            }
            QuickChips(listOf("5" to "5", "10" to "10", "20" to "20", "50" to "50"), qty) { qty = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Ghi chi tiền nhập hàng", style = MaterialTheme.typography.titleSmall)
                    Text("Tắt nếu nợ nhà cung cấp hoặc đã trả trước", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(paid, { paid = it })
            }
            if (paid) QuickChips(PAY_METHODS.map { it to it }, method) { method = it }
            Spacer(Modifier.height(4.dp))
            PrimaryButton(onClick = {
                scope.launch {
                    db.withWriteTransaction {
                        db.parts().insertMove(StockMove(partId = r.part.id, qty = n, type = "Nhập kho", unitCost = unit, date = today().toEpochDay()))
                        if (unit > 0) db.parts().upsert(r.part.copy(cost = unit))
                        if (paid && unit > 0) db.cash().insert(cashEntry(-unit * n, method, CashEntry.STOCK_IN, note = "${r.part.name} × $n"))
                    }
                    snack("Đã nhập $n ${r.part.name}")
                    onDone()
                }
            }, Modifier.fillMaxWidth().height(52.dp), enabled = n > 0) { Text(if (n > 0) "Nhập $n cái · ${money(unit * n)}" else "Nhập kho") }
        }
    }
}
