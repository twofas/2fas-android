// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services

import android.app.Application
import com.twofasapp.cipher.backup.BackupCipher
import com.twofasapp.cipher.backup.BackupEncrypted
import com.twofasapp.cipher.backup.DataEncrypted
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.storage.DataStoreOwner
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.cloud.googledrive.GoogleDrive
import com.twofasapp.data.cloud.googledrive.GoogleDriveError
import com.twofasapp.data.cloud.googledrive.GoogleDriveResult
import com.twofasapp.data.services.domain.CloudBackupUpdateResult
import com.twofasapp.data.services.domain.CloudSyncError
import com.twofasapp.data.services.local.BackupLocalSource
import com.twofasapp.data.services.local.model.RemoteBackupKey
import com.twofasapp.data.services.local.model.RemoteBackupStatusEntity
import com.twofasapp.data.services.remote.CloudSyncWorkDispatcher
import com.twofasapp.data.services.remote.WipeGoogleDriveWorkDispatcher
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test

class BackupRepositoryImplTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val dataStoreOwner: DataStoreOwner = mockk {
        every { this@mockk.json } returns this@BackupRepositoryImplTest.json
    }
    private val context: Application = mockk(relaxed = true)
    private val appBuild: AppBuild = mockk {
        every { versionCode } returns 100
        every { versionName } returns "1.0.0"
    }
    private val timeProvider: TimeProvider = mockk {
        every { systemCurrentTime() } returns 1_000L
    }
    private val servicesRepository: ServicesRepository = mockk {
        coEvery { getServices() } returns emptyList()
    }
    private val groupsRepository: GroupsRepository = mockk {
        every { observeGroups() } returns flowOf(emptyList())
    }
    private val backupCipher: BackupCipher = mockk(relaxed = true)
    private val cloudSyncWorkDispatcher: CloudSyncWorkDispatcher = mockk(relaxed = true)
    private val wipeGoogleDriveWorkDispatcher: WipeGoogleDriveWorkDispatcher = mockk(relaxed = true)
    private val local: BackupLocalSource = mockk(relaxed = true) {
        coEvery { getRemoteBackupStatus() } returns RemoteBackupStatusEntity(
            state = RemoteBackupStatusEntity.State.ACTIVE,
            account = "user@example.com",
            lastSyncMillis = 500L,
            schemaVersion = 4,
        )
    }
    private val googleDrive: GoogleDrive = mockk()

    private fun createRepository(scheduler: TestCoroutineScheduler): BackupRepositoryImpl {
        val testDispatcher = StandardTestDispatcher(scheduler)
        val dispatchers = object : Dispatchers {
            override val io: CoroutineDispatcher = testDispatcher
        }

        return BackupRepositoryImpl(
            dataStoreOwner = dataStoreOwner,
            context = context,
            dispatchers = dispatchers,
            appBuild = appBuild,
            timeProvider = timeProvider,
            servicesRepository = servicesRepository,
            groupsRepository = groupsRepository,
            backupCipher = backupCipher,
            cloudSyncWorkDispatcher = cloudSyncWorkDispatcher,
            local = local,
            wipeGoogleDriveWorkDispatcher = wipeGoogleDriveWorkDispatcher,
            googleDrive = googleDrive,
        )
    }

    @Test
    fun `updateCloudBackup does not update local status or key when upload fails`() = runTest {
        val repository = createRepository(testScheduler)
        coEvery { googleDrive.updateBackupFile(any()) } returns GoogleDriveResult.Failure(GoogleDriveError.NetworkUnavailable)

        val result = repository.updateCloudBackup(
            password = null,
            keyEncoded = null,
            saltEncoded = null,
            firstConnect = false,
            updatedAt = 2_000L,
        )

        result shouldBe CloudBackupUpdateResult.Failure(CloudSyncError.NetworkUnavailable)
        coVerify(exactly = 0) { local.updateRemoteBackupStatus(any()) }
        coVerify(exactly = 0) { local.setRemoteBackupKey(any()) }
        coVerify(exactly = 0) { local.deleteRemoteBackupKey() }
    }

    @Test
    fun `updateCloudBackup updates local lastSyncMillis after upload succeeds`() = runTest {
        val repository = createRepository(testScheduler)
        var capturedStatus: RemoteBackupStatusEntity? = null
        coEvery { googleDrive.updateBackupFile(any()) } returns GoogleDriveResult.Success
        coEvery { local.updateRemoteBackupStatus(any()) } coAnswers {
            val action = firstArg<(RemoteBackupStatusEntity) -> RemoteBackupStatusEntity>()
            capturedStatus = action(RemoteBackupStatusEntity(lastSyncMillis = 500L, schemaVersion = 4))
        }

        val result = repository.updateCloudBackup(
            password = null,
            keyEncoded = null,
            saltEncoded = null,
            firstConnect = false,
            updatedAt = 2_000L,
        )

        result shouldBe CloudBackupUpdateResult.Success
        capturedStatus?.lastSyncMillis shouldBe 2_000L
        coVerify(exactly = 1) { local.deleteRemoteBackupKey() }
    }

    @Test
    fun `updateCloudBackup saves key, reference, and lastSyncMillis when encrypted upload succeeds`() = runTest {
        val repository = createRepository(testScheduler)
        var capturedStatus: RemoteBackupStatusEntity? = null
        every {
            backupCipher.encrypt(
                reference = any(),
                services = any(),
                password = "secret",
                keyEncoded = null,
                saltEncoded = null,
            )
        } returns BackupEncrypted(
            reference = DataEncrypted("encrypted-ref"),
            services = DataEncrypted("encrypted-services"),
            keyEncoded = "encoded-key",
            saltEncoded = "encoded-salt",
        )
        coEvery { googleDrive.updateBackupFile(any()) } returns GoogleDriveResult.Success
        coEvery { local.updateRemoteBackupStatus(any()) } coAnswers {
            val action = firstArg<(RemoteBackupStatusEntity) -> RemoteBackupStatusEntity>()
            capturedStatus = action(RemoteBackupStatusEntity(lastSyncMillis = 500L, schemaVersion = 4))
        }

        val result = repository.updateCloudBackup(
            password = "secret",
            keyEncoded = null,
            saltEncoded = null,
            firstConnect = false,
            updatedAt = 3_000L,
        )

        result shouldBe CloudBackupUpdateResult.Success
        coVerify(exactly = 1) {
            local.setRemoteBackupKey(
                RemoteBackupKey(
                    saltEncoded = "encoded-salt",
                    keyEncoded = "encoded-key",
                ),
            )
        }
        capturedStatus?.reference shouldBe "encrypted-ref"
        capturedStatus?.lastSyncMillis shouldBe 3_000L
        coVerify(exactly = 0) { local.deleteRemoteBackupKey() }
    }
}