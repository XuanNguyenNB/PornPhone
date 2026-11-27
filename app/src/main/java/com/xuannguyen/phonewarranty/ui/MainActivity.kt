package com.xuannguyen.phonewarranty.ui

import androidx.compose.material.icons.filled.WorkspacePremium
import com.xuannguyen.phonewarranty.license.Licensing
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.SystemUpdate
import com.xuannguyen.phonewarranty.update.Updater
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import androidx.compose.animation.AnimatedContentTransitionScope
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.backup.RestoreGate
import androidx.compose.ui.platform.LocalContext
import com.xuannguyen.phonewarranty.logic.WarrantyStatus
import kotlinx.serialization.Serializable

// Top-level tabs
@Serializable data object Home : NavKey
@Serializable data object Devices : NavKey
@Serializable data object Scan : NavKey
@Serializable data object Repairs : NavKey
@Serializable data object More : NavKey

// Pushed screens
@Serializable data class DeviceList(val status: String? = null) : NavKey
@Serializable data class DeviceForm(val id: Long? = null, val serial: String = "", val imei2: String = "") : NavKey
@Serializable data object BatchAdd : NavKey
@Serializable data class DeviceDetail(val id: Long) : NavKey
@Serializable data class Swap(val id: Long) : NavKey
@Serializable data object Categories : NavKey
@Serializable data class CategoryForm(val id: Long? = null) : NavKey
@Serializable data object Customers : NavKey
@Serializable data class CustomerDetail(val id: Long) : NavKey
@Serializable data class CustomerForm(val id: Long? = null) : NavKey
@Serializable data object Debts : NavKey
@Serializable data class RepairForm(val deviceId: Long? = null) : NavKey
@Serializable data class RepairDetail(val id: Long) : NavKey
@Serializable data class PrintSlip(val id: Long) : NavKey
@Serializable data object LabelBatch : NavKey
@Serializable data object ShopSettings : NavKey
@Serializable data object DataBackup : NavKey
@Serializable data object Users : NavKey
@Serializable data object Parts : NavKey
@Serializable data class NewOrder(val deviceId: Long? = null) : NavKey
@Serializable data class OrderDone(val id: Long) : NavKey
@Serializable data class TradeIn(val forOrder: Boolean = false) : NavKey
@Serializable data object Installments : NavKey
@Serializable data object Deposits : NavKey
@Serializable data object Reports : NavKey
@Serializable data class DayCloseKey(val day: Long? = null) : NavKey

private data class Tab(val key: NavKey, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Home, "Tổng quan", Icons.Default.Home),
    Tab(Devices, "Kho máy", Icons.Default.Inventory2),
    Tab(Scan, "Quét", Icons.Default.QrCodeScanner),
    Tab(Repairs, "Sửa chữa", Icons.Default.Build),
    Tab(More, "Thêm", Icons.Default.MoreHoriz),
)

/** Coming back after this long in the background asks for the PIN again. */
private const val RELOCK_AFTER_MS = 60_000L

