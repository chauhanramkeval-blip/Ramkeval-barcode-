package com.example.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Exact 12-column Excel header specification in mandatory order.
 */
enum class ExcelColumn(
    val index: Int,
    val header: String,
    val example: String,
    val isStickyCapable: Boolean = false,
    val isNumericHint: Boolean = false,
    val minCharWidth: Int = 12
) {
    CODE(0, "CODE", "20311927", minCharWidth = 14),
    HEIGHTX(1, "HEIGHTX", "0", isNumericHint = true, minCharWidth = 11),
    ITEM(2, "ITEM", "(150+150)ICB", minCharWidth = 20),
    WIDTHX(3, "WIDTHX", "2100", isNumericHint = true, minCharWidth = 11),
    IPO(4, "IPO", "446", isStickyCapable = true, minCharWidth = 10),
    LOT(5, "LOT", "L3", isStickyCapable = true, minCharWidth = 10),
    BLOCKNAME(6, "BLOCKNAME", "Af1", isStickyCapable = true, minCharWidth = 14),
    AREA(7, "AREA", "0.63", isNumericHint = true, minCharWidth = 10),
    NAMES(8, "Names", "GODREJ EWS", isStickyCapable = true, minCharWidth = 18),
    TYPE(9, "TYPE", "SEC", isStickyCapable = true, minCharWidth = 10),
    QTY(10, "Qty", "1", isNumericHint = true, minCharWidth = 9),
    PALLET_NO(11, "PALLET NO", "10-L3", isStickyCapable = true, minCharWidth = 14);

    companion object {
        val headers: List<String> = entries.map { it.header }
        val stickyColumns: List<ExcelColumn> = entries.filter { it.isStickyCapable }

        fun fromKey(rawKey: String): ExcelColumn? {
            val normalized = rawKey.trim().uppercase().replace(Regex("[^A-Z0-9]"), "")
            return when (normalized) {
                "CODE", "BARCODE", "SKU", "ID" -> CODE
                "HEIGHTX", "HEIGHT", "HT", "H" -> HEIGHTX
                "ITEM", "ITEMNAME", "DESC", "DESCRIPTION" -> ITEM
                "WIDTHX", "WIDTH", "WT", "W" -> WIDTHX
                "IPO", "PO", "ORDER" -> IPO
                "LOT", "LOTNO", "BATCH" -> LOT
                "BLOCKNAME", "BLOCK", "BLK" -> BLOCKNAME
                "AREA", "SQM" -> AREA
                "NAMES", "NAME", "PROJECT", "CLIENT", "CUSTOMER" -> NAMES
                "TYPE", "CATEGORY", "CAT" -> TYPE
                "QTY", "QUANTITY", "COUNT" -> QTY
                "PALLETNO", "PALLET", "PALLETID", "PLT" -> PALLET_NO
                else -> null
            }
        }
    }
}

@Entity(tableName = "scan_records")
data class ScanRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "code") val code: String = "",
    @ColumnInfo(name = "heightx") val heightX: String = "",
    @ColumnInfo(name = "item") val item: String = "",
    @ColumnInfo(name = "widthx") val widthX: String = "",
    @ColumnInfo(name = "ipo") val ipo: String = "",
    @ColumnInfo(name = "lot") val lot: String = "",
    @ColumnInfo(name = "blockname") val blockName: String = "",
    @ColumnInfo(name = "area") val area: String = "",
    @ColumnInfo(name = "names") val names: String = "",
    @ColumnInfo(name = "type") val type: String = "",
    @ColumnInfo(name = "qty") val qty: String = "1",
    @ColumnInfo(name = "pallet_no") val palletNo: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
) {
    fun valueFor(column: ExcelColumn): String = when (column) {
        ExcelColumn.CODE -> code
        ExcelColumn.HEIGHTX -> heightX
        ExcelColumn.ITEM -> item
        ExcelColumn.WIDTHX -> widthX
        ExcelColumn.IPO -> ipo
        ExcelColumn.LOT -> lot
        ExcelColumn.BLOCKNAME -> blockName
        ExcelColumn.AREA -> area
        ExcelColumn.NAMES -> names
        ExcelColumn.TYPE -> type
        ExcelColumn.QTY -> qty
        ExcelColumn.PALLET_NO -> palletNo
    }

    fun toOrderedValues(): List<String> = ExcelColumn.entries.map { valueFor(it) }

    fun numericQty(): Double = qty.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: 1.0
}

