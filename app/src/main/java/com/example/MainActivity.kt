package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.export.ExcelExportHelper
import com.example.ui.AppTab
import com.example.ui.PalletLogUiState
import com.example.ui.PalletLogViewModel
import com.example.ui.UiEvent
import com.example.ui.components.EntryFormSheet
import com.example.ui.export.ExportSettingsScreen
import com.example.ui.scanner.ScanScreen
import com.example.ui.table.DataTableScreen
import com.example.ui.theme.PalletLogTheme

class MainActivity : ComponentActivity() {

    private val viewModel: PalletLogViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            PalletLogTheme(themeMode = uiState.settings.themeMode) {
                PalletLogApp(
                    uiState = uiState,
                    viewModel = viewModel
                )
            }
        }
    }
}

private data class NavDestination(
    val tab: AppTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val Destinations = listOf(
    NavDestination(
        tab = AppTab.SCAN,
        labelRes = R.string.nav_scan,
        selectedIcon = Icons.Rounded.QrCodeScanner,
        unselectedIcon = Icons.Outlined.QrCodeScanner,
        testTag = "nav_tab_scan"
    ),
    NavDestination(
        tab = AppTab.TABLE,
        labelRes = R.string.nav_table,
        selectedIcon = Icons.Rounded.TableChart,
        unselectedIcon = Icons.Outlined.TableChart,
        testTag = "nav_tab_table"
    ),
    NavDestination(
        tab = AppTab.EXPORT,
        labelRes = R.string.nav_export,
        selectedIcon = Icons.Rounded.FileDownload,
        unselectedIcon = Icons.Outlined.FileDownload,
        testTag = "nav_tab_export"
    )
)

@Composable
private fun PalletLogApp(
    uiState: PalletLogUiState,
    viewModel: PalletLogViewModel
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var snackbarIsError by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> {
                    snackbarIsError = event.isError
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Short
                    )
                }
                is UiEvent.ShareExcel -> {
                    runCatching {
                        ExcelExportHelper.launchShareSheet(context, event.uri, event.fileName)
                    }.onFailure {
                        snackbarIsError = true
                        snackbarHostState.showSnackbar(
                            message = "Saved file, but no share app was found.",
                            duration = SnackbarDuration.Short
                        )
                    }
                }
            }
        }
    }

    // Back from secondary tabs returns to Scan screen
    BackHandler(enabled = uiState.currentTab != AppTab.SCAN && uiState.activeDraft == null) {
        viewModel.selectTab(AppTab.SCAN)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = if (snackbarIsError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.inverseSurface
                        },
                        contentColor = if (snackbarIsError) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.inverseOnSurface
                        }
                    )
                }
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        Destinations.forEach { dest ->
                            val selected = uiState.currentTab == dest.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    NavTabIcon(
                                        dest = dest,
                                        selected = selected,
                                        rowCount = uiState.stats.totalRows
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        Destinations.forEach { dest ->
                            val selected = uiState.currentTab == dest.tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = {
                                    NavTabIcon(
                                        dest = dest,
                                        selected = selected,
                                        rowCount = uiState.stats.totalRows
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (uiState.currentTab) {
                        AppTab.SCAN -> ScanScreen(
                            uiState = uiState,
                            onDualLabelScanned = { barcodes, formats, ocrLines ->
                                viewModel.onDualLabelScanned(barcodes, formats, ocrLines)
                            },
                            onTestBarcode = viewModel::testParseBarcode,
                            onTestDualLabel = viewModel::testDualLabel,
                            onTorchToggle = viewModel::setTorchEnabled,
                            onBeepToggle = viewModel::toggleBeep,
                            onVibrateToggle = viewModel::toggleVibrate,
                            onManualEntry = viewModel::openManualEntry,
                            onEditRecord = viewModel::openEditRecord,
                            onOpenTable = { viewModel.selectTab(AppTab.TABLE) },
                            onShowMessage = viewModel::showMessage
                        )

                        AppTab.TABLE -> DataTableScreen(
                            uiState = uiState,
                            onSearchChange = viewModel::setSearchQuery,
                            onEditRecord = viewModel::openEditRecord,
                            onDeleteRecord = viewModel::requestDeleteRecord,
                            onAddManual = viewModel::openManualEntry,
                            onGoScan = { viewModel.selectTab(AppTab.SCAN) }
                        )

                        AppTab.EXPORT -> ExportSettingsScreen(
                            uiState = uiState,
                            onFileNamePrefixChange = viewModel::setFileNamePrefix,
                            onExportNew = { viewModel.exportToExcel(autoShare = true) },
                            onShareLast = viewModel::shareLastExport,
                            onAppendToUri = { viewModel.appendToExistingExcel(it, autoShare = true) },
                            onImportFromUri = viewModel::importFromExcel,
                            onToggleStickyLock = { col -> viewModel.toggleFieldLock(col) },
                            onUpdateStickyValue = viewModel::updateStickyDefault,
                            onToggleBeep = viewModel::toggleBeep,
                            onToggleVibrate = viewModel::toggleVibrate,
                            onThemeModeChange = viewModel::setThemeMode,
                            onClearAllClick = viewModel::openClearAllDialog
                        )
                    }
                }
            }
        }
    }

    // 12-Field Entry & Edit Modal Sheet
    val activeDraft = uiState.activeDraft
    if (activeDraft != null) {
        EntryFormSheet(
            draft = activeDraft,
            formatLabel = uiState.lastDetectedFormat,
            dualScanPreview = uiState.dualScanPreview,
            sticky = uiState.settings.sticky,
            onFieldChange = viewModel::updateDraftField,
            onToggleLock = viewModel::toggleFieldLock,
            onReparse = viewModel::reparseActiveDraft,
            onSave = viewModel::saveActiveDraft,
            onDelete = if (activeDraft.editingId != null) {
                {
                    uiState.records.find { it.id == activeDraft.editingId }
                        ?.let(viewModel::requestDeleteRecord)
                }
            } else null,
            onDismiss = viewModel::dismissDraft
        )
    }

    // Single Row Delete Confirmation Dialog
    val deleteTarget = uiState.pendingDeleteRecord
    if (deleteTarget != null) {
        AlertDialog(
            onDismissRequest = viewModel::cancelDeleteRecord,
            title = { Text(stringResource(R.string.table_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.table_delete_body,
                        deleteTarget.code.ifBlank { "—" },
                        deleteTarget.item.ifBlank { "—" }
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::confirmDeleteRecord,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_row_button")
                ) {
                    Text(stringResource(R.string.form_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelDeleteRecord) {
                    Text(stringResource(R.string.form_cancel))
                }
            }
        )
    }

    // Clear All Batch Confirmation Dialog
    if (uiState.showClearAllDialog) {
        var keepPins by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = viewModel::dismissClearAllDialog,
            title = { Text(stringResource(R.string.export_clear_dialog_title)) },
            text = {
                androidx.compose.foundation.layout.Column {
                    Text(
                        stringResource(
                            R.string.export_clear_dialog_body,
                            uiState.stats.totalRows,
                            uiState.stats.formattedQty()
                        )
                    )
                    if (uiState.settings.sticky.lockedFields.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 12.dp)
                        ) {
                            Checkbox(
                                checked = keepPins,
                                onCheckedChange = { keepPins = it },
                                modifier = Modifier.testTag("clear_keep_pins_checkbox")
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.export_clear_keep_pins),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.confirmClearAll(keepPins) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_clear_all_button")
                ) {
                    Text(stringResource(R.string.export_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissClearAllDialog) {
                    Text(stringResource(R.string.form_cancel))
                }
            }
        )
    }
}

@Composable
private fun NavTabIcon(
    dest: NavDestination,
    selected: Boolean,
    rowCount: Int
) {
    val iconVector = if (selected) dest.selectedIcon else dest.unselectedIcon
    val label = stringResource(dest.labelRes)
    if (dest.tab == AppTab.TABLE && rowCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text(if (rowCount > 99) "99+" else rowCount.toString())
                }
            }
        ) {
            Icon(imageVector = iconVector, contentDescription = label)
        }
    } else {
        Icon(imageVector = iconVector, contentDescription = label)
    }
}
