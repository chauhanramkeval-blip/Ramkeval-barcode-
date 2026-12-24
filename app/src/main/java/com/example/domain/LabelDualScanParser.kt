package com.example.domain

import com.example.data.ExcelColumn
import com.example.data.ScanDraft
import com.example.data.StickyFieldState

/**
 * Combines ALL detected barcodes (deduplicated) AND ALL printed OCR text lines
 * from a physical formwork/warehouse label into the exact 12-column ScanDraft.
 *
 * Example physical label:
 * - Barcode (4 corners): 20324918  -> deduplicated to CODE = 20324918
 * - OCR brand/tagline: "WINNTUS", "India's most trusted formwork partner" -> ignored
 * - OCR size/item line: "600-W-1160" -> WIDTHX = 600, ITEM = W, HEIGHTX = 1160
 * - OCR IPO/Lot line: "446-L4" -> IPO = 446, LOT = L4
 * - OCR Name/Block line: "GODREJ EWS-OP11" -> Names = GODREJ EWS, BLOCKNAME = OP11
 */
object LabelDualScanParser {

    const val SAMPLE_OCR_TEXT = "WINNTUS\nIndia's most trusted formwork partner\n600-W-1160\n446-L4\nGODREJ EWS-OP11"
    const val SAMPLE_BARCODE = "20324918"

    data class DualScanResult(
        val draft: ScanDraft,
        val uniqueBarcodes: List<String>,
        val rawBarcodeCount: Int,
        val usedOcrLines: List<String>,
        val ignoredOcrLines: List<String>,
        val ocrFieldsMapped: Int,
        val summaryText: String
    )

    private val IGNORED_PHRASES = listOf(
        "winntus",
        "formwork",
        "most trusted",
        "india's most",
        "indias most",
        "partner",
        "trusted formwork",
        "www.",
        "http://",
        "https://"
    )

    // e.g. 600-W-1160 or (150+150)ICB style middle token
    private val SIZE_ITEM_REGEX = Regex("^(\\d+)-([A-Za-z0-9+()]+)-(\\d+)$")

    // e.g. 446-L4 or 708-L12
    private val IPO_LOT_REGEX = Regex("^(\\d+)-([A-Za-z0-9]+)$")

    // Optional explicit quantity printed on sticker, e.g. QTY: 2 or Qty=4
    private val QTY_REGEX = Regex("\\bQTY\\s*[:=\\-]?\\s*(\\d+(?:\\.\\d+)?)\\b", RegexOption.IGNORE_CASE)

    // Normalize Unicode dashes & stray spaces around hyphens
    private val UNICODE_DASH_REGEX = Regex("[–—−]")
    private val SPACED_HYPHEN_REGEX = Regex("\\s*-\\s*")
    private val LEADING_TRAILING_NOISE = Regex("^[\\s|•·~`.,:;\"'*_]+|[\\s|•·~`.,:;\"'*_]+$")

    // Valid printed line must contain at least 2 alphanumeric chars
    private val HAS_ALNUM_REGEX = Regex("[A-Za-z0-9]{2,}")

    // Pure numeric line (often duplicate printed digits under barcode)
    private val PURE_DIGITS_REGEX = Regex("^\\d+$")

