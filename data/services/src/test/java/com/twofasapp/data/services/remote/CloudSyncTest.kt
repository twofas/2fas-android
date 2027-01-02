// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.remote

import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.services.BackupRepository
import com.twofasapp.data.services.GroupsRepository
import com.twofasapp.data.services.ServicesRepository
import com.twofasapp.data.services.domain.BackupContent
import com.twofasapp.data.services.domain.CloudBackupGetResult
import com.twofasapp.data.services.domain.CloudBackupUpdateResult
import com.twofasapp.data.services.domain.CloudSyncStatus
import com.twofasapp.data.services.domain.CloudSyncTrigger
import com.twofasapp.data.services.local.BackupLocalSource
import com.twofasapp.data.services.local.model.RemoteBackupKey
import com.twofasapp.data.services.local.model.RemoteBackupStatusEntity
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CloudSyncTest {

    private val appBuild: AppBuild = mockk {
        every { versionCode } returns 100
    }
    private val timeProvider: TimeProvider = mockk {
        every { systemCurrentTime() } returns 5_000L
    }
    private val servicesRepository: ServicesRepository = mockk(relaxed = true) {
        coEvery { getServices() } returns emptyList()
    }
    private val groupsRepository: GroupsRepository = mockk(relaxed = true) {
        coEvery { getGroups() } returns emptyList()
    }
    private val backupRepository: BackupRepository = mockk(relaxed = true) {
        coEvery { getCloudBackup(any()) } returns CloudBackupGetResult.Success(BackupContent.Empty)
        coEvery { getRemoteBackupKey() } returns RemoteBackupKey("", "")
        coEvery { updateCloudBackup(any(), any(), any(), any(), any()) } returns CloudBackupUpdateResult.Success
    }
    private val backupLocalSource: BackupLocalSource = mockk(relaxed = true) {
        coEvery { getRemoteBackupStatus() } returns RemoteBackupStatusEntity(
            state = RemoteBackupStatusEntity.State.ACTIVE,
            lastSyncMillis = 1_000L,
            schemaVersion = 4,
        )
    }

    private val cloudSync = CloudSync(
        appBuild = appBuild,
        timeProvider = timeProvider,
        servicesRepository = servicesRepository,
        groupsRepository = groupsRepository,
        backupRepository = backupRepository,
        backupLocalSource = backupLocalSource,
    )

    @Test
    fun `execute with Manual trigger runs non-first-connect sync and publishes Synced`() = runTest {
        var updatedStatus: RemoteBackupStatusEntity? = null
        coEvery { backupLocalSource.updateRemoteBackupStatus(any()) } coAnswers {
            val action = firstArg<(RemoteBackupStatusEntity) -> RemoteBackupStatusEntity>()
            updatedStatus = action(RemoteBackupStatusEntity(lastSyncMillis = 1_000L, schemaVersion = 4))
        }

        val result = cloudSync.execute(trigger = CloudSyncTrigger.Manual, password = null)

        result shouldBe CloudSyncResult.Success
        updatedStatus?.lastSyncMillis shouldBe 5_000L
        coVerify(exactly = 1) {
            backupRepository.updateCloudBackup(
                password = null,
                keyEncoded = null,
                saltEncoded = null,
                firstConnect = false,
                updatedAt = 5_000L,
            )
        }
        verifyOrder {
            backupRepository.publishCloudSyncStatus(CloudSyncStatus.Syncing)
            backupRepository.publishCloudSyncStatus(CloudSyncStatus.Synced(CloudSyncTrigger.Manual))
        }
    }
}