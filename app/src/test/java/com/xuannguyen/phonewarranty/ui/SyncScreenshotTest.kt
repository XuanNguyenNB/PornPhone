package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.xuannguyen.phonewarranty.backup.BackupState
import com.xuannguyen.phonewarranty.data.AppUser
import com.xuannguyen.phonewarranty.data.Device
import com.xuannguyen.phonewarranty.data.DeviceRow
import com.xuannguyen.phonewarranty.data.SyncConflict
import com.xuannguyen.phonewarranty.logic.WarrantyStatus
import com.xuannguyen.phonewarranty.sync.PeerDevice
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** v0.8 screens: first start, sync, users, and what staff see. For design review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w400dp-h880dp-xhdpi")
class SyncScreenshotTest {
    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) =
        captureRoboImage("screenshots/$name${if (dark) "_dark" else ""}.png") { AppTheme(dark) { content() } }

    private val now = System.currentTimeMillis()
    private val owner = AppUser(1, "Chủ shop", AppUser.OWNER, "", "")
    private val staff = AppUser(2, "Lan", AppUser.STAFF, "", "")

    @Test fun welcome() {
        shot("30_welcome") { WelcomeContent(false, "", {}, {}) }
        shot("30_welcome", dark = true) { WelcomeContent(true, "Tài khoản này chưa có dữ liệu shop trên Google Drive. Chọn đúng tài khoản Google của shop, hoặc tạo shop mới.", {}, {}) }
    }

    @Test fun sync() = shot("31_sync") {
        Scaffold(topBar = { BackBar("Sao lưu & đồng bộ", {}) }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SyncCard(BackupState(email = "phucmobile.shop@gmail.com", joined = "phucmobile.shop@gmail.com", lastSyncAt = now - 120_000), null, 3, false) {}
                SectionHeader("Các máy trong shop")
                DevicesPanel(listOf(PeerDevice("aaaaaaaaaa", "Honor Magic7 Pro", "Chủ shop", now - 120_000), PeerDevice("bbbbbbbbbb", "Samsung Galaxy A56", "Lan", now - 900_000)), "aaaaaaaaaa")
                SectionHeader("Cần xem lại (1)", action = "Thử lại")
                ConflictRow(SyncConflict(1, "Device", 5, """{"name":"iPhone 17 Pro 256GB","serial":"358470312345674"}""", "bbbbbbbbbb", "UNIQUE constraint failed", now)) {}
            }
        }
    }

    @Test fun users() = shot("32_users") {
        UsersContent(listOf(owner, staff, AppUser(3, "Tuấn", AppUser.STAFF, "", "", active = false)), {}, {}, {})
    }

    @Test fun staffDeviceCard() {
        val row = DeviceRow(Device(1, "866024089231891", "866024089231891", name = "Oppo Find X9 Ultra 16/512", importPrice = 23_500_000, salePrice = 26_900_000, createdAt = 0), null, null, null)
        listOf(owner to "33_card_owner", staff to "33_card_staff").forEach { (u, name) ->
            shot(name) { CompositionLocalProvider(LocalUser provides u) { DeviceCard(row, WarrantyStatus.INACTIVE) {} } }
        }
    }
}
