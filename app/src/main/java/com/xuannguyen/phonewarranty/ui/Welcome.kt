@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.R
import com.xuannguyen.phonewarranty.backup.RestoreGate
import com.xuannguyen.phonewarranty.sync.Link
import com.xuannguyen.phonewarranty.sync.Sync

/** First start on a phone: a new shop, or this shop's data from its Drive (new phone, staff phone, reinstall). */
@Composable
fun WelcomeScreen(onNewShop: () -> Unit, onJoined: () -> Unit) {
    val app = LocalContext.current.applicationContext as App
    var message by remember { mutableStateOf("") }
    val drive = rememberDriveAccess { message = it }
    WelcomeContent(drive.busy != null, message, onNewShop) {
        message = ""
        drive.run("join") { token ->
            when (val link = Sync.link(app, token, seed = false)) {
                // Nothing to lose on a fresh install, so no confirmation: restore and restart, then ask for the PIN.
                is Link.Replace -> RestoreGate.run(app) { Sync.join(app, token, link.latest, link.email) }
                Link.NoShop -> message = "Tài khoản này chưa có dữ liệu shop trên Google Drive. Chọn đúng tài khoản Google của shop, hoặc tạo shop mới."
                Link.Shared -> onJoined()
            }
        }
    }
}

@Composable
fun WelcomeContent(busy: Boolean, message: String, onNewShop: () -> Unit, onJoin: () -> Unit) =
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(32.dp))
            Box(Modifier.size(84.dp).clip(RoundedCornerShape(26.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(126.dp))
            }
            Text("Chào mừng đến ${stringResource(R.string.app_name)}", Modifier.padding(top = 24.dp), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text("Quản lý máy bán ra, bảo hành, sửa chữa và công nợ", Modifier.padding(top = 8.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(32.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice(Icons.Default.Storefront, "Shop mới", "Bắt đầu với dữ liệu trống và tạo mã PIN chủ shop.", enabled = !busy, onClick = onNewShop)
                Choice(
                    Icons.Default.CloudDownload, "Dùng dữ liệu shop có sẵn",
                    "Đổi máy, cài lại app, hoặc thêm máy cho nhân viên: đăng nhập tài khoản Google của shop, dữ liệu tự về.",
                    enabled = !busy, loading = busy, onClick = onJoin,
                )
            }
            if (message.isNotEmpty()) Text(message, Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            PrivacyLink()
        }
    }

@Composable
private fun Choice(icon: ImageVector, title: String, hint: String, enabled: Boolean, loading: Boolean = false, onClick: () -> Unit) =
    Surface(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                if (loading) LoadingIndicator(Modifier.size(32.dp)) else Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
