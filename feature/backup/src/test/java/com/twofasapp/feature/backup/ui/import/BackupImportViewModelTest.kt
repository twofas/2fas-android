// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.import

import android.net.Uri
import com.twofasapp.core.testing.MainDispatcherRule
import com.twofasapp.data.services.BackupRepository
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.exceptions.DecryptWrongPassword
import com.twofasapp.data.services.exceptions.UnsupportedBackupSchemaException
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class BackupImportViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val backupRepository: BackupRepository = mockk(relaxed = true)
    private val uri: Uri = mockk(relaxed = true)

    private fun createViewModel() = BackupImportViewModel(
        importFileUri = null,
        backupRepository = backupRepository,
    )

    @Test
    fun `fileOpened maps UnsupportedBackupSchemaException to ErrorUnsupportedVersion`() = runTest {
        coEvery { backupRepository.readBackupFile(uri) } throws UnsupportedBackupSchemaException(5, 6)
        val viewModel = createViewModel()

        viewModel.fileOpened(uri)
        advanceUntilIdle()

        viewModel.uiState.value.screenState shouldBe ScreenState.ErrorUnsupportedVersion(fileVersion = 6)
    }

    @Test
    fun `import accepts whitespace-only password for encrypted V5 backup and emits WrongPassword on failure`() = runTest {
        val encrypted = BackupSnapshot(
            schemaVersion = 5,
            isEncrypted = true,
        )
        coEvery { backupRepository.readBackupFile(uri) } returns encrypted
        coEvery { backupRepository.decryptBackupFile(encrypted, "   ") } throws DecryptWrongPassword()
        val viewModel = createViewModel()

        viewModel.fileOpened(uri)
        advanceUntilIdle()
        viewModel.consumeEvent(BackupImportUiEvent.ShowFilePicker)

        viewModel.import("   ")
        advanceUntilIdle()

        coVerify(exactly = 1) { backupRepository.decryptBackupFile(encrypted, "   ") }
        viewModel.uiState.value.decrypting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(BackupImportUiEvent.WrongPassword)
    }
}