class MainActivity : ComponentActivity() {
    // Process-wide (companion) so a recreated activity, e.g. after rotation, doesn't ask for the PIN again.
    companion object {
        private var locked by mutableStateOf(true)
        private var stoppedAt = 0L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppTheme {
                when {
                    RestoreGate.active || RestoreGate.error != null -> RestoringScreen()
                    locked -> LockScreen { locked = false }
                    else -> AppRoot(lock = { locked = true })
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (stoppedAt != 0L && System.currentTimeMillis() - stoppedAt > RELOCK_AFTER_MS) locked = true
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = System.currentTimeMillis()
    }
}

// Pushes slide in from the right on a spring; tab switches (fresh back stack) just cross-fade.
private val slideSpring = spring<IntOffset>(dampingRatio = 0.9f, stiffness = 500f)

private fun AnimatedContentTransitionScope<Scene<NavKey>>.push(): ContentTransform =
    if (targetState.previousEntries.isEmpty()) fadeIn() togetherWith fadeOut()
    else (slideInHorizontally(slideSpring) { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally(slideSpring) { -it / 6 } + fadeOut())

private fun AnimatedContentTransitionScope<Scene<NavKey>>.pop(): ContentTransform =
    (slideInHorizontally(slideSpring) { -it / 6 } + fadeIn()) togetherWith (slideOutHorizontally(slideSpring) { it / 3 } + fadeOut())

@Composable
private fun AppRoot(lock: () -> Unit) {
    val backStack = rememberNavBackStack(Home)
    val back: () -> Unit = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    val open: (NavKey) -> Unit = { key ->
        // Tab keys from shortcuts (e.g. Tổng quan → Quét) switch tabs instead of stacking a second copy.
        if (tabs.any { it.key == key }) { backStack.clear(); backStack.add(key) } else backStack.add(key)
    }
    val snack = remember { SnackbarHostState() }
    val app = LocalContext.current.applicationContext as App
    CompositionLocalProvider(LocalSnack provides snack, LocalUser provides app.user) {
        NavigationSuiteScaffold(
            navigationSuiteItems = {
                tabs.forEach { tab ->
                    item(
                        selected = backStack.first() == tab.key,
                        onClick = { if (backStack.first() == tab.key) { while (backStack.size > 1) back() } else open(tab.key) },
                        icon = { Icon(tab.icon, null) },
                        // One line at any font size: a wrapped label makes its item taller and shifts the whole bar.
                        label = { Text(tab.label, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(8.sp, MaterialTheme.typography.labelMedium.fontSize)) },
                    )
                }
            },
        ) {
            // The tab bar sits below this box: consume its height so a screen's imePadding/navigationBarsPadding doesn't
            // count it again (the Save bar floated ~100dp above the keyboard, leaving the form a sliver to type in).
            val density = LocalDensity.current
            var below by remember { mutableStateOf(0.dp) }
            Box(Modifier.onGloballyPositioned { c ->
                below = with(density) { (c.findRootCoordinates().size.height - c.boundsInRoot().bottom).coerceAtLeast(0f).toDp() }
            }.consumeWindowInsets(WindowInsets(bottom = below))) { // WindowInsets, not PaddingValues: max with what's consumed above, not added
                NavDisplay(
                    backStack = backStack,
                    onBack = back,
                    transitionSpec = { push() },
                    popTransitionSpec = { pop() },
                    predictivePopTransitionSpec = { pop() },
                    entryProvider = entryProvider {
                        entry<Home> { HomeScreen(open) }
                        entry<Devices> { DevicesScreen(open) }
                        entry<Scan> { ScanScreen(open) }
                        entry<Repairs> { RepairsScreen(open) }
                        entry<More> { MoreScreen(open, lock) }
                        entry<DeviceList> { DevicesScreen(open, it.status?.let(WarrantyStatus::valueOf), back) }
                        entry<DeviceForm> { DeviceFormScreen(it.id, it.serial, it.imei2, back) }
                        entry<BatchAdd> { BatchAddScreen(back) }
                        entry<DeviceDetail> { DeviceDetailScreen(it.id, open, back) }
                        entry<Swap> { SwapScreen(it.id, back) }
                        entry<Categories> { CategoriesScreen(open, back) }
                        entry<CategoryForm> { CategoryFormScreen(it.id, back) }
                        entry<Customers> { CustomersScreen(open, back) }
                        entry<CustomerDetail> { CustomerDetailScreen(it.id, open, back) }
                        entry<CustomerForm> { CustomerFormScreen(it.id, back) }
                        entry<Debts> { DebtsScreen(open, back) }
                        entry<RepairForm> { RepairFormScreen(it.deviceId, onCreated = { id -> back(); open(RepairDetail(id)) }, onBack = back) }
                        entry<RepairDetail> { RepairDetailScreen(it.id, open, back) }
                        entry<PrintSlip> { PrintSlipScreen(it.id, open, back) }
                        entry<LabelBatch> { LabelBatchScreen(back) }
                        entry<ShopSettings> { ShopSettingsScreen(back) }
                        entry<DataBackup> { BackupScreen(back) }
                        entry<Users> { UsersScreen(back) }
                        entry<Parts> { PartsScreen(back) }
                        entry<NewOrder> { OrderScreen(it.deviceId, open, back, onSaved = { id -> back(); open(OrderDone(id)) }) }
                        entry<Installments> { InstallmentsScreen(open, back) }
                        entry<Deposits> { DepositsScreen(open, back) }
                        entry<Reports> { ReportsScreen(open, back) }
                        entry<DayCloseKey> { DayCloseScreen(it.day, back) }
                        entry<TradeIn> { TradeInScreen(it.forOrder, back) }
                        entry<OrderDone> { OrderDoneScreen(it.id, open) { open(Home) } }
                    },
                )
                // Above FABs and bottom action bars of whatever screen is showing.
                SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
                ProGate.Host() // free-plan limit dialog and the Pro sheet, from any screen
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreScreen(open: (NavKey) -> Unit, lock: () -> Unit) = Scaffold(topBar = { ScreenTopBar("Thêm", null, androidx.compose.material3.TopAppBarDefaults.pinnedScrollBehavior()) }) { pad ->
    val owner = isOwner()
    val me = LocalUser.current
    var changingPin by remember { mutableStateOf(false) }
    if (changingPin) ChangePinSheet { changingPin = false }
    val context = LocalContext.current
    val update by Updater.state.collectAsStateWithLifecycle()
    var updating by rememberSaveable { mutableStateOf(false) }
    if (updating) UpdateSheet { updating = false }
    val app = context.applicationContext as App
    val plan by remember { Licensing.observe(app) }.collectAsStateWithLifecycle(null)
    val stock by dbState(0) { devices().observeStockCount() }
    LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp)) {
        item {
            Panel(Modifier.fillMaxWidth()) {
                if (owner) MenuItem("Báo cáo", "Doanh thu, lời theo dòng máy, máy tồn lâu", Icons.Default.Insights) { open(Reports) }
                MenuItem("Chốt sổ cuối ngày", "Tiền mặt, chuyển khoản, đối chiếu két", Icons.Default.PointOfSale) { open(DayCloseKey()) }
                MenuItem("Khách hàng", "Hồ sơ, máy đã mua, liên hệ", Icons.Default.People) { open(Customers) }
                MenuItem("Công nợ", "Ai còn nợ, thu tiền", Icons.Default.AccountBalanceWallet) { open(Debts) }
                MenuItem("Trả góp", "Kỳ đến hạn, quá hạn, nhắc qua Zalo", Icons.Default.CalendarMonth) { open(Installments) }
                MenuItem("Đặt cọc", "Máy đang giữ cho khách", Icons.Default.Savings) { open(Deposits) }
                if (owner) MenuItem("Danh mục sản phẩm", "Giá mặc định, bảo hành, điều khoản", Icons.Default.Category) { open(Categories) }
                MenuItem("Phụ kiện & linh kiện", "Tồn kho, nhập hàng, bán kèm máy", Icons.Default.Headphones) { open(Parts) }
                MenuItem("Nhập máy theo lô", "Quét liên tục nhiều máy", Icons.Default.PlaylistAdd) { open(BatchAdd) }
                MenuItem("In tem QR theo lô", "Dán lên máy hoặc hộp, in trên giấy A4", Icons.Default.QrCode2) { open(LabelBatch) }
            }
        }
        if (owner) item {
            Panel(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                MenuItem("Gói PornPhone", plan?.let { planLabel(it, stock) } ?: "Miễn phí / Pro", Icons.Default.WorkspacePremium) { ProGate.sheet = true }
                MenuItem("Cửa hàng & phiếu in", "Tên, logo, điều khoản bảo hành", Icons.Default.Storefront) { open(ShopSettings) }
                MenuItem("Sao lưu & đồng bộ", "Google Drive, nhiều máy dùng chung, Excel/CSV", Icons.Default.CloudUpload) { open(DataBackup) }
                MenuItem("Người dùng", "Nhân viên, mã PIN, phân quyền", Icons.Default.ManageAccounts) { open(Users) }
            }
        }
        item {
            Panel(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                MenuItem("Đổi mã PIN của tôi", me?.let { "Đang dùng: ${it.name}" } ?: "Mã mở app", Icons.Default.Password) { changingPin = true }
                MenuItem("Khóa app", "Yêu cầu nhập PIN ngay", Icons.Default.Lock, lock)
                MenuItem(
                    "Cập nhật ứng dụng",
                    update.available?.let { "Có bản ${it.versionName} · chạm để cài" } ?: "Phiên bản ${Updater.installedName(context)}",
                    Icons.Default.SystemUpdate,
                ) { updating = true }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, hint: String, icon: ImageVector, onClick: () -> Unit) =
    Surface(onClick = onClick, shape = MaterialTheme.shapes.medium, color = Color.Transparent) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

