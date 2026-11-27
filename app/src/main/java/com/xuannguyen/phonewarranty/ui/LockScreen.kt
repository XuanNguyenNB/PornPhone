package com.xuannguyen.phonewarranty.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xuannguyen.phonewarranty.App
import com.xuannguyen.phonewarranty.R
import com.xuannguyen.phonewarranty.logic.PIN_LENGTH
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Stage { WELCOME, SETUP, PIN }

/**
 * PIN gate. Each person of the shop has their own PIN, which also tells the app who is working.
 * Wrong PINs show the same message every time so an onlooker can't tell when the blank mode kicks in.
 */
@Composable
fun LockScreen(onUnlocked: () -> Unit) {
    val app = LocalContext.current.applicationContext as App
    var stage by remember { mutableStateOf<Stage?>(null) }
    // Off the main thread: the first open after an update migrates the database.
    LaunchedEffect(Unit) { stage = if (withContext(Dispatchers.IO) { app.hasPin() }) Stage.PIN else Stage.WELCOME }
    when (stage) {
        null -> Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
        Stage.WELCOME -> WelcomeScreen(onNewShop = { stage = Stage.SETUP }, onJoined = { stage = Stage.PIN })
        else -> PinPad(setup = stage == Stage.SETUP, onUnlocked)
    }
}

@Composable
private fun PinPad(setup: Boolean, onUnlocked: () -> Unit) {
    val app = LocalContext.current.applicationContext as App
    val scope = rememberCoroutineScope()
    var firstEntry by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var errors by remember { mutableIntStateOf(0) }

    val title = when {
        !setup -> "Nhập mã PIN"
        firstEntry == null -> "Tạo mã PIN chủ shop"
        else -> "Nhập lại mã PIN"
    }

    fun submit(entered: String) {
        if (setup) {
            pin = ""
            val first = firstEntry
            when {
                first == null -> { firstEntry = entered; message = "" }
                first != entered -> { firstEntry = null; message = "Hai lần nhập không khớp, làm lại"; errors++ }
                else -> scope.launch {
                    busy = true
                    withContext(Dispatchers.Default) { app.createOwner(entered); app.unlock(entered) }
                    onUnlocked()
                }
            }
            return
        }
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.Default) { app.unlock(entered) }
            busy = false
            pin = ""
            if (result == App.Unlock.WRONG) { message = "Sai mã PIN"; errors++ } else onUnlocked()
        }
    }

    LockContent(title, pin, message, busy, errors) { key ->
        if (key == "⌫") pin = pin.dropLast(1)
        else if (pin.length < PIN_LENGTH) {
            pin += key
            if (pin.length == PIN_LENGTH) submit(pin)
        }
    }
}

@Composable
fun LockContent(title: String, pin: String, message: String, busy: Boolean, errors: Int, onKey: (String) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errors) {
        if (errors == 0) return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.Reject)
        for (x in listOf(24f, -20f, 14f, -8f, 0f)) shake.animateTo(x, spring(stiffness = 3000f))
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(108.dp))
            }
            Spacer(Modifier.height(24.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(24.dp))
            Row(Modifier.offset { IntOffset(shake.value.dp.roundToPx(), 0) }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(PIN_LENGTH) { i ->
                    val filled = i < pin.length
                    val color by animateColorAsState(if (filled) MaterialTheme.colorScheme.primary else Color.Transparent, label = "dot")
                    Box(Modifier.size(14.dp).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape).background(color, CircleShape))
                }
            }
            Text(message, Modifier.height(48.dp).padding(top = 16.dp), color = MaterialTheme.colorScheme.error)
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "", "0", "⌫").chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    row.forEach { k -> Key(k, enabled = !busy && k.isNotEmpty()) { haptic.performHapticFeedback(HapticFeedbackType.KeyboardTap); onKey(k) } }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun Key(label: String, enabled: Boolean, onClick: () -> Unit) = Surface(
    onClick = onClick,
    enabled = enabled,
    shape = CircleShape,
    color = if (label.isEmpty()) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
    modifier = Modifier.size(78.dp),
) {
    Box(contentAlignment = Alignment.Center) {
        if (label == "⌫") Icon(Icons.AutoMirrored.Filled.Backspace, "Xóa")
        else Text(label, fontSize = 30.sp, style = MaterialTheme.typography.headlineMedium)
    }
}
