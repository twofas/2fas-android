// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services

import android.app.Application
import android.net.Uri
import com.twofasapp.cipher.backup.BackupCipher
import com.twofasapp.cipher.backup.DataEncrypted
import com.twofasapp.cipher.backup.argon2.Argon2BackupCipher
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.domain.Service
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.environment.DeviceIdProvider
import com.twofasapp.common.logger.Flog
import com.twofasapp.common.storage.DataStoreOwner
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.cloud.googledrive.GoogleDrive
import com.twofasapp.data.cloud.googledrive.GoogleDriveFileResult
import com.twofasapp.data.cloud.googledrive.GoogleDriveResult
import com.twofasapp.data.services.backup.BackupCodec
import com.twofasapp.data.services.backup.BackupSecretNormalizer
import com.twofasapp.data.services.backup.legacy.LegacyBackupCodec
import com.twofasapp.data.services.domain.BackupContent
import com.twofasapp.data.services.domain.BackupContentCreateResult
import com.twofasapp.data.services.domain.BackupFormat
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.domain.CloudBackupGetResult
import com.twofasapp.data.services.domain.CloudBackupStatus
import com.twofasapp.data.services.domain.CloudBackupUpdateResult
import com.twofasapp.data.services.domain.CloudSyncError
import com.twofasapp.data.services.domain.CloudSyncStatus
import com.twofasapp.data.services.domain.CloudSyncTrigger
import com.twofasapp.data.services.domain.Group
import com.twofasapp.data.services.domain.asDomain
import com.twofasapp.data.services.exceptions.DecryptWrongPassword
import com.twofasapp.data.services.exceptions.FileTooBigException
import com.twofasapp.data.services.exceptions.UnsupportedBackupSchemaException
import com.twofasapp.data.services.local.BackupLocalSource
import com.twofasapp.data.services.local.model.RemoteBackupKey
import com.twofasapp.data.services.local.model.RemoteBackupStatusEntity
import com.twofasapp.data.services.mapper.asBackup
import com.twofasapp.data.services.mapper.asDomain
import com.twofasapp.data.services.remote.CloudSyncWorkDispatcher
import com.twofasapp.data.services.remote.WipeGoogleDriveWorkDispatcher
import com.twofasapp.parsers.LegacyTypeToId
import com.twofasapp.parsers.ServiceIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.util.Locale
import javax.crypto.AEADBadTagException

