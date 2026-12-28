package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.RuntimeServerSnapshot
import com.example.data.ServerConfig
import com.example.data.ServerLogEntry
import com.example.data.ServerRunState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberOnContainer
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralOnContainer
import com.example.ui.theme.CyanBright
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLive
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.IndigoSignal
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.util.FolderStats
import com.example.util.NetworkUtils

@Composable
fun ServerHeroCard(
    runtime: RuntimeServerSnapshot,
    uptimeText: String,
    hasStoragePermission: Boolean,
    onToggleServer: () -> Unit,
    onGrantStorage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isRunning = runtime.runState == ServerRunState.RUNNING
    val isTransitioning = runtime.runState == ServerRunState.STARTING ||
        runtime.runState == ServerRunState.STOPPING
    val isError = runtime.runState == ServerRunState.ERROR

    val statusColor = when (runtime.runState) {
        ServerRunState.RUNNING -> EmeraldLive
        ServerRunState.STARTING, ServerRunState.STOPPING -> AmberWarn
        ServerRunState.ERROR -> CoralError
        ServerRunState.STOPPED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusLabel = when (runtime.runState) {
        ServerRunState.RUNNING -> stringResource(R.string.status_running)
        ServerRunState.STARTING -> stringResource(R.string.status_starting)
        ServerRunState.STOPPING -> stringResource(R.string.status_stopping)
        ServerRunState.ERROR -> stringResource(R.string.status_error)
        ServerRunState.STOPPED -> stringResource(R.string.status_stopped)
    }

    val pulseTransition = rememberInfiniteTransition(label = "server_pulse")
    val pulseRadius by pulseTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_radius",
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulse_alpha",
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (isRunning) EmeraldLive.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = if (isRunning) {
                        Brush.radialGradient(
                            colors = listOf(
                                EmeraldLive.copy(alpha = 0.14f),
                                CyanPulse.copy(alpha = 0.05f),
                                Color.Transparent,
                            ),
                            center = Offset(120f, 80f),
                            radius = 700f,
                        )
                    } else {
                        Brush.radialGradient(
                            colors = listOf(
                                CyanPulse.copy(alpha = 0.08f),
                                IndigoSignal.copy(alpha = 0.04f),
                                Color.Transparent,
                            ),
                            center = Offset(120f, 80f),
                            radius = 650f,
                        )
                    }
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Status row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(modifier = Modifier.size(32.dp)) {
                                if (isRunning) {
                                    drawCircle(
                                        color = EmeraldLive.copy(alpha = pulseAlpha),
                                        radius = (size.minDimension / 2f) * pulseRadius,
                                        style = Stroke(width = 2.dp.toPx()),
                                    )
                                }
                                drawCircle(
                                    color = statusColor.copy(alpha = 0.22f),
                                    radius = size.minDimension * 0.34f,
                                )
                                drawCircle(
                                    color = statusColor,
                                    radius = size.minDimension * 0.17f,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.titleLarge,
                                color = if (isRunning) EmeraldOnContainer
                                else if (isError) CoralOnContainer
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = runtime.serverUrl ?: if (runtime.lanIp == null) {
                                    "Wi-Fi disconnected"
                                } else {
                                    "Ready on port ${runtime.activePort}"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                ),
                                color = if (isRunning && runtime.lanIp != null) CyanBright
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    // Active stream indicator pill
                    if (isRunning) {
                        Surface(
                            shape = RoundedCornerShape(100.dp),
                            color = if (runtime.activeStreams > 0) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CastConnected,
                                    contentDescription = null,
                                    tint = if (runtime.activeStreams > 0) CyanBright
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "${runtime.activeStreams}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (runtime.activeStreams > 0) CyanBright
                                    else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                // Error banner
                AnimatedVisibility(visible = isError && !runtime.errorMessage.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CoralContainer)
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = CoralOnContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = runtime.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = CoralOnContainer,
                        )
                    }
                }

                // Wi-Fi offline warning
                AnimatedVisibility(visible = runtime.lanIp == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(AmberContainer)
                            .padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = AmberOnContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.wifi_disconnected_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = AmberOnContainer,
                            )
                            Text(
                                text = stringResource(R.string.wifi_disconnected_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberOnContainer.copy(alpha = 0.9f),
                            )
                        }
                    }
                }

                // Missing All Files Access quick banner
                AnimatedVisibility(visible = !hasStoragePermission) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.storage_missing_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onGrantStorage,
                                modifier = Modifier.testTag("hero_grant_storage_button"),
                            ) {
                                Text(stringResource(R.string.perm_action_grant))
                            }
                        }
                    }
                }

                // Large Start / Stop toggle button
                Button(
                    onClick = onToggleServer,
                    enabled = !isTransitioning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("server_toggle_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = if (isRunning) {
                        ButtonDefaults.buttonColors(
                            containerColor = CoralContainer,
                            contentColor = CoralOnContainer,
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        )
                    },
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = if (isRunning) {
                            stringResource(R.string.action_stop_server)
                        } else {
                            stringResource(R.string.action_start_server)
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }

                // Lightweight telemetry strip when running
                AnimatedVisibility(
                    visible = isRunning,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TelemetryPill(
                            label = stringResource(R.string.label_uptime),
                            value = uptimeText,
                            modifier = Modifier.weight(1f),
                        )
                        TelemetryPill(
                            label = stringResource(R.string.label_active_streams),
                            value = "${runtime.activeStreams}",
                            modifier = Modifier.weight(0.75f),
                        )
                        TelemetryPill(
                            label = stringResource(R.string.label_last_file),
                            value = runtime.lastRequestedFile
                                .substringAfterLast('/')
                                .ifBlank { stringResource(R.string.label_none) },
                            modifier = Modifier.weight(1.3f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f))
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun CxExplorerSetupCard(
    runtime: RuntimeServerSnapshot,
    config: ServerConfig,
    onCopy: (label: String, value: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hostText = runtime.lanIp ?: "Waiting for Wi-Fi"
    val canCopyHost = runtime.lanIp != null
    val urlText = runtime.lanIp?.let { "http://$it:${runtime.activePort}/" } ?: "—"
    val authEnabled = runtime.activeAuthEnabled
    val userValue = if (authEnabled) config.username else stringResource(R.string.cx_anonymous)
    val passValue = if (authEnabled) config.password else stringResource(R.string.cx_anonymous)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tv,
                        contentDescription = null,
                        tint = CyanBright,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.cx_setup_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.cx_setup_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            SetupCopyRow(
                label = stringResource(R.string.cx_protocol),
                value = stringResource(R.string.cx_protocol_value),
                copyEnabled = true,
                testTag = "copy_protocol_button",
                onCopy = { onCopy("Protocol", "WebDAV") },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            SetupCopyRow(
                label = stringResource(R.string.cx_host),
                value = hostText,
                highlight = canCopyHost,
                copyEnabled = canCopyHost,
                testTag = "copy_host_button",
                onCopy = { runtime.lanIp?.let { onCopy("Host", it) } },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            SetupCopyRow(
                label = stringResource(R.string.cx_port),
                value = runtime.activePort.toString(),
                copyEnabled = true,
                testTag = "copy_port_button",
                onCopy = { onCopy("Port", runtime.activePort.toString()) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            SetupCopyRow(
                label = stringResource(R.string.cx_username),
                value = userValue,
                copyEnabled = authEnabled,
                testTag = "copy_username_button",
                onCopy = { onCopy("Username", config.username) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            SetupCopyRow(
                label = stringResource(R.string.cx_password),
                value = if (authEnabled) "•".repeat(config.password.length.coerceIn(4, 12)) else passValue,
                copyEnabled = authEnabled,
                testTag = "copy_password_button",
                onCopy = { onCopy("Password", config.password) },
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            SetupCopyRow(
                label = stringResource(R.string.cx_url),
                value = urlText,
                highlight = canCopyHost,
                copyEnabled = canCopyHost,
                testTag = "copy_url_button",
                onCopy = { runtime.serverUrl?.let { onCopy("URL", it) } },
            )

            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.cx_tip_http),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SetupCopyRow(
    label: String,
    value: String,
    copyEnabled: Boolean,
    testTag: String,
    onCopy: () -> Unit,
    highlight: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = if (highlight) CyanBright else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (copyEnabled) {
            IconButton(
                onClick = onCopy,
                modifier = Modifier.testTag(testTag),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.cx_copy_desc, label),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        } else {
            Spacer(modifier = Modifier.size(48.dp))
        }
    }
}

@Composable
fun SharedFolderCard(
    rootPath: String,
    stats: FolderStats?,
    isScanning: Boolean,
    onChangeFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.folder_card_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                FilledTonalButton(
                    onClick = onChangeFolder,
                    modifier = Modifier.testTag("change_folder_button"),
                ) {
                    Text(stringResource(R.string.folder_change))
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = rootPath.ifBlank { "Not selected" },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            when {
                isScanning -> {
                    Text(
                        text = stringResource(R.string.folder_scanning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                stats != null && (!stats.exists || !stats.readable) -> {
                    Text(
                        text = stringResource(R.string.folder_not_found),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                stats != null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatBadge(
                            text = stringResource(R.string.folder_videos_count, stats.videoCount),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        StatBadge(
                            text = stringResource(R.string.folder_files_count, stats.fileCount) +
                                if (stats.truncated) "+" else "",
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                        StatBadge(
                            text = NetworkUtils.formatBytes(stats.totalBytes),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBadge(
    text: String,
    color: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(100.dp),
        color = color,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = contentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
fun ActivityLogCard(
    logs: List<ServerLogEntry>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Text(
                        text = stringResource(R.string.log_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                if (logs.isNotEmpty()) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier.testTag("clear_logs_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.log_clear))
                    }
                }
            }

            if (logs.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(vertical = 22.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline),
                    )
                    Text(
                        text = stringResource(R.string.log_empty_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.log_empty_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(14.dp),
                        ),
                ) {
                    items(logs, key = { it.id }) { entry ->
                        LogEntryRow(entry)
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LogEntryRow(entry: ServerLogEntry) {
    val badgeBg = when {
        entry.isError || (entry.statusCode != null && entry.statusCode >= 400) -> CoralContainer
        entry.statusCode == 206 || entry.statusCode == 207 -> EmeraldContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val badgeFg = when {
        entry.isError || (entry.statusCode != null && entry.statusCode >= 400) -> CoralOnContainer
        entry.statusCode == 206 || entry.statusCode == 207 -> EmeraldOnContainer
        else -> CyanBright
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = badgeBg,
        ) {
            val statusText = entry.statusCode?.let { "${entry.method} $it" } ?: entry.method
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = badgeFg,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.path,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (entry.isError) CoralOnContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = entry.timestampLabel,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun TvQuickGuideCard(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.tv_guide_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.tv_guide_step_1),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.tv_guide_step_2),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.tv_guide_step_3),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
