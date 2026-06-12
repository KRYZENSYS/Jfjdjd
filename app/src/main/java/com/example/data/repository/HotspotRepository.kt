package com.example.data.repository

import com.example.data.local.DeviceDao
import com.example.data.local.PermissionDao
import com.example.data.local.LogDao
import com.example.data.model.Device
import com.example.data.model.Permission
import com.example.data.model.LogEntry
import kotlinx.coroutines.flow.Flow

class HotspotRepository(
    private val deviceDao: DeviceDao,
    private val permissionDao: PermissionDao,
    private val logDao: LogDao
) {
    val allDevices: Flow<List<Device>> = deviceDao.getAllDevicesFlow()
    val allLogs: Flow<List<LogEntry>> = logDao.getAllLogsFlow()

    suspend fun getDeviceById(id: String): Device? = deviceDao.getDeviceById(id)

    fun getPermissionFlow(deviceId: String): Flow<Permission?> = permissionDao.getPermissionFlow(deviceId)

    suspend fun getPermission(deviceId: String): Permission? = permissionDao.getPermission(deviceId)

    suspend fun insertDevice(device: Device) {
        deviceDao.insertDevice(device)
    }

    suspend fun updateDevice(device: Device) {
        deviceDao.updateDevice(device)
    }

    suspend fun updateStatus(id: String, status: String) {
        deviceDao.updateStatus(id, status, System.currentTimeMillis())
    }

    suspend fun incrementDataUsage(id: String, dataMb: Double) {
        deviceDao.incrementDataUsage(id, dataMb, System.currentTimeMillis())
    }

    suspend fun insertPermission(permission: Permission) {
        permissionDao.insertPermission(permission)
    }

    suspend fun insertLog(log: LogEntry) {
        logDao.insertLog(log)
    }

    fun getLogsForDevice(deviceId: String): Flow<List<LogEntry>> = logDao.getLogsForDeviceFlow(deviceId)

    suspend fun clearAll() {
        deviceDao.deleteAllDevices()
        logDao.clearLogs()
    }
}
