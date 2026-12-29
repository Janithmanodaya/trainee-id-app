package com.traineeid.app.ui.camera

import android.graphics.Bitmap
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.traineeid.app.util.IdCardSpec
import com.traineeid.app.util.ImageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Full-screen in-app CameraX portrait capture experience tailored for Sri Lankan ID card photos.
 *
 * Features:
 * - Exact portrait ID crop frame (34.0 : 41.5 ratio) with head & shoulders alignment silhouette
 * - Automatic crop to the visible portrait frame upon capture
 * - Flash mode (Auto / On / Off) + continuous Torch light toggle
 * - Front / Back camera switch (with automatic horizontal mirror correction for front camera)
 * - Tap-to-focus with visual indicator + Pinch-to-zoom & quick zoom presets (1x / 1.5x / 2x)
 * - Exposure / Brightness slider for backlit or dim rooms
 */
@Composable
fun PortraitCameraScreen(
    onPhotoCaptured: (File) -> Unit,
    onPickFromGallery: () -> Unit,
    onClose: () -> Unit,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    var lensFacing by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var torchEnabled by remember { mutableStateOf(false) }
    var showGuideOverlay by remember { mutableStateOf(true) }
    var isCapturing by remember { mutableStateOf(false) }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var previewSizePx by remember { mutableStateOf(IntSize.Zero) }

    // Zoom & exposure state
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var minZoomRatio by remember { mutableFloatStateOf(1f) }
    var maxZoomRatio by remember { mutableFloatStateOf(4f) }
    var exposureIndex by remember { mutableIntStateOf(0) }
    var exposureMin by remember { mutableIntStateOf(0) }
    var exposureMax by remember { mutableIntStateOf(0) }

    // Tap-to-focus indicator state
    var focusTapOffset by remember { mutableStateOf<Offset?>(null) }

    LaunchedEffect(focusTapOffset) {
        if (focusTapOffset != null) {
            delay(1100L)
            focusTapOffset = null
        }
    }

    // Compute normalized portrait frame rectangle (exact 34.0 : 41.5 Sri Lankan ID photo ratio)
    val guideRectNormalized = remember(previewSizePx) {
        computePortraitGuideNormalized(previewSizePx)
    }

    // Bind / re-bind CameraX whenever lensFacing changes or PreviewView becomes ready
    DisposableEffect(lensFacing, previewViewRef) {
        val pv = previewViewRef
        if (pv == null) {
            onDispose { }
        } else {
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            val mainExecutor = ContextCompat.getMainExecutor(context)

            cameraProviderFuture.addListener({
                runCatching {
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = pv.surfaceProvider
                    }

                    val capture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setFlashMode(flashMode)
                        .setTargetRotation(pv.display?.rotation ?: Surface.ROTATION_0)
                        .build()

                    val selector = CameraSelector.Builder()
                        .requireLensFacing(lensFacing)
                        .build()

                    cameraProvider.unbindAll()
                    val boundCamera = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        capture
                    )

                    camera = boundCamera
                    imageCapture = capture

                    // Initialize zoom & exposure capabilities
                    val zoomState = boundCamera.cameraInfo.zoomState.value
                    minZoomRatio = zoomState?.minZoomRatio ?: 1f
                    maxZoomRatio = (zoomState?.maxZoomRatio ?: 4f).coerceAtLeast(1f)
                    zoomRatio = 1f.coerceIn(minZoomRatio, maxZoomRatio)
                    boundCamera.cameraControl.setZoomRatio(zoomRatio)

                    val expState = boundCamera.cameraInfo.exposureState
                    if (expState.isExposureCompensationSupported) {
                        exposureMin = expState.exposureCompensationRange.lower
                        exposureMax = expState.exposureCompensationRange.upper
                        exposureIndex = 0.coerceIn(exposureMin, exposureMax)
                        boundCamera.cameraControl.setExposureCompensationIndex(exposureIndex)
                    } else {
                        exposureMin = 0
                        exposureMax = 0
                        exposureIndex = 0
                    }

                    torchEnabled = false
                    boundCamera.cameraControl.enableTorch(false)
                }.onFailure { err ->
                    onError("Unable to start camera: ${err.message ?: "Unknown error"}")
                }
            }, mainExecutor)

            onDispose {
                runCatching {
                    ProcessCameraProvider.getInstance(context).get().unbindAll()
                }
            }
        }
    }

    // Sync flash mode changes to active ImageCapture
    LaunchedEffect(flashMode, imageCapture) {
        imageCapture?.flashMode = flashMode
    }

    fun capturePortraitPhoto() {
        val captureUseCase = imageCapture ?: return
        if (isCapturing) return
        isCapturing = true

        val cameraDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val rawFile = File(cameraDir, "raw_capture_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(rawFile).build()

        captureUseCase.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    coroutineScope.launch {
                        try {
                            val croppedFile = withContext(Dispatchers.IO) {
                                val decoded = ImageHelper.decodeOrientedBitmap(rawFile, 1800)
                                    ?: throw IllegalStateException("Could not decode captured camera image.")

                                val cropped = ImageHelper.cropToPortraitGuide(
                                    source = decoded,
                                    guideRectNormalized = guideRectNormalized,
                                    previewWidth = previewSizePx.width,
                                    previewHeight = previewSizePx.height,
                                    mirrorHorizontally = (lensFacing == CameraSelector.LENS_FACING_FRONT)
                                )

                                val finalFile = File(cameraDir, "portrait_${System.currentTimeMillis()}.jpg")
                                try {
                                    FileOutputStream(finalFile).use { fos ->
                                        cropped.compress(Bitmap.CompressFormat.JPEG, 94, fos)
                                    }
                                } finally {
                                    cropped.recycle()
                                }
                                rawFile.delete()
                                finalFile
                            }
                            isCapturing = false
                            onPhotoCaptured(croppedFile)
                        } catch (e: Exception) {
                            rawFile.delete()
                            isCapturing = false
                            onError("Failed to process portrait photo: ${e.message ?: "Unknown error"}")
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    rawFile.delete()
                    isCapturing = false
                    onError("Camera capture failed: ${exception.message ?: "Unknown error"}")
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Live CameraX Preview
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    previewViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { previewSizePx = it }
                .pointerInput(camera, previewViewRef) {
                    detectTapGestures { offset ->
                        val pv = previewViewRef ?: return@detectTapGestures
                        val cam = camera ?: return@detectTapGestures
                        val factory = pv.meteringPointFactory
                        val point = factory.createPoint(offset.x, offset.y)
                        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                            .setAutoCancelDuration(3, TimeUnit.SECONDS)
                            .build()
                        cam.cameraControl.startFocusAndMetering(action)
                        focusTapOffset = offset
                    }
                }
                .pointerInput(camera, minZoomRatio, maxZoomRatio) {
                    detectTransformGestures { _, _, zoomChange, _ ->
                        val cam = camera ?: return@detectTransformGestures
                        if (zoomChange != 1f) {
                            val updated = (zoomRatio * zoomChange).coerceIn(minZoomRatio, maxZoomRatio)
                            zoomRatio = updated
                            cam.cameraControl.setZoomRatio(updated)
                        }
                    }
                }
        )

        // 2. Portrait ID Frame Overlay (dimmed mask + white brackets + optional face/shoulders silhouette)
        PortraitGuideOverlay(
            guideRectNormalized = guideRectNormalized,
            showSilhouetteAndGrid = showGuideOverlay,
            modifier = Modifier.fillMaxSize()
        )

        // 3. Tap-to-Focus Ring Indicator
        AnimatedVisibility(
            visible = focusTapOffset != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            focusTapOffset?.let { tap ->
                val ringRadiusPx = with(density) { 28.dp.toPx() }
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (tap.x - ringRadiusPx).roundToInt(),
                                (tap.y - ringRadiusPx).roundToInt()
                            )
                        }
                        .size(56.dp)
                        .border(2.dp, Color(0xFFFACC15), CircleShape)
                )
            }
        }

        // 4. Top Control Bar (Close, Flash, Torch, Guide Toggle)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close camera",
                        tint = Color.White
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Flash Mode Cycle (only relevant on back camera)
                    if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                        IconButton(
                            onClick = {
                                flashMode = when (flashMode) {
                                    ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                                    ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
                                    else -> ImageCapture.FLASH_MODE_AUTO
                                }
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.5f))
                        ) {
                            val flashIcon = when (flashMode) {
                                ImageCapture.FLASH_MODE_ON -> Icons.Default.FlashOn
                                ImageCapture.FLASH_MODE_OFF -> Icons.Default.FlashOff
                                else -> Icons.Default.FlashAuto
                            }
                            Icon(
                                imageVector = flashIcon,
                                contentDescription = "Cycle flash mode",
                                tint = if (flashMode == ImageCapture.FLASH_MODE_ON) Color(0xFFFACC15) else Color.White
                            )
                        }

                        // Continuous Torch Toggle
                        val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
                        if (hasFlash) {
                            IconButton(
                                onClick = {
                                    val next = !torchEnabled
                                    torchEnabled = next
                                    camera?.cameraControl?.enableTorch(next)
                                },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.5f))
                            ) {
                                Icon(
                                    imageVector = if (torchEnabled) Icons.Default.FlashlightOn else Icons.Default.FlashlightOff,
                                    contentDescription = "Toggle continuous light",
                                    tint = if (torchEnabled) Color(0xFFFACC15) else Color.White
                                )
                            }
                        }
                    }

                    // Toggle Face Silhouette & Alignment Grid
                    IconButton(
                        onClick = { showGuideOverlay = !showGuideOverlay },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(
                            imageVector = if (showGuideOverlay) Icons.Default.GridOn else Icons.Default.GridOff,
                            contentDescription = "Toggle portrait alignment guide",
                            tint = if (showGuideOverlay) Color(0xFF93C5FD) else Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = Color.Black.copy(alpha = 0.55f)
            ) {
                Text(
                    text = "ID Portrait Frame (34 × 41.5 mm) • Tap to focus",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // 5. Bottom Advanced Controls (Zoom presets + Exposure slider + Shutter Deck)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(Color.Black.copy(alpha = 0.65f))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Zoom Preset Pills (1x, 1.5x, 2x)
            if (maxZoomRatio > 1.05f) {
                val presets = remember(minZoomRatio, maxZoomRatio) {
                    listOf(1f, 1.5f, 2f).filter { it <= maxZoomRatio + 0.05f }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    presets.forEach { preset ->
                        val isSelected = kotlin.math.abs(zoomRatio - preset) < 0.15f
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) Color.White else Color.White.copy(alpha = 0.18f),
                            modifier = Modifier.clickable {
                                val target = preset.coerceIn(minZoomRatio, maxZoomRatio)
                                zoomRatio = target
                                camera?.cameraControl?.setZoomRatio(target)
                            }
                        ) {
                            Text(
                                text = if (preset == 1.5f) "1.5×" else "${preset.toInt()}×",
                                color = if (isSelected) Color.Black else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // Exposure / Brightness Slider
            if (exposureMax > exposureMin) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.WbSunny,
                        contentDescription = "Brightness",
                        tint = Color(0xFFFACC15),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Slider(
                        value = exposureIndex.toFloat(),
                        onValueChange = { newVal ->
                            val idx = newVal.roundToInt().coerceIn(exposureMin, exposureMax)
                            exposureIndex = idx
                            camera?.cameraControl?.setExposureCompensationIndex(idx)
                        },
                        valueRange = exposureMin.toFloat()..exposureMax.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFFFACC15),
                            activeTrackColor = Color(0xFFFACC15),
                            inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (exposureIndex > 0) "+$exposureIndex" else "$exposureIndex",
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.width(26.dp)
                    )
                }
            }

            // Main Shutter Row: Gallery | Capture Button | Flip Camera
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gallery Picker shortcut
                IconButton(
                    onClick = onPickFromGallery,
                    enabled = !isCapturing,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Icon(
                        imageVector = Icons.Default.PhotoLibrary,
                        contentDescription = "Pick from Gallery",
                        tint = Color.White
                    )
                }

                // Shutter Button
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(if (isCapturing) Color.Gray else Color.White)
                        .clickable(enabled = !isCapturing) { capturePortraitPhoto() },
                    contentAlignment = Alignment.Center
                ) {
                    if (isCapturing) {
                        CircularProgressIndicator(
                            color = Color.Black,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Switch Front / Back Camera
                IconButton(
                    onClick = {
                        lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK) {
                            CameraSelector.LENS_FACING_FRONT
                        } else {
                            CameraSelector.LENS_FACING_BACK
                        }
                    },
                    enabled = !isCapturing,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Icon(
                        imageVector = Icons.Default.Cameraswitch,
                        contentDescription = "Switch front/back camera",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

/**
 * Computes the normalized [0..1] portrait crop rectangle centered in the upper-middle
 * viewing area (above the bottom controls, below the top bar) using the exact
 * Sri Lankan ID photo aspect ratio (34.0 / 41.5).
 */
private fun computePortraitGuideNormalized(previewSizePx: IntSize): ImageHelper.NormalizedRect {
    if (previewSizePx.width <= 0 || previewSizePx.height <= 0) {
        return ImageHelper.NormalizedRect(0.16f, 0.18f, 0.84f, 0.68f)
    }
    val w = previewSizePx.width.toFloat()
    val h = previewSizePx.height.toFloat()
    val aspect = IdCardSpec.PHOTO_ASPECT_RATIO // 34.0 / 41.5 (~0.819)

    val maxBoxW = w * 0.70f
    val maxBoxH = h * 0.48f

    var boxW = maxBoxW
    var boxH = boxW / aspect
    if (boxH > maxBoxH) {
        boxH = maxBoxH
        boxW = boxH * aspect
    }

    val left = (w - boxW) / 2f
    // Place slightly above vertical center so it stays cleanly clear of bottom controls
    val top = (h * 0.43f - boxH / 2f).coerceIn(h * 0.12f, h - boxH - h * 0.24f)

    return ImageHelper.NormalizedRect(
        left = (left / w).coerceIn(0f, 1f),
        top = (top / h).coerceIn(0f, 1f),
        right = ((left + boxW) / w).coerceIn(0f, 1f),
        bottom = ((top + boxH) / h).coerceIn(0f, 1f)
    )
}

@Composable
private fun PortraitGuideOverlay(
    guideRectNormalized: ImageHelper.NormalizedRect,
    showSilhouetteAndGrid: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.graphicsLayer {
            // Required for BlendMode.Clear cutout to reveal the live camera preview underneath
            compositingStrategy = CompositingStrategy.Offscreen
        }
    ) {
        val frameLeft = guideRectNormalized.left * size.width
        val frameTop = guideRectNormalized.top * size.height
        val frameRight = guideRectNormalized.right * size.width
        val frameBottom = guideRectNormalized.bottom * size.height
        val frameW = frameRight - frameLeft
        val frameH = frameBottom - frameTop

        // Dim everything outside the portrait ID box
        drawRect(color = Color.Black.copy(alpha = 0.56f))

        // Clear the portrait ID window
        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(frameLeft, frameTop),
            size = Size(frameW, frameH),
            cornerRadius = CornerRadius(12f, 12f),
            blendMode = BlendMode.Clear
        )

        // Subtle outer border of the portrait crop frame
        drawRoundRect(
            color = Color.White.copy(alpha = 0.85f),
            topLeft = Offset(frameLeft, frameTop),
            size = Size(frameW, frameH),
            cornerRadius = CornerRadius(12f, 12f),
            style = Stroke(width = 2.5f)
        )

        // Bright corner brackets for precise framing
        val bracketLen = min(frameW, frameH) * 0.12f
        val bracketStroke = 6f
        val bracketColor = Color(0xFF60A5FA)

        // Top-left
        drawLine(bracketColor, Offset(frameLeft, frameTop), Offset(frameLeft + bracketLen, frameTop), bracketStroke)
        drawLine(bracketColor, Offset(frameLeft, frameTop), Offset(frameLeft, frameTop + bracketLen), bracketStroke)
        // Top-right
        drawLine(bracketColor, Offset(frameRight, frameTop), Offset(frameRight - bracketLen, frameTop), bracketStroke)
        drawLine(bracketColor, Offset(frameRight, frameTop), Offset(frameRight, frameTop + bracketLen), bracketStroke)
        // Bottom-left
        drawLine(bracketColor, Offset(frameLeft, frameBottom), Offset(frameLeft + bracketLen, frameBottom), bracketStroke)
        drawLine(bracketColor, Offset(frameLeft, frameBottom), Offset(frameLeft, frameBottom - bracketLen), bracketStroke)
        // Bottom-right
        drawLine(bracketColor, Offset(frameRight, frameBottom), Offset(frameRight - bracketLen, frameBottom), bracketStroke)
        drawLine(bracketColor, Offset(frameRight, frameBottom), Offset(frameRight, frameBottom - bracketLen), bracketStroke)

        if (showSilhouetteAndGrid) {
            // Light 3x3 alignment grid
            val gridColor = Color.White.copy(alpha = 0.25f)
            for (i in 1..2) {
                val x = frameLeft + frameW * (i / 3f)
                val y = frameTop + frameH * (i / 3f)
                drawLine(gridColor, Offset(x, frameTop), Offset(x, frameBottom), 1.5f)
                drawLine(gridColor, Offset(frameLeft, y), Offset(frameRight, y), 1.5f)
            }

            // Dashed head oval & shoulder guide for consistent ID portraits
            val guideStroke = Stroke(
                width = 2.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
            )
            val silhouetteColor = Color.White.copy(alpha = 0.65f)

            val headW = frameW * 0.46f
            val headH = frameH * 0.44f
            val headLeft = frameLeft + (frameW - headW) / 2f
            val headTop = frameTop + frameH * 0.13f
            drawOval(
                color = silhouetteColor,
                topLeft = Offset(headLeft, headTop),
                size = Size(headW, headH),
                style = guideStroke
            )

            // Shoulders arc at bottom of portrait box
            val shoulderPath = Path().apply {
                moveTo(frameLeft + frameW * 0.10f, frameBottom)
                cubicTo(
                    frameLeft + frameW * 0.16f, frameTop + frameH * 0.68f,
                    frameLeft + frameW * 0.84f, frameTop + frameH * 0.68f,
                    frameLeft + frameW * 0.90f, frameBottom
                )
            }
            drawPath(
                path = shoulderPath,
                color = silhouetteColor,
                style = guideStroke
            )
        }
    }
}
