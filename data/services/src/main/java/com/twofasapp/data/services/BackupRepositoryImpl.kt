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
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.logger.Flog
import com.twofasapp.common.storage.DataStoreOwner
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.cloud.googledrive.GoogleDrive
import com.twofasapp.data.cloud.googledrive.GoogleDriveFileResult
import com.twofasapp.data.cloud.googledrive.GoogleDriveResult
import com.twofasapp.data.services.domain.BackupContent
import com.twofasapp.data.services.domain.BackupContentCreateResult
import com.twofasapp.data.services.domain.CloudBackupGetResult
import com.twofasapp.data.services.domain.CloudBackupStatus
import com.twofasapp.data.services.domain.CloudBackupUpdateResult
import com.twofasapp.data.services.domain.CloudSyncError
import com.twofasapp.data.services.domain.CloudSyncStatus
import com.twofasapp.data.services.domain.CloudSyncTrigger
import com.twofasapp.data.services.domain.asDomain
import com.twofasapp.data.services.exceptions.DecryptWrongPassword
import com.twofasapp.data.services.exceptions.FileTooBigException
import com.twofasapp.data.services.local.BackupLocalSource
import com.twofasapp.data.services.local.model.RemoteBackupKey
import com.twofasapp.data.services.local.model.RemoteBackupStatusEntity
import com.twofasapp.data.services.local.model.isSet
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
import javax.crypto.AEADBadTagException

