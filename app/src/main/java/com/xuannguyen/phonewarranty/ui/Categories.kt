package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.room3.withWriteTransaction
import com.xuannguyen.phonewarranty.data.Category
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.parseMoney
import kotlinx.coroutines.launch

@Composable
fun CategoriesScreen(open: (NavKey) -> Unit, onBack: () -> Unit) {
    val categories by dbState(emptyList()) { categories().observeAll() }
    Scaffold(
        topBar = { BackBar("Danh mục sản phẩm", onBack) },
        floatingActionButton = { FloatingActionButton(onClick = { open(CategoryForm()) }) { Icon(Icons.Default.Add, "Thêm danh mục") } },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 88.dp)) {
            if (categories.isEmpty()) item { EmptyState("Chưa có danh mục. Tạo danh mục để nhập máy nhanh hơn.") }
            items(categories, key = { it.id }) { c ->
                ListItem(
                    headlineContent = { Text(c.name) },
                    supportingContent = {
                        Text(listOf(c.brand, c.model, c.sku).filter(String::isNotBlank).joinToString(" · ") +
                            " | Niêm yết ${money(c.listPrice)} | BH ${c.warrantyDays} ngày")
                    },
                    modifier = Modifier.clickable { open(CategoryForm(c.id)) },
                )
            }
        }
    }
}

@Composable
fun CategoryFormScreen(id: Long?, onDone: () -> Unit) {
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf<Category?>(null) }
    var name by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var sku by remember { mutableStateOf("") }
    var importPrice by remember { mutableStateOf("") }
    var listPrice by remember { mutableStateOf("") }
    var warrantyDays by remember { mutableStateOf("180") }
    var lowStock by remember { mutableStateOf("") }
    var terms by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val snack = rememberSnack()

    LaunchedEffect(id) {
        val c = id?.let { db.categories().get(it) } ?: return@LaunchedEffect
        base = c; name = c.name; brand = c.brand; model = c.model; sku = c.sku
        importPrice = c.defaultImportPrice.toString(); listPrice = c.listPrice.toString()
        warrantyDays = c.warrantyDays.toString(); lowStock = c.lowStock.toString(); terms = c.terms
    }
    val leave = rememberLeaveGuard(name, brand, model, sku, importPrice, listPrice, warrantyDays, lowStock, terms, ready = id == null || base != null, onLeave = onDone)

    fun save() = scope.launch {
        error = when {
            name.isBlank() -> "Nhập tên danh mục"
            warrantyDays.toIntOrNull() == null -> "Nhập số ngày bảo hành"
            else -> null
        }
        if (error != null) return@launch
        db.categories().upsert(
            (base ?: Category(name = "")).copy(
                name = name.trim(), brand = brand.trim(), model = model.trim(), sku = sku.trim(),
                defaultImportPrice = parseMoney(importPrice) ?: 0, listPrice = parseMoney(listPrice) ?: 0,
                warrantyDays = warrantyDays.toInt(), lowStock = lowStock.toIntOrNull() ?: 0, terms = terms.trim(),
            ),
        )
        snack(if (base == null) "Đã thêm danh mục ${name.trim()}" else "Đã lưu danh mục")
        onDone()
    }

    Scaffold(topBar = {
        BackBar(if (id == null) "Thêm danh mục" else "Sửa danh mục", leave) {
            if (base != null && isOwner()) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Xóa") }
        }
    }, bottomBar = { SaveBar(error, "Lưu") { save() } }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FormSection("Danh mục") {
                TextInput("Tên danh mục *", name, { name = it }, placeholder = "Ví dụ: Oppo Find X9 Ultra", capitalization = KeyboardCapitalization.Words)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextInput("Thương hiệu", brand, { brand = it }, Modifier.weight(1f), capitalization = KeyboardCapitalization.Words)
                    TextInput("Model", model, { model = it }, Modifier.weight(1f))
                }
                TextInput("Mã SKU", sku, { sku = it }, capitalization = KeyboardCapitalization.Characters)
            }
            FormSection("Giá & bảo hành mặc định") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyField("Giá nhập", importPrice, { importPrice = it }, Modifier.weight(1f))
                    MoneyField("Giá niêm yết", listPrice, { listPrice = it }, Modifier.weight(1f))
                }
                NumberField("Bảo hành *", warrantyDays, { warrantyDays = it }, Modifier.fillMaxWidth(), suffix = "ngày")
                QuickChips(WARRANTY_CHIPS, warrantyDays) { warrantyDays = it }
                NumberField("Báo sắp hết hàng khi còn", lowStock, { lowStock = it }, Modifier.fillMaxWidth(), suffix = "máy")
            }
            FormSection("Điều khoản bảo hành riêng") {
                Text("Để trống thì phiếu dùng điều khoản mặc định của cửa hàng.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextInput("Điều khoản (in lên phiếu)", terms, { terms = it }, singleLine = false, minLines = 4)
            }
        }
    }
    if (confirmDelete) base?.let { c ->
        ConfirmDialog("Xóa danh mục?", "Các máy thuộc ${c.name} vẫn giữ nguyên, chỉ bỏ liên kết danh mục.", "Xóa", { confirmDelete = false }) {
            scope.launch {
                db.withWriteTransaction { db.categories().detachDevices(c.id); db.categories().delete(c) }
                onDone()
            }
        }
    }
}
