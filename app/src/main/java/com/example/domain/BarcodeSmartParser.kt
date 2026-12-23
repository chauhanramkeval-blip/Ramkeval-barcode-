package com.example.domain

import com.example.data.ExcelColumn
import com.example.data.ScanDraft
import com.example.data.StickyFieldState

/**
 * Smart parser for 1D/2D barcode & QR payloads.
 *
 * Supports:
 * 1. Delimited payloads using `|`, `;`, `,`, or `/` (auto-detected, mapped to exact 12 Excel columns)
 * 2. Key-Value delimited payloads using `:` or `=` (e.g., `CODE:20311927|LOT=L3`)
 * 3. Hyphen-delimited (`-`) payloads with smart internal hyphen merging (e.g. `RIVERINE T-3`):
 *    1st -> CODE, 2nd -> IPO, 3rd -> Names, 4th -> ITEM, 5th -> HEIGHTX, 6th -> WIDTHX, 7th -> LOT
 * 4. Single-value payloads (including short codes like `10-L3`) mapped directly into `CODE`
 *
 * Preserves locked/sticky field values when absent from the barcode and defaults `Qty` to `"1"`.
 */
object BarcodeSmartParser {

    const val SAMPLE_HYPHEN_BARCODE = "22182232-708-RIVERINE T-3-WRB-2450-305-L4"

    private val PRIMARY_DELIMITERS = listOf('|', ';', ',', '/')

    private val HYPHEN_COLUMN_ORDER = listOf(
        ExcelColumn.CODE,
        ExcelColumn.IPO,
        ExcelColumn.NAMES,
        ExcelColumn.ITEM,
        ExcelColumn.HEIGHTX,
        ExcelColumn.WIDTHX,
        ExcelColumn.LOT
    )

    private val INTERNAL_NAME_PREFIX_REGEX = Regex(".*\\s[A-Za-z]$")
    private val SINGLE_DIGIT_REGEX = Regex("^\\d$")

    data class ParseResult(
        val draft: ScanDraft,
        val delimiterUsed: Char?,
        val fieldsMappedCount: Int,
        val isKeyValueMode: Boolean,
        val mergedHyphenTokens: List<String> = emptyList()
    )

    fun parse(rawInput: String, sticky: StickyFieldState): ParseResult {
        val cleanedRaw = rawInput.trim()
        val normalized = cleanedRaw.replace("\r\n", "|").replace("\n", "|")

        // Base draft pre-seeded with sticky/locked values and Qty = "1"
        var draft = createEmptyDraft(sticky).copy(
            rawScanText = cleanedRaw
        )

        if (normalized.isEmpty()) {
            return ParseResult(
                draft = draft.copy(parseSummary = null),
                delimiterUsed = null,
                fieldsMappedCount = 0,
                isKeyValueMode = false
            )
        }

        // 1. Check primary delimiters first (|, ;, ,, /) so internal hyphens like 10-L3 stay intact
        val bestDelimiter = PRIMARY_DELIMITERS
            .map { delim -> delim to normalized.count { it == delim } }
            .filter { it.second > 0 }
            .maxWithOrNull(
                compareBy<Pair<Char, Int>> { it.second }
                    .thenBy { -PRIMARY_DELIMITERS.indexOf(it.first) }
            )
            ?.first

        if (bestDelimiter != null) {
            return parseWithPrimaryDelimiter(normalized, bestDelimiter, draft)
        }

        // 2. Check single key:value or key=value payload
        val singleKv = parseKeyValue(normalized)
        if (singleKv != null && singleKv.second.isNotEmpty()) {
            draft = draft.withValue(singleKv.first, singleKv.second)
                .copy(parseSummary = "Mapped ${singleKv.first.header}")
            return ParseResult(draft, null, 1, isKeyValueMode = true)
        }

        // 3. Hyphen-delimited barcode rule (e.g., 22182232-708-RIVERINE T-3-WRB-2450-305-L4)
        if (normalized.contains('-')) {
            val rawParts = normalized.split('-').map { it.trim() }
            val (mergedParts, mergedNames) = mergeInternalHyphens(rawParts)
            val nonBlankParts = mergedParts.count { it.isNotEmpty() }

            // Require at least 3 merged segments so short single codes like "10-L3" remain in CODE
            if (mergedParts.size >= 3 && nonBlankParts >= 2) {
                var mappedCount = 0
                mergedParts.forEachIndexed { idx, token ->
                    if (token.isEmpty()) return@forEachIndexed
                    val targetCol = HYPHEN_COLUMN_ORDER.getOrNull(idx)
                    if (targetCol != null) {
                        draft = draft.withValue(targetCol, token)
                        mappedCount++
                    }
                }
                if (draft.qty.isBlank()) {
                    draft = draft.copy(qty = "1")
                }
                val summary = if (mergedNames.isNotEmpty()) {
                    "Auto-split $mappedCount field(s) via \"-\" (kept ${mergedNames.joinToString(", ")})"
                } else {
                    "Auto-split $mappedCount field(s) via \"-\""
                }
                return ParseResult(
                    draft = draft.copy(parseSummary = summary),
                    delimiterUsed = '-',
                    fieldsMappedCount = mappedCount,
                    isKeyValueMode = false,
                    mergedHyphenTokens = mergedNames
                )
            }
        }

        // 4. Single value fallback: place into CODE and preserve all locked/sticky fields
        draft = draft.copy(
            code = normalized,
            qty = draft.qty.ifBlank { "1" },
            parseSummary = "Single value mapped to CODE"
        )
        return ParseResult(draft, null, 1, isKeyValueMode = false)
    }

