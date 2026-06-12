package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "permissions")
data class Permission(
    @PrimaryKey val deviceId: String,
    val location: String, // "GRANTED", "DENIED", "NOT_REQUESTED"
    val camera: String,
    val microphone: String,
    val notifications: String
)
