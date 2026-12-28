package com.example.util

import java.io.File

object XmlUtils {

    fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    // Strip invalid XML 1.0 control characters so TV clients never choke on parsing
                    val code = ch.code
                    val valid = code == 0x9 || code == 0xA || code == 0xD ||
                        (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
                    if (valid) sb.append(ch)
                }
            }
        }
        return sb.toString()
    }

    fun buildPropfindXml(
        rootDir: File,
        target: File,
        includeChildren: Boolean,
    ): String {
        val sb = StringBuilder(1024)
        sb.append("""<?xml version="1.0" encoding="utf-8"?>""")
        sb.append('\n')
        sb.append("""<D:multistatus xmlns:D="DAV:">""")
        sb.append('\n')

        appendResourceEntry(sb, rootDir, target)

        if (includeChildren && target.isDirectory) {
            val children = target.listFiles()
                ?.filter { !it.name.startsWith(".") }
                ?.sortedWith(
                    compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })
                )
                .orEmpty()
            for (child in children) {
                appendResourceEntry(sb, rootDir, child)
            }
        }

        sb.append("</D:multistatus>\n")
        return sb.toString()
    }

    private fun appendResourceEntry(
        sb: StringBuilder,
        rootDir: File,
        file: File,
    ) {
        val isDir = file.isDirectory
        val relPath = PathUtils.relativePathFromRoot(rootDir, file)
        val href = PathUtils.buildHref(relPath, isDirectory = isDir)
        val displayName = if (relPath.isEmpty()) "CastDAV" else file.name
        val lastModified = PathUtils.formatHttpDate(file.lastModified())

        sb.append("  <D:response>\n")
        sb.append("    <D:href>").append(escapeXml(href)).append("</D:href>\n")
        sb.append("    <D:propstat>\n")
        sb.append("      <D:prop>\n")
        sb.append("        <D:displayname>").append(escapeXml(displayName)).append("</D:displayname>\n")
        if (isDir) {
            sb.append("        <D:resourcetype><D:collection/></D:resourcetype>\n")
            sb.append("        <D:getlastmodified>").append(escapeXml(lastModified)).append("</D:getlastmodified>\n")
        } else {
            val mimeType = PathUtils.getMimeType(file.name)
            sb.append("        <D:resourcetype/>\n")
            sb.append("        <D:getcontentlength>").append(file.length()).append("</D:getcontentlength>\n")
            sb.append("        <D:getcontenttype>").append(escapeXml(mimeType)).append("</D:getcontenttype>\n")
            sb.append("        <D:getlastmodified>").append(escapeXml(lastModified)).append("</D:getlastmodified>\n")
            sb.append("        <D:getetag>").append(escapeXml(PathUtils.generateEtag(file))).append("</D:getetag>\n")
        }
        sb.append("      </D:prop>\n")
        sb.append("      <D:status>HTTP/1.1 200 OK</D:status>\n")
        sb.append("    </D:propstat>\n")
        sb.append("  </D:response>\n")
    }
}
