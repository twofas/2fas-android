// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.remote

import com.twofasapp.common.domain.BackupSyncStatus
import com.twofasapp.common.domain.Service
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.logger.Flog
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.services.BackupRepository
import com.twofasapp.data.services.GroupsRepository
import com.twofasapp.data.services.ServicesRepository
import com.twofasapp.data.services.backup.BackupSecretNormalizer
import com.twofasapp.data.services.domain.BackupDeletionRecord
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.domain.CloudBackupGetResult
import com.twofasapp.data.services.domain.CloudBackupUpdateResult
import com.twofasapp.data.services.domain.CloudSyncError
import com.twofasapp.data.services.domain.CloudSyncStatus
import com.twofasapp.data.services.domain.CloudSyncTrigger
import com.twofasapp.data.services.domain.Group
import com.twofasapp.data.services.local.BackupLocalSource
import timber.log.Timber
import java.util.Locale

class CloudSync(
    private val appBuild: AppBuild,
    private val timeProvider: TimeProvider,
    private val servicesRepository: ServicesRepository,
    private val groupsRepository: GroupsRepository,
    private val backupRepository: BackupRepository,
    private val backupLocalSource: BackupLocalSource,
) {
    private sealed interface RemoteStatus {
        data class Success(
            val services: List<Service>,
            val groups: List<Group>,
            val deleted: List<BackupDeletionRecord>,
            val lastSyncTime: Long,
            val schemaVersion: Int,
            val appVersionCode: Int,
        ) : RemoteStatus

        data class Error(
            val error: CloudSyncError,
        ) : RemoteStatus
    }

    suspend fun execute(trigger: CloudSyncTrigger, password: String?): CloudSyncResult {
        backupRepository.publishCloudSyncStatus(CloudSyncStatus.Syncing)

        Timber.d(trigger.name)
        Flog.persist(tag = "CloudSync", message = "Started: trigger=$trigger")

        val now = timeProvider.systemCurrentTime()
        val syncBackupStatus = when (trigger) {
            CloudSyncTrigger.FirstConnect -> sync(now, true, password, trigger)
            CloudSyncTrigger.EnterPassword -> sync(now, true, password, trigger)
            CloudSyncTrigger.ServicesChanged,
            CloudSyncTrigger.GroupsChanged,
            CloudSyncTrigger.AppBackground,
            CloudSyncTrigger.AppStart,
            CloudSyncTrigger.SetPassword,
            CloudSyncTrigger.RemovePassword,
            CloudSyncTrigger.Manual,
            -> sync(now, false, password, trigger)
        }

        return when (syncBackupStatus) {
            is RemoteStatus.Success -> {
                backupLocalSource.updateRemoteBackupStatus {
                    it.copy(
                        lastSyncMillis = syncBackupStatus.lastSyncTime,
                        schemaVersion = syncBackupStatus.schemaVersion,
                    )
                }

                backupRepository.publishCloudSyncStatus(CloudSyncStatus.Synced(trigger))
                Flog.persist(tag = "CloudSync", message = "Synced: trigger=$trigger")

                CloudSyncResult.Success
            }

            is RemoteStatus.Error -> {
                Flog.persist(tag = "CloudSync", message = "Failed: trigger=$trigger error=${syncBackupStatus.error}")

                when (syncBackupStatus.error) {
                    CloudSyncError.DecryptNoPassword,
                    CloudSyncError.DecryptWrongPassword,
                    -> backupRepository.deleteRemoteBackupKey()

                    else -> Unit
                }

                backupRepository.publishCloudSyncStatus(
                    CloudSyncStatus.Error(
                        error = syncBackupStatus.error,
                        trigger = trigger,
                    ),
                )

                CloudSyncResult.Failure(trigger = trigger)
            }
        }
    }

    private suspend fun sync(
        now: Long,
        isFirstConnect: Boolean,
        password: String?,
        trigger: CloudSyncTrigger,
    ): RemoteStatus {
        val localServices = servicesRepository.getServices().toMutableList()
        val localGroups = groupsRepository.getGroups().toMutableList()
        val remoteServices = mutableListOf<Service>()
        val remoteGroups = mutableListOf<Group>()
        val remoteDeleted = mutableListOf<BackupDeletionRecord>()

        val remoteStatus = getRemoteBackup(password)

        when (remoteStatus) {
            is RemoteStatus.Success -> {
                remoteServices.addAll(remoteStatus.services)
                remoteGroups.addAll(remoteStatus.groups)
                remoteDeleted.addAll(remoteStatus.deleted)
            }

            is RemoteStatus.Error -> {
                if (remoteStatus.error == CloudSyncError.FileNotFound) {
                    Flog.persist(tag = "CloudSync", message = "Remote backup not found, uploading local")
                    return updateRemote(
                        now = now,
                        isFirstConnect = isFirstConnect,
                        password = password,
                        trigger = trigger,
                    )
                } else {
                    return remoteStatus
                }
            }
        }

        val backupStatus = backupLocalSource.getRemoteBackupStatus()
        val localRevision = backupStatus.lastSyncMillis
        val remoteRevision = remoteStatus.lastSyncTime
        val localSchemaVersion = backupStatus.schemaVersion
        val remoteSchemaVersion = remoteStatus.schemaVersion
        val localAppVersionCode = appBuild.versionCode
        val remoteAppVersionCode = remoteStatus.appVersionCode

        Flog.persist(
            tag = "CloudSync",
            message = "Remote: services=${remoteServices.size} groups=${remoteGroups.size} deleted=${remoteDeleted.size}" +
                " revision=$remoteRevision schema=$remoteSchemaVersion app=$remoteAppVersionCode" +
                " | Local: services=${localServices.size} groups=${localGroups.size}" +
                " revision=$localRevision schema=$localSchemaVersion app=$localAppVersionCode",
        )

        val mergeSummary = MergeSummary()

        // 1. Merge & apply remote v5 tombstones (deleted records)
        if (remoteDeleted.isNotEmpty()) {
            backupLocalSource.mergeDeletionRecords(remoteDeleted, now)

            val serviceTombstones = remoteDeleted
                .filter { it.type == BackupDeletionRecord.Type.Service }
                .associate { it.id.lowercase(Locale.US) to it.deletedAt }

            val groupTombstones = remoteDeleted
                .filter { it.type == BackupDeletionRecord.Type.Group }
                .associate { it.id.lowercase(Locale.US) to it.deletedAt }

            localServices.toList().forEach { local ->
                val serviceId = BackupSecretNormalizer.computeServiceId(local.secret)
                val deletedAt = serviceTombstones[serviceId]
                if (deletedAt != null && deletedAt > local.updatedAt) {
                    servicesRepository.trashService(id = local.id, triggerSync = false)
                    localServices.remove(local)
                    mergeSummary.servicesTrashed.add(local.id)
                }
            }

            localGroups.toList().forEach { local ->
                val groupId = local.id ?: return@forEach
                val deletedAt = groupTombstones[groupId.lowercase(Locale.US)]
                if (deletedAt != null && deletedAt > local.updatedAt) {
                    groupsRepository.deleteGroup(groupId)
                    localGroups.remove(local)
                    mergeSummary.groupsDeleted.add(groupId)
                }
            }
        }

        // Load local tombstones to avoid re-adding items deleted on this device
        val localTombstones = backupLocalSource.getActiveDeletionRecords(
            nowMillis = now,
            activeServiceIds = emptySet(),
            activeGroupIdsLower = emptySet(),
        )
        val localServiceTombstones = localTombstones
            .filter { it.type == BackupDeletionRecord.Type.Service }
            .associate { it.id.lowercase(Locale.US) to it.deletedAt }
        val localGroupTombstones = localTombstones
            .filter { it.type == BackupDeletionRecord.Type.Group }
            .associate { it.id.lowercase(Locale.US) to it.deletedAt }

        // 2. Sync matching & new groups (case-insensitive UUID)
        remoteGroups.forEach { remoteGroup ->
            val matchingLocalGroup = localGroups.find {
                it.id != null && remoteGroup.id != null && it.id.equals(remoteGroup.id, ignoreCase = true)
            }
            compareLocalGroupsWithRemote(
                local = matchingLocalGroup,
                remote = remoteGroup,
                localRevision = localRevision,
                remoteRevision = remoteRevision,
                localTombstoneAt = remoteGroup.id?.lowercase(Locale.US)?.let { localGroupTombstones[it] },
                mergeSummary = mergeSummary,
            )
            localGroups.remove(matchingLocalGroup)
        }

        // 3. Sync matching & new services (by normalized secret)
        remoteServices.forEach { remote ->
            val remoteSecretKey = BackupSecretNormalizer.normalizeSecret(remote.secret)
            val matchingLocal = localServices.find {
                BackupSecretNormalizer.normalizeSecret(it.secret) == remoteSecretKey
            }
            val serviceId = BackupSecretNormalizer.computeServiceId(remote.secret)
            compareLocalServiceWithRemote(
                local = matchingLocal,
                remote = remote,
                localRevision = localRevision,
                remoteRevision = remoteRevision,
                localTombstoneAt = localServiceTombstones[serviceId],
                mergeSummary = mergeSummary,
            )
            localServices.remove(matchingLocal)
        }

        // 4. Legacy v4 fallback heuristic ONLY when syncing against pre-v5 remote schema
        if (remoteSchemaVersion < BackupSnapshot.CurrentSchema) {
            localServices.forEach {
                if (
                    isFirstConnect.not() &&
                    localAppVersionCode == remoteAppVersionCode &&
                    localSchemaVersion == remoteSchemaVersion &&
                    it.backupSyncStatus == BackupSyncStatus.SYNCED
                ) {
                    servicesRepository.trashService(id = it.id, triggerSync = false)
                    mergeSummary.servicesTrashed.add(it.id)
                }
            }

            localGroups.forEach {
                if (
                    isFirstConnect.not() &&
                    localAppVersionCode == remoteAppVersionCode &&
                    localSchemaVersion == remoteSchemaVersion &&
                    it.backupSyncStatus == BackupSyncStatus.SYNCED
                ) {
                    it.id?.let { id ->
                        groupsRepository.deleteGroup(id)
                        mergeSummary.groupsDeleted.add(id)
                    }
                }
            }
        }

        if (groupsRepository.getGroups().all { it.updatedAt < localRevision }) {
            groupsRepository.sortById(remoteGroups.mapNotNull { it.id })
        }

        Flog.persist(tag = "CloudSync", message = mergeSummary.format())

        return updateRemote(
            now = now,
            isFirstConnect = isFirstConnect,
            password = password,
            trigger = trigger,
        )
    }

    private suspend fun updateRemote(
        now: Long,
        isFirstConnect: Boolean,
        password: String?,
        trigger: CloudSyncTrigger,
    ): RemoteStatus {
        try {
            val updatedLocalServices = servicesRepository.getServices()
            val effectivePassword = if (trigger == CloudSyncTrigger.RemovePassword) null else password

            val updateResult = backupRepository.updateCloudBackup(
                firstConnect = isFirstConnect,
                updatedAt = now,
                password = effectivePassword,
                removeEncryption = trigger == CloudSyncTrigger.RemovePassword,
            )

            return when (updateResult) {
                is CloudBackupUpdateResult.Success -> {
                    servicesRepository.updateServicesFromCloud(
                        updatedLocalServices
                            .filter {
                                if (isFirstConnect) {
                                    true
                                } else {
                                    it.backupSyncStatus == BackupSyncStatus.NOT_SYNCED
                                }
                            }
                            .map {
                                if (isFirstConnect) {
                                    it.copy(
                                        backupSyncStatus = BackupSyncStatus.SYNCED,
                                        updatedAt = now,
                                    )
                                } else {
                                    it.copy(backupSyncStatus = BackupSyncStatus.SYNCED)
                                }
                            },
                    )

                    groupsRepository.markAllAsSynced()

                    RemoteStatus.Success(
                        services = emptyList(),
                        groups = emptyList(),
                        deleted = emptyList(),
                        lastSyncTime = now,
                        schemaVersion = BackupSnapshot.CurrentSchema,
                        appVersionCode = appBuild.versionCode,
                    )
                }

                is CloudBackupUpdateResult.Failure -> {
                    RemoteStatus.Error(error = updateResult.error)
                }
            }
        } catch (e: Exception) {
            Flog.persist(tag = "CloudSync", message = "Update remote failed (${e::class.simpleName})")
            return RemoteStatus.Error(CloudSyncError.SyncFailure)
        }
    }

    private suspend fun compareLocalServiceWithRemote(
        local: Service?,
        remote: Service,
        localRevision: Long,
        remoteRevision: Long,
        localTombstoneAt: Long?,
        mergeSummary: MergeSummary,
    ) {
        if (local == null) {
            // Respect local v5 tombstone if deletion is newer than or equal to remote's updatedAt
            if (localTombstoneAt != null && localTombstoneAt >= remote.updatedAt) {
                return
            }

            val recentlyDeletedServices = servicesRepository.getRecentlyDeletedServices()
            if (recentlyDeletedServices.services.firstOrNull { it.secret == remote.secret } == null) {
                mergeSummary.servicesAdded.add(servicesRepository.addService(service = remote.copy(), triggerSync = false))
                backupLocalSource.removeServiceDeletion(remote.secret)
                return
            }

            if (localRevision != remoteRevision) {
                mergeSummary.servicesRestored.add(servicesRepository.addService(service = remote.copy(), triggerSync = false))
                servicesRepository.removeRecentlyDeleted(remote.secret)
                backupLocalSource.removeServiceDeletion(remote.secret)
                return
            }

            servicesRepository.removeRecentlyDeleted(remote.secret)
            return
        }

        if (remote.updatedAt > local.updatedAt) {
            // Preserve local MD5 if remote dropped algorithm to null (e.g. edited on older v4 device)
            val preservedAlgorithm = if (local.algorithm == Service.Algorithm.MD5 && remote.algorithm == null) {
                Service.Algorithm.MD5
            } else {
                remote.algorithm
            }
            servicesRepository.updateService(
                remote.copy(
                    id = local.id,
                    assignedDomains = local.assignedDomains,
                    algorithm = preservedAlgorithm,
                ),
            )
            mergeSummary.servicesUpdated.add(local.id)
        }
    }

    private suspend fun compareLocalGroupsWithRemote(
        local: Group?,
        remote: Group,
        localRevision: Long,
        remoteRevision: Long,
        localTombstoneAt: Long?,
        mergeSummary: MergeSummary,
    ) {
        if (local == null) {
            if (localTombstoneAt != null && localTombstoneAt >= remote.updatedAt) {
                return
            }
            if (localRevision != remoteRevision) {
                groupsRepository.addGroup(remote)
                remote.id?.let { backupLocalSource.removeGroupDeletion(it) }
                mergeSummary.groupsAdded++
            }
            return
        }

        if (local.isContentEqualTo(remote).not() && remote.updatedAt > local.updatedAt) {
            groupsRepository.editGroup(remote)
            mergeSummary.groupsUpdated++
        }
    }

    private suspend fun getRemoteBackup(password: String?): RemoteStatus {
        return when (val result = backupRepository.getCloudBackup(password)) {
            is CloudBackupGetResult.Success -> {
                RemoteStatus.Success(
                    services = result.snapshot.services,
                    groups = result.snapshot.groups,
                    deleted = result.snapshot.deleted,
                    lastSyncTime = result.snapshot.updatedAt,
                    schemaVersion = result.sourceSchemaVersion,
                    appVersionCode = result.snapshot.appVersionCode,
                )
            }

            is CloudBackupGetResult.Failure -> {
                RemoteStatus.Error(error = result.error)
            }
        }
    }
}

