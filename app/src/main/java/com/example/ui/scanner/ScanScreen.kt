package com.example.ui.scanner

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.ExcelColumn
import com.example.data.ScanRecordEntity
import com.example.ui.PalletLogUiState
import com.example.ui.theme.MonoCodeStyle
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@Composable
fun ScanScreen(
    uiState: PalletLogUiState,
    onBarcodeScanned: (rawValue: String, formatLabel: String) -> Unit,
    onTestBarcode: (String) -> Unit,
    onTorchToggle: (Boolean) -> Unit,
    onBeepToggle: () -> Unit,
    onVibrateToggle: () -> Unit,
    onManualEntry: () -> Unit,
    onEditRecord: (ScanRecordEntity) -> Unit,
    onOpenTable: () -> Unit,
    onShowMessage: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequestedOnce by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        permissionRequestedOnce = true
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val result = BarcodeScannerConfig.scanFromUri(context, uri)
                result.onSuccess { match ->
                    if (match != null) {
                        onBarcodeScanned(match.first, match.second)
                    } else {
                        onShowMessage(context.getString(R.string.scanner_no_barcode_in_image), true)
                    }
                }.onFailure {
                    onShowMessage(context.getString(R.string.scanner_image_error), true)
                }
            }
        }
    }

    var cameraUnavailable by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var showTestBarcodeDialog by remember { mutableStateOf(false) }
    val isPaused = uiState.activeDraft != null
    val lastRecord = uiState.records.lastOrNull()
    val pinnedEntries = ExcelColumn.stickyColumns.filter { uiState.settings.sticky.isLocked(it) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF090E1A))
    ) {
        when {
            hasCameraPermission && !cameraUnavailable -> {
                LiveCameraScannerPreview(
                    isPaused = isPaused,
                    torchEnabled = uiState.torchEnabled,
                    onBarcodeScanned = onBarcodeScanned,
                    onFlashAvailabilityChanged = { hasFlashUnit = it },
                    onCameraError = { cameraUnavailable = true },
                    modifier = Modifier.fillMaxSize()
                )
                ScannerReticleOverlay(
                    isPaused = isPaused,
                    modifier = Modifier.fillMaxSize()
                )
            }

            else -> {
                CameraFallbackPanel(
                    hasPermission = hasCameraPermission,
                    cameraUnavailable = cameraUnavailable,
                    permissionRequestedOnce = permissionRequestedOnce,
                    onRequestPermission = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                    onOpenSettings = {
                        val intent = Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)
                        )
                        context.startActivity(intent)
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                )
            }
        }

        // Top HUD Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier
                            .clickable(onClick = onOpenTable)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.scanner_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = CircleShape
                        ) {
                            Text(
                                text = "${uiState.stats.totalRows}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Test Barcode Parser Button (always >= 48dp touch target)
                    IconButton(
                        onClick = { showTestBarcodeDialog = true },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("scanner_test_barcode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = stringResource(R.string.scanner_cd_test_barcode)
                        )
                    }

                    // Torch Toggle Button (always >= 48dp touch target)
                    if (hasCameraPermission && !cameraUnavailable) {
                        IconButton(
                            onClick = { onTorchToggle(!uiState.torchEnabled) },
                            enabled = hasFlashUnit,
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (uiState.torchEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                                },
                                contentColor = if (uiState.torchEnabled) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            ),
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("scanner_torch_button")
                        ) {
                            Icon(
                                imageVector = if (uiState.torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                contentDescription = stringResource(R.string.scanner_cd_torch)
                            )
                        }
                    }
                }
            }

            // Status chip centered
            if (hasCameraPermission && !cameraUnavailable) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Surface(
                        color = if (isPaused) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f)
                        } else {
                            Color(0xFF0F172A).copy(alpha = 0.80f)
                        },
                        contentColor = if (isPaused) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            Color.White
                        },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = stringResource(
                                if (isPaused) R.string.scanner_paused else R.string.scanner_ready
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Sticky locked fields ribbon
            if (pinnedEntries.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    pinnedEntries.forEach { col ->
                        val pinnedVal = uiState.settings.sticky.valueFor(col).ifBlank { "—" }
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PushPin,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "${col.header}: $pinnedVal",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom One-Handed Industrial Control Dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Last saved row quick-review card
            if (lastRecord != null) {
                Surface(
                    onClick = { onEditRecord(lastRecord) },
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scanner_last_saved_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${stringResource(R.string.scanner_last_saved)} · #${uiState.stats.totalRows}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = buildString {
                                    append(lastRecord.code.ifBlank { "(No CODE)" })
                                    if (lastRecord.item.isNotBlank()) append("  •  ${lastRecord.item}")
                                },
                                style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Qty ${lastRecord.qty}" +
                                    (if (lastRecord.lot.isNotBlank()) "  |  LOT ${lastRecord.lot}" else "") +
                                    (if (lastRecord.palletNo.isNotBlank()) "  |  PLT ${lastRecord.palletNo}" else ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = stringResource(R.string.table_action_edit),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Quick toggle pills: Beep, Vibrate, Scan Image
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickFeedbackPill(
                    label = stringResource(R.string.scanner_beep_label),
                    active = uiState.settings.beepEnabled,
                    activeIcon = Icons.Rounded.NotificationsActive,
                    inactiveIcon = Icons.Outlined.NotificationsOff,
                    contentDescription = stringResource(R.string.scanner_cd_beep),
                    onClick = onBeepToggle,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("scanner_beep_toggle")
                )
                QuickFeedbackPill(
                    label = stringResource(R.string.scanner_vibrate_label),
                    active = uiState.settings.vibrateEnabled,
                    activeIcon = Icons.Rounded.Vibration,
                    inactiveIcon = Icons.Outlined.Vibration,
                    contentDescription = stringResource(R.string.scanner_cd_vibrate),
                    onClick = onVibrateToggle,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("scanner_vibrate_toggle")
                )
                Surface(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(48.dp)
                        .testTag("scanner_pick_image_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ImageSearch,
                            contentDescription = stringResource(R.string.scanner_cd_scan_image),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.scanner_scan_image),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Large primary Manual Entry button for rapid warehouse entry
            Button(
                onClick = onManualEntry,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(vertical = 15.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .testTag("scanner_manual_entry_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.scanner_cd_manual),
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.scanner_manual_entry).uppercase(),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }

    if (showTestBarcodeDialog) {
        var testInput by remember {
            mutableStateOf(com.example.domain.BarcodeSmartParser.SAMPLE_HYPHEN_BARCODE)
        }
        AlertDialog(
            onDismissRequest = { showTestBarcodeDialog = false },
            title = { Text(stringResource(R.string.test_barcode_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.test_barcode_dialog_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = testInput,
                        onValueChange = { testInput = it },
                        label = { Text(stringResource(R.string.form_reparse_input_label)) },
                        textStyle = MonoCodeStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_barcode_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTestBarcodeDialog = false
                        onTestBarcode(testInput)
                    },
                    modifier = Modifier.testTag("test_barcode_parse_button")
                ) {
                    Text(stringResource(R.string.test_barcode_parse_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { showTestBarcodeDialog = false }) {
                    Text(stringResource(R.string.form_cancel))
                }
            }
        )
    }
}

@Composable
private fun QuickFeedbackPill(
    label: String,
    active: Boolean,
    activeIcon: androidx.compose.ui.graphics.vector.ImageVector,
    inactiveIcon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (active) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
        },
        contentColor = if (active) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.height(48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (active) activeIcon else inactiveIcon,
                contentDescription = contentDescription,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LiveCameraScannerPreview(
    isPaused: Boolean,
    torchEnabled: Boolean,
    onBarcodeScanned: (String, String) -> Unit,
    onFlashAvailabilityChanged: (Boolean) -> Unit,
    onCameraError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentPaused by rememberUpdatedState(isPaused)
    val currentCallback by rememberUpdatedState(onBarcodeScanned)
    val executor = remember { Executors.newSingleThreadExecutor() }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    val analyzer = remember {
        BarcodeImageAnalyzer(
            isPaused = { currentPaused },
            onBarcodeDetected = { raw, format ->
                currentCallback(raw, format)
            }
        )
    }

    LaunchedEffect(torchEnabled, boundCamera) {
        runCatching {
            val cam = boundCamera
            if (cam != null && cam.cameraInfo.hasFlashUnit()) {
                cam.cameraControl.enableTorch(torchEnabled)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { analyzer.close() }
            executor.shutdown()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                runCatching {
                    val cameraProvider = cameraProviderFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .also { it.setAnalyzer(executor, analyzer) }

                    val selector = if (cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    } else {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    }

                    cameraProvider.unbindAll()
                    val camera = cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        imageAnalysis
                    )
                    boundCamera = camera
                    onFlashAvailabilityChanged(camera.cameraInfo.hasFlashUnit())
                }.onFailure {
                    onCameraError()
                }
            }, ContextCompat.getMainExecutor(context))
            previewView
        }
    )
}

@Composable
private fun ScannerReticleOverlay(
    isPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val confirmColor = MaterialTheme.colorScheme.secondary
    val frameColor = if (isPaused) confirmColor else primaryColor

    val transition = rememberInfiniteTransition(label = "scan_line")
    val lineProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "laser_y"
    )

    Canvas(
        modifier = modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    ) {
        val boxWidth = size.width * 0.78f
        val boxHeight = (boxWidth * 0.62f).coerceAtMost(size.height * 0.36f)
        val left = (size.width - boxWidth) / 2f
        val top = (size.height - boxHeight) * 0.40f
        val cornerLen = 30.dp.toPx()
        val strokeWidth = 4.dp.toPx()
        val radius = 16.dp.toPx()

        // Dim outer area
        drawRect(color = Color.Black.copy(alpha = 0.48f))

        // Cut out clear viewfinder window
        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = Size(boxWidth, boxHeight),
            cornerRadius = CornerRadius(radius, radius),
            blendMode = BlendMode.Clear
        )

        // Draw crisp industrial corner brackets
        val right = left + boxWidth
        val bottom = top + boxHeight

        // Top-left
        drawLine(frameColor, Offset(left, top + cornerLen), Offset(left, top), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(left, top), Offset(left + cornerLen, top), strokeWidth, StrokeCap.Round)
        // Top-right
        drawLine(frameColor, Offset(right - cornerLen, top), Offset(right, top), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(right, top), Offset(right, top + cornerLen), strokeWidth, StrokeCap.Round)
        // Bottom-left
        drawLine(frameColor, Offset(left, bottom - cornerLen), Offset(left, bottom), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeWidth, StrokeCap.Round)
        // Bottom-right
        drawLine(frameColor, Offset(right - cornerLen, bottom), Offset(right, bottom), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(right, bottom - cornerLen), Offset(right, bottom), strokeWidth, StrokeCap.Round)

        // Animated laser line when actively scanning
        if (!isPaused) {
            val y = top + 16.dp.toPx() + (boxHeight - 32.dp.toPx()) * lineProgress
            drawLine(
                color = frameColor.copy(alpha = 0.32f),
                start = Offset(left + 14.dp.toPx(), y),
                end = Offset(right - 14.dp.toPx(), y),
                strokeWidth = 7.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = frameColor,
                start = Offset(left + 14.dp.toPx(), y),
                end = Offset(right - 14.dp.toPx(), y),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun CameraFallbackPanel(
    hasPermission: Boolean,
    cameraUnavailable: Boolean,
    permissionRequestedOnce: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f),
            shape = CircleShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier.size(88.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = if (cameraUnavailable) {
                "Camera Unavailable"
            } else {
                stringResource(R.string.scanner_camera_permission_title)
            },
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (cameraUnavailable) {
                stringResource(R.string.scanner_no_camera_found)
            } else {
                stringResource(R.string.scanner_camera_permission_body)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFCBD5E1),
            textAlign = TextAlign.Center
        )
        if (!hasPermission && !cameraUnavailable) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onRequestPermission,
                modifier = Modifier
                    .height(50.dp)
                    .testTag("scanner_grant_camera_button")
            ) {
                Text(
                    text = stringResource(R.string.scanner_grant_camera),
                    style = MaterialTheme.typography.labelLarge
                )
            }
            if (permissionRequestedOnce) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    border = BorderStroke(1.dp, Color(0xFF64748B))
                ) {
                    Text(stringResource(R.string.scanner_open_settings))
                }
            }
        }
        Spacer(modifier = Modifier.height(100.dp))
    }
}
