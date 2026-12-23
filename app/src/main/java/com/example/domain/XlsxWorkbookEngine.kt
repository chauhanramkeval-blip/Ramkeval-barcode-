package com.example.domain

import com.example.data.ExcelColumn
import com.example.data.ScanRecordEntity
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Dependency-free, crash-proof OOXML (.xlsx) generator & reader.
 *
 * Produces genuine Microsoft Excel / Google Sheets / LibreOffice compatible .xlsx files
 * with exact 12-column headers in Row 1, bold dark-slate header styling, zebra striping,
 * thin cell borders, frozen header row, auto-filter, numeric dimension/Qty cells,
 * preserved barcode strings (no scientific notation or stripped leading zeros),
 * and calculated column widths.
 */
object XlsxWorkbookEngine {

    const val MIME_TYPE_XLSX =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    private const val SHEET_NAME = "Ramkeval chauhan"

    fun writeWorkbook(
        records: List<ScanRecordEntity>,
        outputStream: OutputStream
    ) {
        val columnWidths = computeColumnWidths(records)
        val totalRows = records.size + 1

        ZipOutputStream(outputStream).use { zip ->
            zip.writeTextEntry("[Content_Types].xml", contentTypesXml())
            zip.writeTextEntry("_rels/.rels", rootRelsXml())
            zip.writeTextEntry("xl/workbook.xml", workbookXml())
            zip.writeTextEntry("xl/_rels/workbook.xml.rels", workbookRelsXml())
            zip.writeTextEntry("xl/styles.xml", stylesXml())
            zip.writeTextEntry(
                "xl/worksheets/sheet1.xml",
                sheetXml(records, columnWidths, totalRows)
            )
            zip.finish()
        }
    }

