package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "logs")
data class LogEntry(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val deviceId: String,
    val deviceName: String,
    val event: String, // e.g., "CONNECTED", "DISCONNECTED", "PERMISSION_SET", "DATA_USAGE"
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)
