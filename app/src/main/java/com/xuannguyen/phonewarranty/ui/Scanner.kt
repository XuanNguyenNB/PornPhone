package com.xuannguyen.phonewarranty.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.xuannguyen.phonewarranty.backup.await
import com.xuannguyen.phonewarranty.logic.ScanCodes
import com.xuannguyen.phonewarranty.logic.codeKey
import com.xuannguyen.phonewarranty.logic.extractCodes
import kotlinx.coroutines.launch

/**
 * Barcode values are trusted as-is (a scanner can't misread a checksum'd barcode), text goes through [extractCodes].
 * Barcodes and OCR lines go through one pass, top to bottom as on screen: IMEI1 sits above IMEI2 on box labels and
 * *#06# screens, and an "IMEI1"/"IMEI2" label read anywhere still decides the order.
 */
private fun codesOf(barcodes: List<Barcode>, text: Text?): ScanCodes {
    val lines = barcodes.mapNotNull { b -> b.rawValue?.let { b.boundingBox to it } } +
        text?.textBlocks.orEmpty().flatMap { it.lines }.map { it.boundingBox to it.text }
    val codes = extractCodes(lines.sortedBy { it.first?.centerY() ?: Int.MAX_VALUE }.joinToString("\n") { it.second })
    val rawBarcodes = barcodes.mapNotNull { it.rawValue }.map(::codeKey).filter { it.length >= 4 }
    return codes.copy(serials = (rawBarcodes + codes.serials).distinct().filter { it !in codes.imeis })
}

/** How long a frame with fewer than two IMEIs waits for IMEI2 before being reported anyway. */
private const val SETTLE_MS = 800L

/** Same, when only IMEI2 was read: reporting it alone would put IMEI2 in the IMEI1 field, so give IMEI1 longer. */
private const val LONE_IMEI2_MS = 3000L


/** Reads a saved photo, e.g. a *#06# screenshot the customer sent over Zalo. */
suspend fun scanImage(context: Context, uri: Uri): ScanCodes {
    val image = InputImage.fromFilePath(context, uri)
    val barcodeScanner = BarcodeScanning.getClient()
    val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        return codesOf(barcodeScanner.process(image).await(), textRecognizer.process(image).await())
    } finally {
        barcodeScanner.close()
        textRecognizer.close()
    }
}

/**
 * Live camera reading *#06# screens, box labels and QR/barcodes at once.
 * Calls [onCodes] only with codes seen in two consecutive frames, and only while [active].
 */
@Composable
fun CameraScanner(active: Boolean, onCodes: (ScanCodes) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) askPermission.launch(Manifest.permission.CAMERA) }

    val scope = rememberCoroutineScope()
    val currentOnCodes by rememberUpdatedState(onCodes)
    val currentActive by rememberUpdatedState(active)
    var photoMessage by remember { mutableStateOf<String?>(null) }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val codes = runCatching { scanImage(context, uri) }.getOrNull()
            if (codes == null || codes.isEmpty()) photoMessage = "Không đọc được IMEI hay mã nào trong ảnh"
            else { photoMessage = null; currentOnCodes(codes) }
        }
    }

    val controller = remember { LifecycleCameraController(context) }
    Box(modifier.background(Color.Black)) {
        if (granted) CameraPreview(controller, onFrame = { codes -> if (currentActive) currentOnCodes(codes) })
        else Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Cần quyền camera để quét", color = Color.White)
            Button(onClick = { askPermission.launch(Manifest.permission.CAMERA) }, Modifier.padding(top = 8.dp)) { Text("Cho phép") }
        }
        // Aiming frame
        // Aiming frame with a sweeping line, so it's obvious the camera is actively reading.
        val sweep by rememberInfiniteTransition(label = "scan").animateFloat(
            0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "line",
        )
        val lineColor = MaterialTheme.colorScheme.primaryContainer
        Box(Modifier.align(Alignment.Center).size(width = 300.dp, height = 220.dp).border(2.dp, lineColor, RoundedCornerShape(20.dp))) {
            if (granted) Box(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(2.dp)
                    .offset { IntOffset(0, (12.dp.toPx() + sweep * 192.dp.toPx()).roundToInt()) }
                    .background(lineColor.copy(alpha = 0.9f), RoundedCornerShape(1.dp)),
            )
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                photoMessage ?: "Hướng camera vào màn hình *#06#, tem hộp hoặc mã QR",
                color = Color.White, textAlign = TextAlign.Center,
                modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp)).padding(8.dp),
            )
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                FilledTonalIconButton(onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Default.PhotoLibrary, "Quét từ ảnh")
                }
                if (granted) TorchButton(controller)
            }
        }
    }
}

