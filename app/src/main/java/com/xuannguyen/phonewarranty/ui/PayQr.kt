@file:OptIn(ExperimentalMaterial3Api::class)

package com.xuannguyen.phonewarranty.ui

import android.graphics.Bitmap
import android.print.PrintAttributes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.xuannguyen.phonewarranty.data.ShopRepo
import com.xuannguyen.phonewarranty.logic.money
import com.xuannguyen.phonewarranty.logic.text
import com.xuannguyen.phonewarranty.logic.today
import com.xuannguyen.phonewarranty.print.PrintJob
import com.xuannguyen.phonewarranty.print.renderPayQr
import com.xuannguyen.phonewarranty.print.savePng
import com.xuannguyen.phonewarranty.print.shareDir
import com.xuannguyen.phonewarranty.print.shareFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/** Transfer QR for [amount]: the customer scans it off the screen, or the shop sends it by Zalo or prints it. */
@Composable
fun PayQrSheet(title: String, details: String, amount: Long, note: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val print = rememberPrint(PrintAttributes.MediaSize.ISO_A6)
    var img by remember { mutableStateOf<Bitmap?>(null) }
    var noBank by remember { mutableStateOf(false) }
    LaunchedEffect(amount, note) {
        val shop = ShopRepo.flow(context).first()
        if (!shop.hasBank) noBank = true
        else img = withContext(Dispatchers.Default) { renderPayQr(context, shop, ShopRepo.loadLogo(context), title.uppercase(), details, amount, note, today().text()) }
    }
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Mã QR · ${money(amount)}", style = MaterialTheme.typography.titleLarge)
            if (noBank) Text("Chưa có tài khoản nhận tiền. Vào Thêm → Cửa hàng & phiếu in → Mã QR chuyển khoản.", color = MaterialTheme.colorScheme.error)
            img?.let { bmp ->
                Image(bmp.asImageBitmap(), "Mã QR chuyển khoản ${money(amount)}", Modifier.fillMaxWidth())
                fun file() = File(shareDir(context), "qr-${System.currentTimeMillis()}.png")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(onClick = { shareFile(context, bmp.savePng(file()), "image/png", "$title · ${money(amount)}", toZalo = true) }, Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp)); Text(" Gửi Zalo")
                    }
                    FilledTonalButton(onClick = { print(PrintJob.Image("qr", bmp)) }, Modifier.weight(1f)) {
                        Icon(Icons.Default.Print, null, Modifier.size(18.dp)); Text(" In")
                    }
                }
            }
        }
    }
}
