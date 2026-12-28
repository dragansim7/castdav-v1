package com.example.data

data class ServerLogEntry(
    val id: Long,
    val timestampLabel: String,
    val method: String,
    val statusCode: Int?,
    val path: String,
    val detail: String = "",
    val isError: Boolean = false,
)
