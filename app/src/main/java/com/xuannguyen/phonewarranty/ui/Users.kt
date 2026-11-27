@file:OptIn(ExperimentalMaterial3Api::class)

package com.xuannguyen.phonewarranty.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.data.AppUser
import com.xuannguyen.phonewarranty.logic.PIN_LENGTH
import com.xuannguyen.phonewarranty.logic.hashPin
import com.xuannguyen.phonewarranty.logic.isOwner
import com.xuannguyen.phonewarranty.logic.newSalt
import com.xuannguyen.phonewarranty.logic.newUser
import com.xuannguyen.phonewarranty.logic.userForPin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ROLES = listOf("Chủ shop" to AppUser.OWNER, "Nhân viên" to AppUser.STAFF)
private fun roleLabel(role: String) = ROLES.first { it.second == role }.first

@Composable
fun UsersScreen(onBack: () -> Unit) {
    val users by dbState(emptyList()) { users().observeAll() }
    var editing by remember { mutableStateOf<AppUser?>(null) }
    var adding by remember { mutableStateOf(false) }
    UsersContent(users, onBack, onAdd = { adding = true }, onEdit = { editing = it })
    if (adding) UserSheet(null, users) { adding = false }
    editing?.let { u -> UserSheet(u, users) { editing = null } }
}

@Composable
fun UsersContent(users: List<AppUser>, onBack: () -> Unit, onAdd: () -> Unit, onEdit: (AppUser) -> Unit) = Scaffold(
    topBar = { BackBar("Người dùng", onBack) },
    floatingActionButton = { ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(Icons.Default.PersonAdd, null) }, text = { Text("Thêm nhân viên") }) },
) { pad ->
    LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(
                "Mỗi người một mã PIN; nhập PIN là app biết ai đang bán, thu tiền. Nhân viên không thấy giá nhập, lời, báo cáo và không xóa được dữ liệu.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(users, key = { it.id }) { u ->
            Panel(Modifier.fillMaxWidth(), onClick = { onEdit(u) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(u.name)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(u.name, style = MaterialTheme.typography.titleMedium)
                        Text(roleLabel(u.role), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!u.active) Pill("Đã khóa", MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** Add (base == null) or edit a person. A new PIN is optional when editing. */
@Composable
private fun UserSheet(base: AppUser?, users: List<AppUser>, onDone: () -> Unit) {
    val app = LocalContext.current.applicationContext as App
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    val me = LocalUser.current
    var name by remember { mutableStateOf(base?.name.orEmpty()) }
    var role by remember { mutableStateOf(base?.role ?: AppUser.STAFF) }
    var active by remember { mutableStateOf(base?.active ?: true) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun save() {
        val others = users.filter { it.id != base?.id && it.active }
        error = when {
            name.isBlank() -> "Nhập tên"
            base == null && pin.length != PIN_LENGTH -> "Mã PIN cần đủ $PIN_LENGTH số"
            base != null && pin.isNotEmpty() && pin.length != PIN_LENGTH -> "Mã PIN cần đủ $PIN_LENGTH số"
            base?.id == me?.id && (!active || role != AppUser.OWNER) -> "Không tự khóa hoặc hạ quyền chính mình"
            (role != AppUser.OWNER || !active) && others.none { it.isOwner } -> "Shop cần ít nhất 1 chủ shop đang hoạt động"
            else -> null
        }
        if (error != null) return
        busy = true
        scope.launch {
            // PBKDF2 for every other user: slow on purpose, so off the main thread.
            val taken = pin.isNotEmpty() && withContext(Dispatchers.Default) { userForPin(others, pin) != null }
            if (taken) { error = "Mã PIN này đã có người dùng, chọn mã khác"; busy = false; return@launch }
            val user = withContext(Dispatchers.Default) {
                when {
                    base == null -> newUser(name, role, pin)
                    pin.isEmpty() -> base.copy(name = name.trim(), role = role, active = active)
                    else -> newSalt().let { base.copy(name = name.trim(), role = role, active = active, salt = it, hash = hashPin(pin, it)) }
                }
            }
            app.db.users().upsert(user)
            snack(if (base == null) "Đã thêm ${user.name}" else "Đã lưu ${user.name}")
            onDone()
        }
    }

    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (base == null) "Thêm nhân viên" else "Sửa ${base.name}", style = MaterialTheme.typography.titleLarge)
            TextInput("Tên *", name, { name = it }, placeholder = "Lan, Tuấn…")
            QuickChips(ROLES, role) { role = it }
            TextInput(
                if (base == null) "Mã PIN $PIN_LENGTH số *" else "Mã PIN mới (để trống nếu giữ nguyên)", pin,
                { pin = it.filter(Char::isDigit).take(PIN_LENGTH) }, keyboardType = KeyboardType.NumberPassword,
            )
            if (base != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Đang hoạt động", style = MaterialTheme.typography.titleSmall)
                    Text("Tắt khi nhân viên nghỉ: PIN của họ không mở được app nữa", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = active, onCheckedChange = { active = it })
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PrimaryButton(onClick = ::save, Modifier.fillMaxWidth().height(52.dp), enabled = !busy) { Text("Lưu") }
        }
    }
}

/** Anyone can change their own PIN; the new one reaches the shop's other phones with the next sync. */
@Composable
fun ChangePinSheet(onDone: () -> Unit) {
    val app = LocalContext.current.applicationContext as App
    val scope = rememberCoroutineScope()
    val snack = rememberSnack()
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDone, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Đổi mã PIN của tôi", style = MaterialTheme.typography.titleLarge)
            TextInput("Mã PIN mới", pin, { pin = it.filter(Char::isDigit).take(PIN_LENGTH) }, keyboardType = KeyboardType.NumberPassword)
            TextInput("Nhập lại", again, { again = it.filter(Char::isDigit).take(PIN_LENGTH) }, keyboardType = KeyboardType.NumberPassword)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            PrimaryButton(onClick = {
                val me = app.user ?: return@PrimaryButton
                error = when {
                    pin.length != PIN_LENGTH -> "Mã PIN cần đủ $PIN_LENGTH số"
                    pin != again -> "Hai lần nhập không khớp"
                    else -> null
                }
                if (error != null) return@PrimaryButton
                busy = true
                scope.launch {
                    val others = app.db.users().active().filter { it.id != me.id }
                    if (withContext(Dispatchers.Default) { userForPin(others, pin) != null }) { error = "Mã PIN này đã có người dùng, chọn mã khác"; busy = false; return@launch }
                    val fresh = app.db.users().get(me.id) ?: me
                    app.db.users().upsert(withContext(Dispatchers.Default) { newSalt().let { fresh.copy(salt = it, hash = hashPin(pin, it)) } })
                    snack("Đã đổi mã PIN")
                    onDone()
                }
            }, Modifier.fillMaxWidth().height(52.dp), enabled = !busy) { Text("Lưu") }
        }
    }
}
