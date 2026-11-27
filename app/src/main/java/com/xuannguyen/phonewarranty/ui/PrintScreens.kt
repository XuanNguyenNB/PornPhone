@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.xuannguyen.phonewarranty.ui

import android.content.Context
import android.graphics.Bitmap
import android.print.PrintAttributes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.Shop
import com.xuannguyen.phonewarranty.data.ShopRepo
import com.xuannguyen.phonewarranty.logic.WarrantyStatus
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.expiresOn
import com.xuannguyen.phonewarranty.logic.text
import com.xuannguyen.phonewarranty.logic.today
import com.xuannguyen.phonewarranty.print.LABELS_PER_PAGE
import com.xuannguyen.phonewarranty.print.LabelData
import com.xuannguyen.phonewarranty.print.PrintJob
import com.xuannguyen.phonewarranty.print.SlipData
import com.xuannguyen.phonewarranty.print.labelsPdf
import com.xuannguyen.phonewarranty.print.renderLabel
import com.xuannguyen.phonewarranty.print.renderSlip
import com.xuannguyen.phonewarranty.print.saveToGallery
import com.xuannguyen.phonewarranty.print.savePng
import com.xuannguyen.phonewarranty.print.shareDir
import com.xuannguyen.phonewarranty.print.shareFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

fun labelData(shop: Shop, row: DeviceRow): LabelData {
    val d = row.device
    return LabelData(
        shop.name, d.name, d.serial,
        d.activatedOn?.let { "BH đến ${expiresOn(it, d.warrantyDays).text()}" }
            ?: listOfNotNull(d.grade.takeIf(String::isNotBlank), d.battery?.let { "pin $it%" }, "BH ${d.warrantyDays} ngày").joinToString(" · "),
    )
}

/** Category terms win over the shop's default ones, so e.g. used phones can carry stricter rules. */
suspend fun slipData(context: Context, db: AppDatabase, shop: Shop, row: DeviceRow): SlipData? {
    val d = row.device
    val sold = d.activatedOn ?: return null
    val categoryTerms = d.categoryId?.let { db.categories().get(it) }?.terms.orEmpty()
    return SlipData(
        shop = shop, logo = ShopRepo.loadLogo(context),
        customerName = row.customerName.orEmpty(), customerPhone = row.customerPhone.orEmpty(),
        deviceName = d.name, serial = d.serial, imei2 = d.imei2,
        soldOn = day(sold), warrantyDays = d.warrantyDays, expiresOn = expiresOn(sold, d.warrantyDays).text(),
        terms = categoryTerms.ifBlank { shop.terms }, printedOn = today().text(), coverage = d.coverage,
    )
}

private enum class PrintKind(val label: String) { SLIP("Phiếu bảo hành"), LABEL("Tem QR") }

@Composable
fun PrintSlipScreen(id: Long, open: (androidx.navigation3.runtime.NavKey) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    val row by dbState(null, id) { devices().observeRow(id) }
    val shop by remember { ShopRepo.flow(context) }.collectAsStateWithLifecycle(initialValue = null)
    var kind by rememberSaveable { mutableStateOf<PrintKind?>(null) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    val r = row; val s = shop
    val sold = r?.device?.activatedOn != null
    val current = kind ?: if (sold) PrintKind.SLIP else PrintKind.LABEL
    val printSlip = rememberPrint(PrintAttributes.MediaSize.ISO_A5)
    val printLabel = rememberPrint(PrintAttributes.MediaSize.ISO_A4)

    LaunchedEffect(r, s, current) {
        if (r == null || s == null) return@LaunchedEffect
        image = null
        image = withContext(Dispatchers.Default) {
            if (current == PrintKind.SLIP) slipData(context, db, s, r)?.let { renderSlip(context, it) } else renderLabel(context, labelData(s, r))
        }
    }

    fun file(ext: String) = File(shareDir(context), (if (current == PrintKind.SLIP) "phieu-bao-hanh-" else "tem-") + r!!.device.serialKey + ext)
    fun shareText() = r?.let { row ->
        val d = row.device
        listOfNotNull(
            "Phiếu bảo hành ${d.name} · IMEI ${d.serial}",
            d.activatedOn?.let { "Bảo hành đến ${expiresOn(it, d.warrantyDays).text()}" },
            s?.name?.takeIf(String::isNotBlank)?.let { name -> listOf(name, s.phone).filter(String::isNotBlank).joinToString(" · ") },
        ).joinToString("\n")
    }.orEmpty()

    Scaffold(
        topBar = {
            BackBar("Phiếu & tem", onBack) {
                TextButton(onClick = { open(ShopSettings) }) { Text("Sửa thông tin shop") }
            }
        },
        bottomBar = {
            val img = image
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(onClick = { img?.let { shareFile(context, it.savePng(file(".png")), "image/png", shareText(), toZalo = true) } }, Modifier.fillMaxWidth().height(52.dp), enabled = img != null) {
                        Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp)); Text("  Gửi qua Zalo")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { img?.let { shareFile(context, it.savePng(file(".png")), "image/png", shareText()) } }, Modifier.weight(1f), enabled = img != null) {
                            Icon(Icons.Default.Share, null, Modifier.size(18.dp)); Text(" Gửi khác")
                        }
                        FilledTonalButton(onClick = {
                            val rr = r ?: return@FilledTonalButton
                            val job = file("").name
                            if (current == PrintKind.SLIP) printSlip(PrintJob.Image(job, img!!)) else printLabel(PrintJob.Labels(job, listOf(labelData(s!!, rr))))
                        }, Modifier.weight(1f), enabled = img != null) {
                            Icon(Icons.Default.Print, null, Modifier.size(18.dp)); Text(" In")
                        }
                        FilledTonalButton(onClick = {
                            val ok = img?.let { saveToGallery(context, it, file("").name) } == true
                            snack(if (ok) "Đã lưu vào thư viện ảnh (Pictures/PhieuBaoHanh)" else "Không lưu được ảnh")
                        }, Modifier.weight(1f), enabled = img != null) {
                            Icon(Icons.Default.Download, null, Modifier.size(18.dp)); Text(" Lưu")
                        }
                    }
                }
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrintKind.entries.forEach { k ->
                    FilterChip(selected = current == k, onClick = { kind = k }, enabled = k != PrintKind.SLIP || sold, label = { Text(k.label) })
                }
            }
            if (!sold) Text("Máy chưa bán nên chỉ in được tem QR. Phiếu bảo hành có sau khi kích hoạt.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s != null && s.name.isBlank()) Panel(Modifier.fillMaxWidth().padding(16.dp), onClick = { open(ShopSettings) }, color = MaterialTheme.colorScheme.tertiaryContainer) {
                Text("Thêm tên, số điện thoại và logo cửa hàng để in lên phiếu →", color = MaterialTheme.colorScheme.onTertiaryContainer)
            }
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), contentAlignment = Alignment.TopCenter) {
                val img = image
                if (img == null) LoadingIndicator(Modifier.padding(48.dp))
                else Surface(shape = MaterialTheme.shapes.medium, shadowElevation = 6.dp, tonalElevation = 0.dp) {
                    Image(img.asImageBitmap(), current.label, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth)
                }
            }
        }
    }
}

