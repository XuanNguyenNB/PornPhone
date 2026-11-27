@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.logic.WarrantyStatus
import com.xuannguyen.phonewarranty.logic.codeKey
import com.xuannguyen.phonewarranty.logic.imeiDisplay
import com.xuannguyen.phonewarranty.logic.daysLeft
import com.xuannguyen.phonewarranty.logic.millisToDay
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.parseMoney
import com.xuannguyen.phonewarranty.logic.today
import com.xuannguyen.phonewarranty.logic.warrantyStatus
import java.time.ZoneId

/** "Máy cũ · 99% · pin 92%" for used phones, null for new stock. */
fun Device.usedInfo(): String? = if (source != Device.SOURCE_TRADE_IN && grade.isBlank()) null
    else listOfNotNull("Máy cũ", grade.takeIf(String::isNotBlank), battery?.let { "pin $it%" }).joinToString(" · ")

fun DeviceRow.status() = warrantyStatus(device.activatedOn, device.warrantyDays, device.revokedAt != null, today())

private data class AdvancedFilter(
    val brand: String? = null,
    val priceFrom: String = "",
    val priceTo: String = "",
    val createdFrom: Long? = null,
    val createdTo: Long? = null,
) {
    val count get() = listOf(brand != null, priceFrom.isNotEmpty(), priceTo.isNotEmpty(), createdFrom != null, createdTo != null).count { it }

    fun matches(row: DeviceRow): Boolean {
        val d = row.device
        val createdDay = java.time.Instant.ofEpochMilli(d.createdAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        return (brand == null || row.brand == brand) &&
            (parseMoney(priceFrom)?.let { d.importPrice >= it } ?: true) &&
            (parseMoney(priceTo)?.let { d.importPrice <= it } ?: true) &&
            (createdFrom?.let { createdDay >= it } ?: true) &&
            (createdTo?.let { createdDay <= it } ?: true)
    }
}

private fun DeviceRow.matchesQuery(q: String): Boolean {
    if (q.isBlank()) return true
    val key = codeKey(q)
    val d = device
    return (key.isNotEmpty() && (d.serialKey.contains(key) || d.imei2Key.contains(key))) ||
        d.name.contains(q, ignoreCase = true) ||
        customerName?.contains(q, ignoreCase = true) == true ||
        customerPhone?.contains(q) == true
}

enum class DeviceSort(val label: String) { NEWEST("Mới nhập trước"), EXPIRING("Sắp hết hạn trước"), PRICE("Giá nhập cao → thấp") }

private fun List<Pair<DeviceRow, WarrantyStatus>>.sortedBy(sort: DeviceSort) = when (sort) {
    DeviceSort.NEWEST -> sortedByDescending { it.first.device.createdAt }
    // Units under warranty by days left; stock, expired and revoked after them.
    DeviceSort.EXPIRING -> sortedBy { (row, st) ->
        val d = row.device
        if (d.activatedOn != null && (st == WarrantyStatus.ACTIVE || st == WarrantyStatus.EXPIRING)) daysLeft(d.activatedOn, d.warrantyDays, today()) else Long.MAX_VALUE
    }
    DeviceSort.PRICE -> sortedByDescending { it.first.device.importPrice }
}

/** Kho tab ([onBack] null) or a filtered list opened from Tổng quan ([initialStatus] preset). */
@Composable
fun DevicesScreen(open: (NavKey) -> Unit, initialStatus: WarrantyStatus? = null, onBack: (() -> Unit)? = null) {
    val rows by dbState(emptyList()) { devices().observeRows() }
    val held by dbState(emptyList()) { deposits().observeHeldDeviceIds() }
    DevicesContent(rows, open, initialStatus, onBack, held.toSet())
}

@Composable
fun DevicesContent(rows: List<DeviceRow>, open: (NavKey) -> Unit, initialStatus: WarrantyStatus? = null, onBack: (() -> Unit)? = null, held: Set<Long> = emptySet()) {
    var query by rememberSaveable { mutableStateOf("") }
    var statusFilter by rememberSaveable { mutableStateOf(initialStatus) }
    var advanced by remember { mutableStateOf(AdvancedFilter()) }
    var showAdvanced by remember { mutableStateOf(false) }
    var addMenu by remember { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(DeviceSort.NEWEST) }
    var sortMenu by remember { mutableStateOf(false) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val withStatus = remember(rows) { rows.map { it to it.status() } }
    val searched = withStatus.filter { (row, _) -> row.matchesQuery(query) && advanced.matches(row) }
    val shown = searched.filter { statusFilter == null || it.second == statusFilter }.sortedBy(sort)

    BackHandler(enabled = addMenu) { addMenu = false }
    Scaffold(
        Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            val stock = withStatus.count { it.second == WarrantyStatus.INACTIVE }
            ScreenTopBar(
                if (onBack == null) "Kho máy" else statusFilter?.label ?: "Tất cả máy",
                "${rows.size} máy · $stock trong kho",
                scroll, onBack,
            )
        },
        floatingActionButton = {
            FloatingActionButtonMenu(
                expanded = addMenu,
                button = {
                    ToggleFloatingActionButton(checked = addMenu, onCheckedChange = { addMenu = it }) {
                        val icon by remember { derivedStateOf { if (checkedProgress > 0.5f) Icons.Default.Close else Icons.Default.Add } }
                        Icon(rememberVectorPainter(icon), if (addMenu) "Đóng" else "Thêm máy", Modifier.animateIcon({ checkedProgress }))
                    }
                },
            ) {
                FloatingActionButtonMenuItem(onClick = { addMenu = false; open(DeviceForm()) }, icon = { Icon(Icons.Default.Smartphone, null) }, text = { Text("Thêm 1 máy") })
                FloatingActionButtonMenuItem(onClick = { addMenu = false; open(BatchAdd) }, icon = { Icon(Icons.Default.PlaylistAdd, null) }, text = { Text("Nhập lô · quét liên tục") })
                FloatingActionButtonMenuItem(onClick = { addMenu = false; open(TradeIn()) }, icon = { Icon(Icons.Default.SwapHoriz, null) }, text = { Text("Thu máy cũ") })
                FloatingActionButtonMenuItem(onClick = { addMenu = false; open(LabelBatch) }, icon = { Icon(Icons.Default.QrCode2, null) }, text = { Text("In tem QR theo lô") })
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                SearchField(query, { query = it }, "Serial, IMEI, tên máy, khách…", trailing = {
                    Row {
                        Box {
                            IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sắp xếp: ${sort.label}") }
                            DropdownMenu(sortMenu, { sortMenu = false }) {
                                DeviceSort.entries.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text(s.label) },
                                        leadingIcon = { if (s == sort) Icon(Icons.Default.Check, null) },
                                        onClick = { sort = s; sortMenu = false },
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { showAdvanced = true }) {
                            BadgedBox(badge = { if (advanced.count > 0) Badge { Text("${advanced.count}") } }) { Icon(Icons.Default.FilterList, "Lọc nâng cao") }
                        }
                    }
                })
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = statusFilter == null, onClick = { statusFilter = null }, label = { Text("Tất cả · ${searched.size}") })
                    WarrantyStatus.entries.forEach { s ->
                        FilterChip(selected = statusFilter == s, onClick = { statusFilter = if (statusFilter == s) null else s }, label = { Text("${s.label} · ${searched.count { it.second == s }}") })
                    }
                }
            }
            if (shown.isEmpty()) item {
                EmptyState(
                    if (rows.isEmpty()) "Kho đang trống. Thêm máy đầu tiên hoặc quét cả lô cho nhanh." else "Không có máy nào khớp",
                    icon = Icons.Default.Inventory2,
                    action = if (rows.isEmpty()) "Nhập theo lô" else null,
                ) { open(BatchAdd) }
            }
            items(shown, key = { it.first.device.id }) { (row, status) -> DeviceCard(row, status, Modifier.animateItem(), row.device.id in held) { open(DeviceDetail(row.device.id)) } }
        }
    }

    if (showAdvanced) {
        val brands = remember(rows) { rows.mapNotNull { it.brand?.takeIf(String::isNotBlank) }.distinct().sorted() }
        AdvancedFilterSheet(advanced, brands, onDismiss = { showAdvanced = false }) { advanced = it }
    }
}

