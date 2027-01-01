// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.local

import com.twofasapp.common.storage.DataStoreOwner
import com.twofasapp.common.storage.serializedPref
import com.twofasapp.data.services.backup.BackupCodec
import com.twofasapp.data.services.backup.BackupSecretNormalizer
import com.twofasapp.data.services.domain.BackupDeletionRecord
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.local.model.DeletionRecordEntity
import com.twofasapp.data.services.local.model.DeletionRecordsEntity
import com.twofasapp.data.services.local.model.RemoteBackupKey
import com.twofasapp.data.services.local.model.RemoteBackupStatusEntity
import kotlinx.coroutines.flow.Flow
import java.util.Locale

class BackupLocalSource(
    dataStoreOwner: DataStoreOwner,
) : DataStoreOwner by dataStoreOwner {

    private val remoteBackupStatus by serializedPref(
        name = "remoteBackupStatus",
        default = RemoteBackupStatusEntity(schemaVersion = BackupSnapshot.CurrentSchema),
        serializer = RemoteBackupStatusEntity.serializer(),
        encrypted = true,
    )

    private val remoteBackupKey by serializedPref(
        name = "remoteBackupKey",
        default = RemoteBackupKey(),
        serializer = RemoteBackupKey.serializer(),
        encrypted = true,
    )

    private val deletionRecords by serializedPref(
        name = "deletionRecords",
        default = DeletionRecordsEntity(),
        serializer = DeletionRecordsEntity.serializer(),
        encrypted = true,
    )

    fun observeRemoteBackupStatus(): Flow<RemoteBackupStatusEntity> {
        return remoteBackupStatus.asFlow()
    }

    suspend fun getRemoteBackupStatus(): RemoteBackupStatusEntity {
        return remoteBackupStatus.get()
    }

    suspend fun setRemoteBackupStatus(status: RemoteBackupStatusEntity) {
        remoteBackupStatus.set(status)
    }

    suspend fun updateRemoteBackupStatus(action: (RemoteBackupStatusEntity) -> RemoteBackupStatusEntity) {
        remoteBackupStatus.set(action(remoteBackupStatus.get()))
    }

    suspend fun deleteRemoteBackupStatus() {
        remoteBackupStatus.delete()
    }

    suspend fun getRemoteBackupKey(): RemoteBackupKey {
        return remoteBackupKey.get()
    }

    suspend fun setRemoteBackupKey(key: RemoteBackupKey) {
        remoteBackupKey.set(key)
    }

    suspend fun deleteRemoteBackupKey() {
        remoteBackupKey.delete()
    }

    suspend fun recordServiceDeletion(secret: String, deletedAt: Long) {
        val serviceId = BackupSecretNormalizer.computeServiceId(secret)
        upsertDeletionRecord(
            type = DeletionRecordEntity.Type.Service,
            id = serviceId,
            deletedAt = deletedAt,
            nowMillis = deletedAt,
        )
    }

    suspend fun recordGroupDeletion(groupId: String, deletedAt: Long) {
        upsertDeletionRecord(
            type = DeletionRecordEntity.Type.Group,
            id = groupId.lowercase(Locale.US),
            deletedAt = deletedAt,
            nowMillis = deletedAt,
        )
    }

    suspend fun removeServiceDeletion(secret: String) {
        val serviceId = BackupSecretNormalizer.computeServiceId(secret)
        removeDeletionRecord(DeletionRecordEntity.Type.Service, serviceId)
    }

    suspend fun removeGroupDeletion(groupId: String) {
        removeDeletionRecord(DeletionRecordEntity.Type.Group, groupId.lowercase(Locale.US))
    }

    suspend fun mergeDeletionRecords(records: List<BackupDeletionRecord>, nowMillis: Long) {
        if (records.isEmpty()) return
        val cutoff = nowMillis - BackupCodec.TombstoneTtlMillis
        val current = deletionRecords.get().records
        val merged = linkedMapOf<Pair<DeletionRecordEntity.Type, String>, DeletionRecordEntity>()

        for (item in current) {
            if (item.deletedAt < cutoff) continue
            val key = item.type to item.id.lowercase(Locale.US)
            val existing = merged[key]
            if (existing == null || item.deletedAt > existing.deletedAt) {
                merged[key] = item.copy(id = key.second)
            }
        }

        for (record in records) {
            if (record.deletedAt < cutoff) continue
            val entityType = when (record.type) {
                BackupDeletionRecord.Type.Service -> DeletionRecordEntity.Type.Service
                BackupDeletionRecord.Type.Group -> DeletionRecordEntity.Type.Group
            }
            val idLower = record.id.lowercase(Locale.US)
            val key = entityType to idLower
            val existing = merged[key]
            if (existing == null || record.deletedAt > existing.deletedAt) {
                merged[key] = DeletionRecordEntity(
                    type = entityType,
                    id = idLower,
                    deletedAt = record.deletedAt,
                )
            }
        }

        deletionRecords.set(DeletionRecordsEntity(records = merged.values.toList()))
    }

    suspend fun getActiveDeletionRecords(
        nowMillis: Long,
        activeServiceIds: Set<String>,
        activeGroupIdsLower: Set<String>,
    ): List<BackupDeletionRecord> {
        val cutoff = nowMillis - BackupCodec.TombstoneTtlMillis
        return deletionRecords.get().records
            .filter { it.deletedAt >= cutoff }
            .filter { record ->
                val idLower = record.id.lowercase(Locale.US)
                when (record.type) {
                    DeletionRecordEntity.Type.Service -> idLower !in activeServiceIds
                    DeletionRecordEntity.Type.Group -> idLower !in activeGroupIdsLower
                }
            }
            .map {
                BackupDeletionRecord(
                    type = when (it.type) {
                        DeletionRecordEntity.Type.Service -> BackupDeletionRecord.Type.Service
                        DeletionRecordEntity.Type.Group -> BackupDeletionRecord.Type.Group
                    },
                    id = it.id.lowercase(Locale.US),
                    deletedAt = it.deletedAt,
                )
            }
    }

    suspend fun clearDeletionRecords() {
        deletionRecords.delete()
    }

    private suspend fun upsertDeletionRecord(
        type: DeletionRecordEntity.Type,
        id: String,
        deletedAt: Long,
        nowMillis: Long,
    ) {
        val cutoff = nowMillis - BackupCodec.TombstoneTtlMillis
        val idLower = id.lowercase(Locale.US)
        val current = deletionRecords.get().records
            .filter { it.deletedAt >= cutoff }
            .filterNot { it.type == type && it.id.equals(idLower, ignoreCase = true) && it.deletedAt <= deletedAt }

        val alreadyNewer = current.any { it.type == type && it.id.equals(idLower, ignoreCase = true) && it.deletedAt > deletedAt }
        val updated = if (alreadyNewer) {
            current
        } else {
            current + DeletionRecordEntity(type = type, id = idLower, deletedAt = deletedAt)
        }
        deletionRecords.set(DeletionRecordsEntity(records = updated))
    }

    private suspend fun removeDeletionRecord(type: DeletionRecordEntity.Type, idLower: String) {
        val current = deletionRecords.get().records
        val filtered = current.filterNot { it.type == type && it.id.equals(idLower, ignoreCase = true) }
        if (filtered.size != current.size) {
            deletionRecords.set(DeletionRecordsEntity(records = filtered))
        }
    }
}