    /**
     * Reads rows from an existing .xlsx InputStream into [ScanRecordEntity] items.
     * Skips Row 1 when it matches header labels (or maps dynamically by header names).
     */
    fun readRecords(inputStream: InputStream): List<ScanRecordEntity> {
        val entryBytes = mutableMapOf<String, ByteArray>()
        ZipInputStream(inputStream).use { zip ->
            var entry: ZipEntry? = zip.nextEntry
            while (entry != null) {
                val normalizedName = entry.name.replace('\\', '/').trimStart('/')
                if (!entry.isDirectory && (
                        normalizedName == "xl/sharedStrings.xml" ||
                            normalizedName.startsWith("xl/worksheets/sheet")
                        )
                ) {
                    entryBytes[normalizedName] = zip.readBytes()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        val sharedStrings = entryBytes["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) }
            ?: emptyList()

        val firstSheetKey = entryBytes.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()
            .firstOrNull()
            ?: return emptyList()

        val rawRows = parseSheetRows(entryBytes.getValue(firstSheetKey), sharedStrings)
        if (rawRows.isEmpty()) return emptyList()

        val firstRow = rawRows.first()
        val headerMap = buildHeaderColumnMapping(firstRow)
        val hasHeaderRow = headerMap != null
        val dataRows = if (hasHeaderRow) rawRows.drop(1) else rawRows

        return dataRows.mapNotNull { rowMap ->
            val valuesByCol = mutableMapOf<ExcelColumn, String>()
            if (headerMap != null) {
                rowMap.forEach { (colIdx, value) ->
                    val targetCol = headerMap[colIdx]
                    if (targetCol != null) valuesByCol[targetCol] = value.trim()
                }
            } else {
                ExcelColumn.entries.forEach { col ->
                    valuesByCol[col] = rowMap[col.index]?.trim().orEmpty()
                }
            }

            if (valuesByCol.values.all { it.isBlank() }) return@mapNotNull null

            ScanRecordEntity(
                code = valuesByCol[ExcelColumn.CODE].orEmpty(),
                heightX = valuesByCol[ExcelColumn.HEIGHTX].orEmpty(),
                item = valuesByCol[ExcelColumn.ITEM].orEmpty(),
                widthX = valuesByCol[ExcelColumn.WIDTHX].orEmpty(),
                ipo = valuesByCol[ExcelColumn.IPO].orEmpty(),
                lot = valuesByCol[ExcelColumn.LOT].orEmpty(),
                blockName = valuesByCol[ExcelColumn.BLOCKNAME].orEmpty(),
                area = valuesByCol[ExcelColumn.AREA].orEmpty(),
                names = valuesByCol[ExcelColumn.NAMES].orEmpty(),
                type = valuesByCol[ExcelColumn.TYPE].orEmpty(),
                qty = valuesByCol[ExcelColumn.QTY].orEmpty().ifBlank { "1" },
                palletNo = valuesByCol[ExcelColumn.PALLET_NO].orEmpty()
            )
        }
    }

    private fun buildHeaderColumnMapping(firstRow: Map<Int, String>): Map<Int, ExcelColumn>? {
        val mapped = mutableMapOf<Int, ExcelColumn>()
        firstRow.forEach { (colIdx, rawHeader) ->
            val matched = ExcelColumn.fromKey(rawHeader)
            if (matched != null) {
                mapped[colIdx] = matched
            }
        }
        return if (mapped.size >= 2) mapped else null
    }

    private fun computeColumnWidths(records: List<ScanRecordEntity>): DoubleArray {
        val columns = ExcelColumn.entries
        return DoubleArray(columns.size) { i ->
            val col = columns[i]
            val maxDataLen = records.maxOfOrNull { it.valueFor(col).length } ?: 0
            val baseLen = maxOf(col.header.length + 3, maxDataLen + 3, col.minCharWidth)
            baseLen.coerceIn(col.minCharWidth, 48).toDouble()
        }
    }

    private fun contentTypesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
          <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
          <Default Extension="xml" ContentType="application/xml"/>
          <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
          <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
          <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
        </Types>
    """.trimIndent()

    private fun rootRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
        </Relationships>
    """.trimIndent()

    private fun workbookXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                  xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
          <sheets>
            <sheet name="$SHEET_NAME" sheetId="1" r:id="rId1"/>
          </sheets>
        </workbook>
    """.trimIndent()

    private fun workbookRelsXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
        </Relationships>
    """.trimIndent()

    /**
     * Styles index map:
     * 0 = default
     * 1 = header (bold white on #1E293B dark slate, centered, bordered)
     * 2 = data text even (left aligned, bordered)
     * 3 = data text odd zebra (#F1F5F9 fill, left aligned, bordered)
     * 4 = data number even (right aligned, bordered)
     * 5 = data number odd zebra (#F1F5F9 fill, right aligned, bordered)
     */
    private fun stylesXml(): String = """
        <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <fonts count="2">
            <font><sz val="10"/><color rgb="FF0F172A"/><name val="Calibri"/></font>
            <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
          </fonts>
          <fills count="4">
            <fill><patternFill patternType="none"/></fill>
            <fill><patternFill patternType="gray125"/></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FF1E293B"/><bgColor indexed="64"/></patternFill></fill>
            <fill><patternFill patternType="solid"><fgColor rgb="FFF1F5F9"/><bgColor indexed="64"/></patternFill></fill>
          </fills>
          <borders count="2">
            <border><left/><right/><top/><bottom/><diagonal/></border>
            <border>
              <left style="thin"><color rgb="FFCBD5E1"/></left>
              <right style="thin"><color rgb="FFCBD5E1"/></right>
              <top style="thin"><color rgb="FFCBD5E1"/></top>
              <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
              <diagonal/>
            </border>
          </borders>
          <cellStyleXfs count="1">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
          </cellStyleXfs>
          <cellXfs count="6">
            <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
            <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
              <alignment horizontal="center" vertical="center" wrapText="1"/>
            </xf>
            <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1">
              <alignment horizontal="left" vertical="center"/>
            </xf>
            <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1">
              <alignment horizontal="left" vertical="center"/>
            </xf>
            <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1">
              <alignment horizontal="right" vertical="center"/>
            </xf>
            <xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1">
              <alignment horizontal="right" vertical="center"/>
            </xf>
          </cellXfs>
        </styleSheet>
    """.trimIndent()

    private fun sheetXml(
        records: List<ScanRecordEntity>,
        columnWidths: DoubleArray,
        totalRows: Int
    ): String {
        val columns = ExcelColumn.entries
        val lastColLetter = columnIndexToLetter(columns.size - 1)

        return buildString(capacity = 2048 + records.size * 512) {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
            append("""<dimension ref="A1:$lastColLetter$totalRows"/>""")
            append("""<sheetViews><sheetView tabSelected="1" workbookViewId="0">""")
            append("""<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""")
            append("""</sheetView></sheetViews>""")
            append("""<sheetFormatPr defaultRowHeight="20"/>""")

            append("<cols>")
            columnWidths.forEachIndexed { idx, width ->
                val colNum = idx + 1
                append("""<col min="$colNum" max="$colNum" width="$width" customWidth="1"/>""")
            }
            append("</cols>")

            append("<sheetData>")
            // Header Row (Row 1) — bold dark slate styling
            append("""<row r="1" ht="26" customHeight="1">""")
            columns.forEachIndexed { colIdx, col ->
                val ref = "${columnIndexToLetter(colIdx)}1"
                append("""<c r="$ref" s="1" t="inlineStr"><is><t>${escapeXml(col.header)}</t></is></c>""")
            }
            append("</row>")

            // Data Rows (Row 2..N)
            records.forEachIndexed { rowIdx, record ->
                val excelRow = rowIdx + 2
                val isZebra = rowIdx % 2 == 1
                append("""<row r="$excelRow" ht="20" customHeight="1">""")
                columns.forEachIndexed { colIdx, col ->
                    val ref = "${columnIndexToLetter(colIdx)}$excelRow"
                    val rawVal = record.valueFor(col)
                    val numericVal = if (col.isNumericHint) parseSafeExcelNumber(rawVal) else null
                    if (numericVal != null) {
                        val style = if (isZebra) 5 else 4
                        append("""<c r="$ref" s="$style"><v>$numericVal</v></c>""")
                    } else {
                        val style = if (isZebra) 3 else 2
                        append("""<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">${escapeXml(rawVal)}</t></is></c>""")
                    }
                }
                append("</row>")
            }

            append("</sheetData>")
            append("""<autoFilter ref="A1:$lastColLetter$totalRows"/>""")
            append("</worksheet>")
        }
    }

    private fun parseSafeExcelNumber(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        // Preserve leading-zero identifiers like "005" as strings
        if (trimmed.length > 1 && trimmed.startsWith("0") && !trimmed.startsWith("0.")) return null
        if (trimmed.length > 1 && trimmed.startsWith("-0") && !trimmed.startsWith("-0.")) return null
        val parsed = trimmed.toDoubleOrNull() ?: return null
        if (!parsed.isFinite()) return null
        return if (trimmed.contains('.')) {
            trimmed
        } else {
            trimmed.toLongOrNull()?.toString() ?: trimmed
        }
    }

    fun columnIndexToLetter(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    private fun letterToColumnIndex(letters: String): Int {
        var result = 0
        letters.uppercase().forEach { ch ->
            if (ch in 'A'..'Z') {
                result = result * 26 + (ch - 'A' + 1)
            }
        }
        return result - 1
    }

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length)
        input.forEach { ch ->
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\t', '\n', '\r' -> sb.append(ch)
                else -> {
                    // Strip invalid XML 1.0 control characters
                    if (ch.code >= 0x20 || ch.code == 0x09 || ch.code == 0x0A || ch.code == 0x0D) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun ZipOutputStream.writeTextEntry(name: String, content: String) {
        val entry = ZipEntry(name)
        putNextEntry(entry)
        write(content.toByteArray(StandardCharsets.UTF_8))
        closeEntry()
    }

    private fun createSafeSaxParserFactory(): SAXParserFactory {
        return SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
    }

    private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
        val strings = mutableListOf<String>()
        val handler = object : DefaultHandler() {
            private var inSi = false
            private var inT = false
            private val current = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                val tag = qName?.substringAfter(':')
                when (tag) {
                    "si" -> {
                        inSi = true
                        current.clear()
                    }
                    "t" -> if (inSi) inT = true
                }
            }

            override fun characters(ch: CharArray?, start: Int, length: Int) {
                if (inSi && inT && ch != null) {
                    current.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = qName?.substringAfter(':')
                when (tag) {
                    "t" -> inT = false
                    "si" -> {
                        strings.add(current.toString())
                        inSi = false
                    }
                }
            }
        }
        createSafeSaxParserFactory().newSAXParser().parse(ByteArrayInputStream(xmlBytes), handler)
        return strings
    }

    private fun parseSheetRows(
        xmlBytes: ByteArray,
        sharedStrings: List<String>
    ): List<Map<Int, String>> {
        val rows = mutableListOf<Map<Int, String>>()
        val handler = object : DefaultHandler() {
            private var currentRow: MutableMap<Int, String>? = null
            private var currentColIdx = -1
            private var nextFallbackColIdx = 0
            private var cellType = ""
            private var captureText = false
            private val textBuffer = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                val tag = qName?.substringAfter(':')
                when (tag) {
                    "row" -> {
                        currentRow = sortedMapOf()
                        nextFallbackColIdx = 0
                    }
                    "c" -> {
                        val ref = attributes?.getValue("r").orEmpty()
                        val colLetters = ref.takeWhile { it.isLetter() }
                        currentColIdx = if (colLetters.isNotEmpty()) {
                            letterToColumnIndex(colLetters)
                        } else {
                            nextFallbackColIdx
                        }
                        nextFallbackColIdx = currentColIdx + 1
                        cellType = attributes?.getValue("t").orEmpty()
                        textBuffer.clear()
                    }
                    "v", "t" -> {
                        captureText = true
                        textBuffer.clear()
                    }
                }
            }

            override fun characters(ch: CharArray?, start: Int, length: Int) {
                if (captureText && ch != null) {
                    textBuffer.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = qName?.substringAfter(':')
                when (tag) {
                    "v", "t" -> {
                        captureText = false
                        val raw = textBuffer.toString()
                        val resolved = if (tag == "v" && cellType == "s") {
                            val idx = raw.trim().toIntOrNull()
                            if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
                        } else {
                            raw
                        }
                        if (currentColIdx >= 0 && resolved.isNotEmpty()) {
                            currentRow?.put(currentColIdx, resolved)
                        }
                    }
                    "row" -> {
                        val row = currentRow
                        if (row != null && row.isNotEmpty()) {
                            rows.add(row)
                        }
                        currentRow = null
                    }
                }
            }
        }
        createSafeSaxParserFactory().newSAXParser().parse(ByteArrayInputStream(xmlBytes), handler)
        return rows
    }
}
