package eu.ivobg.librariumscan.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.collectAsState
import eu.ivobg.librariumscan.MainViewModel
import eu.ivobg.librariumscan.WishUi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import eu.ivobg.librariumscan.R
import eu.ivobg.librariumscan.core.Isbn
import java.util.concurrent.Executors

/** @param onIsbn returns true when the value was accepted (valid ISBN). */
@Composable
fun ScanScreen(vm: MainViewModel, onIsbn: (String) -> Boolean, onSettings: () -> Unit, onWishlist: () -> Unit, onQueue: () -> Unit) {
    val queue by vm.queue.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshQueue() }
    val wishMode by vm.wishMode.collectAsState()
    val wishResult by vm.wishResult.collectAsState()
    val ctx = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var manual by remember { mutableStateOf("") }
    var manualError by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    Box(Modifier.fillMaxSize()) {
        if (granted) {
            CameraPreview(torch = torch, onBarcode = { value ->
                if (onIsbn(value)) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            })
            Viewfinder()
        } else {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.camera_needed), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }, modifier = Modifier.padding(top = 16.dp)) {
                    Text(stringResource(R.string.grant_camera))
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            FilledTonalIconButton(onClick = { torch = !torch }) { Text("🔦") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalIconButton(onClick = onQueue) {
                    androidx.compose.material3.BadgedBox(badge = {
                        if (queue.isNotEmpty()) androidx.compose.material3.Badge { Text("${queue.size}") }
                    }) { Text("📚") }
                }
                FilledTonalIconButton(onClick = onWishlist) { Text("🛒") }
                FilledTonalIconButton(onClick = onSettings) {
                    Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings))
                }
            }
        }

        Surface(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            shape = MaterialTheme.shapes.large.copy(bottomStart = ZeroCorner, bottomEnd = ZeroCorner),
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.navigationBarsPadding().padding(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!wishMode, { vm.setWishMode(false) }, { Text(stringResource(R.string.mode_add)) })
                    FilterChip(wishMode, { vm.setWishMode(true) }, { Text(stringResource(R.string.mode_wish)) })
                }
                AnimatedVisibility(wishMode && wishResult != null) {
                    val r = wishResult
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (r is WishUi.Working) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else if (r is WishUi.Result) {
                            CoverThumb(vm, r.coverUrl, Modifier.padding(end = 12.dp), width = 72.dp)
                            Column {
                                Text(
                                    r.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (r.ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                                )
                                if (r.details.isNotBlank()) Text(r.details, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Text(
                    stringResource(R.string.scan_hint),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = manual,
                        onValueChange = { manual = it; manualError = false },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text(stringResource(R.string.manual_isbn)) },
                        isError = manualError,
                        supportingText = if (manualError) ({ Text(stringResource(R.string.invalid_isbn)) }) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Button(
                        onClick = { manualError = !onIsbn(manual) },
                        enabled = Isbn.clean(manual).length >= 10,
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text(stringResource(R.string.look_up)) }
                }
            }
        }
    }
}

private val ZeroCorner = CornerSize(0.dp)

@Composable
private fun Viewfinder() {
    val t = rememberInfiniteTransition(label = "scanline")
    val y by t.animateFloat(
        0.08f, 0.92f,
        infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse),
        label = "y",
    )
    val accent = MaterialTheme.colorScheme.secondary
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width * 0.78f
        val h = w * 0.55f
        val left = (size.width - w) / 2
        val top = size.height * 0.30f
        drawRoundRect(
            Color.White.copy(alpha = 0.9f), Offset(left, top), Size(w, h),
            CornerRadius(28.dp.toPx()), style = Stroke(3.dp.toPx()),
        )
        val ly = top + h * y
        drawLine(accent, Offset(left + 14.dp.toPx(), ly), Offset(left + w - 14.dp.toPx(), ly), strokeWidth = 3.dp.toPx())
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraPreview(torch: Boolean, onBarcode: (String) -> Unit) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13).build(),
        )
    }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val latestCallback by rememberUpdatedState(onBarcode)

    DisposableEffect(Unit) {
        onDispose {
            scanner.close()
            executor.shutdown()
        }
    }
    DisposableEffect(torch, camera) {
        camera?.cameraControl?.enableTorch(torch)
        onDispose { }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            val view = PreviewView(c).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
            val future = ProcessCameraProvider.getInstance(c)
            future.addListener({
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
                var handled = false
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { proxy ->
                    val media = proxy.image
                    if (media == null || handled) {
                        proxy.close()
                    } else {
                        val input = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                        scanner.process(input)
                            .addOnSuccessListener { codes ->
                                val hit = codes.firstNotNullOfOrNull { b ->
                                    b.rawValue?.takeIf { Isbn.toIsbn13(it) != null }
                                }
                                if (hit != null && !handled) {
                                    handled = true
                                    latestCallback(hit)
                                    // allow another scan after coming back to this screen
                                    view.postDelayed({ handled = false }, 2500)
                                }
                            }
                            .addOnCompleteListener { proxy.close() }
                    }
                }
                provider.unbindAll()
                camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            }, ContextCompat.getMainExecutor(c))
            view
        },
    )
}
