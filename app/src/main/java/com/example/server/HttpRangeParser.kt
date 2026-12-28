package com.example.server

sealed interface ByteRangeResult {
    data class Full(val totalSize: Long) : ByteRangeResult
    data class Partial(val start: Long, val endInclusive: Long, val totalSize: Long) : ByteRangeResult {
        val length: Long get() = (endInclusive - start) + 1L
        val contentRangeHeader: String get() = "bytes $start-$endInclusive/$totalSize"
    }
    data class Unsatisfiable(val totalSize: Long) : ByteRangeResult {
        val contentRangeHeader: String get() = "bytes */$totalSize"
    }
}

object HttpRangeParser {

    /**
     * Parses a single HTTP byte Range header against [totalSize].
     * Supports:
     *  - `bytes=start-end`
     *  - `bytes=start-`
     *  - `bytes=-suffix`
     */
    fun parse(rangeHeader: String?, totalSize: Long): ByteRangeResult {
        if (rangeHeader.isNullOrBlank()) {
            return ByteRangeResult.Full(totalSize)
        }
        val trimmed = rangeHeader.trim()
        if (!trimmed.startsWith("bytes=", ignoreCase = true)) {
            return ByteRangeResult.Full(totalSize)
        }
        if (totalSize <= 0L) {
            return ByteRangeResult.Unsatisfiable(totalSize)
        }

        // Only support single-range requests; take first range spec if comma-separated
        val spec = trimmed.substring(6).trim().substringBefore(',').trim()
        val dashIndex = spec.indexOf('-')
        if (dashIndex < 0) {
            return ByteRangeResult.Unsatisfiable(totalSize)
        }

        val startPart = spec.substring(0, dashIndex).trim()
        val endPart = spec.substring(dashIndex + 1).trim()

        return try {
            when {
                // Suffix range: bytes=-500
                startPart.isEmpty() && endPart.isNotEmpty() -> {
                    val suffix = endPart.toLong()
                    if (suffix <= 0L) {
                        ByteRangeResult.Unsatisfiable(totalSize)
                    } else {
                        val start = (totalSize - suffix).coerceAtLeast(0L)
                        ByteRangeResult.Partial(start, totalSize - 1L, totalSize)
                    }
                }
                // Open-ended range: bytes=1024-
                startPart.isNotEmpty() && endPart.isEmpty() -> {
                    val start = startPart.toLong()
                    if (start < 0L || start >= totalSize) {
                        ByteRangeResult.Unsatisfiable(totalSize)
                    } else {
                        ByteRangeResult.Partial(start, totalSize - 1L, totalSize)
                    }
                }
                // Explicit range: bytes=0-1023
                startPart.isNotEmpty() && endPart.isNotEmpty() -> {
                    val start = startPart.toLong()
                    val requestedEnd = endPart.toLong()
                    if (start < 0L || start >= totalSize || requestedEnd < start) {
                        ByteRangeResult.Unsatisfiable(totalSize)
                    } else {
                        val end = requestedEnd.coerceAtMost(totalSize - 1L)
                        ByteRangeResult.Partial(start, end, totalSize)
                    }
                }
                else -> ByteRangeResult.Unsatisfiable(totalSize)
            }
        } catch (_: NumberFormatException) {
            ByteRangeResult.Unsatisfiable(totalSize)
        }
    }
}
