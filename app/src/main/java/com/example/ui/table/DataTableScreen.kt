package com.example.ui.table

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ExcelColumn
import com.example.data.ScanRecordEntity
import com.example.ui.PalletLogUiState
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.PureWhite
import com.example.ui.theme.Slate800

private fun columnWidthDp(col: ExcelColumn): Dp = when (col) {
    ExcelColumn.CODE -> 118.dp
    ExcelColumn.HEIGHTX -> 88.dp
    ExcelColumn.ITEM -> 158.dp
    ExcelColumn.WIDTHX -> 88.dp
    ExcelColumn.IPO -> 78.dp
    ExcelColumn.LOT -> 74.dp
    ExcelColumn.BLOCKNAME -> 110.dp
    ExcelColumn.AREA -> 78.dp
    ExcelColumn.NAMES -> 144.dp
    ExcelColumn.TYPE -> 78.dp
    ExcelColumn.QTY -> 68.dp
    ExcelColumn.PALLET_NO -> 108.dp
}

@Composable
fun DataTableScreen(
    uiState: PalletLogUiState,
    onSearchChange: (String) -> Unit,
    onEditRecord: (ScanRecordEntity) -> Unit,
    onDeleteRecord: (ScanRecordEntity) -> Unit,
    onAddManual: () -> Unit,
    onGoScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    val horizontalScrollState = rememberScrollState()

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Header & KPI Strip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.table_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "12 COLS",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // KPI Cards Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatKpiCard(
                        label = stringResource(R.string.table_stat_rows),
                        value = uiState.stats.totalRows.toString(),
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    StatKpiCard(
                        label = stringResource(R.string.table_stat_qty),
                        value = uiState.stats.formattedQty(),
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    StatKpiCard(
                        label = stringResource(R.string.table_stat_pallets),
                        value = uiState.stats.uniquePallets.toString(),
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Search bar (only when data exists or user typed a query)
                if (uiState.records.isNotEmpty() || uiState.searchQuery.isNotEmpty()) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.table_search_placeholder),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchChange("") },
                                    modifier = Modifier.testTag("table_clear_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.table_clear_search)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("table_search_input")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when {
                uiState.records.isEmpty() -> {
                    EmptyTableState(
                        title = stringResource(R.string.table_empty_title),
                        body = stringResource(R.string.table_empty_body),
                        showScanButton = true,
                        onScanClick = onGoScan,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    )
                }

                uiState.filteredRecords.isEmpty() -> {
                    EmptyTableState(
                        title = stringResource(R.string.table_empty_filter_title),
                        body = stringResource(R.string.table_empty_filter_body),
                        showScanButton = false,
                        onScanClick = {},
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    )
                }

                else -> {
                    // Horizontally synchronized sticky header + vertically scrollable rows
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(horizontalScrollState)
                    ) {
                        // Bold dark-slate header row matching Excel Row 1
                        Row(
                            modifier = Modifier
                                .background(Slate800)
                                .height(46.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HeaderCell(text = "#", width = 46.dp, textAlign = TextAlign.Center)
                            ExcelColumn.entries.forEach { col ->
                                HeaderCell(
                                    text = col.header,
                                    width = columnWidthDp(col),
                                    textAlign = if (col.isNumericHint) TextAlign.End else TextAlign.Start
                                )
                            }
                            HeaderCell(
                                text = "EDIT / DEL",
                                width = 104.dp,
                                textAlign = TextAlign.Center
                            )
                        }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            itemsIndexed(
                                items = uiState.filteredRecords,
                                key = { _, rec -> rec.id }
                            ) { idx, record ->
                                val rowBg = if (idx % 2 == 0) {
                                    MaterialTheme.colorScheme.surface
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                }
                                Row(
                                    modifier = Modifier
                                        .background(rowBg)
                                        .clickable { onEditRecord(record) }
                                        .height(52.dp)
                                        .testTag("table_row_${record.id}"),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    DataCell(
                                        text = (idx + 1).toString(),
                                        width = 46.dp,
                                        isMono = true,
                                        textAlign = TextAlign.Center,
                                        isMuted = true
                                    )
                                    ExcelColumn.entries.forEach { col ->
                                        DataCell(
                                            text = record.valueFor(col),
                                            width = columnWidthDp(col),
                                            isMono = col == ExcelColumn.CODE || col.isNumericHint,
                                            isBold = col == ExcelColumn.CODE || col == ExcelColumn.QTY,
                                            textAlign = if (col.isNumericHint) TextAlign.End else TextAlign.Start
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.width(104.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(
                                            onClick = { onEditRecord(record) },
                                            modifier = Modifier.testTag("row_edit_${record.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = stringResource(R.string.table_action_edit),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteRecord(record) },
                                            modifier = Modifier.testTag("row_delete_${record.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Delete,
                                                contentDescription = stringResource(R.string.table_action_delete),
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(19.dp)
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating Action Button to add manual row quickly
        FloatingActionButton(
            onClick = onAddManual,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("table_fab_add")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.table_cd_add)
            )
        }
    }
}

@Composable
private fun StatKpiCard(
    label: String,
    value: String,
    accentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HeaderCell(
    text: String,
    width: Dp,
    textAlign: TextAlign
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        color = PureWhite,
        textAlign = textAlign,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 10.dp)
    )
}

@Composable
private fun DataCell(
    text: String,
    width: Dp,
    isMono: Boolean = false,
    isBold: Boolean = false,
    isMuted: Boolean = false,
    textAlign: TextAlign = TextAlign.Start
) {
    val baseStyle = if (isMono) MonoCodeStyle else MaterialTheme.typography.bodyMedium
    Text(
        text = text.ifEmpty { "—" },
        style = if (isBold) baseStyle.copy(fontWeight = FontWeight.Bold) else baseStyle,
        color = when {
            text.isEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            isMuted -> MaterialTheme.colorScheme.onSurfaceVariant
            else -> MaterialTheme.colorScheme.onSurface
        },
        textAlign = textAlign,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 10.dp)
    )
}

@Composable
private fun EmptyTableState(
    title: String,
    body: String,
    showScanButton: Boolean,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.size(84.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.TableChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (showScanButton) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onScanClick,
                modifier = Modifier
                    .height(50.dp)
                    .testTag("empty_table_scan_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCodeScanner,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.table_go_scan),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
