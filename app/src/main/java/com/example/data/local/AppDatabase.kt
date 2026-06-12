package com.example.data.local

import androidx.room.*
import com.example.data.model.Device
import com.example.data.model.LogEntry
import com.example.data.model.Permission
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("SELECT * FROM devices ORDER BY connectedAt DESC")
    fun getAllDevicesFlow(): Flow<List<Device>>

    @Query("SELECT * FROM devices WHERE id = :id LIMIT 1")
    suspend fun getDeviceById(id: String): Device?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDevice(device: Device)

    @Update
    suspend fun updateDevice(device: Device)

    @Query("UPDATE devices SET status = :status, lastActivityAt = :lastActivity WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, lastActivity: Long)

    @Query("UPDATE devices SET dataUsageMb = dataUsageMb + :dataMb, lastActivityAt = :lastActivity WHERE id = :id")
    suspend fun incrementDataUsage(id: String, dataMb: Double, lastActivity: Long)

    @Query("DELETE FROM devices WHERE id = :id")
    suspend fun deleteDevice(id: String)

    @Query("DELETE FROM devices")
    suspend fun deleteAllDevices()
}

@Dao
interface PermissionDao {
    @Query("SELECT * FROM permissions WHERE deviceId = :deviceId LIMIT 1")
    fun getPermissionFlow(deviceId: String): Flow<Permission?>

    @Query("SELECT * FROM permissions WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getPermission(deviceId: String): Permission?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPermission(permission: Permission)
}

@Dao
interface LogDao {
    @Query("SELECT * FROM logs ORDER BY timestamp DESC")
    fun getAllLogsFlow(): Flow<List<LogEntry>>

    @Query("SELECT * FROM logs WHERE deviceId = :deviceId ORDER BY timestamp DESC")
    fun getLogsForDeviceFlow(deviceId: String): Flow<List<LogEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: LogEntry)

    @Query("DELETE FROM logs")
    suspend fun clearLogs()
}

@Database(entities = [Device::class, Permission::class, LogEntry::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun permissionDao(): PermissionDao
    abstract fun logDao(): LogDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: android.content.Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hotspot_manager_db"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
