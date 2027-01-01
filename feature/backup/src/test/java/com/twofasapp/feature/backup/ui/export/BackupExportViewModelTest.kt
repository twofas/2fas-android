// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.export

import android.app.Application
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.core.testing.MainDispatcherRule
import com.twofasapp.data.services.BackupRepository
import com.twofasapp.data.session.SessionRepository
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class BackupExportViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Application = mockk(relaxed = true)
    private val appBuild: AppBuild = mockk {
        every { id } returns "com.twofasapp"
    }
    private val backupRepository: BackupRepository = mockk(relaxed = true)
    private val sessionRepository: SessionRepository = mockk(relaxed = true)

    private fun createViewModel() = BackupExportViewModel(
        context = context,
        appBuild = appBuild,
        backupRepository = backupRepository,
        sessionRepository = sessionRepository,
    )

    @Test
    fun `passes untrimmed password to repository when encrypted export is enabled`() = runTest {
        val viewModel = createViewModel()
        coEvery { backupRepository.createBackupFileSerialized(any()) } returns """{"metadata":{}}"""

        viewModel.shareBackup(passwordOverride = "  my pass  ")
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRepository.createBackupFileSerialized("  my pass  ") }
        viewModel.uiState.value.isExporting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(
            BackupExportUiEvent.ShowSharePicker(
                appId = "com.twofasapp",
                content = """{"metadata":{}}""",
            ),
        )
    }

    @Test
    fun `passes null password when encrypted export is disabled`() = runTest {
        val viewModel = createViewModel()
        coEvery { backupRepository.createBackupFileSerialized(any()) } returns """{"metadata":{}}"""

        viewModel.togglePassword() // unencrypted
        viewModel.shareBackup()
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRepository.createBackupFileSerialized(null) }
    }
}