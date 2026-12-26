package com.aaroui.videodownloader

object EngineDiagnostics {
    fun format(raw: String): String {
        val sanitized = raw
            .replace(Regex("https?://[^\\s<>]+"), "[URL]")
            .replace(Regex("\\u001B\\[[0-9;]*[A-Za-z]"), "")
        val lines = sanitized.lines().map { it.trim() }.filter { it.isNotBlank() }
        val important = lines.filter {
            it.startsWith("ERROR", ignoreCase = true) ||
                it.contains("Exception:", ignoreCase = true) ||
                it.startsWith("Traceback", ignoreCase = true)
        }
        // Prefer actual errors; the age warning must never consume the diagnostic.
        return (if (important.isNotEmpty()) important else lines.takeLast(14))
            .joinToString("\n").take(1800).ifBlank { "Unknown error" }
    }
}
