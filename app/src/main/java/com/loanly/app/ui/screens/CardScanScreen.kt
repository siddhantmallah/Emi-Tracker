package com.loanly.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.loanly.app.data.CardNetwork
import com.loanly.app.data.CreditCard
import com.loanly.app.scan.CardScan
import com.loanly.app.scan.ScannedCard
import com.loanly.app.scan.cardText
import com.loanly.app.ui.components.CARD_ASPECT
import com.loanly.app.ui.components.CreditCardFace
import com.loanly.app.ui.components.Lucide
import com.loanly.app.ui.theme.Bento
import java.util.concurrent.Executors

/*
 * Scan a card with the camera. Frames are read in memory by ML Kit's on-device text reader and
 * thrown away; nothing is saved, uploaded or logged. Only the last 4 digits, the network and
 * what's printed on the card (bank, card name) come back. Screenshots are blocked while open.
 */


@Composable
fun CardScanScreen(onBack: () -> Unit, onFound: (ScannedCard) -> Unit, onTypeInstead: () -> Unit = onBack) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    DisposableEffect(activity) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; asked = true }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.CAMERA) }
    // Back from system settings with the camera allowed: start it.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    var torch by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<ScannedCard?>(null) }
    var seenText by remember { mutableStateOf(false) }
    var failures by remember { mutableIntStateOf(0) }

    // The last 4 digits and network have to read the same twice in a row; the bank and card name can come from any frame.
    val reader = remember { ScanReader() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            CameraFeed(
                torch = torch,
                paused = found != null,
                onTorchAvailable = { hasTorch = it },
                onFailure = { failures++ },
                onText = { text ->
                    if (text.isNotBlank()) seenText = true
                    reader.offer(text)?.let { found = it }
                },
            )
        }
        ScanFrame(done = found != null, Modifier.fillMaxSize())

        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundIcon(Lucide.ArrowLeft, "Back", onBack)
            Spacer(Modifier.weight(1f))
            Text("Scan card", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
            Spacer(Modifier.weight(1f))
            if (hasTorch) RoundIcon(if (torch) Lucide.FlashlightOff else Lucide.Flashlight, if (torch) "Torch off" else "Torch on") { torch = !torch }
            else Spacer(Modifier.size(48.dp))
        }

        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(found == null, enter = fadeIn(), exit = fadeOut()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        when {
                            !granted && asked -> "Budgee needs the camera to read your card. You can allow it in Settings, or type the details instead."
                            failures >= 8 && !seenText -> "The card reader couldn't start on this phone. Type the details instead."
                            seenText -> "Hold steady, with the side that has the card number in the frame"
                            else -> "Put your card inside the frame"
                        },
                        style = MaterialTheme.typography.titleSmall, color = Color.White, textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(14.dp))
                    PrivacyNote()
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = onTypeInstead) { Text("Type it instead", color = Bento.Lime, fontWeight = FontWeight.Bold) }
                }
            }
            AnimatedVisibility(
                found != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                val f = found ?: return@AnimatedVisibility
                FoundPanel(f, onUse = { onFound(f) }, onAgain = { reader.reset(); found = null })
            }
        }
    }
}

/** Collects frames until the same last 4 digits and network read twice in a row. */
private class ScanReader {
    private var last: ScannedCard? = null
    private var issuer: String? = null
    private var name: String? = null
    private var network: CardNetwork? = null

    fun reset() { last = null; issuer = null; name = null; network = null }

    fun offer(text: String): ScannedCard? {
        val l = CardScan.labels(text)
        issuer = l.issuer ?: issuer
        name = l.name ?: name
        network = l.network ?: network
        val now = CardScan.read(text) ?: return null
        val same = last?.last4 == now.last4 && last?.network == now.network
        last = now
        if (!same) return null
        return now.copy(
            issuer = now.issuer ?: issuer,
            name = now.name ?: name,
            network = now.network.takeIf { it != CardNetwork.OTHER } ?: network ?: CardNetwork.OTHER,
        )
    }
}

@Composable
private fun CameraFeed(torch: Boolean, paused: Boolean, onTorchAvailable: (Boolean) -> Unit, onFailure: () -> Unit, onText: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val latestOnText by rememberUpdatedState(onText)
    val latestOnFailure by rememberUpdatedState(onFailure)
    val latestPaused by rememberUpdatedState(paused)

    DisposableEffect(owner) {
        val executor = Executors.newSingleThreadExecutor()
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val main = ContextCompat.getMainExecutor(context)
        val future = ProcessCameraProvider.getInstance(context)
        var disposed = false
        future.addListener({
            // The screen may have closed while the camera was starting.
            if (disposed) return@addListener
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                        .build(),
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { proxy ->
                val media = proxy.image
                if (media == null || latestPaused) { proxy.close(); return@setAnalyzer }
                val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                // The recognised text is passed on and dropped: it is never stored or logged.
                recognizer.process(image)
                    .addOnSuccessListener(main) { latestOnText(it.cardText()) }
                    .addOnFailureListener(main) { latestOnFailure() }
                    .addOnCompleteListener { proxy.close() }
            }
            runCatching {
                provider.unbindAll()
                camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis).also {
                    onTorchAvailable(it.cameraInfo.hasFlashUnit())
                }
            }
        }, main)
        onDispose {
            disposed = true
            runCatching { if (future.isDone) future.get().unbindAll() }
            recognizer.close()
            executor.shutdown()
        }
    }
    LaunchedEffect(camera, torch) { camera?.takeIf { it.cameraInfo.hasFlashUnit() }?.cameraControl?.enableTorch(torch) }
    AndroidView({ view }, Modifier.fillMaxSize())
}

