package com.xuannguyen.phonewarranty.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.Bitmap
import android.print.PrintAttributes
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.xuannguyen.phonewarranty.data.Customer
import com.xuannguyen.phonewarranty.data.InstallmentRow
import com.xuannguyen.phonewarranty.data.SaleLine
import com.xuannguyen.phonewarranty.data.SaleOrder
import com.xuannguyen.phonewarranty.data.ShopRepo
import com.xuannguyen.phonewarranty.logic.LineAmount
import com.xuannguyen.phonewarranty.logic.LineKind
import com.xuannguyen.phonewarranty.logic.day
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.orderTotals
import com.xuannguyen.phonewarranty.logic.phoneDisplay
import com.xuannguyen.phonewarranty.logic.text
import com.xuannguyen.phonewarranty.logic.today
import com.xuannguyen.phonewarranty.print.InvoiceData
import com.xuannguyen.phonewarranty.print.InvoiceLine
import com.xuannguyen.phonewarranty.print.PrintJob
import com.xuannguyen.phonewarranty.print.renderInvoice
import com.xuannguyen.phonewarranty.print.savePng
import com.xuannguyen.phonewarranty.print.shareDir
import com.xuannguyen.phonewarranty.print.shareFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

fun SaleOrder.totals(lines: List<SaleLine>) = orderTotals(lines.map { LineAmount(LineKind.of(it.kind), it.qty, it.price, it.cost) }, discount, deposit)

fun invoiceLines(lines: List<SaleLine>) = lines.map { l ->
    val kind = LineKind.of(l.kind)
    InvoiceLine(
        text = if (kind == LineKind.TRADE_IN) "Thu máy cũ: ${l.description}" else l.description,
        sub = when (kind) { LineKind.DEVICE, LineKind.TRADE_IN -> "" ; else -> kind.label },
        qty = l.qty, amount = l.price * l.qty, deduction = kind == LineKind.TRADE_IN,
    )
}

/** After saving an order: hand over the invoice and each phone's warranty slip, the two things the customer leaves with. */
@Composable
fun OrderDoneScreen(id: Long, open: (NavKey) -> Unit, onHome: () -> Unit) {
    val context = LocalContext.current
    val db = rememberDb()
    val scope = rememberCoroutineScope()
    val print = rememberPrint(PrintAttributes.MediaSize.ISO_A5)
    val order by dbState(null, id) { orders().observe(id) }
    val lines by dbState(emptyList(), id) { orders().observeLinesOf(id) }
    val paid by dbState(0L, id) { cash().observePaidForOrder(id) }
    val plan by dbState(emptyList<InstallmentRow>(), id) { installments().observeForOrder(id) }
    val customerId = order?.customerId
    var customer by remember { mutableStateOf<Customer?>(null) }
    LaunchedEffect(customerId) { customer = customerId?.let { db.customers().get(it) } }
    if (plan.isNotEmpty()) RequestNotificationPermission()
    val o = order ?: return LoadingScreen("Đơn bán hàng", onHome)
    val t = o.totals(lines)

    suspend fun invoice(): Bitmap {
        val next = plan.firstOrNull { it.remaining > 0 }
        val shop = ShopRepo.flow(context).first()
        return withContext(Dispatchers.Default) {
            renderInvoice(context, InvoiceData(
                shop, ShopRepo.loadLogo(context), o.code, day(o.day), customer?.name.orEmpty(), customer?.phone.orEmpty(),
                invoiceLines(lines), o.discount, o.deposit, t.due, paid,
                plan.map { "Kỳ ${it.item.seq}/${it.item.periods} · ${day(it.item.dueOn)}" to it.item.amount }, today().text(),
                // With installments the customer pays the next period, not the whole balance.
                payLabel = next?.let { "Kỳ ${it.item.seq}/${it.item.periods}" } ?: "Còn lại",
                payAmount = next?.remaining ?: (t.due - paid).coerceAtLeast(0),
            ))
        }
    }
    fun file(ext: String) = File(shareDir(context), "hoa-don-${o.code}$ext")
    val shareText = "Hóa đơn ${o.code} · ${money(t.due)}"

    Scaffold(bottomBar = {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(onClick = { scope.launch { shareFile(context, invoice().savePng(file(".png")), "image/png", shareText, toZalo = true) } }, Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp)); Text("  Gửi hóa đơn qua Zalo")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { scope.launch { shareFile(context, invoice().savePng(file(".png")), "image/png", shareText) } }, Modifier.weight(1f)) {
                        Icon(Icons.Default.Share, null, Modifier.size(18.dp)); Text(" Gửi khác")
                    }
                    FilledTonalButton(onClick = {
                        scope.launch {
                            val img = invoice()
                            print(PrintJob.Image("hoa-don-${o.code}", img))
                        }
                    }, Modifier.weight(1f)) { Icon(Icons.Default.Print, null, Modifier.size(18.dp)); Text(" In") }
                    OutlinedButton(onClick = onHome, Modifier.weight(1f)) { Text("Xong") }
                }
            }
        }
    }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.CheckCircle, null, Modifier.size(72.dp), tint = Color(0xFF2E9D4F))
                    Text("Đã tạo đơn ${o.code}", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmall)
                    customer?.let { Text(listOf(it.name, phoneDisplay(it.phone)).filter(String::isNotBlank).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    InfoRow(if (t.due < 0) "Shop trả lại khách" else "Tổng thanh toán", money(kotlin.math.abs(t.due)))
                    if (t.due > 0) InfoRow("Khách đã trả", money(paid))
                    if (t.due > paid) InfoRow("Còn lại", money(t.due - paid), MaterialTheme.colorScheme.error)
                    o.byUser?.let { InfoRow("Người bán", it) }
                    if (plan.isNotEmpty()) InfoRow("Trả góp", "${plan.size} kỳ · kỳ đầu ${day(plan.first().item.dueOn)}")
                }
            }
            val phones = lines.filter { it.kind == LineKind.DEVICE.name && it.deviceId != null }
            if (phones.isNotEmpty()) {
                item { SectionHeader("Phiếu bảo hành") }
                items(phones, key = { it.id }) { l ->
                    Panel(Modifier.fillMaxWidth(), onClick = { open(PrintSlip(l.deviceId!!)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Filled.ReceiptLong, null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(l.description, style = MaterialTheme.typography.titleSmall)
                                Text("Gửi hoặc in phiếu bảo hành", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("Mở", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            item { SectionHeader("Chi tiết đơn") }
            item {
                Panel(Modifier.fillMaxWidth()) {
                    invoiceLines(lines).forEach { l ->
                        InfoRow((if (l.qty > 1) "${l.qty} × " else "") + l.text, (if (l.deduction) "−" else "") + money(l.amount), if (l.deduction) MaterialTheme.colorScheme.tertiary else Color.Unspecified)
                    }
                    if (o.discount > 0) InfoRow("Giảm giá", "−" + money(o.discount), MaterialTheme.colorScheme.tertiary)
                    if (o.deposit > 0) InfoRow("Đã đặt cọc", "−" + money(o.deposit), MaterialTheme.colorScheme.tertiary)
                }
            }
        }
    }
}

