// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportfile

import com.twofasapp.android.export.ExportFileStorage
import com.twofasapp.android.export.OtpAuthFilenameFormatter
import com.twofasapp.common.domain.Service
import com.twofasapp.data.services.ServicesRepository
import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.feature.externalimport.domain.ExportedOtpAuthFile
import com.twofasapp.feature.externalimport.domain.OtpAuthFileExporter
import com.twofasapp.feature.externalimport.testutil.MainDispatcherRule
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class ExportOtpAuthFileViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val lockMethodFlow = MutableStateFlow(LockMethod.Pin)
    private val servicesFlow = MutableStateFlow(listOf(Service.Preview.copy(id = 1L)))
    private val servicesRepository = mockk<ServicesRepository> {
        every { observeServices() } returns servicesFlow
    }
    private val securityRepository = mockk<SecurityRepository> {
        every { getLockMethod() } answers { lockMethodFlow.value }
        every { observeLockMethod() } returns lockMethodFlow
    }
    private val exporter = mockk<OtpAuthFileExporter>()
    private val filenameFormatter = mockk<OtpAuthFilenameFormatter> {
        every { formatTxtFilename(any()) } returns "otpauth_2026-12-30_16-34-34.txt"
    }
    private val exportFileStorage = mockk<ExportFileStorage>(relaxed = true)

    private fun createViewModel() = ExportOtpAuthFileViewModel(
        servicesRepository = servicesRepository,
        securityRepository = securityRepository,
        otpAuthFileExporter = exporter,
        otpAuthFilenameFormatter = filenameFormatter,
        exportFileStorage = exportFileStorage,
    )

    @Test
    fun `initial state reflects lock status reactively and risk not accepted`() = runTest {
        lockMethodFlow.value = LockMethod.NoLock
        val viewModel = createViewModel()

        viewModel.uiState.value.riskAccepted shouldBe false
        viewModel.uiState.value.hasLock shouldBe false
        viewModel.uiState.value.hasServices shouldBe true
        viewModel.uiState.value.isExporting shouldBe false

        lockMethodFlow.value = LockMethod.Pin
        viewModel.uiState.value.hasLock shouldBe true
    }

    @Test
    fun `toggleRiskAccepted flips state`() = runTest {
        val viewModel = createViewModel()

        viewModel.toggleRiskAccepted()
        viewModel.uiState.value.riskAccepted shouldBe true

        viewModel.toggleRiskAccepted()
        viewModel.uiState.value.riskAccepted shouldBe false
    }

    @Test
    fun `onShareAuthenticated saves utf8 bytes to share cache and publishes ShowSharePicker`() = runTest {
        val content = "otpauth://totp/a?secret=AAA\notpauth://totp/b?secret=BBB"
        val expectedBytes = content.toByteArray(Charsets.UTF_8)
        coEvery { exporter.export() } returns ExportedOtpAuthFile(content = content, count = 2)
        coEvery {
            exportFileStorage.saveToShareCache(
                filename = "otpauth_2026-12-30_16-34-34.txt",
                bytes = match { it.contentEquals(expectedBytes) },
            )
        } returns "content://com.twofasapp.test/export/otpauth_2026-12-30_16-34-34.txt"
        val viewModel = createViewModel()

        viewModel.onShareAuthenticated()

        viewModel.uiState.value.isExporting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(
            ExportOtpAuthFileUiEvent.ShowSharePicker(
                uri = "content://com.twofasapp.test/export/otpauth_2026-12-30_16-34-34.txt",
                filename = "otpauth_2026-12-30_16-34-34.txt",
            ),
        )
    }

    @Test
    fun `onShareAuthenticated publishes ExportError when exporter fails`() = runTest {
        coEvery { exporter.export() } throws IllegalStateException("boom")
        val viewModel = createViewModel()

        viewModel.onShareAuthenticated()

        viewModel.uiState.value.isExporting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(ExportOtpAuthFileUiEvent.ExportError)
    }

    @Test
    fun `onSaveAuthenticated publishes LaunchSavePicker without writing to cache`() = runTest {
        val viewModel = createViewModel()

        viewModel.onSaveAuthenticated()

        viewModel.uiState.value.isExporting shouldBe false
        val event = viewModel.uiState.value.events.single()
            .shouldBeInstanceOf<ExportOtpAuthFileUiEvent.LaunchSavePicker>()
        event.filename shouldStartWith "otpauth_"
        event.filename shouldEndWith ".txt"
        coVerify(exactly = 0) { exportFileStorage.saveToShareCache(any(), any()) }
        coVerify(exactly = 0) { exportFileStorage.prepareExportFile(any()) }
    }

    @Test
    fun `saveFileToUri writes utf8 bytes directly to destination and publishes SaveSuccess`() = runTest {
        val destinationUri = "content://downloads/otpauth.txt"
        val content = "otpauth://totp/a?secret=AAA"
        val expectedBytes = content.toByteArray(Charsets.UTF_8)
        coEvery { exporter.export() } returns ExportedOtpAuthFile(content = content, count = 1)
        val viewModel = createViewModel()

        viewModel.saveFileToUri(destinationUri)

        viewModel.uiState.value.isExporting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(ExportOtpAuthFileUiEvent.SaveSuccess)
        coVerify(exactly = 1) {
            exportFileStorage.writeToDestination(
                destinationUri = destinationUri,
                bytes = match { it.contentEquals(expectedBytes) },
            )
        }
        coVerify(exactly = 0) { exportFileStorage.saveToShareCache(any(), any()) }
    }

    @Test
    fun `saveFileToUri publishes ExportError when exporter fails`() = runTest {
        coEvery { exporter.export() } throws IllegalStateException("boom")
        val viewModel = createViewModel()

        viewModel.saveFileToUri("content://downloads/otpauth.txt")

        viewModel.uiState.value.isExporting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(ExportOtpAuthFileUiEvent.ExportError)
    }

    @Test
    fun `ignores concurrent export request while export is active`() = runTest {
        val gate = CompletableDeferred<ExportedOtpAuthFile>()
        coEvery { exporter.export() } coAnswers { gate.await() }
        val viewModel = createViewModel()

        viewModel.saveFileToUri("content://downloads/otpauth.txt")
        viewModel.uiState.value.isExporting shouldBe true

        viewModel.saveFileToUri("content://downloads/otpauth-2.txt")
        viewModel.uiState.value.isExporting shouldBe true

        gate.complete(ExportedOtpAuthFile(content = "otpauth://totp/a?secret=AAA", count = 1))
        viewModel.uiState.value.isExporting shouldBe false
        coVerify(exactly = 1) { exporter.export() }
    }

    @Test
    fun `consumeEvent removes handled event`() = runTest {
        val viewModel = createViewModel()
        viewModel.onSaveAuthenticated()
        val event = viewModel.uiState.value.events.single()

        viewModel.consumeEvent(event)

        viewModel.uiState.value.events shouldBe emptyList()
    }

    @Test
    fun `cancelExport resets exporting flag`() = runTest {
        val viewModel = createViewModel()

        viewModel.cancelExport()

        viewModel.uiState.value.isExporting shouldBe false
    }
}