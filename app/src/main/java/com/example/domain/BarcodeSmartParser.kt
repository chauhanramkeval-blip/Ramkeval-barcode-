package com.example.domain

import com.example.data.ExcelColumn
import com.example.data.ScanDraft
import com.example.data.StickyFieldState

/**
 * Smart parser for 1D/2D barcode & QR payloads.
 *
 * Supports:
 * 1. Delimited positional payloads using `|`, `;`, `,`, or `/` (auto-detected)
 * 2. Key-Value delimited payloads (e.g., `CODE=20311927|LOT=L3|QTY=2`)
 * 3. Single-value payloads mapped directly into `CODE`
 *
 * Automatically merges sticky/locked field values and defaults `Qty` to `"1"`.
 */
object BarcodeSmartParser {

    private val DELIMITERS = listOf('|', ';', ',', '/')

    data class ParseResult(
        val draft: ScanDraft,
        val delimiterUsed: Char?,
        val fieldsMappedCount: Int,
        val isKeyValueMode: Boolean
    )

    fun parse(rawInput: String, sticky: StickyFieldState): ParseResult {
        val trimmed = rawInput.trim().replace("\r\n", "|").replace("\n", "|")

        // Base draft pre-seeded with sticky/locked values and Qty = "1"
        var draft = createEmptyDraft(sticky).copy(
            rawScanText = rawInput.trim()
        )

        if (trimmed.isEmpty()) {
            return ParseResult(
                draft = draft.copy(parseSummary = null),
                delimiterUsed = null,
                fieldsMappedCount = 0,
                isKeyValueMode = false
            )
        }

        // Choose delimiter with the best split count (prioritizing |, ;, ,, /)
        val bestDelimiter = DELIMITERS
            .map { delim -> delim to trimmed.count { it == delim } }
            .filter { it.second > 0 }
            .maxWithOrNull(compareBy<Pair<Char, Int>> { it.second }.thenBy { -DELIMITERS.indexOf(it.first) })
            ?.first

        if (bestDelimiter == null) {
            // Single value: check if it's a single KEY=VALUE pair, else map to CODE
            val kvMatch = parseKeyValue(trimmed)
            if (kvMatch != null) {
                draft = draft.withValue(kvMatch.first, kvMatch.second)
                    .copy(parseSummary = "Mapped ${kvMatch.first.header}")
                return ParseResult(draft, null, 1, isKeyValueMode = true)
            }

            draft = draft.copy(
                code = trimmed,
                qty = draft.qty.ifBlank { "1" },
                parseSummary = "Single value mapped to CODE"
            )
            return ParseResult(draft, null, 1, isKeyValueMode = false)
        }

        val tokens = trimmed.split(bestDelimiter).map { it.trim() }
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
            isKvMode -> "Mapped $mappedCount named field(s) via \"$bestDelimiter\""
            kvCount > 0 -> "Mapped $mappedCount field(s) (mixed) via \"$bestDelimiter\""
            else -> "Auto-split $mappedCount field(s) via \"$bestDelimiter\""
        }

        return ParseResult(
            draft = draft.copy(parseSummary = summary),
            delimiterUsed = bestDelimiter,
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
