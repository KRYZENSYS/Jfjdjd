package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "devices")
data class Device(
    @PrimaryKey val id: String, // generated session ID
    val ip: String,
    val mac: String,
    val name: String,
    val userAgent: String,
    val connectedAt: Long,
    val lastActivityAt: Long,
    val status: String, // "ONLINE" or "OFFLINE"
    val dataUsageMb: Double
)
