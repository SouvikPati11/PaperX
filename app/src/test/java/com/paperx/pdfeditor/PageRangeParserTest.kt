package com.paperx.pdfeditor

import com.paperx.pdfeditor.util.FormatUtils
import com.paperx.pdfeditor.util.PageRangeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRangeParserTest {

    @Test
    fun `parses valid ranges and single pages uniquely in order`() {
        val res = PageRangeParser.parse("1-3, 5, 2, 7-8", totalPages = 10)
        assertTrue(res is PageRangeParser.ParseResult.Success)
        assertEquals(listOf(0, 1, 2, 4, 6, 7), (res as PageRangeParser.ParseResult.Success).zeroBasedPages)
    }

    @Test
    fun `rejects out of bounds page`() {
        val res = PageRangeParser.parse("1, 12", totalPages = 5)
        assertTrue(res is PageRangeParser.ParseResult.Error)
    }

    @Test
    fun `rejects reversed range`() {
        val res = PageRangeParser.parse("4-2", totalPages = 5)
        assertTrue(res is PageRangeParser.ParseResult.Error)
    }

    @Test
    fun `rejects blank input and malformed characters`() {
        assertTrue(PageRangeParser.parse("   ", totalPages = 5) is PageRangeParser.ParseResult.Error)
        assertTrue(PageRangeParser.parse("1-a", totalPages = 5) is PageRangeParser.ParseResult.Error)
        assertTrue(PageRangeParser.parse("1,,3", totalPages = 5) is PageRangeParser.ParseResult.Error)
    }

    @Test
    fun `sanitizes pdf filenames safely`() {
        assertEquals("My_Report.pdf", FormatUtils.sanitizePdfFileName("My/Report"))
        assertEquals("Invoice.pdf", FormatUtils.sanitizePdfFileName("Invoice.pdf"))
        assertEquals("Document.pdf", FormatUtils.sanitizePdfFileName("   "))
    }

    @Test
    fun `formats file sizes and compression percentage`() {
        assertEquals("512 B", FormatUtils.formatFileSize(512))
        assertEquals("2 KB", FormatUtils.formatFileSize(2048))
        assertEquals("2.0 MB", FormatUtils.formatFileSize(2L * 1024 * 1024))
        assertEquals(40, FormatUtils.percentageSaved(1000, 600))
    }
}
