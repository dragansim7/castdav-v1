package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.util.PermissionUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.serverSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "castdav_settings",
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val PORT = intPreferencesKey("server_port")
        val ROOT_PATH = stringPreferencesKey("root_path")
        val AUTH_ENABLED = booleanPreferencesKey("auth_enabled")
        val USERNAME = stringPreferencesKey("auth_username")
        val PASSWORD = stringPreferencesKey("auth_password")
    }

    val configFlow: Flow<ServerConfig> = context.serverSettingsDataStore.data.map { prefs ->
        val rawPort = prefs[Keys.PORT] ?: ServerConfig.DEFAULT_PORT
        val port = if (ServerConfig.isValidPort(rawPort)) rawPort else ServerConfig.DEFAULT_PORT
        val savedRoot = prefs[Keys.ROOT_PATH].orEmpty()
        val rootPath = savedRoot.ifBlank { PermissionUtils.defaultVideoDirectory() }
        ServerConfig(
            port = port,
            rootPath = rootPath,
            authEnabled = prefs[Keys.AUTH_ENABLED] ?: false,
            username = prefs[Keys.USERNAME].orEmpty(),
            password = prefs[Keys.PASSWORD].orEmpty(),
        )
    }

    suspend fun getConfig(): ServerConfig = configFlow.first()

    suspend fun updateRootPath(path: String) {
        context.serverSettingsDataStore.edit { prefs ->
            prefs[Keys.ROOT_PATH] = path
        }
    }

    suspend fun updateNetworkAndAuth(
        port: Int,
        authEnabled: Boolean,
        username: String,
        password: String,
    ) {
        require(ServerConfig.isValidPort(port)) { "Port must be between ${ServerConfig.MIN_PORT} and ${ServerConfig.MAX_PORT}" }
        context.serverSettingsDataStore.edit { prefs ->
            prefs[Keys.PORT] = port
            prefs[Keys.AUTH_ENABLED] = authEnabled
            prefs[Keys.USERNAME] = username.trim()
            prefs[Keys.PASSWORD] = password
        }
    }
}