class BackupRepositoryImpl(
    dataStoreOwner: DataStoreOwner,
    private val context: Application,
    private val dispatchers: Dispatchers,
    private val appBuild: AppBuild,
    private val timeProvider: TimeProvider,
    private val servicesRepository: ServicesRepository,
    private val groupsRepository: GroupsRepository,
    private val backupCipher: BackupCipher,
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
            local.setRemoteBackupStatus(RemoteBackupStatusEntity(schemaVersion = BackupContent.CurrentSchema))
            local.deleteRemoteBackupStatus()
            local.deleteRemoteBackupKey()
            wipeGoogleDriveWorkDispatcher.dispatch()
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
        return serializeBackupContent(createBackupContent(password, keyEncoded, saltEncoded, account).backupContent)
    }

    override suspend fun readBackupContent(
        fileUri: Uri,
    ): BackupContent {
        return withContext(dispatchers.io) {
            val size = context.contentResolver.openAssetFileDescriptor(fileUri, "r")!!.use { it.length }

            // Ignore too big files
            if (size > 100 * 1024 * 1024) {
                throw FileTooBigException()
            }

            // Deserialize content from file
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
                // Decrypt reference and services
                val decryptedContent = backupCipher.decrypt(
                    reference = DataEncrypted(backupContent.reference!!),
                    services = DataEncrypted(backupContent.servicesEncrypted!!),
                    password = password,
                    keyEncoded = keyEncoded,
                )

                // If success return backup content with replaced services to decrypted ones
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
            // Import groups
            backupContent.groups.forEach { group ->
                groupsRepository.addGroup(group.asDomain())
            }

            // Import services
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
                // Check if it's valid in order not to break the local db
                // Throw if one of the services is invalid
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
                schemaVersion = BackupContent.CurrentSchema,
            ),
        )
    }

    override suspend fun setCloudSyncNotConfigured() {
        Flog.persist(tag = "Backup", message = "Cloud sync turned off")
        local.updateRemoteBackupStatus {
            it.copy(state = RemoteBackupStatusEntity.State.NOT_CONFIGURED, reference = null)
        }
        local.deleteRemoteBackupKey()
    }

    override suspend fun getCloudBackup(password: String?): CloudBackupGetResult {
        return when (val result = googleDrive.getBackupFile()) {
            is GoogleDriveFileResult.Success -> {
                // File does not exists - create a new one
                if (result.fileContent.isBlank()) {
                    return CloudBackupGetResult.Success(BackupContent.Empty)
                }

                try {
                    val backupContent = json.decodeFromString<BackupContent>(result.fileContent)
                    local.updateRemoteBackupStatus {
                        it.copy(reference = backupContent.reference)
                    }

                    // Decrypt backup
                    if (backupContent.isEncrypted) {
                        if (password.isNullOrEmpty() && local.getRemoteBackupKey().isSet().not()) {
                            // No password provided
                            CloudBackupGetResult.Failure(CloudSyncError.DecryptNoPassword)
                        } else {
                            try {
                                CloudBackupGetResult.Success(
                                    decryptBackupContent(
                                        backupContent = backupContent,
                                        password = password,
                                        keyEncoded = local.getRemoteBackupKey().keyEncoded,
                                    ),
                                )
                            } catch (e: Exception) {
                                // Handle decrypt error
                                when (e) {
                                    is DecryptWrongPassword -> CloudBackupGetResult.Failure(CloudSyncError.DecryptWrongPassword)
                                    else -> {
                                        Flog.persist(tag = "Backup", message = "Decrypt cloud backup failed (${e::class.simpleName})")
                                        CloudBackupGetResult.Failure(CloudSyncError.DecryptUnknownFailure)
                                    }
                                }
                            }
                        }
                    } else {
                        local.deleteRemoteBackupKey()
                        CloudBackupGetResult.Success(backupContent)
                    }
                } catch (e: Exception) {
                    // Handle other errors (most likely serialization ones)
                    // Exception details are not persisted as they may contain backup content
                    Flog.persist(tag = "Backup", message = "Get cloud backup failed (${e::class.simpleName})")
                    CloudBackupGetResult.Failure(CloudSyncError.JsonParsingFailure)
                }
            }

            is GoogleDriveFileResult.Failure -> {
                CloudBackupGetResult.Failure(
                    result.error.asDomain(),
                )
            }
        }
    }

    override suspend fun updateCloudBackup(
        password: String?,
        keyEncoded: String?,
        saltEncoded: String?,
        firstConnect: Boolean,
        updatedAt: Long,
    ): CloudBackupUpdateResult {
        return withContext(dispatchers.io) {
            try {
                val backupContentCreateResult = createBackupContent(
                    password = password,
                    keyEncoded = keyEncoded,
                    saltEncoded = saltEncoded,
                    account = local.getRemoteBackupStatus().account,
                )

                val backupContent = if (firstConnect) {
                    backupContentCreateResult.backupContent.copy(
                        services = backupContentCreateResult.backupContent.services.map { service -> service.copy(updatedAt = updatedAt) },
                    )
                } else {
                    backupContentCreateResult.backupContent
                }

                when (
                    val updateResult = googleDrive.updateBackupFile(
                        serializeBackupContent(
                            backupContent.copy(
                                updatedAt = updatedAt,
                            ),
                        ),
                    )
                ) {
                    is GoogleDriveResult.Success -> {
                        if (backupContent.isEncrypted) {
                            local.setRemoteBackupKey(
                                RemoteBackupKey(
                                    saltEncoded = backupContentCreateResult.saltEncoded.orEmpty(),
                                    keyEncoded = backupContentCreateResult.keyEncoded.orEmpty(),
                                ),
                            )
                            local.updateRemoteBackupStatus {
                                it.copy(
                                    reference = backupContentCreateResult.backupContent.reference,
                                    lastSyncMillis = updatedAt,
                                )
                            }
                        } else {
                            local.updateRemoteBackupStatus {
                                it.copy(
                                    reference = null,
                                    lastSyncMillis = updatedAt,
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
        return try {
            val referenceEncrypted = local.getRemoteBackupStatus().reference!!
            val result = backupCipher.decrypt(
                dataEncrypted = DataEncrypted(referenceEncrypted),
                password = password,
                keyEncoded = null,
            )
            val isCorrect = result.data == BackupContent.Reference

            if (isCorrect) {
                local.setRemoteBackupKey(
                    RemoteBackupKey(
                        saltEncoded = result.saltEncoded,
                        keyEncoded = result.keyEncoded,
                    ),
                )
            } else {
                local.deleteRemoteBackupKey()
            }

            Flog.persist(tag = "Backup", message = "Check cloud backup password: correct=$isCorrect")

            return isCorrect
        } catch (e: Exception) {
            e.printStackTrace()
            Flog.persist(tag = "Backup", message = "Check cloud backup password failed")
            Flog.persist(tag = "Backup", throwable = e)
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

    private fun serializeBackupContent(backupContent: BackupContent): String {
        return json.encodeToString(backupContent)
    }
}