@Composable
fun DeviceCard(row: DeviceRow, status: WarrantyStatus, modifier: Modifier = Modifier, onDeposit: Boolean = false, onClick: () -> Unit) = Panel(modifier.fillMaxWidth(), onClick = onClick) {
    val d = row.device
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(d.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(imeiDisplay(d.serial), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            d.usedInfo()?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
        }
        Spacer(Modifier.width(8.dp))
        if (onDeposit) Pill("Có cọc", MaterialTheme.colorScheme.tertiary) else StatusBadge(status)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        if (canSeeCost()) LabeledValue("Giá nhập", money(d.importPrice), Modifier.weight(1f))
        LabeledValue("Giá bán", if (d.salePrice > 0) money(d.salePrice) else "—", Modifier.weight(1f))
        LabeledValue(
            "Bảo hành",
            if (d.activatedOn != null && (status == WarrantyStatus.ACTIVE || status == WarrantyStatus.EXPIRING)) "còn ${daysLeft(d.activatedOn, d.warrantyDays, today())} ngày" else "${d.warrantyDays} ngày",
            Modifier.weight(1f),
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (row.customerName != null) {
            Avatar(row.customerName, 22)
            Text("  ${row.customerName}", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else Text("Chưa có khách", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Tạo ${millisToDay(d.createdAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AdvancedFilterSheet(initial: AdvancedFilter, brands: List<String>, onDismiss: () -> Unit, onApply: (AdvancedFilter) -> Unit) {
    var f by remember { mutableStateOf(initial) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Lọc nâng cao", style = MaterialTheme.typography.titleLarge)
            if (brands.isNotEmpty()) {
                Text("Thương hiệu", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    brands.forEach { b -> FilterChip(selected = f.brand == b, onClick = { f = f.copy(brand = if (f.brand == b) null else b) }, label = { Text(b) }) }
                }
            }
            if (canSeeCost()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField("Giá nhập từ", f.priceFrom, { f = f.copy(priceFrom = it) }, Modifier.weight(1f))
                MoneyField("Giá nhập đến", f.priceTo, { f = f.copy(priceTo = it) }, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Ngày tạo từ", f.createdFrom, { f = f.copy(createdFrom = it) }, Modifier.weight(1f), clearable = true)
                DateField("Ngày tạo đến", f.createdTo, { f = f.copy(createdTo = it) }, Modifier.weight(1f), clearable = true)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onApply(AdvancedFilter()); onDismiss() }) { Text("Xóa bộ lọc") }
                TextButton(onClick = { onApply(f); onDismiss() }) { Text("Áp dụng") }
            }
        }
    }
}

