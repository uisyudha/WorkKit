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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    val groupName: String = "",
    val groupId: String? = null,
)

@Entity(tableName = "device_groups")
data class DeviceGroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val subnetHint: String = "",
    val colorHex: Long = GroupColorPresets.DEFAULT_COLOR_HEX,
    val createdAt: Long = System.currentTimeMillis(),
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

    @Query("UPDATE network_devices SET groupName = :groupName, updatedAt = :updatedAt WHERE id = :deviceId")
    suspend fun updateGroup(deviceId: String, groupName: String, updatedAt: Long)

    @Query("UPDATE network_devices SET groupName = :newName, updatedAt = :updatedAt WHERE LOWER(TRIM(groupName)) = LOWER(TRIM(:oldName))")
    suspend fun renameGroup(oldName: String, newName: String, updatedAt: Long)

    @Query("UPDATE network_devices SET groupName = '', updatedAt = :updatedAt WHERE LOWER(TRIM(groupName)) = LOWER(TRIM(:groupName))")
    suspend fun clearGroup(groupName: String, updatedAt: Long)

    @Query("UPDATE network_devices SET groupId = :groupId, groupName = :groupName, updatedAt = :updatedAt WHERE id = :deviceId")
    suspend fun updateDeviceGroupRef(deviceId: String, groupId: String?, groupName: String, updatedAt: Long)

    @Query("UPDATE network_devices SET groupName = :groupName, updatedAt = :updatedAt WHERE groupId = :groupId")
    suspend fun syncGroupNameById(groupId: String, groupName: String, updatedAt: Long)

    @Query("UPDATE network_devices SET groupId = NULL, groupName = '', updatedAt = :updatedAt WHERE groupId = :groupId")
    suspend fun clearDeviceGroupById(groupId: String, updatedAt: Long)
}

