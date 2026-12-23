package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppSettings
import com.example.data.ExcelColumn
import com.example.data.PalletLogDatabase
import com.example.data.PreferencesRepository
import com.example.data.ScanDraft
import com.example.data.ScanRecordEntity
import com.example.data.ScanRepository
import com.example.data.ThemeMode
import com.example.domain.BarcodeSmartParser
import com.example.export.ExcelExportHelper
import com.example.export.ExportResult
import com.example.hardware.ScanFeedbackManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab {
    SCAN, TABLE, EXPORT
}

data class TableStats(
    val totalRows: Int = 0,
    val totalQty: Double = 0.0,
    val uniquePallets: Int = 0
) {
    fun formattedQty(): String {
        val isWhole = totalQty % 1.0 == 0.0
        return if (isWhole) totalQty.toLong().toString() else String.format(java.util.Locale.US, "%.2f", totalQty)
    }
}

sealed interface UiEvent {
    data class ShowMessage(val message: String, val isError: Boolean = false) : UiEvent
    data class ShareExcel(val uri: Uri, val fileName: String) : UiEvent
}

data class PalletLogUiState(
    val currentTab: AppTab = AppTab.SCAN,
    val records: List<ScanRecordEntity> = emptyList(),
    val filteredRecords: List<ScanRecordEntity> = emptyList(),
    val searchQuery: String = "",
    val stats: TableStats = TableStats(),
    val settings: AppSettings = AppSettings(),
    val activeDraft: ScanDraft? = null,
    val lastDetectedFormat: String? = null,
    val isExporting: Boolean = false,
    val torchEnabled: Boolean = false,
    val pendingDeleteRecord: ScanRecordEntity? = null,
    val showClearAllDialog: Boolean = false
)

class PalletLogViewModel(application: Application) : AndroidViewModel(application) {

    private val database = PalletLogDatabase.getInstance(application)
    private val scanRepository = ScanRepository(database.scanRecordDao())
    private val prefsRepository = PreferencesRepository(application)
    private val feedbackManager = ScanFeedbackManager(application)

