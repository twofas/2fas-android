// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.local

import com.twofasapp.common.domain.BackupSyncStatus
import com.twofasapp.common.storage.DataStoreOwner
import com.twofasapp.common.storage.serializedPref
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.services.domain.Group
import com.twofasapp.data.services.local.model.GroupEntity
import com.twofasapp.data.services.local.model.GroupsEntity
import kotlinx.coroutines.flow.Flow
import java.util.Collections
import java.util.Locale
import java.util.UUID

internal class GroupsLocalSource(
    dataStoreOwner: DataStoreOwner,
    private val timeProvider: TimeProvider,
) : DataStoreOwner by dataStoreOwner {

    private val groups by serializedPref(
        name = "groups",
        default = GroupsEntity(),
        serializer = GroupsEntity.serializer(),
    )

    fun observeGroups(): Flow<GroupsEntity> {
        return groups.asFlow()
    }

    suspend fun getGroups(): GroupsEntity {
        return groups.get()
    }

    suspend fun addGroup(name: String) {
        updateGroups { local ->
            local.copy(
                list = local.list.plus(
                    GroupEntity(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        isExpanded = true,
                        updatedAt = timeProvider.systemCurrentTime(),
                        backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                    ),
                ).distinctBy { it.id },
            )
        }
    }

    suspend fun addGroup(group: Group) {
        updateGroups { local ->
            local.copy(
                list = local.list.plus(
                    GroupEntity(
                        id = group.id,
                        name = group.name.orEmpty(),
                        isExpanded = group.isExpanded,
                        updatedAt = if (group.updatedAt > 0L) group.updatedAt else timeProvider.systemCurrentTime(),
                        backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                    ),
                ).distinctBy { it.id?.lowercase(Locale.US) },
            )
        }
    }

    suspend fun deleteGroup(id: String) {
        updateGroups { local ->
            val newList = local.list.filterNot { it.id.equals(id, ignoreCase = true) }

            local.copy(
                list = newList,
                isDefaultGroupExpanded = if (newList.isEmpty()) true else local.isDefaultGroupExpanded,
            )
        }
    }

    suspend fun editGroup(id: String, name: String) {
        updateGroups { local ->
            local.copy(
                list = local.list.map { group ->
                    if (group.id.equals(id, ignoreCase = true)) {
                        group.copy(
                            name = name,
                            updatedAt = timeProvider.systemCurrentTime(),
                            backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                        )
                    } else {
                        group
                    }
                },
            )
        }
    }

    suspend fun editDefaultGroupName(name: String?) {
        updateGroups { local ->
            local.copy(defaultGroupName = name)
        }
    }

    suspend fun editGroup(newGroup: Group) {
        updateGroups { local ->
            local.copy(
                list = local.list.map { groupEntity ->
                    if (groupEntity.id.equals(newGroup.id, ignoreCase = true)) {
                        GroupEntity(
                            id = groupEntity.id,
                            name = newGroup.name.orEmpty(),
                            isExpanded = newGroup.isExpanded,
                            updatedAt = newGroup.updatedAt,
                            backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                        )
                    } else {
                        groupEntity
                    }
                },
            )
        }
    }

    suspend fun moveUpGroup(id: String) {
        updateGroups { local ->
            val newList = local.list.toMutableList()
            val index = newList.indexOfFirst { it.id == id }
            if (index > 0) {
                Collections.swap(newList, index, index - 1)
            }

            local.copy(
                list = newList.map { groupEntity ->
                    if (groupEntity.id == id) {
                        groupEntity.copy(
                            updatedAt = timeProvider.systemCurrentTime(),
                            backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                        )
                    } else {
                        groupEntity
                    }
                },
            )
        }
    }

    suspend fun moveDownGroup(id: String) {
        updateGroups { local ->
            val newList = local.list.toMutableList()
            val index = newList.indexOfFirst { it.id == id }
            if (index < newList.size - 1) {
                Collections.swap(newList, index, index + 1)
            }

            local.copy(
                list = newList.map { groupEntity ->
                    if (groupEntity.id == id) {
                        groupEntity.copy(
                            updatedAt = timeProvider.systemCurrentTime(),
                            backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                        )
                    } else {
                        groupEntity
                    }
                },
            )
        }
    }

    suspend fun toggleGroup(id: String?) {
        updateGroups { local ->
            if (id == null) {
                local.copy(isDefaultGroupExpanded = local.isDefaultGroupExpanded.not())
            } else {
                local.copy(
                    list = local.list.map { group ->
                        if (group.id == id) {
                            group.copy(isExpanded = group.isExpanded.not())
                        } else {
                            group
                        }
                    }.distinctBy { it.id },
                )
            }
        }
    }

    suspend fun sortById(ids: List<String>) {
        updateGroups { local ->
            local.copy(
                list = local.list.sortedBy { ids.indexOf(it.id) },
            )
        }
    }

    suspend fun markAllAsSynced() {
        updateGroups { local ->
            local.copy(
                list = local.list.map { group -> group.copy(backupSyncStatus = BackupSyncStatus.SYNCED) },
            )
        }
    }

    private suspend fun updateGroups(action: (GroupsEntity) -> GroupsEntity) {
        groups.set(action(groups.get()))
    }
}