@Dao
interface DeviceGroupDao {
    @Query("SELECT * FROM device_groups ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<DeviceGroupEntity>>

    @Query("SELECT * FROM device_groups ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAllSnapshot(): List<DeviceGroupEntity>

    @Query("SELECT * FROM device_groups WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DeviceGroupEntity?

    @Query("SELECT * FROM device_groups WHERE LOWER(TRIM(name)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun getByName(name: String): DeviceGroupEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(group: DeviceGroupEntity)

    @Query("DELETE FROM device_groups WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(
    entities = [NetworkDeviceEntity::class, IpHistoryEntity::class, DeviceGroupEntity::class],
    version = 3,
    exportSchema = false,
)
abstract class VncDatabase : RoomDatabase() {
    abstract fun deviceDao(): NetworkDeviceDao
    abstract fun groupDao(): DeviceGroupDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE network_devices ADD COLUMN groupName TEXT NOT NULL DEFAULT ''"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE network_devices ADD COLUMN groupId TEXT"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS device_groups (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        subnetHint TEXT NOT NULL DEFAULT '',
                        colorHex INTEGER NOT NULL DEFAULT ${GroupColorPresets.DEFAULT_COLOR_HEX},
                        createdAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: VncDatabase? = null

        fun getInstance(context: Context): VncDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    VncDatabase::class.java,
                    "workbench_netvnc.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

class NetworkDeviceRepository(
    private val dao: NetworkDeviceDao,
    private val credentialsStore: VncCredentialsStore,
    private val groupDao: DeviceGroupDao? = null,
) {
    fun observeDevices(): Flow<List<NetworkDevice>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeGroups(): Flow<List<DeviceGroup>> =
        groupDao?.observeAll()?.map { list -> list.map { it.toDomain() } }
            ?: kotlinx.coroutines.flow.flowOf(emptyList())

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
        groupName: String? = null,
        groupId: String? = null,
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
            groupName = resolvedGroupName(existing, groupId, groupName),
            groupId = resolvedGroupId(existing, groupId, groupName),
        )
        dao.upsert(entity)
        return entity.toDomain()
    }

    private suspend fun resolvedGroupId(
        existing: NetworkDeviceEntity?,
        groupId: String?,
        groupName: String?,
    ): String? {
        if (!groupId.isNullOrBlank()) return groupId
        if (groupName == null) return existing?.groupId
        val norm = DeviceGroupingHelper.normalizeGroupName(groupName)
        if (norm.isEmpty()) return null
        val gDao = groupDao ?: return null
        val found = gDao.getByName(norm)
        if (found != null) return found.id
        val created = DeviceGroupEntity(
            id = "grp_${UUID.randomUUID().toString().take(8)}",
            name = norm,
            colorHex = GroupColorPresets.PALETTE[gDao.getAllSnapshot().size % GroupColorPresets.PALETTE.size],
        )
        gDao.upsert(created)
        return created.id
    }

    private suspend fun resolvedGroupName(
        existing: NetworkDeviceEntity?,
        groupId: String?,
        groupName: String?,
    ): String {
        if (!groupId.isNullOrBlank()) {
            return groupDao?.getById(groupId)?.name
                ?: DeviceGroupingHelper.normalizeGroupName(groupName.orEmpty())
        }
        return if (groupName != null) {
            DeviceGroupingHelper.normalizeGroupName(groupName)
        } else {
            existing?.groupName.orEmpty()
        }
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

    suspend fun setDeviceGroup(deviceId: String, groupName: String) {
        val normalized = DeviceGroupingHelper.normalizeGroupName(groupName)
        if (normalized.isEmpty()) {
            dao.updateDeviceGroupRef(deviceId, null, "", System.currentTimeMillis())
            return
        }
        val gDao = groupDao
        if (gDao != null) {
            val target = gDao.getByName(normalized) ?: DeviceGroupEntity(
                id = "grp_${UUID.randomUUID().toString().take(8)}",
                name = normalized,
                colorHex = GroupColorPresets.PALETTE[gDao.getAllSnapshot().size % GroupColorPresets.PALETTE.size],
            ).also { gDao.upsert(it) }
            dao.updateDeviceGroupRef(deviceId, target.id, target.name, System.currentTimeMillis())
        } else {
            dao.updateGroup(deviceId, normalized, System.currentTimeMillis())
        }
    }

    suspend fun assignDeviceToGroupId(deviceId: String, groupId: String?) {
        val now = System.currentTimeMillis()
        if (groupId.isNullOrBlank()) {
            dao.updateDeviceGroupRef(deviceId, null, "", now)
            return
        }
        val group = groupDao?.getById(groupId) ?: return
        dao.updateDeviceGroupRef(deviceId, group.id, group.name, now)
    }

    suspend fun createOrUpdateGroup(
        id: String? = null,
        name: String,
        subnetHint: String = "",
        colorHex: Long = GroupColorPresets.DEFAULT_COLOR_HEX,
    ): DeviceGroup? {
        val gDao = groupDao ?: return null
        val normName = DeviceGroupingHelper.normalizeGroupName(name)
        if (normName.isEmpty()) return null
        val existing = id?.let { gDao.getById(it) }
        val now = System.currentTimeMillis()
        val entity = DeviceGroupEntity(
            id = existing?.id ?: "grp_${UUID.randomUUID().toString().take(8)}",
            name = normName,
            subnetHint = subnetHint.trim().take(32),
            colorHex = colorHex,
            createdAt = existing?.createdAt ?: now,
        )
        gDao.upsert(entity)
        if (existing != null) {
            dao.syncGroupNameById(entity.id, entity.name, now)
        }
        return entity.toDomain()
    }

    suspend fun deleteGroupById(groupId: String) {
        val now = System.currentTimeMillis()
        dao.clearDeviceGroupById(groupId, now)
        groupDao?.deleteById(groupId)
    }

    suspend fun renameGroup(oldName: String, newName: String) {
        val oldNorm = DeviceGroupingHelper.normalizeGroupName(oldName)
        val newNorm = DeviceGroupingHelper.normalizeGroupName(newName)
        if (oldNorm.isEmpty() || newNorm.isEmpty()) return
        if (oldNorm.equals(newNorm, ignoreCase = false)) return
        val now = System.currentTimeMillis()
        val existing = groupDao?.getByName(oldNorm)
        if (existing != null) {
            groupDao.upsert(existing.copy(name = newNorm))
            dao.syncGroupNameById(existing.id, newNorm, now)
        } else {
            dao.renameGroup(oldNorm, newNorm, now)
        }
    }

    suspend fun deleteGroup(groupName: String) {
        val norm = DeviceGroupingHelper.normalizeGroupName(groupName)
        if (norm.isEmpty()) return
        val existing = groupDao?.getByName(norm)
        if (existing != null) {
            deleteGroupById(existing.id)
        } else {
            dao.clearGroup(norm, System.currentTimeMillis())
        }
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
        groupName = groupName,
        groupId = groupId,
    )

    private fun DeviceGroupEntity.toDomain(): DeviceGroup = DeviceGroup(
        id = id,
        name = name,
        subnetHint = subnetHint,
        colorHex = colorHex,
        createdAt = createdAt,
    )
}