// ---------- Batch labels ----------

private enum class BatchFilter(val label: String) { STOCK("Trong kho"), SOLD("Đã bán"), ALL("Tất cả") }

@Composable
fun LabelBatchScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rows by dbState(emptyList()) { devices().observeRows() }
    var filter by rememberSaveable { mutableStateOf(BatchFilter.STOCK) }
    var query by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf(setOf<Long>()) }
    var busy by remember { mutableStateOf(false) }
    val print = rememberPrint(PrintAttributes.MediaSize.ISO_A4)
    val shown = rows.filter { r ->
        val st = r.status()
        (when (filter) { BatchFilter.STOCK -> st == WarrantyStatus.INACTIVE; BatchFilter.SOLD -> st != WarrantyStatus.INACTIVE && st != WarrantyStatus.REVOKED; BatchFilter.ALL -> true }) &&
            (query.isBlank() || r.device.name.contains(query, true) || r.device.serial.contains(query, true))
    }
    val chosen = rows.filter { it.device.id in picked }

    fun pdf(then: (File) -> Unit) = scope.launch {
        busy = true
        val shop = ShopRepo.flow(context).first()
        val out = File(shareDir(context), "tem-qr-${chosen.size}.pdf")
        withContext(Dispatchers.Default) { labelsPdf(context, chosen.map { labelData(shop, it) }, out) }
        busy = false
        then(out)
    }

    Scaffold(
        topBar = {
            BackBar("In tem QR theo lô", onBack) {
                val allPicked = shown.isNotEmpty() && shown.all { it.device.id in picked }
                TextButton(onClick = { picked = if (allPicked) picked - shown.map { it.device.id }.toSet() else picked + shown.map { it.device.id } }) {
                    Text(if (allPicked) "Bỏ chọn" else "Chọn hết")
                }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton(onClick = {
                        scope.launch {
                            val shop = ShopRepo.flow(context).first()
                            print(PrintJob.Labels("tem-qr-${chosen.size}", chosen.map { labelData(shop, it) }))
                        }
                    }, Modifier.weight(1f).height(52.dp), enabled = chosen.isNotEmpty() && !busy) {
                        Icon(Icons.Default.Print, null, Modifier.size(18.dp)); Text("  In ${chosen.size} tem (A4, $LABELS_PER_PAGE tem/trang)")
                    }
                    IconButton(onClick = { pdf { shareFile(context, it, "application/pdf", "Tem QR ${chosen.size} máy") } }, enabled = chosen.isNotEmpty() && !busy) {
                        Icon(Icons.Default.Share, "Chia sẻ PDF")
                    }
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item { SearchField(query, { query = it }, "Tìm tên máy, IMEI") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BatchFilter.entries.forEach { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }) }
                }
            }
            if (shown.isEmpty()) item { EmptyState("Không có máy nào trong mục này") }
            items(shown, key = { it.device.id }) { r ->
                val on = r.device.id in picked
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().animateItem().clickable { picked = if (on) picked - r.device.id else picked + r.device.id },
                ) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = on, onCheckedChange = { picked = if (on) picked - r.device.id else picked + r.device.id })
                        Column(Modifier.weight(1f)) {
                            Text(r.device.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(r.device.serial, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusBadge(r.status())
                    }
                }
            }
        }
    }
}