    fun parse(
        rawBarcodes: List<String>,
        rawOcrLines: List<String>,
        sticky: StickyFieldState
    ): DualScanResult {
        val cleanedBarcodes = rawBarcodes.map { it.trim() }.filter { it.isNotEmpty() }
        val uniqueBarcodes = cleanedBarcodes.distinct()
        val barcodeSetLower = uniqueBarcodes.map { it.lowercase() }.toSet()

        // Start from locked/sticky base + Qty = "1"
        var draft = BarcodeSmartParser.createEmptyDraft(sticky)

        // Track fields that already hold non-empty pinned values so we keep locked fields intact
        val protectedLockedFields = ExcelColumn.stickyColumns
            .filter { sticky.isLocked(it) && sticky.valueFor(it).isNotBlank() }
            .toSet()

        // 1. Apply Barcode(s)
        val primaryBarcode = uniqueBarcodes.firstOrNull()
        var barcodeUsedDelimitedParser = false
        if (primaryBarcode != null) {
            val barcodeParsed = BarcodeSmartParser.parse(primaryBarcode, sticky)
            if (barcodeParsed.delimiterUsed != null || barcodeParsed.isKeyValueMode) {
                barcodeUsedDelimitedParser = true
                ExcelColumn.entries.forEach { col ->
                    val parsedVal = barcodeParsed.draft.valueFor(col)
                    if (col in protectedLockedFields) {
                        draft = draft.withValue(col, sticky.valueFor(col))
                    } else if (parsedVal.isNotBlank()) {
                        draft = draft.withValue(col, parsedVal)
                    }
                }
            } else {
                draft = draft.copy(code = primaryBarcode)
            }
        }

        // 2. Clean, filter, and parse OCR lines
        val usedOcrLines = mutableListOf<String>()
        val ignoredOcrLines = mutableListOf<String>()
        val candidateProjectLines = mutableListOf<String>()
        var ocrFieldsMapped = 0

        val uniqueOcrLines = rawOcrLines
            .flatMap { it.split('\n', '\r') }
            .map { normalizeOcrLine(it) }
            .filter { it.isNotEmpty() }
            .distinct()

        uniqueOcrLines.forEach { line ->
            val lower = line.lowercase()
            when {
                isIgnoredBrandOrNoise(line, lower, barcodeSetLower) -> {
                    ignoredOcrLines.add(line)
                }

                // Skip printed duplicate digits of the barcode number
                PURE_DIGITS_REGEX.matches(line) -> {
                    if (draft.code.isBlank() && line.length >= 5) {
                        draft = draft.copy(code = line)
                        usedOcrLines.add(line)
                        ocrFieldsMapped++
                    } else {
                        ignoredOcrLines.add(line)
                    }
                }

                else -> {
                    val qtyMatch = QTY_REGEX.find(line)
                    if (qtyMatch != null) {
                        val qtyVal = qtyMatch.groupValues[1]
                        if (draft.qty.isBlank() || draft.qty == "1") {
                            draft = draft.copy(qty = qtyVal)
                            ocrFieldsMapped++
                        }
                        usedOcrLines.add(line)
                        return@forEach
                    }

                    val normalizedForMatch = line.replace(SPACED_HYPHEN_REGEX, "-")

                    val sizeItemMatch = SIZE_ITEM_REGEX.matchEntire(normalizedForMatch)
                    if (sizeItemMatch != null) {
                        var matchedAny = false
                        val width = sizeItemMatch.groupValues[1]
                        val item = sizeItemMatch.groupValues[2]
                        val height = sizeItemMatch.groupValues[3]

                        if (draft.widthX.isBlank()) {
                            draft = draft.copy(widthX = width)
                            ocrFieldsMapped++
                            matchedAny = true
                        }
                        if (draft.item.isBlank()) {
                            draft = draft.copy(item = item)
                            ocrFieldsMapped++
                            matchedAny = true
                        }
                        if (draft.heightX.isBlank()) {
                            draft = draft.copy(heightX = height)
                            ocrFieldsMapped++
                            matchedAny = true
                        }
                        if (matchedAny || !barcodeUsedDelimitedParser) {
                            usedOcrLines.add(normalizedForMatch)
                        }
                        return@forEach
                    }

                    val ipoLotMatch = IPO_LOT_REGEX.matchEntire(normalizedForMatch)
                    if (ipoLotMatch != null) {
                        val ipo = ipoLotMatch.groupValues[1]
                        val lot = ipoLotMatch.groupValues[2]
                        var matchedAny = false
                        if (ExcelColumn.IPO !in protectedLockedFields && draft.ipo.isBlank()) {
                            draft = draft.copy(ipo = ipo)
                            ocrFieldsMapped++
                            matchedAny = true
                        }
                        if (ExcelColumn.LOT !in protectedLockedFields && draft.lot.isBlank()) {
                            draft = draft.copy(lot = lot)
                            ocrFieldsMapped++
                            matchedAny = true
                        }
                        if (matchedAny || !barcodeUsedDelimitedParser) {
                            usedOcrLines.add(normalizedForMatch)
                        }
                        return@forEach
                    }

                    // Keep candidate project/name lines (e.g., GODREJ EWS-OP11)
                    if (normalizedForMatch.contains('-') && HAS_ALNUM_REGEX.containsMatchIn(normalizedForMatch)) {
                        candidateProjectLines.add(normalizedForMatch)
                    } else if (HAS_ALNUM_REGEX.containsMatchIn(line) && line.length >= 4) {
                        // Single project text without hyphen — only keep as fallback if Names is empty
                        candidateProjectLines.add(line)
                    } else {
                        ignoredOcrLines.add(line)
                    }
                }
            }
        }

        // 3. Parse project/name line (prefer lines containing '-', e.g., "GODREJ EWS-OP11")
        val bestProjectLine = candidateProjectLines
            .sortedByDescending { if (it.contains('-')) 100 + it.length else it.length }
            .firstOrNull()

        if (bestProjectLine != null) {
            if (bestProjectLine.contains('-')) {
                val rawParts = bestProjectLine.split('-').map { it.trim() }.filter { it.isNotEmpty() }
                val (mergedParts, _) = BarcodeSmartParser.mergeInternalHyphens(rawParts)
                val projectName = mergedParts.getOrNull(0).orEmpty()
                val blockOrPallet = mergedParts.drop(1).joinToString("-")

                var matchedAny = false
                if (projectName.isNotEmpty() &&
                    ExcelColumn.NAMES !in protectedLockedFields &&
                    draft.names.isBlank()
                ) {
                    draft = draft.copy(names = projectName)
                    ocrFieldsMapped++
                    matchedAny = true
                }
                if (blockOrPallet.isNotEmpty() &&
                    ExcelColumn.BLOCKNAME !in protectedLockedFields &&
                    draft.blockName.isBlank()
                ) {
                    draft = draft.copy(blockName = blockOrPallet)
                    ocrFieldsMapped++
                    matchedAny = true
                }
                if (matchedAny || !barcodeUsedDelimitedParser) {
                    usedOcrLines.add(bestProjectLine)
                }
            } else if (ExcelColumn.NAMES !in protectedLockedFields && draft.names.isBlank()) {
                draft = draft.copy(names = bestProjectLine)
                ocrFieldsMapped++
                usedOcrLines.add(bestProjectLine)
            }
        }

        // Ensure Qty defaults to "1"
        if (draft.qty.isBlank()) {
            draft = draft.copy(qty = "1")
        }

        // Build clear preview summary
        val summaryParts = mutableListOf<String>()
        if (uniqueBarcodes.isNotEmpty()) {
            val dupNote = if (cleanedBarcodes.size > uniqueBarcodes.size) {
                " (${cleanedBarcodes.size}x → ${uniqueBarcodes.size})"
            } else ""
            summaryParts.add("Barcode$dupNote")
        }
        if (usedOcrLines.isNotEmpty()) {
            summaryParts.add("${usedOcrLines.size} OCR line(s)")
        }
        if (protectedLockedFields.isNotEmpty()) {
            summaryParts.add("${protectedLockedFields.size} pinned kept")
        }
        val summaryText = if (summaryParts.isEmpty()) {
            "No barcode or label text detected"
        } else {
            summaryParts.joinToString(" + ")
        }

        val combinedRaw = buildString {
            if (uniqueBarcodes.isNotEmpty()) {
                append(uniqueBarcodes.joinToString(", "))
            }
            if (usedOcrLines.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append(usedOcrLines.joinToString(" | "))
            }
        }.ifBlank { rawOcrLines.firstOrNull().orEmpty() }

        return DualScanResult(
            draft = draft.copy(
                rawScanText = combinedRaw.ifBlank { null },
                parseSummary = summaryText
            ),
            uniqueBarcodes = uniqueBarcodes,
            rawBarcodeCount = cleanedBarcodes.size,
            usedOcrLines = usedOcrLines,
            ignoredOcrLines = ignoredOcrLines,
            ocrFieldsMapped = ocrFieldsMapped,
            summaryText = summaryText
        )
    }

    private fun normalizeOcrLine(raw: String): String {
        return raw
            .replace(UNICODE_DASH_REGEX, "-")
            .replace(LEADING_TRAILING_NOISE, "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    private fun isIgnoredBrandOrNoise(
        line: String,
        lower: String,
        barcodeSetLower: Set<String>
    ): Boolean {
        if (lower in barcodeSetLower) return true
        if (IGNORED_PHRASES.any { lower.contains(it) }) return true
        if (!HAS_ALNUM_REGEX.containsMatchIn(line)) return true
        // Filter very short stray marks (e.g., "A", "W", "1", "—") that aren't hyphenated codes
        if (!line.contains('-') && line.length <= 2) return true
        // Filter single-word brand artifacts containing stray punctuation or mostly symbols
        val alnumCount = line.count { it.isLetterOrDigit() }
        if (alnumCount < line.length / 2) return true
        return false
    }
}
