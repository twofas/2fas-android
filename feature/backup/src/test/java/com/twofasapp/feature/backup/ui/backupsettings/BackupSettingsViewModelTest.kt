// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.backupsettings

import com.twofasapp.data.services.BackupRepository
import com.twofasapp.data.services.domain.CloudBackupStatus
import com.twofasapp.data.services.domain.CloudSyncStatus
import com.twofasapp.data.services.domain.CloudSyncTrigger
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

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

    private fun createViewModel() = BackupSettingsViewModel(backupRepository = backupRepository)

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
}

class MainDispatcherRule(
    val testDispatcher: kotlinx.coroutines.test.TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}