package com.example.data

data class ServerConfig(
    val port: Int = DEFAULT_PORT,
    val rootPath: String = "",
    val authEnabled: Boolean = false,
    val username: String = "",
    val password: String = "",
) {
    companion object {
        const val DEFAULT_PORT = 8080
        const val MIN_PORT = 1024
        const val MAX_PORT = 65535

        fun isValidPort(port: Int): Boolean = port in MIN_PORT..MAX_PORT
    }
}