    private val _currentTab = MutableStateFlow(AppTab.SCAN)
    private val _searchQuery = MutableStateFlow("")
    private val _activeDraft = MutableStateFlow<ScanDraft?>(null)
    private val _lastDetectedFormat = MutableStateFlow<String?>(null)
    private val _isExporting = MutableStateFlow(false)
    private val _torchEnabled = MutableStateFlow(false)
    private val _pendingDeleteRecord = MutableStateFlow<ScanRecordEntity?>(null)
    private val _showClearAllDialog = MutableStateFlow(false)

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    val settingsFlow: StateFlow<AppSettings> = prefsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    private val _recordsFlow: StateFlow<List<ScanRecordEntity>> = scanRepository.allRecords
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val uiState: StateFlow<PalletLogUiState> = combine(
        combine(_currentTab, _searchQuery, _activeDraft, _lastDetectedFormat) { tab, query, draft, fmt ->
            Quad(tab, query, draft, fmt)
        },
        combine(_isExporting, _torchEnabled, _pendingDeleteRecord, _showClearAllDialog) { exporting, torch, pendingDel, showClear ->
            Quad(exporting, torch, pendingDel, showClear)
        },
        _recordsFlow,
        settingsFlow
    ) { nav, flags, records, settings ->
        val query = nav.second.trim()
        val filtered = if (query.isEmpty()) {
            records
        } else {
            val q = query.lowercase()
            records.filter { rec ->
                rec.code.lowercase().contains(q) ||
                    rec.item.lowercase().contains(q) ||
                    rec.ipo.lowercase().contains(q) ||
                    rec.lot.lowercase().contains(q) ||
                    rec.blockName.lowercase().contains(q) ||
                    rec.names.lowercase().contains(q) ||
                    rec.type.lowercase().contains(q) ||
                    rec.palletNo.lowercase().contains(q)
            }
        }
        val stats = TableStats(
            totalRows = records.size,
            totalQty = records.sumOf { it.numericQty() },
            uniquePallets = records.mapNotNull { it.palletNo.trim().ifEmpty { null } }.distinct().size
        )
        PalletLogUiState(
            currentTab = nav.first,
            records = records,
            filteredRecords = filtered,
            searchQuery = nav.second,
            stats = stats,
            settings = settings,
            activeDraft = nav.third,
            lastDetectedFormat = nav.fourth,
            isExporting = flags.first,
            torchEnabled = flags.second,
            pendingDeleteRecord = flags.third,
            showClearAllDialog = flags.fourth
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PalletLogUiState())

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    fun selectTab(tab: AppTab) {
        _currentTab.value = tab
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setTorchEnabled(enabled: Boolean) {
        _torchEnabled.value = enabled
    }

    fun toggleBeep() {
        val next = !settingsFlow.value.beepEnabled
        viewModelScope.launch { prefsRepository.setBeepEnabled(next) }
    }

    fun toggleVibrate() {
        val next = !settingsFlow.value.vibrateEnabled
        viewModelScope.launch { prefsRepository.setVibrateEnabled(next) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepository.setThemeMode(mode) }
    }

    fun setFileNamePrefix(prefix: String) {
        viewModelScope.launch { prefsRepository.setFileNamePrefix(prefix) }
    }

    /**
     * Called when CameraX ML Kit or Photo Picker decodes a barcode/QR payload.
     */
    fun onBarcodeScanned(rawValue: String, formatLabel: String) {
        if (_activeDraft.value != null) return // Prevent double-trigger while reviewing form
        val currentSettings = settingsFlow.value
        feedbackManager.triggerSuccess(
            beepEnabled = currentSettings.beepEnabled,
            vibrateEnabled = currentSettings.vibrateEnabled
        )
        val parsed = BarcodeSmartParser.parse(rawValue, currentSettings.sticky)
        _lastDetectedFormat.value = formatLabel
        _activeDraft.value = parsed.draft
    }

    fun openManualEntry() {
        val sticky = settingsFlow.value.sticky
        _lastDetectedFormat.value = null
        _activeDraft.value = BarcodeSmartParser.createEmptyDraft(sticky)
    }

    fun openEditRecord(record: ScanRecordEntity) {
        val rowNum = (_recordsFlow.value.indexOfFirst { it.id == record.id } + 1).coerceAtLeast(1)
        _lastDetectedFormat.value = null
        _activeDraft.value = ScanDraft.fromEntity(record, rowNum)
    }

    fun testParseBarcode(rawValue: String) {
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) {
            _events.tryEmit(UiEvent.ShowMessage("Enter a barcode string to test.", isError = true))
            return
        }
        val parsed = BarcodeSmartParser.parse(trimmed, settingsFlow.value.sticky)
        _lastDetectedFormat.value = "TEST"
        _activeDraft.value = parsed.draft
    }

    fun reparseActiveDraft(rawValue: String) {
        val current = _activeDraft.value ?: return
        val trimmed = rawValue.trim()
        if (trimmed.isEmpty()) {
            _events.tryEmit(UiEvent.ShowMessage("Enter a barcode string to re-parse.", isError = true))
            return
        }
        val parsed = BarcodeSmartParser.parse(trimmed, settingsFlow.value.sticky)
        _activeDraft.value = parsed.draft.copy(
            editingId = current.editingId,
            editingRowNumber = current.editingRowNumber,
            createdAt = current.createdAt
        )
        if (_lastDetectedFormat.value == null) {
            _lastDetectedFormat.value = "RE-PARSE"
        }
        _events.tryEmit(
            UiEvent.ShowMessage(parsed.draft.parseSummary ?: "Re-parsed barcode")
        )
    }

    fun updateDraftField(column: ExcelColumn, value: String) {
        _activeDraft.update { draft ->
            draft?.withValue(column, value)
        }
        // Keep DataStore sticky value in sync when editing a locked field
        if (column.isStickyCapable && settingsFlow.value.sticky.isLocked(column)) {
            viewModelScope.launch { prefsRepository.updateStickyValue(column, value) }
        }
    }

    fun toggleFieldLock(column: ExcelColumn, valueFromDraft: String? = null) {
        if (!column.isStickyCapable) return
        val currentlyLocked = settingsFlow.value.sticky.isLocked(column)
        val valueToSave = valueFromDraft ?: _activeDraft.value?.valueFor(column)
        viewModelScope.launch {
            prefsRepository.toggleStickyLock(column, !currentlyLocked, valueToSave)
        }
    }

    fun updateStickyDefault(column: ExcelColumn, value: String) {
        viewModelScope.launch { prefsRepository.updateStickyValue(column, value) }
    }

    fun dismissDraft() {
        _activeDraft.value = null
        _lastDetectedFormat.value = null
    }

    fun saveActiveDraft() {
        val draft = _activeDraft.value ?: return
        val currentSettings = settingsFlow.value
        val entity = draft.toEntity()

        viewModelScope.launch {
            // Persist locked field values so they carry into next scan even after app restart
            prefsRepository.persistLockedValuesFromDraft(draft, currentSettings.sticky.lockedFields)

            if (draft.editingId != null) {
                scanRepository.update(entity)
                _events.tryEmit(UiEvent.ShowMessage("Updated row #${draft.editingRowNumber ?: ""}"))
            } else {
                scanRepository.insert(entity)
                val label = entity.code.ifBlank { entity.item.ifBlank { "row" } }
                _events.tryEmit(UiEvent.ShowMessage("Saved \"$label\" (Qty ${entity.qty})"))
            }
            _activeDraft.value = null
            _lastDetectedFormat.value = null
        }
    }

    fun requestDeleteRecord(record: ScanRecordEntity) {
        _pendingDeleteRecord.value = record
    }

    fun cancelDeleteRecord() {
        _pendingDeleteRecord.value = null
    }

    fun confirmDeleteRecord() {
        val target = _pendingDeleteRecord.value ?: return
        _pendingDeleteRecord.value = null
        _activeDraft.value = null
        viewModelScope.launch {
            scanRepository.deleteById(target.id)
            _events.tryEmit(UiEvent.ShowMessage("Deleted row"))
        }
    }

    fun openClearAllDialog() {
        _showClearAllDialog.value = true
    }

    fun dismissClearAllDialog() {
        _showClearAllDialog.value = false
    }

    fun confirmClearAll(keepStickyFields: Boolean) {
        _showClearAllDialog.value = false
        viewModelScope.launch {
            scanRepository.clearAll()
            if (!keepStickyFields) {
                prefsRepository.clearAllSticky()
            }
            _events.tryEmit(UiEvent.ShowMessage("All rows cleared. Ready for new batch."))
        }
    }

    fun exportToExcel(autoShare: Boolean = true) {
        val records = _recordsFlow.value
        if (records.isEmpty()) {
            _events.tryEmit(UiEvent.ShowMessage("Add at least one row before exporting.", isError = true))
            return
        }
        if (_isExporting.value) return
        _isExporting.value = true
        val prefix = settingsFlow.value.fileNamePrefix

        viewModelScope.launch {
            val result = ExcelExportHelper.exportNewWorkbook(
                context = getApplication(),
                records = records,
                filePrefix = prefix
            )
            _isExporting.value = false
            handleExportResult(result, autoShare = autoShare, isAppend = false, appendedCount = records.size)
        }
    }

    fun appendToExistingExcel(targetUri: Uri, autoShare: Boolean = true) {
        val records = _recordsFlow.value
        if (records.isEmpty()) {
            _events.tryEmit(UiEvent.ShowMessage("Add at least one row before appending.", isError = true))
            return
        }
        if (_isExporting.value) return
        _isExporting.value = true

        viewModelScope.launch {
            val result = ExcelExportHelper.appendToExistingWorkbook(
                context = getApplication(),
                targetUri = targetUri,
                records = records
            )
            _isExporting.value = false
            handleExportResult(result, autoShare = autoShare, isAppend = true, appendedCount = records.size)
        }
    }

    fun importFromExcel(sourceUri: Uri) {
        if (_isExporting.value) return
        _isExporting.value = true

        viewModelScope.launch {
            val result = ExcelExportHelper.importRowsFromWorkbook(getApplication(), sourceUri)
            _isExporting.value = false
            result.onSuccess { (fileName, rows) ->
                if (rows.isEmpty()) {
                    _events.tryEmit(UiEvent.ShowMessage("No data rows found in $fileName", isError = true))
                } else {
                    scanRepository.insertAll(rows)
                    _events.tryEmit(UiEvent.ShowMessage("Imported ${rows.size} row(s) from $fileName"))
                }
            }.onFailure { err ->
                _events.tryEmit(
                    UiEvent.ShowMessage("Import failed: ${err.localizedMessage ?: "Invalid .xlsx"}", isError = true)
                )
            }
        }
    }

    fun shareLastExport() {
        val uriString = settingsFlow.value.lastExportedUri ?: return
        val fileName = settingsFlow.value.lastExportedFileName ?: "Ramkeval_chauhan_Data.xlsx"
        runCatching {
            val uri = Uri.parse(uriString)
            _events.tryEmit(UiEvent.ShareExcel(uri, fileName))
        }.onFailure {
            _events.tryEmit(UiEvent.ShowMessage("Export again to share the latest file.", isError = true))
        }
    }

    fun showMessage(message: String, isError: Boolean = false) {
        _events.tryEmit(UiEvent.ShowMessage(message, isError = isError))
    }

    private suspend fun handleExportResult(
        result: Result<ExportResult>,
        autoShare: Boolean,
        isAppend: Boolean,
        appendedCount: Int
    ) {
        result.onSuccess { info ->
            prefsRepository.recordLastExport(
                fileName = info.fileName,
                uriString = info.shareUri.toString()
            )
            val msg = if (isAppend) {
                "Appended $appendedCount row(s) into ${info.fileName} (${info.totalRowsWritten} total)"
            } else {
                "Saved ${info.savedLocationLabel}"
            }
            _events.tryEmit(UiEvent.ShowMessage(msg))
            if (autoShare) {
                _events.tryEmit(UiEvent.ShareExcel(info.shareUri, info.fileName))
            }
        }.onFailure { err ->
            _events.tryEmit(
                UiEvent.ShowMessage("Export failed: ${err.localizedMessage ?: "Unknown error"}", isError = true)
            )
        }
    }
}