/** A dark veil with a card-shaped window, lime corners and a sweeping line. */
@Composable
private fun ScanFrame(done: Boolean, modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "scan")
    val sweep by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Reverse), label = "sweep")
    val pulse by t.animateFloat(0.6f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    val accent = if (done) Color(0xFF3DDC84) else Bento.Lime
    Canvas(modifier) {
        val w = size.width * 0.86f
        val h = w / CARD_ASPECT
        val left = (size.width - w) / 2
        val top = size.height * 0.40f - h / 2
        val r = 18.dp.toPx()
        val hole = RoundRect(Rect(Offset(left, top), GSize(w, h)), CornerRadius(r))
        val veil = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(hole)
        }
        drawPath(veil, Color.Black.copy(alpha = 0.62f))
        drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(left, top), GSize(w, h), CornerRadius(r), style = Stroke(1.dp.toPx()))

        val len = 34.dp.toPx()
        val sw = 4.dp.toPx()
        val c = accent.copy(alpha = if (done) 1f else pulse)
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            drawLine(c, Offset(x, y + dy * r), Offset(x, y + dy * (r + len)), sw, StrokeCap.Round)
            drawLine(c, Offset(x + dx * r, y), Offset(x + dx * (r + len), y), sw, StrokeCap.Round)
            drawArc(c, if (dx > 0 && dy > 0) 180f else if (dx < 0 && dy > 0) 270f else if (dx < 0) 0f else 90f, 90f, false,
                Offset(if (dx > 0) x else x - 2 * r, if (dy > 0) y else y - 2 * r), GSize(2 * r, 2 * r), style = Stroke(sw, cap = StrokeCap.Round))
        }
        corner(left, top, 1f, 1f)
        corner(left + w, top, -1f, 1f)
        corner(left, top + h, 1f, -1f)
        corner(left + w, top + h, -1f, -1f)

        if (!done) {
            val y = top + 10.dp.toPx() + (h - 20.dp.toPx()) * sweep
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Bento.Lime.copy(alpha = 0.28f), Color.Transparent), y - 26.dp.toPx(), y + 26.dp.toPx()),
                Offset(left + 8.dp.toPx(), y - 26.dp.toPx()), GSize(w - 16.dp.toPx(), 52.dp.toPx()),
            )
            drawLine(Bento.Lime, Offset(left + 16.dp.toPx(), y), Offset(left + w - 16.dp.toPx(), y), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
private fun PrivacyNote() {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Lucide.ShieldCheck, contentDescription = null, tint = Bento.Lime, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            "Read on this phone. Only the last 4 digits are kept.",
            style = MaterialTheme.typography.labelMedium, color = Color.White,
        )
    }
}

@Composable
private fun FoundPanel(f: ScannedCard, onUse: () -> Unit, onAgain: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Bento.Ink).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF3DDC84)), contentAlignment = Alignment.Center) {
                Icon(Lucide.Check, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text("Card found", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Bento.Bone)
        }
        Spacer(Modifier.height(14.dp))
        CreditCardFace(
            CreditCard(issuer = f.issuer ?: "Your bank", name = f.name.orEmpty(), last4 = f.last4, network = f.network),
            Modifier.fillMaxWidth(0.8f), shine = true,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Budgee kept •••• ${f.last4}${if (f.network != CardNetwork.OTHER) " and ${f.network.label}" else ""}. The full number, expiry and CVV were never saved.",
            style = MaterialTheme.typography.bodySmall, color = Color(0xFFA9AA9F), textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = onAgain, modifier = Modifier.weight(1f).height(52.dp)) { Text("Scan again", color = Bento.Bone) }
            Box(
                Modifier.weight(1.4f).height(52.dp).clip(RoundedCornerShape(50)).background(Bento.Lime)
                    .clickable(role = Role.Button, onClick = onUse),
                contentAlignment = Alignment.Center,
            ) { Text("Use this card", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Bento.Ink) }
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.35f))) {
        Icon(icon, contentDescription = label, tint = Color.White)
    }
}
