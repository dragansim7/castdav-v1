package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ServerRunState
import com.example.ui.components.ActivityLogCard
import com.example.ui.components.CxExplorerSetupCard
import com.example.ui.components.FolderBrowserDialog
import com.example.ui.components.NetworkAuthSettingsCard
import com.example.ui.components.PermissionsChecklistCard
import com.example.ui.components.ServerHeroCard
import com.example.ui.components.SharedFolderCard
import com.example.ui.components.TvQuickGuideCard
import kotlinx.coroutines.launch

@Composable
fun MainScreen(
    uiState: MainUiState,
    onToggleServer: () -> Unit,
    onOpenFolderBrowser: () -> Unit,
    onNavigateFolder: (String) -> Unit,
    onNavigateFolderUp: () -> Unit,
    onSelectFolder: (String) -> Unit,
    onCloseFolderBrowser: () -> Unit,
    onPortChange: (String) -> Unit,
    onAuthToggle: (Boolean) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSaveSettings: (() -> Unit) -> Unit,
    onClearLogs: () -> Unit,
    onRequestAllFiles: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val savedMsg = stringResource(R.string.settings_saved)
    val missingPermCount = listOf(
        !uiState.permissions.allFilesAccess,
        !uiState.permissions.notificationsGranted,
        !uiState.permissions.batteryUnrestricted,
    ).count { it }

    val copyToClipboard: (String, String) -> Unit = { label, value ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        coroutineScope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.cx_copied, label))
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= 800.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!isWideLayout) {
                    NavigationBar(
                        modifier = Modifier.navigationBarsPadding(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Dns,
                                    contentDescription = stringResource(R.string.tab_server),
                                )
                            },
                            label = { Text(stringResource(R.string.tab_server)) },
                            modifier = Modifier.testTag("nav_server_tab"),
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (missingPermCount > 0) {
                                            Badge { Text("$missingPermCount") }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = stringResource(R.string.tab_settings),
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.tab_settings)) },
                            modifier = Modifier.testTag("nav_settings_tab"),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TopBrandHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 1120.dp)
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                )

                if (isWideLayout) {
                    // Canonical two-pane layout for tablets/foldables
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 1120.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            ServerHeroCard(
                                runtime = uiState.runtime,
                                uptimeText = uiState.uptimeText,
                                hasStoragePermission = uiState.permissions.allFilesAccess,
                                onToggleServer = onToggleServer,
                                onGrantStorage = onRequestAllFiles,
                            )
                            SharedFolderCard(
                                rootPath = uiState.config.rootPath,
                                stats = uiState.folderStats,
                                isScanning = uiState.isScanningFolder,
                                onChangeFolder = onOpenFolderBrowser,
                            )
                            ActivityLogCard(
                                logs = uiState.runtime.logs,
                                onClear = onClearLogs,
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            AnimatedVisibility(
                                visible = uiState.runtime.runState == ServerRunState.RUNNING,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically(),
                            ) {
                                CxExplorerSetupCard(
                                    runtime = uiState.runtime,
                                    config = uiState.config,
                                    onCopy = copyToClipboard,
                                )
                            }
                            NetworkAuthSettingsCard(
                                portDraft = uiState.portDraft,
                                portError = uiState.portError,
                                authEnabledDraft = uiState.authEnabledDraft,
                                usernameDraft = uiState.usernameDraft,
                                passwordDraft = uiState.passwordDraft,
                                authError = uiState.authError,
                                isDirty = uiState.settingsDirty,
                                isServerRunning = uiState.runtime.runState == ServerRunState.RUNNING,
                                onPortChange = onPortChange,
                                onAuthToggle = onAuthToggle,
                                onUsernameChange = onUsernameChange,
                                onPasswordChange = onPasswordChange,
                                onSave = {
                                    onSaveSettings {
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar(savedMsg)
                                        }
                                    }
                                },
                            )
                            PermissionsChecklistCard(
                                permissions = uiState.permissions,
                                onRequestAllFiles = onRequestAllFiles,
                                onRequestNotifications = onRequestNotifications,
                                onRequestBatteryOptimization = onRequestBatteryOptimization,
                            )
                            TvQuickGuideCard()
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 620.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (selectedTab == 0) {
                            ServerHeroCard(
                                runtime = uiState.runtime,
                                uptimeText = uiState.uptimeText,
                                hasStoragePermission = uiState.permissions.allFilesAccess,
                                onToggleServer = onToggleServer,
                                onGrantStorage = onRequestAllFiles,
                            )

                            AnimatedVisibility(
                                visible = uiState.runtime.runState == ServerRunState.RUNNING,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically(),
                            ) {
                                CxExplorerSetupCard(
                                    runtime = uiState.runtime,
                                    config = uiState.config,
                                    onCopy = copyToClipboard,
                                )
                            }

                            SharedFolderCard(
                                rootPath = uiState.config.rootPath,
                                stats = uiState.folderStats,
                                isScanning = uiState.isScanningFolder,
                                onChangeFolder = onOpenFolderBrowser,
                            )

                            ActivityLogCard(
                                logs = uiState.runtime.logs,
                                onClear = onClearLogs,
                            )

                            TvQuickGuideCard()
                        } else {
                            NetworkAuthSettingsCard(
                                portDraft = uiState.portDraft,
                                portError = uiState.portError,
                                authEnabledDraft = uiState.authEnabledDraft,
                                usernameDraft = uiState.usernameDraft,
                                passwordDraft = uiState.passwordDraft,
                                authError = uiState.authError,
                                isDirty = uiState.settingsDirty,
                                isServerRunning = uiState.runtime.runState == ServerRunState.RUNNING,
                                onPortChange = onPortChange,
                                onAuthToggle = onAuthToggle,
                                onUsernameChange = onUsernameChange,
                                onPasswordChange = onPasswordChange,
                                onSave = {
                                    onSaveSettings {
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar(savedMsg)
                                        }
                                    }
                                },
                            )
                            PermissionsChecklistCard(
                                permissions = uiState.permissions,
                                onRequestAllFiles = onRequestAllFiles,
                                onRequestNotifications = onRequestNotifications,
                                onRequestBatteryOptimization = onRequestBatteryOptimization,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }

    FolderBrowserDialog(
        state = uiState.folderBrowser,
        onNavigate = onNavigateFolder,
        onNavigateUp = onNavigateFolderUp,
        onSelect = onSelectFolder,
        onDismiss = onCloseFolderBrowser,
    )
}

@Composable
private fun TopBrandHeader(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.app_icon_mark_1797749062710),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp)),
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
