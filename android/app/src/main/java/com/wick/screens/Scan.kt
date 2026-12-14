package com.wick.screens

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wick.MainViewModel
import com.wick.Nav
import com.wick.PayTarget
import com.wick.attempt
import com.wick.data.Api
import com.wick.data.Qr
import com.wick.ui.Ic
import com.wick.ui.T
import com.wick.ui.Wk
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

/** Copies the brightness plane out of a camera frame, row by row, since rows can be padded. */
private fun luma(img: ImageProxy): ByteArray {
    val plane = img.planes[0]
    val w = img.width; val h = img.height; val stride = plane.rowStride
    val buf = plane.buffer
    val data = ByteArray(w * h)
    for (row in 0 until h) { buf.position(row * stride); buf.get(data, row * w, minOf(w, buf.remaining())) }
    return data
}

@Composable
private fun DarkRound(icon: String, on: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(if (on) Wk.Text else Wk.Raised.copy(alpha = 0.88f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Ic(icon, 22.dp, color = if (on) Wk.Ink else Wk.Text, stroke = 2f) }
}

/**
 * Point the camera at a QR code, or paste what it holds. A token's address lands on its safety check.
 * A bank's payment code opens Pay.
 */
@Composable
fun ScanScreen(vm: MainViewModel, nav: Nav) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var torch by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val view = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.PERFORMANCE } }

    fun found(text: String) {
        if (busy) return
        // A bank's payment code: read who it pays, then open Pay.
        if (Qr.isPayCode(text)) {
            busy = true; note = null
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            scope.launch {
                runCatching { Api.payParse(text.trim()) }
                    .onSuccess { vm.payTarget = PayTarget(text.trim(), it); nav.replace("pay") }
                    .onFailure { note = it.message ?: "Could not read that code"; delay(1_800); busy = false }
            }
            return
        }
        val mints = Qr.mintsIn(text)
        if (mints.isEmpty()) { note = "Nothing to read in that"; return }
        busy = true; note = null
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            val hit = mints.firstNotNullOfOrNull { m -> attempt { Api.token(m) } }
            if (hit != null) { vm.remember(hit.token); nav.replace("token/${hit.token.mint}?check=1") }
            else { note = "No token at that address"; delay(1_800); busy = false }
        }
    }

    DisposableEffect(granted) {
        if (!granted) return@DisposableEffect onDispose { }
        val main = ContextCompat.getMainExecutor(ctx)
        val worker = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            val p = runCatching { future.get() }.getOrNull() ?: return@addListener
            provider = p
            val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
            val frames = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            frames.setAnalyzer(worker) { img -> val text = runCatching { Qr.read(luma(img), img.width, img.height) }.getOrNull(); img.close(); if (text != null) main.execute { found(text) } }
            runCatching { p.unbindAll(); camera = p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, frames) }
                .onFailure { note = "No camera here" }
        }, main)
        onDispose { runCatching { provider?.unbindAll() }; worker.shutdown() }
    }
    LaunchedEffect(torch, camera) { runCatching { camera?.cameraControl?.enableTorch(torch) } }

    val sweep by rememberInfiniteTransition(label = "sweep").animateFloat(0f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "sweep")
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) AndroidView({ view }, Modifier.fillMaxSize())
        // Dim everything but the window, then draw its corners.
        Canvas(Modifier.fillMaxSize()) {
            val side = size.width * 0.68f
            val box = Rect(Offset((size.width - side) / 2, size.height * 0.44f - side / 2), Size(side, side))
            val r = 28.dp.toPx()
            val hole = Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size)); addRoundRect(RoundRect(box, CornerRadius(r))) }
            drawPath(hole, Color.Black.copy(alpha = if (granted) 0.56f else 0.2f))
            val brush = SolidColor(Color.White)
            val line = SolidColor(Wk.Accent)
            val arm = side * 0.2f
            val w = 4.dp.toPx()
            for ((sx, sy) in listOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)) {
                val cx = if (sx > 0) box.left else box.right
                val cy = if (sy > 0) box.top else box.bottom
                val corner = Path().apply {
                    moveTo(cx, cy + sy * arm); lineTo(cx, cy + sy * r)
                    quadraticTo(cx, cy, cx + sx * r, cy)
                    lineTo(cx + sx * arm, cy)
                }
                drawPath(corner, brush, style = Stroke(w, cap = StrokeCap.Round))
            }
            if (granted && !busy) {
                val y = box.top + r + (box.height - 2 * r) * sweep
                drawLine(line, Offset(box.left + 18.dp.toPx(), y), Offset(box.right - 18.dp.toPx(), y), strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
            }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                DarkRound("x") { nav.back() }
                T("Scan", 17, Modifier.weight(1f), weight = 600, align = TextAlign.Center)
                if (granted) DarkRound("bolt", on = torch) { torch = !torch } else Spacer(Modifier.width(44.dp))
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().height(60.dp), contentAlignment = Alignment.Center) {
                when {
                    busy && note == null -> T("Reading", 17, weight = 600)
                    note != null -> T(note!!, 17, weight = 600, color = Wk.Red)
                    !granted -> T("Camera is off", 17, weight = 600, color = Wk.Dim)
                }
            }
            if (!granted) Capsule("Allow camera", light = true) { ask.launch(Manifest.permission.CAMERA) }
            Spacer(Modifier.height(10.dp))
            Capsule("Paste", icon = "paste") {
                val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                if (text.isBlank()) note = "Nothing copied" else found(text)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Capsule(label: String, light: Boolean = false, icon: String? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(56.dp).clip(shape)
            .background(if (light) Wk.Text else Wk.Raised.copy(alpha = 0.92f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Ic(icon, 20.dp, color = if (light) Wk.Ink else Wk.Text, stroke = 2f); Spacer(Modifier.width(10.dp)) }
        T(label, 17, weight = 600, color = if (light) Wk.Ink else Wk.Text)
    }
}
