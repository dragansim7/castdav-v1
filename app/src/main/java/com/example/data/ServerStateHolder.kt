package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class ServerRunState {
    STOPPED,
    STARTING,
    RUNNING,
    STOPPING,
    ERROR,
}

data class RuntimeServerSnapshot(
    val runState: ServerRunState = ServerRunState.STOPPED,
    val lanIp: String? = null,
    val activePort: Int = ServerConfig.DEFAULT_PORT,
    val activeRootPath: String = "",
    val activeAuthEnabled: Boolean = false,
    val startedAtMillis: Long = 0L,
    val activeStreams: Int = 0,
    val lastRequestedFile: String = "",
    val errorMessage: String? = null,
    val logs: List<ServerLogEntry> = emptyList(),
) {
    val serverUrl: String?
        get() = lanIp?.let { "http://$it:$activePort/" }
}

/**
 * Process-wide state bridge between the Foreground Service (WebDavService) and the Compose ViewModel.
 */
object ServerStateHolder {
    private const val MAX_LOGS = 80
    private val logIdCounter = AtomicLong(1L)
    private val activeStreamCounter = AtomicInteger(0)
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    private val _state = MutableStateFlow(RuntimeServerSnapshot())
    val state: StateFlow<RuntimeServerSnapshot> = _state.asStateFlow()

    fun updateLanIp(ip: String?) {
        _state.update { it.copy(lanIp = ip) }
    }

    fun markStarting(config: ServerConfig) {
        activeStreamCounter.set(0)
        _state.update {
            it.copy(
                runState = ServerRunState.STARTING,
                activePort = config.port,
                activeRootPath = config.rootPath,
                activeAuthEnabled = config.authEnabled,
                activeStreams = 0,
                errorMessage = null,
            )
        }
    }

    fun markRunning(config: ServerConfig, lanIp: String?) {
        _state.update {
            it.copy(
                runState = ServerRunState.RUNNING,
                lanIp = lanIp,
                activePort = config.port,
                activeRootPath = config.rootPath,
                activeAuthEnabled = config.authEnabled,
                startedAtMillis = System.currentTimeMillis(),
                errorMessage = null,
            )
        }
        addLog("SRV", 200, "/", "Listening on 0.0.0.0:${config.port}", isError = false)
    }

    fun markStopping() {
        _state.update { it.copy(runState = ServerRunState.STOPPING) }
    }

    fun markStopped() {
        activeStreamCounter.set(0)
        _state.update {
            it.copy(
                runState = ServerRunState.STOPPED,
                startedAtMillis = 0L,
                activeStreams = 0,
                errorMessage = null,
            )
        }
        addLog("SRV", null, "/", "Server stopped", isError = false)
    }

    fun markError(message: String) {
        activeStreamCounter.set(0)
        _state.update {
            it.copy(
                runState = ServerRunState.ERROR,
                startedAtMillis = 0L,
                activeStreams = 0,
                errorMessage = message,
            )
        }
        addLog("ERR", null, "/", message, isError = true)
    }

    fun onStreamStarted(fileName: String) {
        val count = activeStreamCounter.incrementAndGet()
        _state.update { it.copy(activeStreams = count, lastRequestedFile = fileName) }
    }

    fun onStreamFinished() {
        val count = activeStreamCounter.decrementAndGet().coerceAtLeast(0)
        activeStreamCounter.set(count)
        _state.update { it.copy(activeStreams = count) }
    }

    fun updateLastRequestedFile(path: String) {
        if (path.isNotBlank()) {
            _state.update { it.copy(lastRequestedFile = path) }
        }
    }

    fun addLog(
        method: String,
        statusCode: Int?,
        path: String,
        detail: String = "",
        isError: Boolean = false,
    ) {
        val entry = ServerLogEntry(
            id = logIdCounter.getAndIncrement(),
            timestampLabel = LocalTime.now().format(timeFormatter),
            method = method,
            statusCode = statusCode,
            path = path,
            detail = detail,
            isError = isError,
        )
        _state.update { current ->
            current.copy(logs = (listOf(entry) + current.logs).take(MAX_LOGS))
        }
    }

    fun clearLogs() {
        _state.update { it.copy(logs = emptyList()) }
    }
}
