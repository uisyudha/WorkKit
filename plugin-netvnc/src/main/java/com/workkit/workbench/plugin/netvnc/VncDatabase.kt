package com.workkit.workbench.plugin.netvnc

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale
import java.util.UUID

@Entity(
    tableName = "network_devices",
    indices = [
        Index(value = ["macAddress"]),
        Index(value = ["currentIp"]),
    ],
)
data class NetworkDeviceEntity(
    @PrimaryKey val id: String,
    val deviceName: String,
    val macAddress: String? = null,
    val lastKnownIp: String = "",
    val currentIp: String,
    val vncPort: Int = 5900,
    val passwordRef: String? = null,
    val deviceType: String = DeviceType.UNKNOWN.name,
    val manufacturer: String = "",
    val hostname: String = "",
    val lastSeen: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isFavorite: Boolean = false,
    val isOnline: Boolean = false,
    val isSaved: Boolean = false,
    val vncBanner: String = "",
    val dhcpIpChanged: Boolean = false,
)

@Entity(
    tableName = "ip_history",
    foreignKeys = [
        ForeignKey(
            entity = NetworkDeviceEntity::class,
            parentColumns = ["id"],
            childColumns = ["deviceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["deviceId"])],
)
data class IpHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val deviceId: String,
    val previousIp: String,
    val newIp: String,
    val detectedAt: Long,
    val source: String = "SCAN",
)

@Dao
interface NetworkDeviceDao {
    @Query("SELECT * FROM network_devices ORDER BY isFavorite DESC, isOnline DESC, updatedAt DESC")
    fun observeAll(): Flow<List<NetworkDeviceEntity>>

    @Query("SELECT * FROM network_devices")
    suspend fun getAllSnapshot(): List<NetworkDeviceEntity>

    @Query("SELECT * FROM network_devices WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): NetworkDeviceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: NetworkDeviceEntity)

    @Query("DELETE FROM network_devices WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM network_devices WHERE isSaved = 0")
    suspend fun clearUnsavedScanCache()

    @Query("UPDATE network_devices SET isOnline = 0 WHERE isOnline = 1")
    suspend fun markAllOffline()

    @Insert
    suspend fun insertIpHistory(record: IpHistoryEntity)

    @Query("SELECT * FROM ip_history WHERE deviceId = :deviceId ORDER BY detectedAt DESC LIMIT 50")
    fun observeIpHistory(deviceId: String): Flow<List<IpHistoryEntity>>
}

@Database(
    entities = [NetworkDeviceEntity::class, IpHistoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class VncDatabase : RoomDatabase() {
    abstract fun deviceDao(): NetworkDeviceDao

    companion object {
        @Volatile
        private var INSTANCE: VncDatabase? = null

        fun getInstance(context: Context): VncDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VncDatabase::class.java,
                    "workbench_netvnc.db",
                ).fallbackToDestructiveMigration().build().also { INSTANCE = it }
            }
        }
    }
}

class NetworkDeviceRepository(
    private val dao: NetworkDeviceDao,
    private val credentialsStore: VncCredentialsStore,
) {
    fun observeDevices(): Flow<List<NetworkDevice>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeIpHistory(deviceId: String): Flow<List<IpChangeRecord>> =
        dao.observeIpHistory(deviceId).map { list ->
            list.map {
                IpChangeRecord(
                    id = it.id,
                    deviceId = it.deviceId,
                    previousIp = it.previousIp,
                    newIp = it.newIp,
                    detectedAt = it.detectedAt,
                    source = it.source,
                )
            }
        }

    suspend fun markAllOffline() {
        dao.markAllOffline()
    }

    suspend fun clearUnsavedCache() {
        dao.clearUnsavedScanCache()
    }

    /**
     * Merges a newly discovered host into Room using MAC-first DHCP identity tracking.
     * Records an IP history row whenever an existing device's IP changes.
     */
    suspend fun recordDiscoveredDevice(
        ip: String,
        macAddress: String?,
        hostname: String,
        manufacturer: String,
        vncPort: Int,
        vncBanner: String,
    ): NetworkDevice {
        val now = System.currentTimeMillis()
        val normMac = DhcpIdentityMatcher.normalizeMac(macAddress)
        val normHost = DhcpIdentityMatcher.normalizeHostname(hostname, ip)
        val vendor = manufacturer.ifBlank { OuiVendorLookup.lookup(normMac) }
        val existingList = dao.getAllSnapshot()
        val match = DhcpIdentityMatcher.findMatch(
            existing = existingList,
            macRaw = normMac,
            hostnameRaw = normHost,
            ip = ip,
        )

        return if (match != null) {
            val prev = match.device
            val ipChanged = prev.currentIp.isNotBlank() && prev.currentIp != ip
            if (ipChanged) {
                dao.insertIpHistory(
                    IpHistoryEntity(
                        deviceId = prev.id,
                        previousIp = prev.currentIp,
                        newIp = ip,
                        detectedAt = now,
                        source = "SCAN",
                    )
                )
            }
            val updated = prev.copy(
                macAddress = normMac ?: prev.macAddress,
                lastKnownIp = if (ipChanged) prev.currentIp else prev.lastKnownIp.ifBlank { ip },
                currentIp = ip,
                vncPort = if (vncBanner.isNotBlank()) vncPort else prev.vncPort,
                manufacturer = vendor.ifBlank { prev.manufacturer },
                hostname = normHost.ifBlank { prev.hostname },
                lastSeen = now,
                updatedAt = now,
                isOnline = true,
                vncBanner = vncBanner.ifBlank { prev.vncBanner },
                dhcpIpChanged = if (ipChanged) true else prev.dhcpIpChanged,
            )
            dao.upsert(updated)
            updated.toDomain()
        } else {
            val displayName = when {
                normHost.isNotEmpty() -> normHost
                vendor.isNotEmpty() -> "$vendor ($ip)"
                else -> "Host $ip"
            }
            val created = NetworkDeviceEntity(
                id = UUID.randomUUID().toString(),
                deviceName = displayName,
                macAddress = normMac,
                lastKnownIp = ip,
                currentIp = ip,
                vncPort = vncPort,
                passwordRef = null,
                deviceType = inferDeviceType(normHost, vendor).name,
                manufacturer = vendor,
                hostname = normHost,
                lastSeen = now,
                createdAt = now,
                updatedAt = now,
                isFavorite = false,
                isOnline = true,
                isSaved = false,
                vncBanner = vncBanner,
                dhcpIpChanged = false,
            )
            dao.upsert(created)
            created.toDomain()
        }
    }

    suspend fun saveOrUpdateManual(
        id: String?,
        name: String,
        ip: String,
        macRaw: String?,
        vncPort: Int,
        deviceType: DeviceType,
        manufacturer: String,
        hostname: String,
        isFavorite: Boolean,
        password: String? = null,
        username: String? = null,
    ): NetworkDevice {
        val now = System.currentTimeMillis()
        val normMac = DhcpIdentityMatcher.normalizeMac(macRaw)
        val normHost = DhcpIdentityMatcher.normalizeHostname(hostname, ip)
        val vendor = manufacturer.trim().ifBlank { OuiVendorLookup.lookup(normMac) }
        val existing = id?.let { dao.getById(it) }

        val targetId = existing?.id ?: UUID.randomUUID().toString()
        val pwdRef = if (!password.isNullOrEmpty() || !username.isNullOrEmpty()) {
            val ref = existing?.passwordRef ?: "vnc_$targetId"
            credentialsStore.saveCredentials(ref, password.orEmpty(), username.orEmpty())
            ref
        } else {
            existing?.passwordRef
        }

        val ipChanged = existing != null && existing.currentIp != ip
        if (existing != null && ipChanged) {
            dao.insertIpHistory(
                IpHistoryEntity(
                    deviceId = existing.id,
                    previousIp = existing.currentIp,
                    newIp = ip,
                    detectedAt = now,
                    source = "MANUAL",
                )
            )
        }

        val entity = NetworkDeviceEntity(
            id = targetId,
            deviceName = name.trim().ifBlank { normHost.ifBlank { ip } },
            macAddress = normMac ?: existing?.macAddress,
            lastKnownIp = if (ipChanged) existing!!.currentIp else (existing?.lastKnownIp?.ifBlank { ip } ?: ip),
            currentIp = ip.trim(),
            vncPort = vncPort.coerceIn(1, 65535),
            passwordRef = pwdRef,
            deviceType = deviceType.name,
            manufacturer = vendor,
            hostname = normHost.ifBlank { existing?.hostname.orEmpty() },
            lastSeen = existing?.lastSeen ?: now,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            isFavorite = isFavorite,
            isOnline = existing?.isOnline ?: false,
            isSaved = true,
            vncBanner = existing?.vncBanner.orEmpty(),
            dhcpIpChanged = if (ipChanged) true else (existing?.dhcpIpChanged ?: false),
        )
        dao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun promoteToSaved(deviceId: String) {
        val existing = dao.getById(deviceId) ?: return
        dao.upsert(existing.copy(isSaved = true, updatedAt = System.currentTimeMillis()))
    }

    suspend fun toggleFavorite(deviceId: String) {
        val existing = dao.getById(deviceId) ?: return
        dao.upsert(
            existing.copy(
                isFavorite = !existing.isFavorite,
                isSaved = true,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun updatePingStatus(deviceId: String, online: Boolean, vncOpen: Boolean, banner: String) {
        val existing = dao.getById(deviceId) ?: return
        val now = System.currentTimeMillis()
        dao.upsert(
            existing.copy(
                isOnline = online,
                lastSeen = if (online) now else existing.lastSeen,
                updatedAt = now,
                vncBanner = if (vncOpen && banner.isNotBlank()) banner else existing.vncBanner,
            )
        )
    }

    suspend fun saveVncCredentialsForDevice(deviceId: String, password: String, username: String) {
        val existing = dao.getById(deviceId) ?: return
        val ref = existing.passwordRef ?: "vnc_${existing.id}"
        credentialsStore.saveCredentials(ref, password, username)
        dao.upsert(existing.copy(passwordRef = ref, updatedAt = System.currentTimeMillis()))
    }

    suspend fun clearDhcpBadge(deviceId: String) {
        val existing = dao.getById(deviceId) ?: return
        dao.upsert(existing.copy(dhcpIpChanged = false))
    }

    suspend fun deleteDevice(deviceId: String) {
        val existing = dao.getById(deviceId)
        existing?.passwordRef?.let { credentialsStore.deleteCredentials(it) }
        dao.deleteById(deviceId)
    }

    private fun inferDeviceType(hostname: String, vendor: String): DeviceType {
        val hay = "$hostname $vendor".lowercase(Locale.ROOT)
        return when {
            hay.contains("raspberry") || hay.contains("pi") || hay.contains("esp") -> DeviceType.RASPBERRY_PI
            hay.contains("router") || hay.contains("mikrotik") || hay.contains("ubiquiti") || hay.contains("tp-link") -> DeviceType.ROUTER
            hay.contains("proxmox") || hay.contains("synology") || hay.contains("qnap") || hay.contains("server") || hay.contains("vmware") || hay.contains("kvm") -> DeviceType.SERVER
            hay.contains("samsung") || hay.contains("xiaomi") || hay.contains("pixel") || hay.contains("iphone") -> DeviceType.PHONE
            hay.contains("pc") || hay.contains("desktop") || hay.contains("mac") || hay.contains("dell") || hay.contains("lenovo") || hay.contains("hp") -> DeviceType.DESKTOP
            else -> DeviceType.UNKNOWN
        }
    }

    private fun NetworkDeviceEntity.toDomain(): NetworkDevice = NetworkDevice(
        id = id,
        deviceName = deviceName,
        macAddress = macAddress,
        lastKnownIp = lastKnownIp,
        currentIp = currentIp,
        vncPort = vncPort,
        passwordRef = passwordRef,
        deviceType = runCatching { DeviceType.valueOf(deviceType) }.getOrDefault(DeviceType.UNKNOWN),
        manufacturer = manufacturer,
        hostname = hostname,
        lastSeen = lastSeen,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isFavorite = isFavorite,
        isOnline = isOnline,
        isSaved = isSaved,
        vncBanner = vncBanner,
        dhcpIpChanged = dhcpIpChanged,
    )
}
