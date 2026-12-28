package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ServerConfig
import com.example.data.ServerStateHolder
import com.example.data.SettingsRepository
import com.example.server.WebDavEventListener
import com.example.server.WebDavServer
import com.example.util.NetworkUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.BindException

class WebDavService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var networkJob: Job? = null
    private var startupJob: Job? = null

    private var webDavServer: WebDavServer? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var currentConfig: ServerConfig? = null

    private val notificationManager by lazy {
        getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServerAndSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                startForegroundWithNotification(
                    title = getString(R.string.notification_title_starting),
                    text = getString(R.string.status_starting),
                )
                startServer()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cleanupResources()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startServer() {
        if (webDavServer != null || startupJob?.isActive == true) return

        startupJob = serviceScope.launch {
            val repo = SettingsRepository(applicationContext)
            val config = withContext(Dispatchers.IO) { repo.getConfig() }
            currentConfig = config
            ServerStateHolder.markStarting(config)

            val rootDir = File(config.rootPath)
            if (!rootDir.exists() || !rootDir.isDirectory) {
                ServerStateHolder.markError("Shared folder does not exist: ${config.rootPath}")
                stopSelf()
                return@launch
            }
            if (!rootDir.canRead()) {
                ServerStateHolder.markError("Cannot read folder. Grant All Files Access and retry.")
                stopSelf()
                return@launch
            }

            acquireLocks()

            val server = WebDavServer(
                config = config,
                listener = object : WebDavEventListener {
                    override fun onRequestLogged(
                        method: String,
                        statusCode: Int?,
                        path: String,
                        detail: String,
                        isError: Boolean,
                    ) {
                        ServerStateHolder.addLog(method, statusCode, path, detail, isError)
                        if (method == "GET" && statusCode in listOf(200, 206)) {
                            ServerStateHolder.updateLastRequestedFile(path)
                        }
                    }

                    override fun onStreamStarted(displayName: String) {
                        ServerStateHolder.onStreamStarted(displayName)
                    }

                    override fun onStreamFinished() {
                        ServerStateHolder.onStreamFinished()
                    }
                },
            )

            try {
                withContext(Dispatchers.IO) { server.start() }
                webDavServer = server
                val lanIp = withContext(Dispatchers.IO) { NetworkUtils.getLocalLanIpv4() }
                ServerStateHolder.markRunning(config, lanIp)
                updateRunningNotification(lanIp, config.port)
                observeNetworkChanges(config.port)
            } catch (ex: Exception) {
                val message = when {
                    ex.hasCause<BindException>() -> {
                        "Port ${config.port} is already in use. Choose a different port in Settings."
                    }
                    else -> ex.message ?: "Failed to start WebDAV server."
                }
                releaseLocks()
                ServerStateHolder.markError(message)
                stopSelf()
            }
        }
    }

    private fun observeNetworkChanges(port: Int) {
        networkJob?.cancel()
        networkJob = serviceScope.launch {
            NetworkUtils.observeLanIpChanges(applicationContext)
                .distinctUntilChanged()
                .collect { ip ->
                    ServerStateHolder.updateLanIp(ip)
                    if (webDavServer != null) {
                        updateRunningNotification(ip, port)
                    }
                }
        }
    }

    private fun stopServerAndSelf() {
        ServerStateHolder.markStopping()
        cleanupResources()
        stopSelf()
    }

    private fun cleanupResources() {
        startupJob?.cancel()
        startupJob = null
        networkJob?.cancel()
        networkJob = null

        val server = webDavServer
        webDavServer = null
        if (server != null) {
            server.stop()
            ServerStateHolder.markStopped()
        }
        releaseLocks()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun acquireLocks() {
        runCatching {
            val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wifiManager != null && wifiLock == null) {
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wifiManager.createWifiLock(mode, "CastDAV:WifiStreamLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        }
        runCatching {
            val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (powerManager != null && wakeLock == null) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "CastDAV:CpuStreamLock",
                ).apply {
                    setReferenceCounted(false)
                    acquire(12 * 60 * 60 * 1000L) // 12h safety ceiling
                }
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
        wifiLock = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun startForegroundWithNotification(title: String, text: String) {
        val notification = buildNotification(title, text)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun updateRunningNotification(lanIp: String?, port: Int) {
        val text = if (lanIp != null) {
            "http://$lanIp:$port/"
        } else {
            getString(R.string.notification_text_waiting_wifi, port)
        }
        notificationManager.notify(
            NOTIFICATION_ID,
            buildNotification(getString(R.string.notification_title_running), text),
        )
    }

    private fun buildNotification(title: String, text: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val stopIntent = Intent(this, WebDavService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_castdav)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                R.drawable.ic_stat_castdav,
                getString(R.string.notification_action_stop),
                stopPendingIntent,
            )
            .build()
    }

    private inline fun <reified T : Throwable> Throwable.hasCause(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is T) return true
            current = current.cause
        }
        return false
    }

    companion object {
        const val ACTION_START = "com.example.action.START_WEBDAV"
        const val ACTION_STOP = "com.example.action.STOP_WEBDAV"
        private const val CHANNEL_ID = "castdav_server_channel"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, WebDavService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, WebDavService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