class BackupRepositoryImpl internal constructor(
    dataStoreOwner: DataStoreOwner,
    private val context: Application,
    private val dispatchers: Dispatchers,
    private val appBuild: AppBuild,
    private val deviceIdProvider: DeviceIdProvider,
    private val timeProvider: TimeProvider,
    private val servicesRepository: ServicesRepository,
    private val groupsRepository: GroupsRepository,
    private val backupCipher: BackupCipher,
    private val argon2BackupCipher: Argon2BackupCipher,
    private val backupCodec: BackupCodec,
    private val legacyBackupCodec: LegacyBackupCodec,
    private val cloudSyncWorkDispatcher: CloudSyncWorkDispatcher,
    private val local: BackupLocalSource,
    private val wipeGoogleDriveWorkDispatcher: WipeGoogleDriveWorkDispatcher,
    private val googleDrive: GoogleDrive,
) : BackupRepository, DataStoreOwner by dataStoreOwner {

    private val cloudSyncStatusFlow = MutableStateFlow<CloudSyncStatus>(CloudSyncStatus.Default)
    private val passwordForCloudSync = MutableStateFlow<String?>(null)

    override fun dispatchCloudSync(trigger: CloudSyncTrigger, password: String?) {
        cloudSyncWorkDispatcher.tryDispatch(
            trigger = trigger,
            password = password,
        )
    }

    override fun dispatchWipeData() {
        Flog.persist(tag = "Backup", message = "Wipe cloud data dispatched")

        GlobalScope.launch {
            local.setRemoteBackupStatus(RemoteBackupStatusEntity(schemaVersion = BackupSnapshot.CurrentSchema))
            local.deleteRemoteBackupStatus()
            local.deleteRemoteBackupKey()
            local.clearDeletionRecords()
            wipeGoogleDriveWorkDispatcher.dispatch()
        }
    }

    override suspend fun createBackupFileSerialized(
        password: String?,
    ): String {
        return withContext(dispatchers.io) {
            val groups = groupsRepository.observeGroups().first()
            val services = servicesRepository.observeServices().first()
            val now = timeProvider.systemCurrentTime()
            val deviceId = runCatching { deviceIdProvider.getDeviceId() }.getOrNull()

            backupCodec.encode(
                services = services,
                groups = groups,
                deleted = null, // Spec 5.3: absent in local backups
                updatedAt = now,
                deviceId = deviceId,
                deviceName = appBuild.deviceName,
                password = password,
            ).serialized
        }
    }

    override suspend fun readBackupFile(fileUri: Uri): BackupSnapshot {
        return withContext(dispatchers.io) {
            val size = context.contentResolver.openAssetFileDescriptor(fileUri, "r")!!.use { it.length }

            if (size > MaxBackupFileSizeBytes) {
                throw FileTooBigException()
            }

            val contentSerialized = try {
                context.contentResolver.openInputStream(fileUri)!!.use {
                    it.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText)
                }
            } catch (_: OutOfMemoryError) {
                throw FileTooBigException()
            }

            decodeBackupJson(contentSerialized, timeProvider.systemCurrentTime())
        }
    }

    internal fun decodeBackupJson(rawJson: String, nowMillis: Long): BackupSnapshot {
        return if (backupCodec.isCurrentFormatJson(rawJson)) {
            backupCodec.decode(rawJson, nowMillis)
        } else {
            legacyBackupCodec.decode(rawJson)
        }
    }

    override suspend fun decryptBackupFile(
        snapshot: BackupSnapshot,
        password: String,
    ): BackupSnapshot {
        return withContext(dispatchers.io) {
            val raw = snapshot.rawEncryptedContent ?: throw IllegalArgumentException("Snapshot has no encrypted payload")

            when (snapshot.format) {
                BackupFormat.Current -> backupCodec.decrypt(
                    rawJson = raw,
                    nowMillis = timeProvider.systemCurrentTime(),
                    password = password,
                ).snapshot

                BackupFormat.Legacy -> legacyBackupCodec.decrypt(
                    rawJson = raw,
                    password = password,
                ).snapshot
            }
        }
    }

    override suspend fun import(snapshot: BackupSnapshot) {
        withContext(dispatchers.io) {
            // Import groups (skip default null group)
            snapshot.groups.filter { !it.id.isNullOrBlank() }.forEach { group ->
                groupsRepository.addGroup(group)
                group.id?.let { local.removeGroupDeletion(it) }
            }

            val localKeys = servicesRepository.getServices()
                .map { serviceKey(it.secret, snapshot.format) }
                .toSet()

            val servicesToImport = snapshot.services
                .filter { serviceKey(it.secret, snapshot.format) !in localKeys }

            servicesToImport.forEach { service ->
                servicesRepository.checkServiceValid(service)
            }

            servicesRepository.addServices(servicesToImport)
            servicesToImport.forEach { local.removeServiceDeletion(it.secret) }

            // Spec 5.3: local file import MUST ignore deletion records (`deleted`).
            Flog.persist(
                tag = "Backup",
                message = "Imported: services=${servicesToImport.size}/${snapshot.services.size}" +
                    " groups=${snapshot.groups.size} schema=${snapshot.schemaVersion} format=${snapshot.format}",
            )
        }
    }

    override suspend fun createBackupContent(
        password: String?,
        keyEncoded: String?,
        saltEncoded: String?,
        account: String?,
    ): BackupContentCreateResult {
        return withContext(dispatchers.io) {
            val groups = groupsRepository.observeGroups().first().asBackup()
            val services = servicesRepository.getServices().asBackup()

            val backupContent = BackupContent(
                services = services,
                groups = groups,
                updatedAt = timeProvider.systemCurrentTime(),
                appVersionCode = appBuild.versionCode,
                appVersionName = appBuild.versionName,
                account = account,
            )

            if (password == null && keyEncoded == null) {
                return@withContext BackupContentCreateResult(backupContent)
            }

            val dataEncrypted = backupCipher.encrypt(
                reference = BackupContent.Reference,
                services = json.encodeToString(backupContent.services),
                password = password,
                keyEncoded = keyEncoded,
                saltEncoded = saltEncoded,
            )

            BackupContentCreateResult(
                backupContent = backupContent.copy(
                    services = emptyList(),
                    servicesEncrypted = dataEncrypted.services.value,
                    reference = dataEncrypted.reference.value,
                ),
                keyEncoded = dataEncrypted.keyEncoded,
                saltEncoded = dataEncrypted.saltEncoded,
            )
        }
    }

    override suspend fun createBackupContentSerialized(
        password: String?,
        keyEncoded: String?,
        saltEncoded: String?,
        account: String?,
    ): String {
        return json.encodeToString(createBackupContent(password, keyEncoded, saltEncoded, account).backupContent)
    }

    override suspend fun readBackupContent(
        fileUri: Uri,
    ): BackupContent {
        return withContext(dispatchers.io) {
            val size = context.contentResolver.openAssetFileDescriptor(fileUri, "r")!!.use { it.length }

            if (size > MaxBackupFileSizeBytes) {
                throw FileTooBigException()
            }

            try {
                context.contentResolver.openInputStream(fileUri)!!.use {
                    val contentSerialized = it.bufferedReader(Charsets.UTF_8).use(BufferedReader::readText)
                    json.decodeFromString<BackupContent>(contentSerialized)
                }
            } catch (_: OutOfMemoryError) {
                throw FileTooBigException()
            }
        }
    }

    override suspend fun decryptBackupContent(
        backupContent: BackupContent,
        password: String?,
        keyEncoded: String?,
    ): BackupContent {
        return withContext(dispatchers.io) {
            try {
                val decryptedContent = backupCipher.decrypt(
                    reference = DataEncrypted(backupContent.reference!!),
                    services = DataEncrypted(backupContent.servicesEncrypted!!),
                    password = password,
                    keyEncoded = keyEncoded,
                )

                backupContent.copy(
                    services = json.decodeFromString(decryptedContent.services),
                    servicesEncrypted = null,
                    reference = null,
                )
            } catch (e: Exception) {
                if (e is AEADBadTagException) {
                    throw DecryptWrongPassword()
                } else {
                    throw e
                }
            }
        }
    }

    override suspend fun import(backupContent: BackupContent) {
        withContext(dispatchers.io) {
            backupContent.groups.forEach { group ->
                groupsRepository.addGroup(group.asDomain())
            }

            val localSecrets = servicesRepository.getServices().map { it.secret.lowercase() }

            val servicesToImport = backupContent.services
                .filter { localSecrets.contains(it.secret.lowercase()).not() }
                .sortedBy { it.order.position }
                .map {
                    val serviceTypeIdFromLegacy = it.type?.name?.let { type -> LegacyTypeToId.serviceIds.getOrDefault(type, null) }
                    var iconCollectionIdFromLegacy = ServiceIcons.getIconCollection(serviceTypeIdFromLegacy.orEmpty())
                    val brandId = it.icon?.brand?.id?.name
                    if (brandId.isNullOrBlank().not()) {
                        val serviceTypeIdForBrand = LegacyTypeToId.serviceIds.getOrDefault(brandId!!, null)
                        if (serviceTypeIdForBrand.isNullOrBlank().not()) {
                            iconCollectionIdFromLegacy = ServiceIcons.getIconCollection(serviceTypeIdForBrand!!)
                        }
                    }

                    if (iconCollectionIdFromLegacy.isBlank() || iconCollectionIdFromLegacy == ServiceIcons.defaultCollectionId) {
                        val serviceTypeIdForManualName = LegacyTypeToId.manualNames.getOrDefault(it.name.lowercase(), null)
                        if (serviceTypeIdForManualName.isNullOrBlank().not()) {
                            iconCollectionIdFromLegacy = ServiceIcons.getIconCollection(serviceTypeIdForManualName!!)
                        }
                    }

                    it.asDomain(
                        serviceTypeIdFromLegacy = serviceTypeIdFromLegacy,
                        iconCollectionIdFromLegacy = iconCollectionIdFromLegacy,
                    )
                }

            servicesToImport.forEach { service ->
                servicesRepository.checkServiceValid(service)
            }

            servicesRepository.addServices(servicesToImport)

            Flog.persist(
                tag = "Backup",
                message = "Imported: services=${servicesToImport.size}/${backupContent.services.size}" +
                    " groups=${backupContent.groups.size} schema=${backupContent.schemaVersion}",
            )
        }
    }

    override suspend fun setCloudSyncActive(email: String) {
        Flog.persist(tag = "Backup", message = "Cloud sync turned on")
        local.setRemoteBackupStatus(
            RemoteBackupStatusEntity(
                syncProvider = RemoteBackupStatusEntity.SyncProvider.GOOGLE_DRIVE,
                state = RemoteBackupStatusEntity.State.ACTIVE,
                account = email,
                schemaVersion = BackupSnapshot.CurrentSchema,
            ),
        )
    }

    override suspend fun setCloudSyncNotConfigured() {
        Flog.persist(tag = "Backup", message = "Cloud sync turned off")
        local.updateRemoteBackupStatus {
            it.copy(
                state = RemoteBackupStatusEntity.State.NOT_CONFIGURED,
                reference = null,
                isEncrypted = false,
            )
        }
        local.deleteRemoteBackupKey()
    }

    override suspend fun getCloudBackup(password: String?): CloudBackupGetResult {
        return when (val fileResult = googleDrive.getBackupFile()) {
            is GoogleDriveFileResult.Success -> {
                val raw = fileResult.fileContent
                if (raw.isBlank()) {
                    return CloudBackupGetResult.Success(BackupSnapshot.Empty)
                }

                val now = timeProvider.systemCurrentTime()
                try {
                    val remoteKey = local.getRemoteBackupKey()

                    if (backupCodec.isCurrentFormatJson(raw)) {
                        val envelope = backupCodec.decode(raw, now)
                        val snapshot = if (envelope.isEncrypted) {
                            if (password.isNullOrEmpty() && !remoteKey.hasV5Key()) {
                                local.updateRemoteBackupStatus {
                                    it.copy(reference = null, isEncrypted = true)
                                }
                                return CloudBackupGetResult.Failure(CloudSyncError.DecryptNoPassword)
                            }
                            try {
                                val decrypted = backupCodec.decrypt(
                                    rawJson = raw,
                                    nowMillis = now,
                                    password = password,
                                    keyEncoded = if (password.isNullOrEmpty()) remoteKey.v5KeyEncoded else null,
                                )
                                local.setRemoteBackupKey(
                                    RemoteBackupKey(
                                        v5KeyEncoded = decrypted.keyEncoded,
                                        v5SaltEncoded = decrypted.saltBase64,
                                        v5KdfVersion = decrypted.kdfParams.version,
                                        v5KdfIterations = decrypted.kdfParams.iterations,
                                        v5KdfMemoryKiB = decrypted.kdfParams.memoryKiB,
                                        v5KdfParallelism = decrypted.kdfParams.parallelism,
                                        v5KdfKeyLength = decrypted.kdfParams.keyLength,
                                    ),
                                )
                                local.updateRemoteBackupStatus {
                                    it.copy(reference = null, isEncrypted = true)
                                }
                                decrypted.snapshot
                            } catch (_: DecryptWrongPassword) {
                                return CloudBackupGetResult.Failure(CloudSyncError.DecryptWrongPassword)
                            } catch (e: Exception) {
                                Flog.persist(tag = "Backup", message = "Decrypt cloud v5 failed (${e::class.simpleName})")
                                return CloudBackupGetResult.Failure(CloudSyncError.DecryptUnknownFailure)
                            }
                        } else {
                            local.deleteRemoteBackupKey()
                            local.updateRemoteBackupStatus {
                                it.copy(reference = null, isEncrypted = false)
                            }
                            envelope
                        }

                        CloudBackupGetResult.Success(
                            snapshot = snapshot,
                            sourceSchemaVersion = BackupSnapshot.CurrentSchema,
                        )
                    } else {
                        val envelope = legacyBackupCodec.decode(raw)
                        val legacyEncryptedRef = legacyBackupCodec.extractReference(raw)
                        val snapshot = if (envelope.isEncrypted) {
                            if (password.isNullOrEmpty()) {
                                local.updateRemoteBackupStatus {
                                    it.copy(reference = legacyEncryptedRef, isEncrypted = true)
                                }
                                return CloudBackupGetResult.Failure(CloudSyncError.DecryptNoPassword)
                            }
                            try {
                                val decrypted = legacyBackupCodec.decrypt(
                                    rawJson = raw,
                                    password = password,
                                )
                                local.updateRemoteBackupStatus {
                                    it.copy(reference = legacyEncryptedRef, isEncrypted = true)
                                }
                                decrypted.snapshot
                            } catch (_: DecryptWrongPassword) {
                                return CloudBackupGetResult.Failure(CloudSyncError.DecryptWrongPassword)
                            } catch (e: Exception) {
                                Flog.persist(tag = "Backup", message = "Decrypt legacy cloud failed (${e::class.simpleName})")
                                return CloudBackupGetResult.Failure(CloudSyncError.DecryptUnknownFailure)
                            }
                        } else {
                            local.deleteRemoteBackupKey()
                            local.updateRemoteBackupStatus {
                                it.copy(reference = null, isEncrypted = false)
                            }
                            envelope
                        }

                        CloudBackupGetResult.Success(
                            snapshot = snapshot,
                            sourceSchemaVersion = snapshot.schemaVersion,
                        )
                    }
                } catch (e: UnsupportedBackupSchemaException) {
                    Flog.persist(tag = "Backup", message = "Cloud backup unsupported schema=${e.fileSchemaVersion}")
                    CloudBackupGetResult.Failure(CloudSyncError.UnsupportedSchemaVersion)
                } catch (e: Exception) {
                    Flog.persist(tag = "Backup", message = "Get cloud backup failed (${e::class.simpleName})")
                    CloudBackupGetResult.Failure(CloudSyncError.JsonParsingFailure)
                }
            }

            is GoogleDriveFileResult.Failure -> {
                CloudBackupGetResult.Failure(fileResult.error.asDomain())
            }
        }
    }

    override suspend fun updateCloudBackup(
        password: String?,
        firstConnect: Boolean,
        updatedAt: Long,
        removeEncryption: Boolean,
    ): CloudBackupUpdateResult {
        return withContext(dispatchers.io) {
            try {
                val existingKey = local.getRemoteBackupKey()
                val groups = groupsRepository.observeGroups().first()
                val orderedServices = servicesRepository.observeServices().first()
                val services = if (firstConnect) {
                    orderedServices.map { it.copy(updatedAt = updatedAt) }
                } else {
                    orderedServices
                }

                val activeServiceIds = services.map { BackupSecretNormalizer.computeServiceId(it.secret) }.toSet()
                val activeGroupIdsLower = groups.mapNotNull { it.id?.lowercase(Locale.US) }.toSet()
                val tombstones = local.getActiveDeletionRecords(
                    nowMillis = updatedAt,
                    activeServiceIds = activeServiceIds,
                    activeGroupIdsLower = activeGroupIdsLower,
                )

                val useV5CachedKey = !removeEncryption && password == null && existingKey.hasV5Key()
                val deviceId = runCatching { deviceIdProvider.getDeviceId() }.getOrNull()

                val encoded = backupCodec.encode(
                    services = services,
                    groups = groups,
                    deleted = tombstones,
                    updatedAt = updatedAt,
                    deviceId = deviceId,
                    deviceName = appBuild.deviceName,
                    password = password,
                    keyEncoded = if (useV5CachedKey) existingKey.v5KeyEncoded else null,
                    saltBase64 = if (useV5CachedKey) existingKey.v5SaltEncoded else null,
                    kdfParams = existingKey.toV5KdfParams(),
                )

                when (val updateResult = googleDrive.updateBackupFile(encoded.serialized)) {
                    is GoogleDriveResult.Success -> {
                        val kdf = encoded.kdfParams
                        if (encoded.isEncrypted && kdf != null) {
                            local.setRemoteBackupKey(
                                RemoteBackupKey(
                                    v5KeyEncoded = encoded.keyEncoded.orEmpty(),
                                    v5SaltEncoded = encoded.saltBase64.orEmpty(),
                                    v5KdfVersion = kdf.version,
                                    v5KdfIterations = kdf.iterations,
                                    v5KdfMemoryKiB = kdf.memoryKiB,
                                    v5KdfParallelism = kdf.parallelism,
                                    v5KdfKeyLength = kdf.keyLength,
                                ),
                            )
                            local.updateRemoteBackupStatus {
                                it.copy(
                                    reference = null,
                                    isEncrypted = true,
                                    lastSyncMillis = updatedAt,
                                    schemaVersion = BackupSnapshot.CurrentSchema,
                                )
                            }
                        } else {
                            local.updateRemoteBackupStatus {
                                it.copy(
                                    reference = null,
                                    isEncrypted = false,
                                    lastSyncMillis = updatedAt,
                                    schemaVersion = BackupSnapshot.CurrentSchema,
                                )
                            }
                            local.deleteRemoteBackupKey()
                        }

                        CloudBackupUpdateResult.Success
                    }

                    is GoogleDriveResult.Failure -> {
                        CloudBackupUpdateResult.Failure(error = updateResult.error.asDomain())
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Flog.persist(tag = "Backup", message = "Update cloud backup failed (${e::class.simpleName})")
                CloudBackupUpdateResult.Failure(error = CloudSyncError.EncryptUnknownFailure)
            }
        }
    }

    override suspend fun checkCloudBackupPassword(password: String?): Boolean {
        if (password == null) return false

        return try {
            val remoteKey = local.getRemoteBackupKey()

            // Fast constant-time local check for cached Argon2id key (works offline too!)
            if (remoteKey.hasV5Key()) {
                val isCorrect = argon2BackupCipher.verifyPasswordAgainstCachedKey(
                    password = password,
                    saltBase64 = remoteKey.v5SaltEncoded,
                    kdfParams = remoteKey.toV5KdfParams(),
                    expectedKeyEncoded = remoteKey.v5KeyEncoded,
                )
                Flog.persist(tag = "Backup", message = "Check cloud backup password (cached): correct=$isCorrect")
                return isCorrect
            }

            // Remote backup without cached key yet (e.g. FirstConnect / DecryptNoPassword / legacy migration)
            val fileResult = googleDrive.getBackupFile()
            if (fileResult is GoogleDriveFileResult.Success && fileResult.fileContent.isNotBlank()) {
                val raw = fileResult.fileContent
                if (backupCodec.isCurrentFormatJson(raw)) {
                    val decrypted = backupCodec.decrypt(
                        rawJson = raw,
                        nowMillis = timeProvider.systemCurrentTime(),
                        password = password,
                    )
                    local.setRemoteBackupKey(
                        RemoteBackupKey(
                            v5KeyEncoded = decrypted.keyEncoded,
                            v5SaltEncoded = decrypted.saltBase64,
                            v5KdfVersion = decrypted.kdfParams.version,
                            v5KdfIterations = decrypted.kdfParams.iterations,
                            v5KdfMemoryKiB = decrypted.kdfParams.memoryKiB,
                            v5KdfParallelism = decrypted.kdfParams.parallelism,
                            v5KdfKeyLength = decrypted.kdfParams.keyLength,
                        ),
                    )
                } else {
                    legacyBackupCodec.decrypt(rawJson = raw, password = password)
                }
                Flog.persist(tag = "Backup", message = "Check cloud backup password (remote): correct=true")
                return true
            }

            false
        } catch (_: DecryptWrongPassword) {
            Flog.persist(tag = "Backup", message = "Check cloud backup password: correct=false")
            false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Flog.persist(tag = "Backup", message = "Check cloud backup password failed (${e::class.simpleName})")
            false
        }
    }

    override fun observeCloudBackupStatus(): Flow<CloudBackupStatus> {
        return local.observeRemoteBackupStatus().map {
            CloudBackupStatus(
                active = it.state == RemoteBackupStatusEntity.State.ACTIVE,
                account = it.account,
                lastSyncMillis = it.lastSyncMillis,
                reference = it.reference,
                isEncrypted = it.isEncrypted,
            )
        }
    }

    override fun observeBackupEnabled(): Flow<Boolean> {
        return local.observeRemoteBackupStatus().map {
            it.state == RemoteBackupStatusEntity.State.ACTIVE
        }
    }

    override fun observeCloudSyncStatus(): Flow<CloudSyncStatus> {
        return cloudSyncStatusFlow
    }

    override fun publishCloudSyncStatus(status: CloudSyncStatus) {
        cloudSyncStatusFlow.tryEmit(status)
    }

    override fun setPasswordForCloudSync(password: String?) {
        passwordForCloudSync.tryEmit(password)
    }

    override fun observePasswordForCloudSync(): Flow<String?> {
        return passwordForCloudSync
    }

    override suspend fun getRemoteBackupKey(): RemoteBackupKey {
        return local.getRemoteBackupKey()
    }

    override suspend fun deleteRemoteBackupKey() {
        local.deleteRemoteBackupKey()
    }

    private fun serviceKey(secret: String, format: BackupFormat): String {
        return when (format) {
            BackupFormat.Current -> BackupSecretNormalizer.normalizeSecret(secret)
            BackupFormat.Legacy -> secret.lowercase(Locale.US)
        }
    }

    private companion object {
        const val MaxBackupFileSizeBytes = 100 * 1024 * 1024L
    }
}