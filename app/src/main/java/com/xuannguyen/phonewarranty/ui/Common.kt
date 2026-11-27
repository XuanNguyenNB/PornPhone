@file:OptIn(ExperimentalMaterial3Api::class)

package com.xuannguyen.phonewarranty.ui

import com.xuannguyen.phonewarranty.logic.isOwner
import com.xuannguyen.phonewarranty.logic.canSeeCost
import com.xuannguyen.phonewarranty.data.AppUser
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.ClipData
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import com.xuannguyen.phonewarranty.logic.imeiDisplay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.sp
import com.xuannguyen.phonewarranty.logic.groupDigits
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Sms
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.data.AppDatabase
import com.xuannguyen.phonewarranty.logic.WarrantyStatus
import com.xuannguyen.phonewarranty.logic.day
import kotlinx.coroutines.flow.Flow

@Composable
fun rememberDb() = (LocalContext.current.applicationContext as App).db

/** Live query result; the Flow is rebuilt only when [keys] change, not on every recomposition. */
@Composable
fun <T> dbState(initial: T, vararg keys: Any?, query: AppDatabase.() -> Flow<T>): State<T> {
    val db = rememberDb()
    return remember(*keys) { db.query() }.collectAsStateWithLifecycle(initial)
}

// ---------- Bars & containers ----------

@Composable
fun BackBar(title: String, onBack: () -> Unit, scrollBehavior: TopAppBarScrollBehavior? = null, actions: @Composable () -> Unit = {}) = TopAppBar(
    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
    actions = { actions() },
    scrollBehavior = scrollBehavior,
)

/** Rounded tonal block, the base of every card on screen. */
@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, color: Color = MaterialTheme.colorScheme.surfaceContainerLow, content: @Composable ColumnScope.() -> Unit) {
    val inner: @Composable () -> Unit = { Column(Modifier.padding(16.dp), content = content) }
    if (onClick != null) Surface(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large, color = color, content = inner)
    else Surface(modifier = modifier, shape = MaterialTheme.shapes.large, color = color, content = inner)
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }

// ---------- Small pieces ----------

@Composable
fun StatusBadge(status: WarrantyStatus) = Pill(status.label, status.color())

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) = Row(
    modifier.background(color.copy(alpha = 0.14f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(6.dp).background(color, CircleShape))
    Spacer(Modifier.width(6.dp))
    Text(text, color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

/** Initials in a colored circle; the color is stable per name so people are recognizable at a glance. */
@Composable
fun Avatar(name: String, size: Int = 44) {
    val palette = listOf(0xFFFFB866, 0xFF9AD0A3, 0xFF9FC3F2, 0xFFE7A6C9, 0xFFC8B3F0, 0xFFF2C994).map { Color(it) }
    // Vietnamese given name comes last: "Nguyễn Văn Phúc" -> "P".
    val initials = name.trim().split(Regex("\\s+")).lastOrNull()?.take(1)?.uppercase().orEmpty().ifEmpty { "?" }
    Box(Modifier.size(size.dp).background(palette[kotlin.math.abs(name.hashCode()) % palette.size], CircleShape), contentAlignment = Alignment.Center) {
        Text(initials, color = Color(0xFF1F1100), fontWeight = FontWeight.Bold, style = if (size >= 56) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall)
    }
}

@Composable
fun LabeledValue(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified) = Column(modifier) {
    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.titleSmall, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Label left, value right; long values (notes, symptoms) go under the label instead of wrapping right-aligned. */
@Composable
fun InfoRow(label: String, value: String, valueColor: Color = Color.Unspecified) {
    if (value.length > 26) Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.padding(top = 2.dp), fontWeight = FontWeight.Medium, color = valueColor)
    } else Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), fontWeight = FontWeight.Medium, color = valueColor, textAlign = TextAlign.End)
    }
}

/** Main call to action in brand orange (the theme's primary is a darker orange so text stays readable). */
@Composable
fun PrimaryButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) = Button(
    onClick = onClick, modifier = modifier, enabled = enabled,
    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
    content = content,
)

/** Sticky bottom save area: within thumb reach, rides above the keyboard, shows the validation error. */
@Composable
fun SaveBar(error: String?, label: String, onSave: () -> Unit) = Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
        AnimatedVisibility(error != null) { Text(error.orEmpty(), Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.error) }
        PrimaryButton(onClick = onSave, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(label) }
    }
}