    /**
     * Merges internal hyphens in project/tower names split by '-', such as:
     * ["RIVERINE T", "3"] -> ["RIVERINE T-3"]
     */
    internal fun mergeInternalHyphens(rawParts: List<String>): Pair<List<String>, List<String>> {
        val merged = mutableListOf<String>()
        val mergedExamples = mutableListOf<String>()
        var i = 0
        while (i < rawParts.size) {
            val current = rawParts[i]
            val next = rawParts.getOrNull(i + 1)
            val shouldMerge = next != null &&
                (current.endsWith(" T", ignoreCase = true) || INTERNAL_NAME_PREFIX_REGEX.matches(current)) &&
                SINGLE_DIGIT_REGEX.matches(next)

            if (shouldMerge) {
                val combined = "$current-$next"
                merged.add(combined)
                mergedExamples.add(combined)
                i += 2
            } else {
                merged.add(current)
                i += 1
            }
        }
        return merged to mergedExamples
    }

    private fun parseWithPrimaryDelimiter(
        normalized: String,
        delimiter: Char,
        initialDraft: ScanDraft
    ): ParseResult {
        var draft = initialDraft
        val tokens = normalized.split(delimiter).map { it.trim() }
        val columns = ExcelColumn.entries
        var mappedCount = 0
        var kvCount = 0

        tokens.forEachIndexed { idx, token ->
            if (token.isEmpty()) return@forEachIndexed
            val kv = parseKeyValue(token)
            if (kv != null) {
                if (kv.second.isNotEmpty()) {
                    draft = draft.withValue(kv.first, kv.second)
                    mappedCount++
                }
                kvCount++
            } else if (idx < columns.size) {
                draft = draft.withValue(columns[idx], token)
                mappedCount++
            }
        }

        val isKvMode = kvCount > 0 && kvCount >= (tokens.count { it.isNotEmpty() } + 1) / 2
        if (draft.qty.isBlank()) {
            draft = draft.copy(qty = "1")
        }

        val summary = when {
            isKvMode -> "Mapped $mappedCount named field(s) via \"$delimiter\""
            kvCount > 0 -> "Mapped $mappedCount field(s) (mixed) via \"$delimiter\""
            else -> "Auto-split $mappedCount field(s) via \"$delimiter\""
        }

        return ParseResult(
            draft = draft.copy(parseSummary = summary),
            delimiterUsed = delimiter,
            fieldsMappedCount = mappedCount,
            isKeyValueMode = isKvMode
        )
    }

    fun createEmptyDraft(sticky: StickyFieldState): ScanDraft {
        var draft = ScanDraft(qty = "1")
        ExcelColumn.stickyColumns.forEach { col ->
            if (sticky.isLocked(col)) {
                draft = draft.withValue(col, sticky.valueFor(col))
            }
        }
        return draft
    }

    private fun parseKeyValue(token: String): Pair<ExcelColumn, String>? {
        val separatorIndex = when {
            token.contains('=') -> token.indexOf('=')
            token.contains(':') && !token.contains("://") -> token.indexOf(':')
            else -> -1
        }
        if (separatorIndex <= 0) return null
        val key = token.substring(0, separatorIndex).trim()
        val value = token.substring(separatorIndex + 1).trim()
        val column = ExcelColumn.fromKey(key) ?: return null
        return column to value
    }
}
