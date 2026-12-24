package com.paperx.pdfeditor.util

/**
 * Parses 1-indexed human page range strings like "1-3, 5, 7-9" into ordered, unique 0-indexed pages.
 */
object PageRangeParser {
    sealed interface ParseResult {
        data class Success(val zeroBasedPages: List<Int>) : ParseResult
        data class Error(val message: String) : ParseResult
    }

    fun parse(input: String, totalPages: Int): ParseResult {
        if (totalPages <= 0) return ParseResult.Error("Document has no pages.")
        val cleaned = input.trim()
        if (cleaned.isEmpty()) return ParseResult.Error("Enter at least one page number (e.g., 1-3, 5).")

        val result = LinkedHashSet<Int>()
        val segments = cleaned.split(",")
        for (rawSegment in segments) {
            val segment = rawSegment.trim()
            if (segment.isEmpty()) return ParseResult.Error("Remove extra commas in your page range.")
            if (segment.contains("-")) {
                val bounds = segment.split("-")
                if (bounds.size != 2) return ParseResult.Error("Invalid range \"$segment\". Use start-end like 2-5.")
                val start = bounds[0].trim().toIntOrNull()
                val end = bounds[1].trim().toIntOrNull()
                if (start == null || end == null) {
                    return ParseResult.Error("Invalid numbers in range \"$segment\".")
                }
                if (start < 1 || end < 1 || start > totalPages || end > totalPages) {
                    return ParseResult.Error("Range \"$segment\" is outside 1–$totalPages.")
                }
                if (start > end) {
                    return ParseResult.Error("Start page cannot exceed end page in \"$segment\".")
                }
                for (page in start..end) result.add(page - 1)
            } else {
                val page = segment.toIntOrNull()
                    ?: return ParseResult.Error("Invalid page number \"$segment\".")
                if (page < 1 || page > totalPages) {
                    return ParseResult.Error("Page $page is outside 1–$totalPages.")
                }
                result.add(page - 1)
            }
        }
        return if (result.isEmpty()) {
            ParseResult.Error("No valid pages selected.")
        } else {
            ParseResult.Success(result.toList())
        }
    }
}
