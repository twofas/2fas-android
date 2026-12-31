// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.backupsettings

import android.content.Intent
import androidx.activity.result.ActivityResult
import com.twofasapp.core.testing.MainDispatcherRule
import com.twofasapp.data.cloud.googleauth.GoogleAuth
import com.twofasapp.data.cloud.googleauth.SignInResult
import com.twofasapp.data.services.BackupRepository
import com.twofasapp.data.services.domain.CloudBackupStatus
import com.twofasapp.data.services.domain.CloudSyncStatus
import com.twofasapp.data.services.domain.CloudSyncTrigger
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class BackupSettingsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val cloudBackupStatusFlow = MutableStateFlow(CloudBackupStatus(active = false))
    private val cloudSyncStatusFlow = MutableStateFlow<CloudSyncStatus>(CloudSyncStatus.Default)
    private val passwordFlow = MutableStateFlow<String?>(null)

    private val backupRepository: BackupRepository = mockk(relaxed = true) {
        every { observeCloudBackupStatus() } returns cloudBackupStatusFlow
        every { observeCloudSyncStatus() } returns cloudSyncStatusFlow
        every { observePasswordForCloudSync() } returns passwordFlow
    }
    private val googleAuth: GoogleAuth = mockk(relaxed = true)

    private fun createViewModel() = BackupSettingsViewModel(
        backupRepository = backupRepository,
        googleAuth = googleAuth,
    )

    @Test
    fun `reflects backup status and sync status updates in uiState`() = runTest {
        val viewModel = createViewModel()
        val expectedStatus = CloudSyncStatus.Synced(CloudSyncTrigger.Manual)

        cloudBackupStatusFlow.value = CloudBackupStatus(
            active = true,
            account = "user@example.com",
            lastSyncMillis = 123_456L,
            reference = "ref",
        )
        cloudSyncStatusFlow.value = expectedStatus
        advanceUntilIdle()

        viewModel.uiState.value.syncActive shouldBe true
        viewModel.uiState.value.account shouldBe "user@example.com"
        viewModel.uiState.value.encrypted shouldBe true
        viewModel.uiState.value.lastSyncMillis shouldBe 123_456L
        viewModel.uiState.value.syncStatus shouldBe expectedStatus
    }

    @Test
    fun `syncNow dispatches manual cloud sync when active and not syncing`() = runTest {
        val viewModel = createViewModel()
        cloudBackupStatusFlow.value = CloudBackupStatus(active = true, account = "user@example.com")
        cloudSyncStatusFlow.value = CloudSyncStatus.Synced(CloudSyncTrigger.AppStart)
        advanceUntilIdle()

        viewModel.syncNow()

        verify(exactly = 1) { backupRepository.dispatchCloudSync(CloudSyncTrigger.Manual) }
    }

    @Test
    fun `syncNow does not dispatch when sync is inactive`() = runTest {
        val viewModel = createViewModel()
        cloudBackupStatusFlow.value = CloudBackupStatus(active = false)
        advanceUntilIdle()

        viewModel.syncNow()

        verify(exactly = 0) { backupRepository.dispatchCloudSync(any(), any()) }
    }

    @Test
    fun `syncNow does not dispatch when already syncing`() = runTest {
        val viewModel = createViewModel()
        cloudBackupStatusFlow.value = CloudBackupStatus(active = true, account = "user@example.com")
        cloudSyncStatusFlow.value = CloudSyncStatus.Syncing
        advanceUntilIdle()

        viewModel.syncNow()

        verify(exactly = 0) { backupRepository.dispatchCloudSync(any(), any()) }
    }

    @Test
    fun `reauthorize publishes SignInToGoogle event with intent`() = runTest {
        val intent: Intent = mockk()
        coEvery { googleAuth.createSignInIntent() } returns intent
        val viewModel = createViewModel()

        viewModel.reauthorize()
        advanceUntilIdle()

        viewModel.uiState.value.events shouldBe listOf(BackupSettingsUiEvent.SignInToGoogle(intent))
    }

    @Test
    fun `handleSignInResult dispatches Manual without calling setCloudSyncActive on same account`() = runTest {
        val result: ActivityResult = mockk()
        coEvery { googleAuth.handleSignInResult(result) } returns SignInResult.Success(email = "user@example.com")
        val viewModel = createViewModel()
        cloudBackupStatusFlow.value = CloudBackupStatus(
            active = true,
            account = "user@example.com",
            lastSyncMillis = 123_456L,
            reference = "ref",
        )
        advanceUntilIdle()

        viewModel.handleSignInResult(result)
        advanceUntilIdle()

        coVerify(exactly = 0) { backupRepository.setCloudSyncActive(any()) }
        verify(exactly = 1) { backupRepository.dispatchCloudSync(CloudSyncTrigger.Manual) }
    }

    @Test
    fun `handleSignInResult activates sync and dispatches FirstConnect on different account`() = runTest {
        val result: ActivityResult = mockk()
        coEvery { googleAuth.handleSignInResult(result) } returns SignInResult.Success(email = "other@example.com")
        passwordFlow.value = "pw"
        val viewModel = createViewModel()
        cloudBackupStatusFlow.value = CloudBackupStatus(
            active = true,
            account = "user@example.com",
            lastSyncMillis = 123_456L,
        )
        advanceUntilIdle()

        viewModel.handleSignInResult(result)
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRepository.setCloudSyncActive("other@example.com") }
        verify(exactly = 1) { backupRepository.dispatchCloudSync(CloudSyncTrigger.FirstConnect, "pw") }
        verify(exactly = 1) { backupRepository.setPasswordForCloudSync(null) }
    }

    @Test
    fun `handleSignInResult maps cancel and failure results to UI events`() = runTest {
        val permissionResult: ActivityResult = mockk()
        val networkResult: ActivityResult = mockk()
        val failureResult: ActivityResult = mockk()
        coEvery { googleAuth.handleSignInResult(permissionResult) } returns SignInResult.Canceled(SignInResult.CancelReason.PermissionNotGranted)
        coEvery { googleAuth.handleSignInResult(networkResult) } returns SignInResult.Canceled(SignInResult.CancelReason.NetworkError)
        coEvery { googleAuth.handleSignInResult(failureResult) } returns SignInResult.Failure(IllegalStateException("boom"))
        val viewModel = createViewModel()

        viewModel.handleSignInResult(permissionResult)
        viewModel.handleSignInResult(networkResult)
        viewModel.handleSignInResult(failureResult)
        advanceUntilIdle()

        viewModel.uiState.value.events shouldBe listOf(
            BackupSettingsUiEvent.SignInPermissionError,
            BackupSettingsUiEvent.SignInNetworkError,
            BackupSettingsUiEvent.SignInUnknownError("boom"),
        )
    }

    @Test
    fun `emits ShowSyncSuccess when user-initiated syncNow completes`() = runTest {
        val viewModel = createViewModel()
        cloudBackupStatusFlow.value = CloudBackupStatus(active = true, account = "user@example.com")
        advanceUntilIdle()

        viewModel.syncNow()
        cloudSyncStatusFlow.value = CloudSyncStatus.Syncing
        cloudSyncStatusFlow.value = CloudSyncStatus.Synced(CloudSyncTrigger.Manual)
        advanceUntilIdle()

        viewModel.uiState.value.events shouldBe listOf(BackupSettingsUiEvent.ShowSyncSuccess)
    }

    @Test
    fun `does not emit ShowSyncSuccess for background or uninitiated sync`() = runTest {
        val viewModel = createViewModel()
        cloudBackupStatusFlow.value = CloudBackupStatus(active = true, account = "user@example.com")
        advanceUntilIdle()

        cloudSyncStatusFlow.value = CloudSyncStatus.Synced(CloudSyncTrigger.AppStart)
        cloudSyncStatusFlow.value = CloudSyncStatus.Synced(CloudSyncTrigger.Manual)
        advanceUntilIdle()

        viewModel.uiState.value.events shouldBe emptyList()
    }

    @Test
    fun `enterDecryptPassword dispatches Manual sync on valid password and shows error on invalid password`() = runTest {
        val viewModel = createViewModel()
        coEvery { backupRepository.checkCloudBackupPassword("good") } returns true
        coEvery { backupRepository.checkCloudBackupPassword("bad") } returns false

        viewModel.enterDecryptPassword("good")
        advanceUntilIdle()
        verify(exactly = 1) { backupRepository.dispatchCloudSync(CloudSyncTrigger.Manual, "good") }

        viewModel.enterDecryptPassword("bad")
        advanceUntilIdle()
        viewModel.uiState.value.events shouldBe listOf(BackupSettingsUiEvent.ShowDecryptPasswordDialogError)
    }
}