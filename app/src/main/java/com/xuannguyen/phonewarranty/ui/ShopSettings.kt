package com.xuannguyen.phonewarranty.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.xuannguyen.phonewarranty.data.DEFAULT_TERMS
import com.xuannguyen.phonewarranty.data.Shop
import com.xuannguyen.phonewarranty.data.ShopRepo
import com.xuannguyen.phonewarranty.logic.BANKS
import com.xuannguyen.phonewarranty.logic.bankName
import com.xuannguyen.phonewarranty.print.PrinterPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun ShopSettingsScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shop by remember { mutableStateOf<Shop?>(null) }
    var logoVersion by remember { mutableStateOf(0L) }
    val logo = remember(logoVersion) { ShopRepo.loadLogo(context)?.asImageBitmap() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { ShopRepo.setLogo(context, uri); logoVersion = System.nanoTime() }
    }
    var printerSheet by rememberSaveable { mutableStateOf(false) }
    var bankMenu by remember { mutableStateOf(false) }
    val printer = remember(printerSheet) { PrinterPrefs.load(context) }
    LaunchedEffect(Unit) { shop = ShopRepo.flow(context).first() }
    val s = shop ?: return LoadingScreen("Cửa hàng & phiếu in", onDone)

    Scaffold(
        topBar = { BackBar("Cửa hàng & phiếu in", onDone) },
        bottomBar = { SaveBar(if (s.name.isBlank()) "Nhập tên cửa hàng để in lên phiếu" else null, "Lưu") { if (s.name.isNotBlank()) scope.launch { ShopRepo.save(context, s); onDone() } } },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(88.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        if (logo != null) Image(logo, "Logo cửa hàng", Modifier.size(88.dp), contentScale = ContentScale.Fit)
                        else Icon(Icons.Default.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.padding(start = 16.dp)) {
                        Text("Logo in trên phiếu", style = MaterialTheme.typography.titleSmall)
                        Row {
                            FilledTonalButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (logo == null) "Chọn ảnh" else "Đổi ảnh") }
                            if (logo != null) TextButton(onClick = { scope.launch { ShopRepo.setLogo(context, null); logoVersion = System.nanoTime() } }) { Text("Xóa") }
                        }
                    }
                }
            }
            Panel(Modifier.fillMaxWidth(), onClick = { printerSheet = true }) {
                Text("Máy in", style = MaterialTheme.typography.titleSmall)
                Text(printer?.let { "${it.name} · ${it.lang.label} · ${it.sizeLabel}" } ?: "Chưa cài · chạm để kết nối máy in Bluetooth / Wi-Fi",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (printerSheet) PrinterSetupSheet { printerSheet = false }
            TextInput("Tên cửa hàng *", s.name, { shop = s.copy(name = it) }, placeholder = "Ví dụ: Phúc Mobile")
            TextInput("Số điện thoại / Zalo", s.phone, { shop = s.copy(phone = it) }, keyboardType = KeyboardType.Phone)
            TextInput("Địa chỉ", s.address, { shop = s.copy(address = it) }, singleLine = false)
            FormSection("Mã QR chuyển khoản") {
                Text("In trên hóa đơn, dùng khi nhận cọc và thu trả góp; khách quét bằng app ngân hàng là có sẵn số tiền.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box {
                    Panel(Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { bankMenu = true }, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Text("Ngân hàng", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(bankName(s.bankBin).ifEmpty { "Chạm để chọn" })
                    }
                    DropdownMenu(bankMenu, { bankMenu = false }) {
                        if (s.bankBin.isNotEmpty()) DropdownMenuItem(text = { Text("Không dùng mã QR") }, onClick = { bankMenu = false; shop = s.copy(bankBin = "") })
                        BANKS.forEach { (name, bin) -> DropdownMenuItem(text = { Text(name) }, onClick = { bankMenu = false; shop = s.copy(bankBin = bin) }) }
                    }
                }
                if (s.bankBin.isNotEmpty()) {
                    TextInput("Số tài khoản", s.bankAccount, { shop = s.copy(bankAccount = it) }, Modifier.padding(top = 8.dp), keyboardType = KeyboardType.Number)
                    TextInput("Tên chủ tài khoản", s.bankHolder, { shop = s.copy(bankHolder = it) }, Modifier.padding(top = 8.dp), capitalization = KeyboardCapitalization.Characters)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Điều kiện bảo hành mặc định", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = { shop = s.copy(terms = DEFAULT_TERMS) }) { Text("Dùng mẫu") }
            }
            Text("Danh mục nào có điều khoản riêng thì phiếu dùng điều khoản đó.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextInput("Điều khoản", s.terms, { shop = s.copy(terms = it) }, singleLine = false, minLines = 6)
        }
    }
}
