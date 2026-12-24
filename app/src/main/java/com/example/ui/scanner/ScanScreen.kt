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
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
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
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import com.example.domain.BarcodeSmartParser
import com.example.domain.LabelDualScanParser
import com.example.ui.PalletLogUiState
import com.example.ui.theme.MonoCodeStyle
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@Composable
fun ScanScreen(
    uiState: PalletLogUiState,
    onDualLabelScanned: (barcodes: List<String>, formatLabels: List<String>, ocrLines: List<String>) -> Unit,
    onTestBarcode: (String) -> Unit,
    onTestDualLabel: (barcode: String, ocrText: String) -> Unit,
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

    var isProcessingLabel by remember { mutableStateOf(false) }
    var cameraUnavailable by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var showTestDialog by remember { mutableStateOf(false) }
    val captureExecutor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { captureExecutor.shutdown() }
    }

    val galleryPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null && !isProcessingLabel) {
            isProcessingLabel = true
            scope.launch {
                val result = BarcodeScannerConfig.scanLabelFromUri(context, uri)
                isProcessingLabel = false
                result.onSuccess { output ->
                    if (output.barcodes.isEmpty() && output.ocrLines.isEmpty()) {
                        onShowMessage(context.getString(R.string.scanner_no_barcode_in_image), true)
                    } else {
                        onDualLabelScanned(output.barcodes, output.formatLabels, output.ocrLines)
                    }
                }.onFailure {
                    onShowMessage(context.getString(R.string.scanner_image_error), true)
                }
            }
        }
    }

    fun captureAndScanLabel() {
        val capture = imageCaptureRef ?: return
        if (isProcessingLabel) return
        isProcessingLabel = true

        capture.takePicture(
            captureExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val bitmap = try {
                        BarcodeScannerConfig.imageProxyToRotatedBitmap(image)
                    } finally {
                        image.close()
                    }
                    if (bitmap == null) {
                        scope.launch {
                            isProcessingLabel = false
                            onShowMessage(context.getString(R.string.scanner_capture_error), true)
                        }
                        return
                    }
                    scope.launch {
                        val result = try {
                            BarcodeScannerConfig.scanLabelFromBitmap(bitmap)
                        } finally {
                            bitmap.recycle()
                        }
                        isProcessingLabel = false
                        result.onSuccess { output ->
                            if (output.barcodes.isEmpty() && output.ocrLines.isEmpty()) {
                                onShowMessage(context.getString(R.string.scanner_no_barcode_in_image), true)
                            } else {
                                onDualLabelScanned(output.barcodes, output.formatLabels, output.ocrLines)
                            }
                        }.onFailure {
                            onShowMessage(context.getString(R.string.scanner_capture_error), true)
                        }
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    scope.launch {
                        isProcessingLabel = false
                        onShowMessage(context.getString(R.string.scanner_capture_error), true)
                    }
                }
            }
        )
    }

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
                LiveLabelCameraPreview(
                    torchEnabled = uiState.torchEnabled,
                    onImageCaptureReady = { imageCaptureRef = it },
                    onFlashAvailabilityChanged = { hasFlashUnit = it },
                    onCameraError = { cameraUnavailable = true },
                    modifier = Modifier.fillMaxSize()
                )
                LabelFramingOverlay(
                    isProcessing = isProcessingLabel,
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
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                    // Test Barcode / Dual-Label Parser Button
                    IconButton(
                        onClick = { showTestDialog = true },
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

                    // Flashlight / Torch Toggle Button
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

            // Status Chip
            if (hasCameraPermission && !cameraUnavailable) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Surface(
                        color = when {
                            isProcessingLabel -> MaterialTheme.colorScheme.primary.copy(alpha = 0.95f)
                            isPaused -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f)
                            else -> Color(0xFF0F172A).copy(alpha = 0.82f)
                        },
                        contentColor = when {
                            isProcessingLabel -> MaterialTheme.colorScheme.onPrimary
                            isPaused -> MaterialTheme.colorScheme.onSecondaryContainer
                            else -> Color.White
                        },
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = stringResource(
                                when {
                                    isProcessingLabel -> R.string.scanner_scanning_label
                                    isPaused -> R.string.scanner_paused
                                    else -> R.string.scanner_ready
                                }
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
            // Last saved mini-card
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
                                text = buildString {
                                    append("Qty ${lastRecord.qty}")
                                    if (lastRecord.widthX.isNotBlank() || lastRecord.heightX.isNotBlank()) {
                                        append("  |  ${lastRecord.widthX}×${lastRecord.heightX}")
                                    }
                                    if (lastRecord.lot.isNotBlank()) append("  |  LOT ${lastRecord.lot}")
                                    if (lastRecord.names.isNotBlank()) append("  |  ${lastRecord.names}")
                                },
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

            // Quick pills: Beep, Vibrate, Gallery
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
                        galleryPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = !isProcessingLabel,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1.15f)
                        .height(48.dp)
                        .testTag("scanner_pick_image_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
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

            // Primary Action Row: Big "CAPTURE & SCAN" + Manual Entry button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (hasCameraPermission && !cameraUnavailable) {
                    Button(
                        onClick = ::captureAndScanLabel,
                        enabled = !isProcessingLabel && imageCaptureRef != null,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        modifier = Modifier
                            .weight(1.75f)
                            .height(58.dp)
                            .testTag("scanner_capture_button")
                    ) {
                        if (isProcessingLabel) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "SCANNING…",
                                style = MaterialTheme.typography.labelLarge
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.DocumentScanner,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.scanner_capture_and_scan).uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onManualEntry,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp)
                            .testTag("scanner_manual_entry_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.scanner_cd_manual),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "MANUAL",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                } else {
                    Button(
                        onClick = onManualEntry,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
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
        }
    }

    // Test Dual-Label (Barcode + OCR) OR Single Hyphen Barcode Dialog
    if (showTestDialog) {
        var useDualMode by remember { mutableStateOf(true) }
        var barcodeInput by remember { mutableStateOf(LabelDualScanParser.SAMPLE_BARCODE) }
        var ocrInput by remember { mutableStateOf(LabelDualScanParser.SAMPLE_OCR_TEXT) }
        var singleBarcodeInput by remember { mutableStateOf(BarcodeSmartParser.SAMPLE_HYPHEN_BARCODE) }

        AlertDialog(
            onDismissRequest = { showTestDialog = false },
            title = { Text(stringResource(R.string.test_barcode_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = useDualMode,
                            onClick = { useDualMode = true },
                            label = { Text("Label (BC + OCR)") },
                            modifier = Modifier.testTag("test_mode_dual_chip")
                        )
                        FilterChip(
                            selected = !useDualMode,
                            onClick = { useDualMode = false },
                            label = { Text("Single Code") },
                            modifier = Modifier.testTag("test_mode_single_chip")
                        )
                    }

                    if (useDualMode) {
                        OutlinedTextField(
                            value = barcodeInput,
                            onValueChange = { barcodeInput = it },
                            label = { Text("Barcode(s)") },
                            textStyle = MonoCodeStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_dual_barcode_input")
                        )
                        OutlinedTextField(
                            value = ocrInput,
                            onValueChange = { ocrInput = it },
                            label = { Text("OCR Label Text") },
                            textStyle = MonoCodeStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                            minLines = 4,
                            maxLines = 6,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_dual_ocr_input")
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.test_barcode_dialog_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = singleBarcodeInput,
                            onValueChange = { singleBarcodeInput = it },
                            label = { Text(stringResource(R.string.form_reparse_input_label)) },
                            textStyle = MonoCodeStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                            singleLine = false,
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_barcode_input")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTestDialog = false
                        if (useDualMode) {
                            onTestDualLabel(barcodeInput, ocrInput)
                        } else {
                            onTestBarcode(singleBarcodeInput)
                        }
                    },
                    modifier = Modifier.testTag("test_barcode_parse_button")
                ) {
                    Text(stringResource(R.string.test_barcode_parse_btn))
                }
            },
            dismissButton = {
                TextButton(onClick = { showTestDialog = false }) {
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
private fun LiveLabelCameraPreview(
    torchEnabled: Boolean,
    onImageCaptureReady: (ImageCapture) -> Unit,
    onFlashAvailabilityChanged: (Boolean) -> Unit,
    onCameraError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    LaunchedEffect(torchEnabled, boundCamera) {
        runCatching {
            val cam = boundCamera
            if (cam != null && cam.cameraInfo.hasFlashUnit()) {
                cam.cameraControl.enableTorch(torchEnabled)
            }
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
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()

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
                        imageCapture
                    )
                    boundCamera = camera
                    onImageCaptureReady(imageCapture)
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
private fun LabelFramingOverlay(
    isProcessing: Boolean,
    isPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val confirmColor = MaterialTheme.colorScheme.secondary
    val frameColor = when {
        isPaused -> confirmColor
        else -> primaryColor
    }

    val transition = rememberInfiniteTransition(label = "label_scan")
    val sweepProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sweep_y"
    )

    Canvas(
        modifier = modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    ) {
        // Generous rectangular guide sized to hold an entire printed label + corner barcodes
        val boxWidth = size.width * 0.88f
        val boxHeight = (boxWidth * 0.72f).coerceAtMost(size.height * 0.44f)
        val left = (size.width - boxWidth) / 2f
        val top = (size.height - boxHeight) * 0.38f
        val right = left + boxWidth
        val bottom = top + boxHeight
        val cornerLen = 32.dp.toPx()
        val strokeWidth = 4.dp.toPx()
        val radius = 16.dp.toPx()

        // Dim outside area
        drawRect(color = Color.Black.copy(alpha = 0.50f))

        // Clear full label frame cutout
        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = Size(boxWidth, boxHeight),
            cornerRadius = CornerRadius(radius, radius),
            blendMode = BlendMode.Clear
        )

        // Subtle crisp outline guide
        drawRoundRect(
            color = Color.White.copy(alpha = 0.35f),
            topLeft = Offset(left, top),
            size = Size(boxWidth, boxHeight),
            cornerRadius = CornerRadius(radius, radius),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx())
        )

        // Bold amber corner brackets
        drawLine(frameColor, Offset(left, top + cornerLen), Offset(left, top), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(left, top), Offset(left + cornerLen, top), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(right - cornerLen, top), Offset(right, top), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(right, top), Offset(right, top + cornerLen), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(left, bottom - cornerLen), Offset(left, bottom), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(left, bottom), Offset(left + cornerLen, bottom), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(right - cornerLen, bottom), Offset(right, bottom), strokeWidth, StrokeCap.Round)
        drawLine(frameColor, Offset(right, bottom - cornerLen), Offset(right, bottom), strokeWidth, StrokeCap.Round)

        // Show scanning sweep beam while processing OCR + Barcode
        if (isProcessing) {
            val y = top + 16.dp.toPx() + (boxHeight - 32.dp.toPx()) * sweepProgress
            drawLine(
                color = frameColor.copy(alpha = 0.35f),
                start = Offset(left + 12.dp.toPx(), y),
                end = Offset(right - 12.dp.toPx(), y),
                strokeWidth = 9.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = frameColor,
                start = Offset(left + 12.dp.toPx(), y),
                end = Offset(right - 12.dp.toPx(), y),
                strokeWidth = 2.5.dp.toPx(),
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
        Spacer(modifier = Modifier.height(110.dp))
    }
}