/** Full-screen camera on top of a form. [status] is shown above the camera, e.g. how many codes were collected. */
@Composable
fun ScanDialog(title: String, onCodes: (ScanCodes) -> Unit, onClose: () -> Unit, status: String? = null) = Dialog(
    onDismissRequest = onClose,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
) {
    Surface(Modifier.fillMaxSize(), color = Color.Black) {
        Column(Modifier.systemBarsPadding()) {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Đóng", tint = Color.White) }
                Column(Modifier.weight(1f)) {
                    Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium)
                    status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                }
                TextButton(onClick = onClose) { Text("Xong") }
            }
            CameraScanner(active = true, onCodes = { if (!it.isEmpty()) onCodes(it) }, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun TorchButton(controller: LifecycleCameraController) {
    var on by remember { mutableStateOf(false) }
    FilledTonalIconButton(onClick = { on = !on; controller.enableTorch(on) }) {
        Icon(if (on) Icons.Default.FlashOn else Icons.Default.FlashOff, if (on) "Tắt đèn" else "Bật đèn")
    }
}

@Composable
private fun CameraPreview(controller: LifecycleCameraController, onFrame: (ScanCodes) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnFrame by rememberUpdatedState(onFrame)

    DisposableEffect(lifecycleOwner) {
        val barcodeScanner = BarcodeScanning.getClient()
        val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val executor = ContextCompat.getMainExecutor(context)
        var previous = ScanCodes(emptyList(), emptyList())
        var firstSeen = 0L
        var lastSeen = 0L
        controller.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        // *#06# text is small; the default 640x480 analysis frame is too blurry for reliable OCR.
        controller.imageAnalysisResolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
            .build()
        controller.setImageAnalysisAnalyzer(
            executor,
            // View coordinates, so "top to bottom" in codesOf is what the user sees whatever the sensor orientation.
            MlKitAnalyzer(listOf(barcodeScanner, textRecognizer), ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED, executor) { result ->
                val codes = codesOf(result.getValue(barcodeScanner).orEmpty(), result.getValue(textRecognizer))
                val stable = codes intersect previous
                previous = codes
                val now = SystemClock.elapsedRealtime()
                if (!stable.isEmpty()) {
                    if (now - lastSeen > SETTLE_MS) firstSeen = now
                    lastSeen = now
                }
                // On box labels the EAN or one IMEI barcode often decodes a few frames before IMEI1+IMEI2 do;
                // reporting it right away would fill the form with the wrong code. Empty frames still pass (ScanScreen resets on them).
                // A lone code is reported only once this frame doesn't already see more: then the next frame will be complete.
                val waited = now - firstSeen >= if (codes.imei2Only) LONE_IMEI2_MS else SETTLE_MS
                if (stable.isEmpty() || stable.imeis.size >= 2 || (waited && codes.imeis.size < 2)) currentOnFrame(stable)
            },
        )
        controller.bindToLifecycle(lifecycleOwner)
        onDispose {
            controller.clearImageAnalysisAnalyzer()
            controller.unbind()
            barcodeScanner.close()
            textRecognizer.close()
        }
    }

    AndroidView(
        factory = { PreviewView(it).apply { this.controller = controller; scaleType = PreviewView.ScaleType.FILL_CENTER } },
        modifier = Modifier.fillMaxSize(),
    )
}
