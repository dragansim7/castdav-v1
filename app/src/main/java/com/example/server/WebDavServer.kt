package com.example.server

import com.example.data.ServerConfig
import com.example.util.NetworkUtils
import com.example.util.PathUtils
import com.example.util.XmlUtils
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.withCharset
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.httpMethod
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.response.respondText
import io.ktor.utils.io.ClosedWriteChannelException
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64

interface WebDavEventListener {
    fun onRequestLogged(
        method: String,
        statusCode: Int?,
        path: String,
        detail: String = "",
        isError: Boolean = false,
    )

    fun onStreamStarted(displayName: String)
    fun onStreamFinished()
}

/**
 * Lightweight, read-only embedded Ktor CIO WebDAV server tuned for direct-play 4K LAN streaming.
 * Uses raw ApplicationCallPipeline interception so non-standard methods (PROPFIND, MKCOL, etc.)
 * and exact percent-encoded URIs (including literal '+' characters) are handled faithfully.
 */
class WebDavServer(
    private val config: ServerConfig,
    private val listener: WebDavEventListener,
) {
    private var engine: EmbeddedServer<*, *>? = null
    private val rootDir: File = File(config.rootPath).canonicalFile

    @Throws(IOException::class)
    fun start() {
        val server = embeddedServer(
            factory = CIO,
            configure = {
                connector {
                    host = "0.0.0.0"
                    port = config.port
                }
                reuseAddress = true
                connectionIdleTimeoutSeconds = 90
            },
        ) {
            intercept(ApplicationCallPipeline.Call) {
                try {
                    handleCall(call)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (ex: Exception) {
                    if (!isBenignDisconnect(ex)) {
                        val method = call.request.httpMethod.value
                        val path = safeDisplayPath(call.request.uri)
                        listener.onRequestLogged(
                            method = method,
                            statusCode = 500,
                            path = path,
                            detail = ex.message ?: ex.javaClass.simpleName,
                            isError = true,
                        )
                        runCatching {
                            call.respondText(
                                text = "Internal Server Error",
                                status = HttpStatusCode.InternalServerError,
                            )
                        }
                    }
                }
                finish()
            }
        }
        server.start(wait = false)
        engine = server
    }

    fun stop() {
        val current = engine ?: return
        engine = null
        runCatching { current.stop(gracePeriodMillis = 400, timeoutMillis = 1500) }
    }

    private suspend fun handleCall(call: ApplicationCall) {
        val method = call.request.httpMethod.value.uppercase()
        val rawUri = call.request.uri
        val decodedPath = PathUtils.decodeUriPath(rawUri)
        val displayPath = if (decodedPath.isEmpty()) "/" else decodedPath

        if (config.authEnabled && !isAuthorized(call.request.headers[HttpHeaders.Authorization])) {
            call.response.header(HttpHeaders.WWWAuthenticate, """Basic realm="OppoWebDAV"""")
            call.respondText(
                text = "Authentication required",
                status = HttpStatusCode.Unauthorized,
            )
            listener.onRequestLogged(method, 401, displayPath, "Auth challenge", isError = true)
            return
        }

        if (method in WRITE_METHODS) {
            call.response.header(HttpHeaders.Allow, ALLOWED_METHODS)
            call.respondText(
                text = "Read-only WebDAV server",
                status = HttpStatusCode.MethodNotAllowed,
            )
            listener.onRequestLogged(method, 405, displayPath, "Read-only", isError = false)
            return
        }

        when (method) {
            "OPTIONS" -> handleOptions(call, displayPath)
            "PROPFIND" -> handlePropfind(call, decodedPath, displayPath)
            "HEAD" -> handleHead(call, decodedPath, displayPath)
            "GET" -> handleGet(call, decodedPath, displayPath)
            else -> {
                call.response.header(HttpHeaders.Allow, ALLOWED_METHODS)
                call.respondText(
                    text = "Method Not Allowed",
                    status = HttpStatusCode.MethodNotAllowed,
                )
                listener.onRequestLogged(method, 405, displayPath, "Unsupported", isError = false)
            }
        }
    }

    private suspend fun handleOptions(call: ApplicationCall, displayPath: String) {
        call.response.header("DAV", "1")
        call.response.header("MS-Author-Via", "DAV")
        call.response.header(HttpHeaders.Allow, ALLOWED_METHODS)
        call.response.header(HttpHeaders.AcceptRanges, "bytes")
        call.respond(HttpStatusCode.OK, "")
        listener.onRequestLogged("OPTIONS", 200, displayPath)
    }

    private suspend fun handlePropfind(
        call: ApplicationCall,
        decodedPath: String,
        displayPath: String,
    ) {
        val target = PathUtils.resolveSafeFile(rootDir, decodedPath)
        if (target == null) {
            call.respondText("Forbidden", status = HttpStatusCode.Forbidden)
            listener.onRequestLogged("PROPFIND", 403, displayPath, "Blocked traversal", isError = true)
            return
        }
        if (!target.exists() || !target.canRead()) {
            call.respondText("Not Found", status = HttpStatusCode.NotFound)
            listener.onRequestLogged("PROPFIND", 404, displayPath, "Missing", isError = true)
            return
        }

        val depthHeader = call.request.headers["Depth"]?.trim()?.lowercase()
        val includeChildren: Boolean
        val note: String
        when (depthHeader) {
            "0" -> {
                includeChildren = false
                note = "Depth: 0"
            }
            null, "", "1" -> {
                includeChildren = true
                note = "Depth: 1"
            }
            "infinity" -> {
                // Safely cap unbounded Depth: infinity to Depth: 1 to protect memory & TV responsiveness
                includeChildren = true
                note = "Depth: infinity (capped to 1)"
            }
            else -> {
                includeChildren = true
                note = "Depth: $depthHeader (capped to 1)"
            }
        }

        val xml = withContext(Dispatchers.IO) {
            XmlUtils.buildPropfindXml(rootDir, target, includeChildren = includeChildren)
        }
        call.response.header("DAV", "1")
        call.respondText(
            text = xml,
            contentType = ContentType.Application.Xml.withCharset(StandardCharsets.UTF_8),
            status = HttpStatusCode.MultiStatus,
        )
        listener.onRequestLogged("PROPFIND", 207, displayPath, note)
    }

    private suspend fun handleHead(
        call: ApplicationCall,
        decodedPath: String,
        displayPath: String,
    ) {
        val target = PathUtils.resolveSafeFile(rootDir, decodedPath)
        if (target == null) {
            call.respond(HttpStatusCode.Forbidden)
            listener.onRequestLogged("HEAD", 403, displayPath, "Blocked traversal", isError = true)
            return
        }
        if (!target.exists() || !target.canRead()) {
            call.respond(HttpStatusCode.NotFound)
            listener.onRequestLogged("HEAD", 404, displayPath, "Missing", isError = true)
            return
        }
        if (target.isDirectory) {
            call.response.header(HttpHeaders.LastModified, PathUtils.formatHttpDate(target.lastModified()))
            call.response.header(HttpHeaders.AcceptRanges, "bytes")
            call.respond(HttpStatusCode.OK)
            listener.onRequestLogged("HEAD", 200, displayPath, "Directory")
            return
        }

        val fileSize = target.length()
        val mimeType = PathUtils.getMimeType(target.name)
        call.response.header(HttpHeaders.AcceptRanges, "bytes")
        call.response.header(HttpHeaders.ContentLength, fileSize.toString())
        call.response.header(HttpHeaders.ContentType, mimeType)
        call.response.header(HttpHeaders.LastModified, PathUtils.formatHttpDate(target.lastModified()))
        call.response.header(HttpHeaders.ETag, PathUtils.generateEtag(target))
        call.respond(HttpStatusCode.OK)
        listener.onRequestLogged("HEAD", 200, displayPath, NetworkUtils.formatBytes(fileSize))
    }

    private suspend fun handleGet(
        call: ApplicationCall,
        decodedPath: String,
        displayPath: String,
    ) {
        val target = PathUtils.resolveSafeFile(rootDir, decodedPath)
        if (target == null) {
            call.respondText("Forbidden", status = HttpStatusCode.Forbidden)
            listener.onRequestLogged("GET", 403, displayPath, "Blocked traversal", isError = true)
            return
        }
        if (!target.exists() || !target.canRead()) {
            call.respondText("Not Found", status = HttpStatusCode.NotFound)
            listener.onRequestLogged("GET", 404, displayPath, "Missing", isError = true)
            return
        }
        if (target.isDirectory) {
            val listing = withContext(Dispatchers.IO) { buildSimpleHtmlListing(target, displayPath) }
            call.respondText(
                text = listing,
                contentType = ContentType.Text.Html.withCharset(StandardCharsets.UTF_8),
                status = HttpStatusCode.OK,
            )
            listener.onRequestLogged("GET", 200, displayPath, "HTML index")
            return
        }

        val totalSize = target.length()
        val rangeHeader = call.request.headers[HttpHeaders.Range]
        val rangeResult = HttpRangeParser.parse(rangeHeader, totalSize)
        val mimeType = PathUtils.getMimeType(target.name)
        val contentType = runCatching { ContentType.parse(mimeType) }
            .getOrElse { ContentType.Application.OctetStream }

        call.response.header(HttpHeaders.AcceptRanges, "bytes")
        call.response.header(HttpHeaders.LastModified, PathUtils.formatHttpDate(target.lastModified()))
        call.response.header(HttpHeaders.ETag, PathUtils.generateEtag(target))

        when (rangeResult) {
            is ByteRangeResult.Unsatisfiable -> {
                call.response.header(HttpHeaders.ContentRange, rangeResult.contentRangeHeader)
                call.respond(HttpStatusCode.RequestedRangeNotSatisfiable)
                listener.onRequestLogged(
                    method = "GET",
                    statusCode = 416,
                    path = displayPath,
                    detail = rangeHeader ?: "Invalid range",
                    isError = true,
                )
            }
            is ByteRangeResult.Full -> {
                listener.onRequestLogged("GET", 200, displayPath, NetworkUtils.formatBytes(totalSize))
                streamFileRange(
                    call = call,
                    file = target,
                    start = 0L,
                    length = totalSize,
                    contentType = contentType,
                    status = HttpStatusCode.OK,
                )
            }
            is ByteRangeResult.Partial -> {
                call.response.header(HttpHeaders.ContentRange, rangeResult.contentRangeHeader)
                val detail = "${NetworkUtils.formatBytes(rangeResult.start)}–${NetworkUtils.formatBytes(rangeResult.endInclusive)}"
                listener.onRequestLogged("GET", 206, displayPath, detail)
                streamFileRange(
                    call = call,
                    file = target,
                    start = rangeResult.start,
                    length = rangeResult.length,
                    contentType = contentType,
                    status = HttpStatusCode.PartialContent,
                )
            }
        }
    }

    private suspend fun streamFileRange(
        call: ApplicationCall,
        file: File,
        start: Long,
        length: Long,
        contentType: ContentType,
        status: HttpStatusCode,
    ) {
        listener.onStreamStarted(file.name)
        try {
            call.respondBytesWriter(
                contentType = contentType,
                status = status,
                contentLength = length,
            ) {
                if (length <= 0L) return@respondBytesWriter
                withContext(Dispatchers.IO) {
                    RandomAccessFile(file, "r").use { raf ->
                        val channel = raf.channel
                        channel.position(start)
                        val chunkArray = ByteArray(STREAM_BUFFER_BYTES)
                        val byteBuffer = ByteBuffer.wrap(chunkArray)
                        var remaining = length

                        while (remaining > 0L) {
                            byteBuffer.clear()
                            val toRead = minOf(remaining, chunkArray.size.toLong()).toInt()
                            byteBuffer.limit(toRead)
                            val read = channel.read(byteBuffer)
                            if (read <= 0) break
                            writeFully(chunkArray, 0, read)
                            remaining -= read
                        }
                    }
                }
            }
        } catch (ce: CancellationException) {
            // Expected during rapid 4K scrubbing/seeking on TV
            throw ce
        } catch (ex: Exception) {
            if (!isBenignDisconnect(ex)) {
                listener.onRequestLogged(
                    method = "GET",
                    statusCode = null,
                    path = "/${file.name}",
                    detail = ex.message ?: ex.javaClass.simpleName,
                    isError = true,
                )
            }
        } finally {
            listener.onStreamFinished()
        }
    }

    private fun isAuthorized(authHeader: String?): Boolean {
        if (authHeader.isNullOrBlank()) return false
        if (!authHeader.startsWith("Basic ", ignoreCase = true)) return false
        val encoded = authHeader.substring(6).trim()
        val decoded = try {
            String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            return false
        }
        val expected = "${config.username}:${config.password}".toByteArray(StandardCharsets.UTF_8)
        val actual = decoded.toByteArray(StandardCharsets.UTF_8)
        return MessageDigest.isEqual(expected, actual)
    }

    private fun buildSimpleHtmlListing(dir: File, displayPath: String): String {
        val children = dir.listFiles()
            ?.filter { !it.name.startsWith(".") }
            ?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() }))
            .orEmpty()
        val escapedTitle = XmlUtils.escapeXml(displayPath)
        val items = children.joinToString("\n") { child ->
            val rel = PathUtils.relativePathFromRoot(rootDir, child)
            val href = PathUtils.buildHref(rel, child.isDirectory)
            val label = XmlUtils.escapeXml(if (child.isDirectory) "${child.name}/" else child.name)
            val sizeLabel = if (child.isDirectory) "Folder" else NetworkUtils.formatBytes(child.length())
            """<li><a href="$href">$label</a> <span>$sizeLabel</span></li>"""
        }
        return """
            <!DOCTYPE html>
            <html><head><meta charset="utf-8"><title>CastDAV — $escapedTitle</title>
            <style>body{font-family:sans-serif;background:#080D1A;color:#F1F5F9;padding:24px;}
            a{color:#38BDF8;text-decoration:none;}li{margin:8px 0;}span{color:#94A3B8;font-size:12px;margin-left:8px;}</style>
            </head><body><h2>CastDAV: $escapedTitle</h2><ul>$items</ul></body></html>
        """.trimIndent()
    }

    private fun isBenignDisconnect(ex: Throwable): Boolean {
        if (ex is ClosedWriteChannelException) return true
        val msg = ex.message?.lowercase().orEmpty()
        return ex is IOException && (
            msg.contains("broken pipe") ||
                msg.contains("connection reset") ||
                msg.contains("socket closed") ||
                msg.contains("channel is closed") ||
                msg.contains("connection abort") ||
                msg.contains("software caused connection")
            )
    }

    private fun safeDisplayPath(rawUri: String): String =
        runCatching { PathUtils.decodeUriPath(rawUri).ifEmpty { "/" } }.getOrDefault("/")

    companion object {
        private const val STREAM_BUFFER_BYTES = 128 * 1024 // 128 KB chunks for flat memory 4K streaming
        private const val ALLOWED_METHODS = "OPTIONS, GET, HEAD, PROPFIND"
        private val WRITE_METHODS = setOf(
            "PUT", "DELETE", "MKCOL", "MOVE", "COPY", "LOCK", "UNLOCK", "PROPPATCH", "POST", "PATCH",
        )
    }
}
