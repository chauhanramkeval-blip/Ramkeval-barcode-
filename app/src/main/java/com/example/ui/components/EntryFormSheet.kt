package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ExcelColumn
import com.example.data.ScanDraft
import com.example.data.StickyFieldState
import com.example.domain.BarcodeSmartParser
import com.example.ui.DualScanPreviewUi
import com.example.ui.theme.MonoCodeStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntryFormSheet(
    draft: ScanDraft,
    formatLabel: String?,
    dualScanPreview: DualScanPreviewUi? = null,
    sticky: StickyFieldState,
    onFieldChange: (ExcelColumn, String) -> Unit,
    onToggleLock: (ExcelColumn, String) -> Unit,
    onReparse: (String) -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = draft.editingId != null
    var showReparseEditor by remember { mutableStateOf(false) }
    var rawInputText by remember(draft.rawScanText) {
        mutableStateOf(draft.rawScanText ?: "")
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .size(width = 44.dp, height = 4.dp)
                    .background(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(2.dp)
                    )
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isEditing -> stringResource(R.string.form_title_edit, draft.editingRowNumber ?: 1)
                            draft.rawScanText != null -> stringResource(R.string.form_title_new)
                            else -> stringResource(R.string.form_title_manual)
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.form_pin_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                TextButton(
                    onClick = { showReparseEditor = !showReparseEditor },
                    modifier = Modifier.testTag("form_toggle_reparse_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.form_reparse_btn),
                        style = MaterialTheme.typography.labelMedium
                    )
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("form_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.form_cd_close)
                    )
                }
            }

            // Smart parse / Detected Barcode + OCR Text preview card
            AnimatedVisibility(visible = draft.rawScanText != null && !showReparseEditor) {
                Surface(
                    onClick = { showReparseEditor = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .testTag("form_detected_preview_card"),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            if (!formatLabel.isNullOrBlank()) {
                                Surface(
                                    color = MaterialTheme.colorScheme.secondary,
                                    contentColor = MaterialTheme.colorScheme.onSecondary,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = formatLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (dualScanPreview != null) {
                                    stringResource(R.string.form_dual_scan_heading)
                                } else {
                                    draft.parseSummary.orEmpty()
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (dualScanPreview != null) {
                            if (dualScanPreview.uniqueBarcodes.isNotEmpty()) {
                                val dupLabel = if (dualScanPreview.rawBarcodeCount > dualScanPreview.uniqueBarcodes.size) {
                                    " (${dualScanPreview.rawBarcodeCount}x deduped)"
                                } else ""
                                Text(
                                    text = "BC: ${dualScanPreview.uniqueBarcodes.joinToString(", ")}$dupLabel",
                                    style = MonoCodeStyle.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (dualScanPreview.usedOcrLines.isNotEmpty()) {
                                Text(
                                    text = "OCR: ${dualScanPreview.usedOcrLines.joinToString("  •  ")}",
                                    style = MonoCodeStyle,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (dualScanPreview.ignoredOcrLines.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.form_dual_ignored_prefix,
                                        dualScanPreview.ignoredOcrLines.take(3).joinToString(", ")
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else if (!draft.rawScanText.isNullOrBlank()) {
                            Text(
                                text = draft.rawScanText,
                                style = MonoCodeStyle,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Expandable Re-parse / Test Barcode box
            AnimatedVisibility(visible = showReparseEditor) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = rawInputText,
                            onValueChange = { rawInputText = it },
                            label = { Text(stringResource(R.string.form_reparse_input_label)) },
                            placeholder = {
                                Text(
                                    text = BarcodeSmartParser.SAMPLE_HYPHEN_BARCODE,
                                    style = MonoCodeStyle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            textStyle = MonoCodeStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                            singleLine = false,
                            maxLines = 3,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("form_reparse_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    rawInputText = BarcodeSmartParser.SAMPLE_HYPHEN_BARCODE
                                },
                                modifier = Modifier.testTag("form_reparse_sample_button")
                            ) {
                                Text(stringResource(R.string.test_barcode_load_sample))
                            }
                            Button(
                                onClick = {
                                    onReparse(rawInputText)
                                    showReparseEditor = false
                                },
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("form_reparse_apply_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.form_reparse_btn))
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(top = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            // Scrollable 12-field form matching exact Excel column order
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExcelColumn.entries.forEachIndexed { idx, column ->
                    val value = draft.valueFor(column)
                    val isLocked = sticky.isLocked(column)

                    if (column == ExcelColumn.QTY) {
                        QuantityFieldRow(
                            columnNumber = idx + 1,
                            value = value,
                            onValueChange = { onFieldChange(column, it) }
                        )
                    } else {
                        ExcelFormFieldRow(
                            column = column,
                            columnNumber = idx + 1,
                            value = value,
                            isLocked = isLocked,
                            isLast = idx == ExcelColumn.entries.lastIndex,
                            onValueChange = { onFieldChange(column, it) },
                            onToggleLock = { onToggleLock(column, value) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // One-handed sticky action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isEditing && onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("form_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.form_delete),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("form_cancel_button")
                    ) {
                        Text(
                            text = stringResource(R.string.form_cancel),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                Button(
                    onClick = onSave,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("form_save_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (isEditing) R.string.form_update_row else R.string.form_save_row
                        ).uppercase(),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun ExcelFormFieldRow(
    column: ExcelColumn,
    columnNumber: Int,
    value: String,
    isLocked: Boolean,
    isLast: Boolean,
    onValueChange: (String) -> Unit,
    onToggleLock: () -> Unit
) {
    val keyboardType = when {
        column.isNumericHint -> KeyboardType.Decimal
        else -> KeyboardType.Text
    }
    val capitalization = if (column.isNumericHint || column == ExcelColumn.CODE) {
        KeyboardCapitalization.None
    } else {
        KeyboardCapitalization.Characters
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "$columnNumber. ${column.header}",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold
                        )
                    )
                    if (isLocked) {
                        Text(
                            text = "PINNED",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            },
            placeholder = {
                Text(
                    text = "e.g. ${column.example}",
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                )
            },
            singleLine = true,
            textStyle = if (column == ExcelColumn.CODE || column.isNumericHint) {
                MonoCodeStyle.copy(color = MaterialTheme.colorScheme.onSurface)
            } else {
                MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                capitalization = capitalization,
                imeAction = if (isLast) ImeAction.Done else ImeAction.Next
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = if (isLocked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                unfocusedBorderColor = if (isLocked) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                focusedContainerColor = if (isLocked) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                unfocusedContainerColor = if (isLocked) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.18f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                }
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .weight(1f)
                .testTag("field_input_${column.name.lowercase()}")
        )

        if (column.isStickyCapable) {
            IconButton(
                onClick = onToggleLock,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = if (isLocked) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (isLocked) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("pin_toggle_${column.name.lowercase()}")
            ) {
                Icon(
                    imageVector = if (isLocked) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (isLocked) {
                        stringResource(R.string.form_cd_pin_on, column.header)
                    } else {
                        stringResource(R.string.form_cd_pin_off, column.header)
                    },
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun QuantityFieldRow(
    columnNumber: Int,
    value: String,
    onValueChange: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = {
                Text(
                    text = "$columnNumber. ${ExcelColumn.QTY.header}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                )
            },
            placeholder = {
                Text(
                    text = "1",
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                )
            },
            singleLine = true,
            textStyle = MonoCodeStyle.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            ),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
                imeAction = ImeAction.Next
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .weight(1f)
                .testTag("field_input_qty")
        )

        IconButton(
            onClick = {
                val current = value.toDoubleOrNull() ?: 1.0
                val next = (current - 1.0).coerceAtLeast(1.0)
                onValueChange(if (next % 1.0 == 0.0) next.toLong().toString() else next.toString())
            },
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            modifier = Modifier
                .size(48.dp)
                .testTag("qty_decrement_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Remove,
                contentDescription = "Decrease quantity"
            )
        }

        IconButton(
            onClick = {
                val current = value.toDoubleOrNull() ?: 1.0
                val next = current + 1.0
                onValueChange(if (next % 1.0 == 0.0) next.toLong().toString() else next.toString())
            },
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            modifier = Modifier
                .size(48.dp)
                .testTag("qty_increment_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = "Increase quantity"
            )
        }
    }
}