/** Header for top-level screens: medium title that shrinks on scroll, with a one-line summary under it. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScreenTopBar(title: String, subtitle: String?, scrollBehavior: TopAppBarScrollBehavior, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) =
    MediumFlexibleTopAppBar(
        title = { Text(title) },
        subtitle = subtitle?.let { { Text(it) } },
        navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
        actions = actions,
        scrollBehavior = scrollBehavior,
    )

@Composable
fun EmptyState(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, action: String? = null, onAction: () -> Unit = {}) =
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (icon != null) Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(text, Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) FilledTonalButton(onClick = onAction, Modifier.padding(top = 16.dp)) { Text(action) }
    }

// ---------- Contact ----------

private fun Context.tryStart(intent: Intent) = try { startActivity(intent) } catch (_: ActivityNotFoundException) {}

@Composable
fun PrivacyLink() {
    val context = LocalContext.current
    TextButton(onClick = { context.tryStart(Intent(Intent.ACTION_VIEW, "https://pphone.choimaytau.com/privacy.html".toUri())) }) {
        Text("Chính sách quyền riêng tư")
    }
}

fun Context.dial(phone: String) = tryStart(Intent(Intent.ACTION_DIAL, "tel:$phone".toUri()))
fun Context.sms(phone: String, body: String = "") = tryStart(Intent(Intent.ACTION_SENDTO, "smsto:$phone".toUri()).putExtra("sms_body", body))
/** zalo.me links open the Zalo app (or its web page) on that phone number's profile. */
fun Context.zalo(phone: String) = tryStart(Intent(Intent.ACTION_VIEW, "https://zalo.me/${phone.filter(Char::isDigit)}".toUri()))

@Composable
fun ContactButtons(phone: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { context.dial(phone) }, Modifier.weight(1f)) { Icon(Icons.Default.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Gọi") }
        FilledTonalButton(onClick = { context.sms(phone) }, Modifier.weight(1f)) { Icon(Icons.Default.Sms, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("SMS") }
        FilledTonalButton(onClick = { context.zalo(phone) }, Modifier.weight(1f)) { Icon(Icons.AutoMirrored.Filled.Chat, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Zalo") }
    }
}

// ---------- Inputs ----------

/** Shows typed digits grouped "23.500.000" while the stored value stays plain digits; cursor maps across the dots. */
private object ThousandsTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val out = groupDigits(raw)
        val dotsBefore = { o: Int -> (1 until o).count { (raw.length - it) % 3 == 0 } }
        return TransformedText(AnnotatedString(out), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset + dotsBefore(offset)
            override fun transformedToOriginal(offset: Int) = offset - out.take(offset).count { it == '.' }
        })
    }
}

@Composable
fun MoneyField(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, imeAction: ImeAction = ImeAction.Next) = OutlinedTextField(
    value = value,
    onValueChange = { onValue(it.filter(Char::isDigit).trimStart('0').take(13)) },
    label = { Text(label) },
    suffix = { Text("đ") },
    visualTransformation = ThousandsTransformation,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
    singleLine = true,
    shape = MaterialTheme.shapes.medium,
    modifier = modifier,
)

@Composable
fun NumberField(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, suffix: String? = null, imeAction: ImeAction = ImeAction.Next) = OutlinedTextField(
    value = value,
    onValueChange = { onValue(it.filter(Char::isDigit).take(5)) },
    label = { Text(label) },
    suffix = suffix?.let { { Text(it) } },
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
    singleLine = true,
    shape = MaterialTheme.shapes.medium,
    modifier = modifier,
)

/** Single-line fields default to "Next" so the keyboard walks down the form; multi-line keeps Enter for new lines. */
@Composable
fun TextInput(
    label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier, singleLine: Boolean = true, minLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text, placeholder: String? = null, trailing: @Composable (() -> Unit)? = null,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
) = OutlinedTextField(
    value = value, onValueChange = onValue, label = { Text(label) },
    placeholder = placeholder?.let { { Text(it) } },
    trailingIcon = trailing,
    singleLine = singleLine, minLines = minLines,
    keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization, imeAction = if (singleLine) ImeAction.Next else ImeAction.Default),
    shape = MaterialTheme.shapes.medium,
    modifier = modifier.fillMaxWidth(),
)

