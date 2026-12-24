package com.paperx.pdfeditor.util

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object FormatUtils {
    fun formatFileSize(bytes: Long): String {
        if (bytes < 0) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatTimestamp(timestampMs: Long): String {
        if (timestampMs <= 0L) return "Unknown"
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = timestampMs }
        val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
        val dateFmt = SimpleDateFormat("MMM d, yyyy", Locale.US)
        return when {
            now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) -> {
                "Today, ${timeFmt.format(Date(timestampMs))}"
            }
            now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR) == 1 -> {
                "Yesterday"
            }
            else -> dateFmt.format(Date(timestampMs))
        }
    }

    fun sanitizePdfFileName(raw: String, fallback: String = "Document"): String {
        val trimmed = raw.trim().removeSuffix(".pdf").removeSuffix(".PDF")
        val cleaned = trimmed.replace(Regex("[\\\\/:*?\"<>|]+"), "_").trim('_', '.', ' ')
        val base = if (cleaned.isBlank()) fallback else cleaned.take(80)
        return "$base.pdf"
    }

    fun percentageSaved(originalBytes: Long, newBytes: Long): Int {
        if (originalBytes <= 0L) return 0
        val saved = ((originalBytes - newBytes).toDouble() / originalBytes.toDouble()) * 100.0
        return saved.toInt().coerceIn(-99, 99)
    }
}