/**
 * Collects local changes made while merging the remote backup, so they are persisted as a single log entry.
 */
private class MergeSummary {
    val servicesAdded = mutableListOf<Long>()
    val servicesRestored = mutableListOf<Long>()
    val servicesUpdated = mutableListOf<Long>()
    val servicesTrashed = mutableListOf<Long>()
    val groupsDeleted = mutableListOf<String>()
    var groupsAdded = 0
    var groupsUpdated = 0

    fun format(): String {
        val parts = listOfNotNull(
            servicesAdded.formatIds("added"),
            servicesRestored.formatIds("restored"),
            servicesUpdated.formatIds("updated"),
            servicesTrashed.formatIds("trashed"),
            "groupsAdded=$groupsAdded".takeIf { groupsAdded > 0 },
            "groupsUpdated=$groupsUpdated".takeIf { groupsUpdated > 0 },
            "groupsDeleted=${groupsDeleted.size}".takeIf { groupsDeleted.isNotEmpty() },
        )

        return if (parts.isEmpty()) "Merged: no local changes" else "Merged: ${parts.joinToString(" ")}"
    }

    private fun List<Long>.formatIds(label: String): String? {
        if (isEmpty()) return null

        val ids = take(MaxIds).joinToString(",") + if (size > MaxIds) ",+${size - MaxIds} more" else ""
        return "$label=$size[$ids]"
    }

    private companion object {
        const val MaxIds = 50
    }
}