/** Quick-pick chips under a field (warranty days, paid amount…); wraps instead of hiding options off-screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> QuickChips(options: List<Pair<String, T>>, selected: T?, onPick: (T) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, v) -> FilterChip(selected = v == selected, onClick = { onPick(v) }, label = { Text(label) }) }
    }

/** A titled group in a form, same tonal card as detail screens. */
@Composable
fun FormSection(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Panel(modifier.fillMaxWidth()) {
    Text(title, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

/**
 * Asks "discard changes?" before leaving a form with edits. [values] are the form fields; the first snapshot
 * taken once [ready] (data loaded) is the baseline. Returns the action for the ← button.
 */
@Composable
fun rememberLeaveGuard(vararg values: Any?, ready: Boolean = true, onLeave: () -> Unit): () -> Unit {
    val now = values.toList()
    var base by remember { mutableStateOf<List<Any?>?>(null) }
    LaunchedEffect(ready) { if (ready && base == null) base = now }
    val dirty = base != null && base != now
    var ask by remember { mutableStateOf(false) }
    BackHandler(enabled = dirty) { ask = true }
    if (ask) ConfirmDialog("Bỏ thay đổi?", "Những gì vừa nhập sẽ không được lưu.", "Bỏ", { ask = false }, onLeave)
    return { if (dirty) ask = true else onLeave() }
}

/** Who is using the app. Null in previews and tests, which then show the owner's view. */
val LocalUser = staticCompositionLocalOf<AppUser?> { null }

/** Staff don't see cost, margin or profit anywhere (see logic/Roles.kt). */
@Composable
fun canSeeCost() = LocalUser.current.canSeeCost

/** Deleting records, reports, shop settings, sync and users are the owner's. */
@Composable
fun isOwner() = LocalUser.current?.isOwner ?: true

/** App-wide snackbar: screens often close right after saving, so the message must outlive them. */
val LocalSnack = staticCompositionLocalOf { SnackbarHostState() }

@Composable
fun rememberSnack(): (String) -> Unit {
    val snack = LocalSnack.current
    val app = LocalContext.current.applicationContext as App
    return remember(snack) { { msg -> app.appScope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(msg) } } }
}

/** Snackbar with "Hoàn tác"; [undo] runs if tapped. Replaces confirm dialogs for easily reversible actions. */
@Composable
fun rememberUndoSnack(): (String, suspend () -> Unit) -> Unit {
    val snack = LocalSnack.current
    val app = LocalContext.current.applicationContext as App
    return remember(snack) {
        { msg, undo ->
            app.appScope.launch {
                snack.currentSnackbarData?.dismiss()
                if (snack.showSnackbar(msg, actionLabel = "Hoàn tác", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) undo()
            }
        }
    }
}

/** IMEI/serial shown in its readable grouping; long-press copies the raw code. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CopyableCode(code: String, style: TextStyle, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboard.current
    val haptic = LocalHapticFeedback.current
    val snack = rememberSnack()
    val scope = rememberCoroutineScope()
    Text(
        imeiDisplay(code), style = style.copy(fontFeatureSettings = "tnum"), color = color,
        modifier = modifier.combinedClickable(onClickLabel = null, onLongClickLabel = "Chép mã", onClick = {}, onLongClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("IMEI", code))) }
            // Android 13+ shows its own "copied" toast.
            if (Build.VERSION.SDK_INT < 33) snack("Đã chép $code")
        }),
    )
}

/** Asks once for notification permission (Android 13+), used by the morning reminder. */
@Composable
fun RequestNotificationPermission() {
    if (Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** Placeholder while a screen loads its record. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingScreen(title: String, onBack: () -> Unit) = Scaffold(topBar = { BackBar(title, onBack) }) { pad ->
    Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { LoadingIndicator() }
}

/** One-line amount that shrinks to fit instead of wrapping when it reaches billions. */
@Composable
fun AutoSizeMoney(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) = BasicText(
    text, modifier, style = style.copy(color = color), maxLines = 1,
    autoSize = TextAutoSize.StepBased(minFontSize = (style.fontSize.value * 0.5f).sp, maxFontSize = style.fontSize),
)

/** Read-only field that opens a date picker. Value is an epoch day. */
@Composable
fun DateField(label: String, epochDay: Long?, onPick: (Long?) -> Unit, modifier: Modifier = Modifier, clearable: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    ClickableField(label, epochDay?.let(::day) ?: "", modifier) { open = true }
    if (!open) return
    val state = rememberDatePickerState(initialSelectedDateMillis = epochDay?.times(DAY_MS))
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = { TextButton(onClick = { onPick(state.selectedDateMillis?.div(DAY_MS)); open = false }) { Text("Chọn") } },
        dismissButton = {
            if (clearable) TextButton(onClick = { onPick(null); open = false }) { Text("Xóa") }
            else TextButton(onClick = { open = false }) { Text("Hủy") }
        },
    ) { DatePicker(state) }
}

private const val DAY_MS = 86_400_000L // DatePicker works in UTC millis, so whole days divide evenly.

@Composable
fun ClickableField(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(modifier) {
    OutlinedTextField(value = value, onValueChange = {}, readOnly = true, label = { Text(label) }, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth())
    // Transparent layer: a read-only text field swallows clicks otherwise.
    Box(Modifier.matchParentSize().clickable(onClick = onClick))
}

@Composable
fun <T> PickerDialog(title: String, items: List<T>, label: (T) -> String, onDismiss: () -> Unit, onPick: (T) -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
        if (items.isEmpty()) Text("Chưa có dữ liệu")
        LazyColumn {
            items(items) { item ->
                Text(label(item), Modifier.fillMaxWidth().clickable { onPick(item) }.padding(vertical = 14.dp))
            }
        }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } },
)

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } },
)