/**
 * Editable form representation for a new scan, manual entry, or row edit.
 */
data class ScanDraft(
    val editingId: Long? = null,
    val editingRowNumber: Int? = null,
    val code: String = "",
    val heightX: String = "",
    val item: String = "",
    val widthX: String = "",
    val ipo: String = "",
    val lot: String = "",
    val blockName: String = "",
    val area: String = "",
    val names: String = "",
    val type: String = "",
    val qty: String = "1",
    val palletNo: String = "",
    val rawScanText: String? = null,
    val parseSummary: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun valueFor(column: ExcelColumn): String = when (column) {
        ExcelColumn.CODE -> code
        ExcelColumn.HEIGHTX -> heightX
        ExcelColumn.ITEM -> item
        ExcelColumn.WIDTHX -> widthX
        ExcelColumn.IPO -> ipo
        ExcelColumn.LOT -> lot
        ExcelColumn.BLOCKNAME -> blockName
        ExcelColumn.AREA -> area
        ExcelColumn.NAMES -> names
        ExcelColumn.TYPE -> type
        ExcelColumn.QTY -> qty
        ExcelColumn.PALLET_NO -> palletNo
    }

    fun withValue(column: ExcelColumn, value: String): ScanDraft = when (column) {
        ExcelColumn.CODE -> copy(code = value)
        ExcelColumn.HEIGHTX -> copy(heightX = value)
        ExcelColumn.ITEM -> copy(item = value)
        ExcelColumn.WIDTHX -> copy(widthX = value)
        ExcelColumn.IPO -> copy(ipo = value)
        ExcelColumn.LOT -> copy(lot = value)
        ExcelColumn.BLOCKNAME -> copy(blockName = value)
        ExcelColumn.AREA -> copy(area = value)
        ExcelColumn.NAMES -> copy(names = value)
        ExcelColumn.TYPE -> copy(type = value)
        ExcelColumn.QTY -> copy(qty = value)
        ExcelColumn.PALLET_NO -> copy(palletNo = value)
    }

    fun toEntity(): ScanRecordEntity {
        val cleanQty = qty.trim().ifEmpty { "1" }
        return ScanRecordEntity(
            id = editingId ?: 0L,
            code = code.trim(),
            heightX = heightX.trim(),
            item = item.trim(),
            widthX = widthX.trim(),
            ipo = ipo.trim(),
            lot = lot.trim(),
            blockName = blockName.trim(),
            area = area.trim(),
            names = names.trim(),
            type = type.trim(),
            qty = cleanQty,
            palletNo = palletNo.trim(),
            createdAt = if (editingId != null) createdAt else System.currentTimeMillis()
        )
    }

    companion object {
        fun fromEntity(entity: ScanRecordEntity, rowNumber: Int): ScanDraft = ScanDraft(
            editingId = entity.id,
            editingRowNumber = rowNumber,
            code = entity.code,
            heightX = entity.heightX,
            item = entity.item,
            widthX = entity.widthX,
            ipo = entity.ipo,
            lot = entity.lot,
            blockName = entity.blockName,
            area = entity.area,
            names = entity.names,
            type = entity.type,
            qty = entity.qty.ifBlank { "1" },
            palletNo = entity.palletNo,
            createdAt = entity.createdAt
        )
    }
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

data class StickyFieldState(
    val lockedFields: Set<ExcelColumn> = emptySet(),
    val lockedValues: Map<ExcelColumn, String> = emptyMap()
) {
    fun isLocked(column: ExcelColumn): Boolean = column in lockedFields
    fun valueFor(column: ExcelColumn): String = lockedValues[column].orEmpty()
}

data class AppSettings(
    val sticky: StickyFieldState = StickyFieldState(),
    val beepEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val fileNamePrefix: String = "Ramkeval_chauhan_Data",
    val lastExportedFileName: String? = null,
    val lastExportedUri: String? = null,
    val lastExportedAt: Long? = null
)
