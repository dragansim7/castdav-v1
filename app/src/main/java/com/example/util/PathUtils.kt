package com.example.util

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class FolderStats(
    val exists: Boolean,
    val readable: Boolean,
    val videoCount: Int,
    val fileCount: Int,
    val totalBytes: Long,
    val truncated: Boolean = false,
)

object PathUtils {

    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "m4v", "mkv", "avi", "mov", "webm",
        "ts", "m2ts", "mts", "wmv", "flv", "3gp",
        "ogv", "mpg", "mpeg", "vob", "iso",
    )

    private val MIME_TYPES = mapOf(
        // Video
        "mp4" to "video/mp4",
        "m4v" to "video/x-m4v",
        "mkv" to "video/x-matroska",
        "avi" to "video/x-msvideo",
        "mov" to "video/quicktime",
        "webm" to "video/webm",
        "ts" to "video/mp2t",
        "m2ts" to "video/mp2t",
        "mts" to "video/mp2t",
        "wmv" to "video/x-ms-wmv",
        "flv" to "video/x-flv",
        "3gp" to "video/3gpp",
        "ogv" to "video/ogg",
        "mpg" to "video/mpeg",
        "mpeg" to "video/mpeg",
        "vob" to "video/dvd",
        // Subtitles
        "srt" to "application/x-subrip",
        "ass" to "text/x-ssa",
        "ssa" to "text/x-ssa",
        "vtt" to "text/vtt",
        "sub" to "text/plain",
        "sup" to "application/octet-stream",
        "idx" to "text/plain",
        // Audio
        "mp3" to "audio/mpeg",
        "flac" to "audio/flac",
        "aac" to "audio/aac",
        "m4a" to "audio/mp4",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "ac3" to "audio/ac3",
        "dts" to "audio/vnd.dts",
        // Images / Metadata
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "nfo" to "text/plain; charset=utf-8",
        "txt" to "text/plain; charset=utf-8",
    )

    private val HTTP_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.RFC_1123_DATE_TIME

    /**
     * Decodes a URI path using strict RFC 3986 percent-decoding.
     * Unlike java.net.URLDecoder, literal '+' characters are preserved as '+'.
     */
    fun decodeUriPath(rawUri: String): String {
        val withoutQuery = rawUri.substringBefore('?').substringBefore('#')
        val out = ByteArrayOutputStream(withoutQuery.length)
        var i = 0
        while (i < withoutQuery.length) {
            val ch = withoutQuery[i]
            if (ch == '%' && i + 2 < withoutQuery.length) {
                val hi = hexDigit(withoutQuery[i + 1])
                val lo = hexDigit(withoutQuery[i + 2])
                if (hi >= 0 && lo >= 0) {
                    out.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            val encoded = ch.toString().toByteArray(StandardCharsets.UTF_8)
            out.write(encoded)
            i++
        }
        return String(out.toByteArray(), StandardCharsets.UTF_8)
    }

    /**
     * Encodes a single path segment using RFC 3986 unreserved characters.
     * Spaces become '%20', '+' becomes '%2B', brackets and Unicode are percent-encoded.
     */
    fun encodePathSegment(segment: String): String {
        val bytes = segment.toByteArray(StandardCharsets.UTF_8)
        val sb = StringBuilder(bytes.size * 2)
        for (raw in bytes) {
            val b = raw.toInt() and 0xFF
            if (isUnreserved(b)) {
                sb.append(b.toChar())
            } else {
                sb.append('%')
                sb.append(HEX_CHARS[b ushr 4])
                sb.append(HEX_CHARS[b and 0x0F])
            }
        }
        return sb.toString()
    }

    /**
     * Encodes a normalized relative path (e.g. "4K Movies/Dune+Part [2].mkv") into a WebDAV href
     * starting with "/" and ending with "/" when [isDirectory] is true.
     */
    fun buildHref(relativePath: String, isDirectory: Boolean): String {
        val trimmed = relativePath.trim('/')
        if (trimmed.isEmpty()) return "/"
        val encoded = trimmed
            .split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/") { encodePathSegment(it) }
        return if (isDirectory) "/$encoded/" else "/$encoded"
    }

    /**
     * Safely resolves [decodedRequestPath] beneath [rootDir].
     * Returns null if the path contains null bytes or attempts directory traversal outside [rootDir].
     */
    fun resolveSafeFile(rootDir: File, decodedRequestPath: String): File? {
        if (decodedRequestPath.indexOf('\u0000') >= 0) return null
        val normalizedRelative = decodedRequestPath
            .replace('\\', '/')
            .trimStart('/')

        val rootCanonical = try {
            rootDir.canonicalFile
        } catch (_: Exception) {
            return null
        }

        val candidate = if (normalizedRelative.isEmpty()) {
            rootCanonical
        } else {
            File(rootCanonical, normalizedRelative)
        }

        val candidateCanonical = try {
            candidate.canonicalFile
        } catch (_: Exception) {
            return null
        }

        val rootPath = rootCanonical.toPath().normalize()
        val candidatePath = candidateCanonical.toPath().normalize()
        return if (candidatePath.startsWith(rootPath)) candidateCanonical else null
    }

    /**
     * Returns the normalized relative path of [target] inside [rootDir] using forward slashes.
     */
    fun relativePathFromRoot(rootDir: File, target: File): String {
        val rootPath = rootDir.canonicalFile.toPath().normalize()
        val targetPath = target.canonicalFile.toPath().normalize()
        if (!targetPath.startsWith(rootPath)) return ""
        val rel = rootPath.relativize(targetPath).toString().replace(File.separatorChar, '/')
        return if (rel == ".") "" else rel
    }

    fun getMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return MIME_TYPES[ext] ?: "application/octet-stream"
    }

    fun isVideoFile(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in VIDEO_EXTENSIONS
    }

    fun formatHttpDate(epochMillis: Long): String {
        val instant = Instant.ofEpochMilli(epochMillis.coerceAtLeast(0L))
        return ZonedDateTime.ofInstant(instant, ZoneOffset.UTC).format(HTTP_DATE_FORMATTER)
    }

    fun generateEtag(file: File): String {
        val tag = "${file.length().toString(16)}-${file.lastModified().toString(16)}"
        return "\"$tag\""
    }

    fun scanFolderStats(rootPath: String, maxFiles: Int = 5_000): FolderStats {
        val root = File(rootPath)
        if (!root.exists() || !root.isDirectory) {
            return FolderStats(exists = false, readable = false, videoCount = 0, fileCount = 0, totalBytes = 0L)
        }
        if (!root.canRead()) {
            return FolderStats(exists = true, readable = false, videoCount = 0, fileCount = 0, totalBytes = 0L)
        }
        var videoCount = 0
        var fileCount = 0
        var totalBytes = 0L
        var truncated = false
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.addLast(root to 0)
        while (stack.isNotEmpty()) {
            val (dir, depth) = stack.removeLast()
            val children = dir.listFiles() ?: continue
            for (child in children) {
                if (child.name.startsWith(".")) continue
                if (child.isDirectory) {
                    if (depth < 6) {
                        stack.addLast(child to (depth + 1))
                    }
                } else if (child.isFile) {
                    fileCount++
                    totalBytes += child.length()
                    if (isVideoFile(child.name)) videoCount++
                    if (fileCount >= maxFiles) {
                        truncated = true
                        return FolderStats(
                            exists = true,
                            readable = true,
                            videoCount = videoCount,
                            fileCount = fileCount,
                            totalBytes = totalBytes,
                            truncated = truncated,
                        )
                    }
                }
            }
        }
        return FolderStats(
            exists = true,
            readable = true,
            videoCount = videoCount,
            fileCount = fileCount,
            totalBytes = totalBytes,
            truncated = truncated,
        )
    }

    private fun isUnreserved(b: Int): Boolean =
        (b in 'A'.code..'Z'.code) ||
            (b in 'a'.code..'z'.code) ||
            (b in '0'.code..'9'.code) ||
            b == '-'.code || b == '_'.code || b == '.'.code || b == '~'.code

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()
}
