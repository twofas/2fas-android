// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services

import android.app.Application
import com.twofasapp.cipher.backup.BackupCipher
import com.twofasapp.cipher.backup.argon2.Argon2BackupCipher
import com.twofasapp.cipher.backup.argon2.Argon2KdfParams
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.environment.DeviceIdProvider
import com.twofasapp.common.storage.DataStoreOwner
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.cloud.googledrive.GoogleDrive
import com.twofasapp.data.cloud.googledrive.GoogleDriveFileResult
import com.twofasapp.data.cloud.googledrive.GoogleDriveResult
import com.twofasapp.data.services.backup.BackupCodec
import com.twofasapp.data.services.backup.DecryptedBackupResult
import com.twofasapp.data.services.backup.EncodedBackupResult
import com.twofasapp.data.services.backup.legacy.DecryptedLegacyResult
import com.twofasapp.data.services.backup.legacy.LegacyBackupCodec
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.domain.CloudBackupGetResult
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
        every { versionName } returns "6.1.0"
        every { deviceName } returns "Pixel Test"
    }
    private val deviceIdProvider: DeviceIdProvider = mockk {
        coEvery { getDeviceId() } returns "3F2B8C1E-7A54-4D0B-9E11-6C5A2F8D9B07"
    }
    private val timeProvider: TimeProvider = mockk {
        every { systemCurrentTime() } returns 1_000L
    }
    private val servicesRepository: ServicesRepository = mockk {
        coEvery { getServices() } returns emptyList()
        every { observeServices() } returns flowOf(emptyList())
    }
    private val groupsRepository: GroupsRepository = mockk {
        every { observeGroups() } returns flowOf(emptyList())
    }
    private val backupCipher: BackupCipher = mockk(relaxed = true)
    private val argon2BackupCipher: Argon2BackupCipher = mockk(relaxed = true)
    private val backupCodec: BackupCodec = mockk(relaxed = true)
    private val legacyBackupCodec: LegacyBackupCodec = mockk(relaxed = true)
    private val cloudSyncWorkDispatcher: CloudSyncWorkDispatcher = mockk(relaxed = true)
    private val wipeGoogleDriveWorkDispatcher: WipeGoogleDriveWorkDispatcher = mockk(relaxed = true)
    private val local: BackupLocalSource = mockk(relaxed = true) {
        coEvery { getRemoteBackupStatus() } returns RemoteBackupStatusEntity(
            state = RemoteBackupStatusEntity.State.ACTIVE,
            account = "user@example.com",
            lastSyncMillis = 500L,
            schemaVersion = 5,
        )
        coEvery { getRemoteBackupKey() } returns RemoteBackupKey()
        coEvery { getActiveDeletionRecords(any(), any(), any()) } returns emptyList()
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
            deviceIdProvider = deviceIdProvider,
            timeProvider = timeProvider,
            servicesRepository = servicesRepository,
            groupsRepository = groupsRepository,
            backupCipher = backupCipher,
            argon2BackupCipher = argon2BackupCipher,
            backupCodec = backupCodec,
            legacyBackupCodec = legacyBackupCodec,
            cloudSyncWorkDispatcher = cloudSyncWorkDispatcher,
            local = local,
            wipeGoogleDriveWorkDispatcher = wipeGoogleDriveWorkDispatcher,
            googleDrive = googleDrive,
        )
    }

    @Test
    fun `getCloudBackup returns DecryptNoPassword for encrypted legacy backup when no password provided`() = runTest {
        val repository = createRepository(testScheduler)
        val legacyRaw = """{"schemaVersion":4,"servicesEncrypted":"enc","reference":"ref"}"""
        coEvery { googleDrive.getBackupFile() } returns GoogleDriveFileResult.Success(legacyRaw)
        every { backupCodec.isCurrentFormatJson(legacyRaw) } returns false
        every { legacyBackupCodec.decode(legacyRaw) } returns BackupSnapshot(schemaVersion = 4, isEncrypted = true)
        every { legacyBackupCodec.extractReference(legacyRaw) } returns "ref"

        val result = repository.getCloudBackup(password = null)

        result shouldBe CloudBackupGetResult.Failure(CloudSyncError.DecryptNoPassword)
    }

    @Test
    fun `getCloudBackup decrypts encrypted legacy backup when password is provided`() = runTest {
        val repository = createRepository(testScheduler)
        val legacyRaw = """{"schemaVersion":4,"servicesEncrypted":"enc","reference":"ref"}"""
        val expectedSnapshot = BackupSnapshot(schemaVersion = 4, isEncrypted = false)
        coEvery { googleDrive.getBackupFile() } returns GoogleDriveFileResult.Success(legacyRaw)
        every { backupCodec.isCurrentFormatJson(legacyRaw) } returns false
        every { legacyBackupCodec.decode(legacyRaw) } returns BackupSnapshot(schemaVersion = 4, isEncrypted = true)
        every { legacyBackupCodec.extractReference(legacyRaw) } returns "ref"
        every { legacyBackupCodec.decrypt(legacyRaw, password = "secret") } returns DecryptedLegacyResult(
            snapshot = expectedSnapshot,
            reference = "ref",
        )

        val result = repository.getCloudBackup(password = "secret")

        result shouldBe CloudBackupGetResult.Success(
            snapshot = expectedSnapshot,
            sourceSchemaVersion = 4,
        )
    }

    @Test
    fun `getCloudBackup decrypts encrypted current format backup and caches key`() = runTest {
        val repository = createRepository(testScheduler)
        val raw = """{"metadata":{"schemaVersion":5}}"""
        val expectedSnapshot = BackupSnapshot(schemaVersion = 5, isEncrypted = false)
        coEvery { googleDrive.getBackupFile() } returns GoogleDriveFileResult.Success(raw)
        every { backupCodec.isCurrentFormatJson(raw) } returns true
        every { backupCodec.decode(raw, 1_000L) } returns BackupSnapshot(schemaVersion = 5, isEncrypted = true)
        every { backupCodec.decrypt(raw, 1_000L, password = "pw", keyEncoded = null) } returns DecryptedBackupResult(
            snapshot = expectedSnapshot,
            keyEncoded = "v5-key",
            saltBase64 = "v5-salt",
            kdfParams = Argon2KdfParams(),
        )

        val result = repository.getCloudBackup(password = "pw")

        result shouldBe CloudBackupGetResult.Success(
            snapshot = expectedSnapshot,
            sourceSchemaVersion = 5,
        )
        coVerify(exactly = 1) {
            local.setRemoteBackupKey(match { it.keyEncoded == "v5-key" && it.saltEncoded == "v5-salt" })
        }
    }

    @Test
    fun `updateCloudBackup always writes current format and caches v5 key when encrypted`() = runTest {
        val repository = createRepository(testScheduler)
        val encodedJson = """{"metadata":{"schemaVersion":5},"encryptedData":"abc"}"""
        coEvery {
            backupCodec.encode(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns EncodedBackupResult(
            serialized = encodedJson,
            isEncrypted = true,
            keyEncoded = "v5-key",
            saltBase64 = "v5-salt",
            kdfParams = Argon2KdfParams(),
        )
        coEvery { googleDrive.updateBackupFile(encodedJson) } returns GoogleDriveResult.Success
        var capturedStatus: RemoteBackupStatusEntity? = null
        coEvery { local.updateRemoteBackupStatus(any()) } coAnswers {
            val action = firstArg<(RemoteBackupStatusEntity) -> RemoteBackupStatusEntity>()
            capturedStatus = action(RemoteBackupStatusEntity(schemaVersion = 4))
        }

        val result = repository.updateCloudBackup(
            password = "secret",
            firstConnect = false,
            updatedAt = 3_000L,
        )

        result shouldBe CloudBackupUpdateResult.Success
        capturedStatus?.isEncrypted shouldBe true
        capturedStatus?.reference shouldBe null
        capturedStatus?.lastSyncMillis shouldBe 3_000L
        capturedStatus?.schemaVersion shouldBe BackupSnapshot.CurrentSchema
        coVerify(exactly = 1) { googleDrive.updateBackupFile(encodedJson) }
        coVerify(exactly = 1) {
            local.setRemoteBackupKey(match { it.keyEncoded == "v5-key" && it.saltEncoded == "v5-salt" })
        }
    }

    @Test
    fun `checkCloudBackupPassword uses cached v5 key offline`() = runTest {
        val repository = createRepository(testScheduler)
        coEvery { local.getRemoteBackupKey() } returns RemoteBackupKey(
            keyEncoded = "v5-key",
            saltEncoded = "v5-salt",
        )
        every {
            argon2BackupCipher.verifyPasswordAgainstCachedKey("pass", "v5-salt", any(), "v5-key")
        } returns true

        repository.checkCloudBackupPassword("pass") shouldBe true
        coVerify(exactly = 0) { googleDrive.getBackupFile() }
    }

    @Test
    fun `updateCloudBackup with removeEncryption true ignores cached v5 key and deletes it after success`() = runTest {
        val repository = createRepository(testScheduler)
        coEvery { local.getRemoteBackupKey() } returns RemoteBackupKey(
            keyEncoded = "v5-key",
            saltEncoded = "v5-salt",
        )
        coEvery {
            backupCodec.encode(any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns EncodedBackupResult(
            serialized = """{"metadata":{"schemaVersion":5},"data":{"services":[],"groups":[]}}""",
            isEncrypted = false,
        )
        coEvery { googleDrive.updateBackupFile(any()) } returns GoogleDriveResult.Success
        var capturedStatus: RemoteBackupStatusEntity? = null
        coEvery { local.updateRemoteBackupStatus(any()) } coAnswers {
            val action = firstArg<(RemoteBackupStatusEntity) -> RemoteBackupStatusEntity>()
            capturedStatus = action(RemoteBackupStatusEntity(isEncrypted = true, reference = "v4-ref", schemaVersion = 5))
        }

        val result = repository.updateCloudBackup(
            password = null,
            firstConnect = false,
            updatedAt = 6_000L,
            removeEncryption = true,
        )

        result shouldBe CloudBackupUpdateResult.Success
        capturedStatus?.isEncrypted shouldBe false
        capturedStatus?.reference shouldBe null
        coVerify(exactly = 1) {
            backupCodec.encode(
                services = any(),
                groups = any(),
                deleted = any(),
                updatedAt = 6_000L,
                deviceId = any(),
                deviceName = any(),
                password = null,
                keyEncoded = null,
                saltBase64 = null,
                kdfParams = any(),
            )
        }
        coVerify(exactly = 1) { local.deleteRemoteBackupKey() }
    }

    @Test
    fun `legacy PBKDF2 RemoteBackupKey JSON is ignored when deserialized`() {
        val legacyJson = """{"saltEncoded":"old-salt","keyEncoded":"old-key"}"""
        val decoded = json.decodeFromString<RemoteBackupKey>(legacyJson)

        decoded.hasKey() shouldBe false
        decoded.keyEncoded shouldBe ""
        decoded.saltEncoded shouldBe ""
    }
}