package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.Device
import com.example.data.model.LogEntry
import com.example.data.model.Permission
import com.example.data.repository.HotspotRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.random.Random

class HotspotViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: HotspotRepository

    init {
        val database = AppDatabase.getDatabase(application)
        repository = HotspotRepository(
            database.deviceDao(),
            database.permissionDao(),
            database.logDao()
        )
        
        // Seed default devices if db is completely empty
        viewModelScope.launch {
            repository.allDevices.first().let { devices ->
                if (devices.isEmpty()) {
                    seedDefaultData()
                }
            }
        }

        // Start real-time background traffic simulation
        startTrafficSimulation()
    }

    // Repository observables
    val devices: StateFlow<List<Device>> = repository.allDevices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logs: StateFlow<List<LogEntry>> = repository.allLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // UI Search and Filter States
    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _statusFilter = MutableStateFlow("ALL") // ALL, ONLINE, OFFLINE
    val statusFilter: StateFlow<String> = _statusFilter.asStateFlow()

    // Screen navigation tracking
    private val _selectedDeviceId = MutableStateFlow<String?>(null)
    val selectedDeviceId: StateFlow<String?> = _selectedDeviceId.asStateFlow()

    // Captive Portal Simulation states
    private val _portalDeviceName = MutableStateFlow("Pixel 8 Pro")
    val portalDeviceName: StateFlow<String> = _portalDeviceName.asStateFlow()

    private val _portalUserAgent = MutableStateFlow("Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro)")
    val portalUserAgent: StateFlow<String> = _portalUserAgent.asStateFlow()

    private val _portalDeviceId = MutableStateFlow(UUID.randomUUID().toString().substring(0, 8))
    val portalDeviceId: StateFlow<String> = _portalDeviceId.asStateFlow()

    private val _portalIpAddress = MutableStateFlow("192.168.43." + Random.nextInt(100, 250))
    val portalIpAddress: StateFlow<String> = _portalIpAddress.asStateFlow()

    private val _portalMacAddress = MutableStateFlow("")
    val portalMacAddress: StateFlow<String> = _portalMacAddress.asStateFlow()

    init {
        generatePortalMac()
    }

    private fun generatePortalMac() {
        val mac = (1..6).joinToString(":") { 
            String.format("%02X", Random.nextInt(256)) 
        }
        _portalMacAddress.value = mac
    }

    fun updatePortalDeviceName(name: String) {
        _portalDeviceName.value = name
        // Automatically set relevant User Agent
        val ua = when {
            name.contains("iPhone", true) -> "Mozilla/5.0 (iPhone; CPU iPhone OS 17_4 like Mac OS X) AppleWebKit/605.1.15"
            name.contains("MacBook", true) -> "Mozilla/5.0 (Macintosh; Intel Mac OS X 14_4) AppleWebKit/605.1.15"
            name.contains("Windows", true) -> "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
            else -> "Mozilla/5.0 (Linux; Android 14; $name)"
        }
        _portalUserAgent.value = ua
    }

    fun randomizePortalDevice() {
        val models = listOf(
            "Galaxy S24 Ultra", "iPhone 15 Pro Max", "iPad Air", 
            "Google Pixel Tablet", "MacBook Pro M3", "Windows 11 PC", 
            "Nintendo Switch", "Sony SmartTV"
        )
        val selected = models.random()
        updatePortalDeviceName(selected)
        _portalDeviceId.value = UUID.randomUUID().toString().substring(0, 8)
        _portalIpAddress.value = "192.168.43." + Random.nextInt(100, 250)
        generatePortalMac()
    }

    // Set search & filter
    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setStatusFilter(filter: String) {
        _statusFilter.value = filter
    }

    fun selectDevice(id: String?) {
        _selectedDeviceId.value = id
    }

    // Device actions
    fun getDeviceLogsFlow(deviceId: String): Flow<List<LogEntry>> {
        return repository.getLogsForDevice(deviceId)
    }

    fun getDevicePermissionFlow(deviceId: String): Flow<Permission?> {
        return repository.getPermissionFlow(deviceId)
    }

    // Simulation Engine settings
    private val _isSimulationActive = MutableStateFlow(true)
    val isSimulationActive: StateFlow<Boolean> = _isSimulationActive.asStateFlow()

    private var simulationJob: Job? = null

    fun toggleSimulation(active: Boolean) {
        _isSimulationActive.value = active
    }

    // Generate random mock clients automatically
    private fun startTrafficSimulation() {
        simulationJob = viewModelScope.launch {
            while (true) {
                delay(3000) // update cycles every 3 seconds
                if (_isSimulationActive.value) {
                    val activeDevices = repository.allDevices.first().filter { it.status == "ONLINE" }
                    
                    // 1. Simulate data traffic on online devices
                    for (dev in activeDevices) {
                        val addedTraffic = Random.nextDouble(0.1, 2.5)
                        repository.incrementDataUsage(dev.id, addedTraffic)
                        
                        // Small chance (10%) to log a traffic spike event
                        if (Random.nextInt(10) == 0 && addedTraffic > 1.8) {
                            repository.insertLog(
                                LogEntry(
                                    deviceId = dev.id,
                                    deviceName = dev.name,
                                    event = "DATA_USAGE",
                                    details = "High usage spike: +${String.format("%.1f", addedTraffic)} MB"
                                )
                            )
                        }
                    }

                    // 2. Small chance (8%) to connect a random background device
                    if (Random.nextInt(100) < 8) {
                        simulateBackgroundDeviceConnect()
                    }

                    // 3. Small chance (5%) to disconnect an active random device
                    if (Random.nextInt(100) < 5 && activeDevices.size > 2) {
                        val randomDevToDisconnect = activeDevices.random()
                        // Ensure we don't disconnect our client simulator itself if active
                        if (randomDevToDisconnect.id != _portalDeviceId.value) {
                            disconnectDeviceInternal(randomDevToDisconnect)
                        }
                    }
                }
            }
        }
    }

    private suspend fun simulateBackgroundDeviceConnect() {
        val backgroundModels = listOf("Xiaomi 14", "OnePlus 12", "PlayStation 5", "Kindle Reader", "Chromecast Ultra")
        val name = backgroundModels.random()
        val id = UUID.randomUUID().toString().substring(0, 8)
        val ip = "192.168.43." + Random.nextInt(100, 250)
        val mac = (1..6).joinToString(":") { String.format("%02X", Random.nextInt(256)) }
        val ua = "Mozilla/5.0 (Linux; Android 14; $name Mock)"

        val newDev = Device(
            id = id,
            ip = ip,
            mac = mac,
            name = name,
            userAgent = ua,
            connectedAt = System.currentTimeMillis(),
            lastActivityAt = System.currentTimeMillis(),
            status = "ONLINE",
            dataUsageMb = Random.nextDouble(0.5, 10.0)
        )

        val newPerm = Permission(
            deviceId = id,
            location = if (Random.nextBoolean()) "GRANTED" else "NOT_REQUESTED",
            camera = "NOT_REQUESTED",
            microphone = "NOT_REQUESTED",
            notifications = if (Random.nextBoolean()) "GRANTED" else "NOT_REQUESTED"
        )

        repository.insertDevice(newDev)
        repository.insertPermission(newPerm)
        repository.insertLog(
            LogEntry(
                deviceId = id,
                deviceName = name,
                event = "CONNECTED",
                details = "Device connected from DHCP lease allocation"
            )
        )
    }

    private suspend fun disconnectDeviceInternal(device: Device) {
        repository.updateStatus(device.id, "OFFLINE")
        repository.insertLog(
            LogEntry(
                deviceId = device.id,
                deviceName = device.name,
                event = "DISCONNECTED",
                details = "Connection timed out / de-authenticated"
            )
        )
    }

    // Portal Connect triggers Captive Portal state
    suspend fun registerPortalDevice(
        deviceId: String,
        name: String,
        ip: String,
        mac: String,
        userAgent: String
    ) {
        // Create base Device
        val dev = Device(
            id = deviceId,
            ip = ip,
            mac = mac,
            name = name,
            userAgent = userAgent,
            connectedAt = System.currentTimeMillis(),
            lastActivityAt = System.currentTimeMillis(),
            status = "ONLINE",
            dataUsageMb = 0.0
        )
        
        // Add default NOT_REQUESTED permissions
        val permission = Permission(
            deviceId = deviceId,
            location = "NOT_REQUESTED",
            camera = "NOT_REQUESTED",
            microphone = "NOT_REQUESTED",
            notifications = "NOT_REQUESTED"
        )

        repository.insertDevice(dev)
        repository.insertPermission(permission)
        repository.insertLog(
            LogEntry(
                deviceId = deviceId,
                deviceName = name,
                event = "CONNECTED",
                details = "Redirected to Captive Portal sign-in"
            )
        )
    }

    // Update permission from Portal UI
    suspend fun updatePortalPermissions(
        deviceId: String,
        deviceName: String,
        location: String,
        camera: String,
        mic: String,
        notifs: String
    ) {
        // Update database
        val newPerm = Permission(
            deviceId = deviceId,
            location = location,
            camera = camera,
            microphone = mic,
            notifications = notifs
        )
        repository.insertPermission(newPerm)

        // Log transaction
        repository.insertLog(
            LogEntry(
                deviceId = deviceId,
                deviceName = deviceName,
                event = "PERMISSION_SET",
                details = "Location: $location | Camera: $camera | Mic: $mic | Notify: $notifs"
            )
        )
    }

    // Explicitly disconnect / block device from admin panel
    fun blockOrDisconnectDevice(deviceId: String, name: String) {
        viewModelScope.launch {
            repository.updateStatus(deviceId, "OFFLINE")
            repository.insertLog(
                LogEntry(
                    deviceId = deviceId,
                    deviceName = name,
                    event = "BLOCKED",
                    details = "Disconnected by administrator panel override"
                )
            )
        }
    }

    // Clear logs and delete all simulated devices
    fun factoryReset() {
        viewModelScope.launch {
            repository.clearAll()
            seedDefaultData()
        }
    }

    private suspend fun seedDefaultData() {
        val seededDevices = listOf(
            Device("fe9a21b8", "192.168.43.12", "F0:18:98:C3:A2:1B", "Admin's MacBook Pro", "Mozilla/5.0 (Macintosh; Intel OS X 14)", System.currentTimeMillis() - 7200000, System.currentTimeMillis() - 100000, "ONLINE", 1420.5),
            Device("bc7a216", "192.168.43.34", "DE:88:AB:EF:41:2B", "Smart TV Living Room", "Mozilla/5.0 (SmartTV; Tizen OS 6.5)", System.currentTimeMillis() - 36000000, System.currentTimeMillis() - 300000, "ONLINE", 3450.8),
            Device("ac4299b", "192.168.43.51", "3C:D0:F8:7D:6E:9A", "Old Windows Laptop", "Mozilla/5.0 (Windows NT 10.0)", System.currentTimeMillis() - 86400000, System.currentTimeMillis() - 28000000, "OFFLINE", 124.2),
            Device("ef449aa", "192.168.43.99", "4A:2C:DE:FA:55:01", "Neighbor's iPad", "Mozilla/5.0 (iPad; iOS 16)", System.currentTimeMillis() - 15000000, System.currentTimeMillis() - 14900000, "OFFLINE", 8.4)
        )

        val seededPermissions = listOf(
            Permission("fe9a21b8", "GRANTED", "DENIED", "NOT_REQUESTED", "GRANTED"),
            Permission("bc7a216", "NOT_REQUESTED", "NOT_REQUESTED", "NOT_REQUESTED", "NOT_REQUESTED"),
            Permission("ac4299b", "DENIED", "DENIED", "DENIED", "DENIED"),
            Permission("ef449aa", "NOT_REQUESTED", "NOT_REQUESTED", "NOT_REQUESTED", "NOT_REQUESTED")
        )

        for (dev in seededDevices) {
            repository.insertDevice(dev)
        }
        for (perm in seededPermissions) {
            repository.insertPermission(perm)
        }

        repository.insertLog(LogEntry(deviceId = "fe9a21b8", deviceName = "Admin's MacBook Pro", event = "CONNECTED", details = "Automatic WPA3 handoff success"))
        repository.insertLog(LogEntry(deviceId = "bc7a216", deviceName = "Smart TV Living Room", event = "CONNECTED", details = "Captive portal bypassed (Static MAC Match)"))
    }

    override fun onCleared() {
        super.onCleared()
        simulationJob?.cancel()
    }
}
