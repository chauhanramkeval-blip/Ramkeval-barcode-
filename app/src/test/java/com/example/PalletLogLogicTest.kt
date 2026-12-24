package com.example

import com.example.data.ExcelColumn
import com.example.data.ScanRecordEntity
import com.example.data.StickyFieldState
import com.example.domain.BarcodeSmartParser
import com.example.domain.XlsxWorkbookEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class PalletLogLogicTest {

    @Test
    fun exactTwelveColumnHeaderOrderMatchesSpecification() {
        val expected = listOf(
            "CODE",
            "HEIGHTX",
            "ITEM",
            "WIDTHX",
            "IPO",
            "LOT",
            "BLOCKNAME",
            "AREA",
            "Names",
            "TYPE",
            "Qty",
            "PALLET NO"
        )
        assertEquals(expected, ExcelColumn.headers)
    }

    @Test
    fun parserSplitsPipeDelimitedPayloadIntoAllTwelveColumns() {
        val payload = "20311927|0|(150+150)ICB|2100|446|L3|Af1|0.63|GODREJ EWS|SEC|2|10-L3"
        val result = BarcodeSmartParser.parse(payload, StickyFieldState())
        assertEquals('|', result.delimiterUsed)
        assertEquals(12, result.fieldsMappedCount)
        assertEquals("20311927", result.draft.code)
        assertEquals("0", result.draft.heightX)
        assertEquals("(150+150)ICB", result.draft.item)
        assertEquals("2100", result.draft.widthX)
        assertEquals("446", result.draft.ipo)
        assertEquals("L3", result.draft.lot)
        assertEquals("Af1", result.draft.blockName)
        assertEquals("0.63", result.draft.area)
        assertEquals("GODREJ EWS", result.draft.names)
        assertEquals("SEC", result.draft.type)
        assertEquals("2", result.draft.qty)
        assertEquals("10-L3", result.draft.palletNo)
    }

    @Test
    fun parserSupportsSingleCodeWithStickyFieldsAndDefaultQty() {
        val sticky = StickyFieldState(
            lockedFields = setOf(ExcelColumn.IPO, ExcelColumn.LOT, ExcelColumn.PALLET_NO),
            lockedValues = mapOf(
                ExcelColumn.IPO to "446",
                ExcelColumn.LOT to "L3",
                ExcelColumn.PALLET_NO to "10-L3"
            )
        )
        val result = BarcodeSmartParser.parse("20311927", sticky)
        assertEquals("20311927", result.draft.code)
        assertEquals("446", result.draft.ipo)
        assertEquals("L3", result.draft.lot)
        assertEquals("10-L3", result.draft.palletNo)
        assertEquals("1", result.draft.qty)
    }

    @Test
    fun parserSupportsCommaSemicolonSlashAndKeyValue() {
        val comma = BarcodeSmartParser.parse("111,10,BEAM,1200", StickyFieldState())
        assertEquals(',', comma.delimiterUsed)
        assertEquals("BEAM", comma.draft.item)
        assertEquals("1200", comma.draft.widthX)
        assertEquals("1", comma.draft.qty)

        val semi = BarcodeSmartParser.parse("222;20;PANEL;900", StickyFieldState())
        assertEquals(';', semi.delimiterUsed)
        assertEquals("PANEL", semi.draft.item)

        val slash = BarcodeSmartParser.parse("333/30/POST/800", StickyFieldState())
        assertEquals('/', slash.delimiterUsed)
        assertEquals("POST", slash.draft.item)

        val kv = BarcodeSmartParser.parse("CODE=9988|PALLET=12-A|QTY=5", StickyFieldState())
        assertTrue(kv.isKeyValueMode)
        assertEquals("9988", kv.draft.code)
        assertEquals("12-A", kv.draft.palletNo)
        assertEquals("5", kv.draft.qty)

        val colonKv = BarcodeSmartParser.parse("CODE:20311927;LOT:L3;Names:GODREJ EWS", StickyFieldState())
        assertTrue(colonKv.isKeyValueMode)
        assertEquals("20311927", colonKv.draft.code)
        assertEquals("L3", colonKv.draft.lot)
        assertEquals("GODREJ EWS", colonKv.draft.names)

        assertEquals(
            "Ramkeval_chauhan_Data.xlsx",
            com.example.export.ExcelExportHelper.buildFileName(
                com.example.export.ExcelExportHelper.DEFAULT_FILE_PREFIX
            )
        )
    }

    @Test
    fun parserSplitsHyphenBarcodeAndMergesInternalTowerName() {
        val raw = "22182232-708-RIVERINE T-3-WRB-2450-305-L4"
        val sticky = StickyFieldState(
            lockedFields = setOf(ExcelColumn.BLOCKNAME, ExcelColumn.TYPE, ExcelColumn.PALLET_NO),
            lockedValues = mapOf(
                ExcelColumn.BLOCKNAME to "Af1",
                ExcelColumn.TYPE to "SEC",
                ExcelColumn.PALLET_NO to "10-L4"
            )
        )

        val result = BarcodeSmartParser.parse(raw, sticky)
        assertEquals('-', result.delimiterUsed)
        assertEquals(7, result.fieldsMappedCount)
        assertEquals("22182232", result.draft.code)
        assertEquals("708", result.draft.ipo)
        assertEquals("RIVERINE T-3", result.draft.names)
        assertEquals("WRB", result.draft.item)
        assertEquals("2450", result.draft.heightX)
        assertEquals("305", result.draft.widthX)
        assertEquals("L4", result.draft.lot)
        // Missing/locked fields must stay untouched and Qty defaults to 1
        assertEquals("Af1", result.draft.blockName)
        assertEquals("SEC", result.draft.type)
        assertEquals("10-L4", result.draft.palletNo)
        assertEquals("1", result.draft.qty)
    }

    @Test
    fun parserKeepsShortHyphenCodeInCodeAndPreservesLockedFieldsOnPartialHyphenScan() {
        val sticky = StickyFieldState(
            lockedFields = setOf(ExcelColumn.LOT, ExcelColumn.PALLET_NO),
            lockedValues = mapOf(
                ExcelColumn.LOT to "L9",
                ExcelColumn.PALLET_NO to "99-L9"
            )
        )

        val shortCode = BarcodeSmartParser.parse("10-L3", sticky)
        assertEquals(null, shortCode.delimiterUsed)
        assertEquals("10-L3", shortCode.draft.code)
        assertEquals("L9", shortCode.draft.lot)
        assertEquals("99-L9", shortCode.draft.palletNo)

        val partial = BarcodeSmartParser.parse("22182232-708-RIVERINE T-3-WRB", sticky)
        assertEquals('-', partial.delimiterUsed)
        assertEquals("22182232", partial.draft.code)
        assertEquals("708", partial.draft.ipo)
        assertEquals("RIVERINE T-3", partial.draft.names)
        assertEquals("WRB", partial.draft.item)
        assertEquals("L9", partial.draft.lot)
        assertEquals("99-L9", partial.draft.palletNo)
    }

    @Test
    fun dualScanParsesPhysicalFormworkLabelDeduplicatesCornersAndIgnoresLogoText() {
        val cornerBarcodes = listOf("20324918", "20324918", "20324918", "20324918")
        val ocrLines = listOf(
            "WINNTUS",
            "India's most trusted formwork partner",
            "20324918",
            "600-W-1160",
            "446-L4",
            "GODREJ EWS-OP11",
            "~"
        )
        val sticky = com.example.data.StickyFieldState(
            lockedFields = setOf(ExcelColumn.TYPE, ExcelColumn.PALLET_NO),
            lockedValues = mapOf(
                ExcelColumn.TYPE to "SEC",
                ExcelColumn.PALLET_NO to "10-L4"
            )
        )

        val result = com.example.domain.LabelDualScanParser.parse(cornerBarcodes, ocrLines, sticky)
        assertEquals(4, result.rawBarcodeCount)
        assertEquals(listOf("20324918"), result.uniqueBarcodes)
        assertEquals("20324918", result.draft.code)
        assertEquals("600", result.draft.widthX)
        assertEquals("W", result.draft.item)
        assertEquals("1160", result.draft.heightX)
        assertEquals("446", result.draft.ipo)
        assertEquals("L4", result.draft.lot)
        assertEquals("GODREJ EWS", result.draft.names)
        assertEquals("OP11", result.draft.blockName)
        assertEquals("SEC", result.draft.type)
        assertEquals("10-L4", result.draft.palletNo)
        assertEquals("1", result.draft.qty)
        assertTrue(result.ignoredOcrLines.any { it.contains("WINNTUS") })
        assertTrue(result.ignoredOcrLines.any { it.contains("formwork partner") })
    }

    @Test
    fun dualScanHandlesSpacedHyphensAndFullDelimitedBarcodeFallback() {
        val spaced = com.example.domain.LabelDualScanParser.parse(
            rawBarcodes = listOf("20324918"),
            rawOcrLines = listOf("600 – W – 1160", "446 - L4", "GODREJ EWS - OP11"),
            sticky = StickyFieldState()
        )
        assertEquals("600", spaced.draft.widthX)
        assertEquals("W", spaced.draft.item)
        assertEquals("1160", spaced.draft.heightX)
        assertEquals("446", spaced.draft.ipo)
        assertEquals("L4", spaced.draft.lot)
        assertEquals("GODREJ EWS", spaced.draft.names)
        assertEquals("OP11", spaced.draft.blockName)

        // Full delimited barcode takes precedence via hyphen parser
        val fullBarcode = com.example.domain.LabelDualScanParser.parse(
            rawBarcodes = listOf("22182232-708-RIVERINE T-3-WRB-2450-305-L4"),
            rawOcrLines = listOf("WINNTUS"),
            sticky = StickyFieldState()
        )
        assertEquals("22182232", fullBarcode.draft.code)
        assertEquals("708", fullBarcode.draft.ipo)
        assertEquals("RIVERINE T-3", fullBarcode.draft.names)
        assertEquals("WRB", fullBarcode.draft.item)
        assertEquals("2450", fullBarcode.draft.heightX)
        assertEquals("305", fullBarcode.draft.widthX)
        assertEquals("L4", fullBarcode.draft.lot)
    }

    @Test
    fun xlsxWriterProducesValidWorkbookAndRoundTripsRows() {
        val sampleRows = listOf(
            ScanRecordEntity(
                code = "00311927",
                heightX = "0",
                item = "(150+150)ICB & A<B",
                widthX = "2100",
                ipo = "446",
                lot = "L3",
                blockName = "Af1",
                area = "0.63",
                names = "GODREJ EWS",
                type = "SEC",
                qty = "1",
                palletNo = "10-L3"
            ),
            ScanRecordEntity(
                code = "20311928",
                heightX = "50",
                item = "WALL PANEL",
                widthX = "1800",
                ipo = "446",
                lot = "L3",
                blockName = "Af2",
                area = "1.25",
                names = "GODREJ EWS",
                type = "SEC",
                qty = "4",
                palletNo = "10-L3"
            )
        )

        val output = ByteArrayOutputStream()
        XlsxWorkbookEngine.writeWorkbook(sampleRows, output)
        val xlsxBytes = output.toByteArray()
        assertTrue(xlsxBytes.size > 500)

        // Verify required OOXML ZIP entries exist
        val entryNames = mutableSetOf<String>()
        var sheetXml = ""
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entryNames.add(entry.name)
                if (entry.name == "xl/worksheets/sheet1.xml") {
                    sheetXml = zip.readBytes().decodeToString()
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        assertTrue(entryNames.contains("[Content_Types].xml"))
        assertTrue(entryNames.contains("_rels/.rels"))
        assertTrue(entryNames.contains("xl/workbook.xml"))
        assertTrue(entryNames.contains("xl/styles.xml"))
        assertTrue(entryNames.contains("xl/worksheets/sheet1.xml"))
        // Leading zero barcode must be preserved as inline string
        assertTrue(sheetXml.contains("00311927"))
        assertTrue(sheetXml.contains("PALLET NO"))

        // Round-trip read back
        val readBack = XlsxWorkbookEngine.readRecords(ByteArrayInputStream(xlsxBytes))
        assertEquals(2, readBack.size)
        assertEquals("00311927", readBack[0].code)
        assertEquals("(150+150)ICB & A<B", readBack[0].item)
        assertEquals("2100", readBack[0].widthX)
        assertEquals("0.63", readBack[0].area)
        assertEquals("10-L3", readBack[0].palletNo)
        assertEquals("4", readBack[1].qty)
    }
}
