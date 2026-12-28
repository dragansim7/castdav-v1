package com.example.ui

import android.app.Application
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.RuntimeServerSnapshot
import com.example.data.ServerConfig
import com.example.data.ServerRunState
import com.example.data.ServerStateHolder
import com.example.data.SettingsRepository
import com.example.service.WebDavService
import com.example.util.FolderStats
import com.example.util.NetworkUtils
import com.example.util.PathUtils
import com.example.util.PermissionStatus
import com.example.util.PermissionUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class FolderBrowserState(
    val isOpen: Boolean = false,
    val currentPath: String = "",
    val subdirectories: List<File> = emptyList(),
    val canGoUp: Boolean = false,
    val error: String? = null,
)

data class MainUiState(
    val config: ServerConfig = ServerConfig(),
    val runtime: RuntimeServerSnapshot = RuntimeServerSnapshot(),
    val permissions: PermissionStatus = PermissionStatus(),
    val folderStats: FolderStats? = null,
    val isScanningFolder: Boolean = false,
    val uptimeText: String = "00:00:00",
    val folderBrowser: FolderBrowserState = FolderBrowserState(),
    val portDraft: String = ServerConfig.DEFAULT_PORT.toString(),
    val portError: Boolean = false,
    val authEnabledDraft: Boolean = false,
    val usernameDraft: String = "",
    val passwordDraft: String = "",
    val authError: Boolean = false,
    val settingsDirty: Boolean = false,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val settingsRepo = SettingsRepository(appContext)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var uptimeJob: Job? = null
    private var draftsInitialized = false

    init {
        refreshPermissions()
        observeSettings()
        observeRuntime()
        observeNetwork()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepo.configFlow.collect { config ->
                _uiState.update { state ->
                    val shouldSyncDrafts = !draftsInitialized || !state.settingsDirty
                    draftsInitialized = true
                    state.copy(
                        config = config,
                        portDraft = if (shouldSyncDrafts) config.port.toString() else state.portDraft,
                        authEnabledDraft = if (shouldSyncDrafts) config.authEnabled else state.authEnabledDraft,
                        usernameDraft = if (shouldSyncDrafts) config.username else state.usernameDraft,
                        passwordDraft = if (shouldSyncDrafts) config.password else state.passwordDraft,
                    )
                }
                scanFolder(config.rootPath)
            }
        }
    }

    private fun observeRuntime() {
        viewModelScope.launch {
            ServerStateHolder.state.collect { snapshot ->
                _uiState.update { it.copy(runtime = snapshot) }
                if (snapshot.runState == ServerRunState.RUNNING && snapshot.startedAtMillis > 0L) {
                    ensureUptimeTicker()
                } else {
                    uptimeJob?.cancel()
                    uptimeJob = null
                    _uiState.update { it.copy(uptimeText = "00:00:00") }
                }
            }
        }
    }

    private fun observeNetwork() {
        viewModelScope.launch {
            NetworkUtils.observeLanIpChanges(appContext)
                .distinctUntilChanged()
                .collect { ip ->
                    ServerStateHolder.updateLanIp(ip)
                }
        }
    }

    private fun ensureUptimeTicker() {
        if (uptimeJob?.isActive == true) return
        uptimeJob = viewModelScope.launch {
            while (isActive) {
                val started = _uiState.value.runtime.startedAtMillis
                if (started <= 0L) break
                _uiState.update {
                    it.copy(uptimeText = NetworkUtils.formatUptime(started, System.currentTimeMillis()))
                }
                delay(1000L)
            }
        }
    }

    fun refreshPermissions() {
        val status = PermissionUtils.checkAll(appContext)
        _uiState.update { it.copy(permissions = status) }
        val rootPath = _uiState.value.config.rootPath
        if (rootPath.isNotBlank() && status.allFilesAccess) {
            scanFolder(rootPath)
        }
    }

    fun refreshLanIp() {
        viewModelScope.launch(Dispatchers.IO) {
            ServerStateHolder.updateLanIp(NetworkUtils.getLocalLanIpv4())
        }
    }

    fun toggleServer() {
        val state = _uiState.value.runtime.runState
        when (state) {
            ServerRunState.RUNNING, ServerRunState.STARTING -> WebDavService.stop(appContext)
            ServerRunState.STOPPED, ServerRunState.ERROR -> {
                refreshLanIp()
                WebDavService.start(appContext)
            }
            ServerRunState.STOPPING -> Unit
        }
    }

    fun scanFolder(path: String) {
        if (path.isBlank()) return
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningFolder = true) }
            val stats = withContext(Dispatchers.IO) { PathUtils.scanFolderStats(path) }
            _uiState.update { it.copy(folderStats = stats, isScanningFolder = false) }
        }
    }

    // --- Folder Browser ---

    fun openFolderBrowser() {
        val initial = _uiState.value.config.rootPath.ifBlank {
            Environment.getExternalStorageDirectory().absolutePath
        }
        loadDirectory(initial)
    }

    fun closeFolderBrowser() {
        _uiState.update { it.copy(folderBrowser = FolderBrowserState(isOpen = false)) }
    }

    fun navigateToDirectory(path: String) {
        loadDirectory(path)
    }

    fun navigateUp() {
        val current = _uiState.value.folderBrowser.currentPath
        if (current.isBlank()) return
        val parent = File(current).parentFile ?: return
        loadDirectory(parent.absolutePath)
    }

    fun selectFolderAndClose(path: String) {
        viewModelScope.launch {
            settingsRepo.updateRootPath(path)
            _uiState.update { it.copy(folderBrowser = FolderBrowserState(isOpen = false)) }
            scanFolder(path)
        }
    }

    private fun loadDirectory(path: String) {
        viewModelScope.launch {
            val externalRoot = Environment.getExternalStorageDirectory().absolutePath
            val result = withContext(Dispatchers.IO) {
                val target = File(path)
                val fallback = File(externalRoot)
                val dir = when {
                    target.exists() && target.isDirectory -> target
                    fallback.exists() && fallback.isDirectory -> fallback
                    else -> target
                }
                if (!dir.exists() || !dir.isDirectory) {
                    return@withContext FolderBrowserState(
                        isOpen = true,
                        currentPath = dir.absolutePath,
                        subdirectories = emptyList(),
                        canGoUp = dir.parentFile != null,
                        error = "Directory does not exist",
                    )
                }
                if (!dir.canRead()) {
                    return@withContext FolderBrowserState(
                        isOpen = true,
                        currentPath = dir.absolutePath,
                        subdirectories = emptyList(),
                        canGoUp = dir.parentFile != null,
                        error = "Permission required to browse this folder",
                    )
                }
                val children = dir.listFiles()
                    ?.filter { it.isDirectory && !it.name.startsWith(".") }
                    ?.sortedBy { it.name.lowercase() }
                    .orEmpty()
                FolderBrowserState(
                    isOpen = true,
                    currentPath = dir.absolutePath,
                    subdirectories = children,
                    canGoUp = dir.parentFile != null && dir.absolutePath != "/",
                    error = null,
                )
            }
            _uiState.update { it.copy(folderBrowser = result) }
        }
    }

    // --- Settings Drafts ---

    fun onPortDraftChanged(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(5)
        val parsed = digitsOnly.toIntOrNull()
        val isInvalid = digitsOnly.isNotEmpty() && (parsed == null || !ServerConfig.isValidPort(parsed))
        _uiState.update {
            it.copy(
                portDraft = digitsOnly,
                portError = isInvalid,
                settingsDirty = true,
            )
        }
    }

    fun onAuthEnabledDraftChanged(enabled: Boolean) {
        _uiState.update {
            it.copy(
                authEnabledDraft = enabled,
                authError = false,
                settingsDirty = true,
            )
        }
    }

    fun onUsernameDraftChanged(value: String) {
        _uiState.update {
            it.copy(
                usernameDraft = value,
                authError = false,
                settingsDirty = true,
            )
        }
    }

    fun onPasswordDraftChanged(value: String) {
        _uiState.update {
            it.copy(
                passwordDraft = value,
                authError = false,
                settingsDirty = true,
            )
        }
    }

    fun saveSettings(onSaved: () -> Unit) {
        val current = _uiState.value
        val parsedPort = current.portDraft.toIntOrNull()
        if (parsedPort == null || !ServerConfig.isValidPort(parsedPort)) {
            _uiState.update { it.copy(portError = true) }
            return
        }
        if (current.authEnabledDraft &&
            (current.usernameDraft.isBlank() || current.passwordDraft.isEmpty())
        ) {
            _uiState.update { it.copy(authError = true) }
            return
        }
        viewModelScope.launch {
            settingsRepo.updateNetworkAndAuth(
                port = parsedPort,
                authEnabled = current.authEnabledDraft,
                username = current.usernameDraft,
                password = current.passwordDraft,
            )
            _uiState.update {
                it.copy(
                    portError = false,
                    authError = false,
                    settingsDirty = false,
                )
            }
            onSaved()
        }
    }

    fun clearLogs() {
        ServerStateHolder.clearLogs()
    }
}
