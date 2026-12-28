package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MainScreen
import com.example.ui.MainViewModel
import com.example.ui.theme.CastDavTheme
import com.example.util.PermissionUtils

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            CastDavTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) {
                    viewModel.refreshPermissions()
                }

                val legacyStorageLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) {
                    viewModel.refreshPermissions()
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshPermissions()
                            viewModel.refreshLanIp()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                MainScreen(
                    uiState = uiState,
                    onToggleServer = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !PermissionUtils.hasNotificationPermission(this)
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        viewModel.toggleServer()
                    },
                    onOpenFolderBrowser = viewModel::openFolderBrowser,
                    onNavigateFolder = viewModel::navigateToDirectory,
                    onNavigateFolderUp = viewModel::navigateUp,
                    onSelectFolder = viewModel::selectFolderAndClose,
                    onCloseFolderBrowser = viewModel::closeFolderBrowser,
                    onPortChange = viewModel::onPortDraftChanged,
                    onAuthToggle = viewModel::onAuthEnabledDraftChanged,
                    onUsernameChange = viewModel::onUsernameDraftChanged,
                    onPasswordChange = viewModel::onPasswordDraftChanged,
                    onSaveSettings = viewModel::saveSettings,
                    onClearLogs = viewModel::clearLogs,
                    onRequestAllFiles = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            runCatching {
                                startActivity(PermissionUtils.createAllFilesAccessIntent(this))
                            }
                        } else {
                            legacyStorageLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                    },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) &&
                            !PermissionUtils.hasNotificationPermission(this)
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            runCatching {
                                startActivity(PermissionUtils.createNotificationSettingsIntent(this))
                            }
                        }
                    },
                    onRequestBatteryOptimization = {
                        runCatching {
                            startActivity(PermissionUtils.createBatteryOptimizationIntent(this))
                        }
                    },
                )
            }
        }
    }
}
