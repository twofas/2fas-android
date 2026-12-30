// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportqr

import com.twofasapp.android.export.ExportFileStorage
import com.twofasapp.android.qr.QrFilenameFormatter
import com.twofasapp.common.domain.Service
import com.twofasapp.data.services.ServicesRepository
import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.feature.externalimport.domain.QrCodesZipExporter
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
import org.junit.rules.TemporaryFolder
import java.io.File

class ExportQrCodesViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val lockMethodFlow = MutableStateFlow(LockMethod.Pin)
    private val servicesFlow = MutableStateFlow(listOf(Service.Preview.copy(id = 1L)))
    private val servicesRepository = mockk<ServicesRepository> {
        every { observeServices() } returns servicesFlow
    }
    private val securityRepository = mockk<SecurityRepository> {
        every { getLockMethod() } answers { lockMethodFlow.value }
        every { observeLockMethod() } returns lockMethodFlow
    }
    private val exporter = mockk<QrCodesZipExporter>()
    private val qrFilenameFormatter = mockk<QrFilenameFormatter> {
        every { formatZipFilename(any()) } returns "QRCodes_2026-12-30_14-15-34.zip"
    }
    private val exportFileStorage = mockk<ExportFileStorage>(relaxed = true)

    private fun createViewModel() = ExportQrCodesViewModel(
        servicesRepository = servicesRepository,
        securityRepository = securityRepository,
        qrCodesZipExporter = exporter,
        qrFilenameFormatter = qrFilenameFormatter,
        exportFileStorage = exportFileStorage,
    )

    @Test
    fun `initial state reflects lock status and risk not accepted`() = runTest {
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
    fun `onShareAuthenticated prepares zip and publishes ShowSharePicker`() = runTest {
        val preparedFile = tempFolder.newFile("share.zip")
        coEvery { exportFileStorage.prepareExportFile(any()) } returns preparedFile
        coEvery { exporter.exportToFile(preparedFile) } returns 2
        every { exportFileStorage.getShareUri(preparedFile) } returns "content://com.twofasapp.test/export/share.zip"
        val viewModel = createViewModel()

        viewModel.onShareAuthenticated()

        viewModel.uiState.value.isExporting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(
            ExportQrCodesUiEvent.ShowSharePicker(
                uri = "content://com.twofasapp.test/export/share.zip",
                filename = "QRCodes_2026-12-30_14-15-34.zip",
            ),
        )
    }

    @Test
    fun `onShareAuthenticated publishes ExportError when exporter fails`() = runTest {
        val preparedFile = tempFolder.newFile("share-fail.zip")
        coEvery { exportFileStorage.prepareExportFile(any()) } returns preparedFile
        coEvery { exporter.exportToFile(preparedFile) } throws IllegalStateException("boom")
        val viewModel = createViewModel()

        viewModel.onShareAuthenticated()

        viewModel.uiState.value.isExporting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(ExportQrCodesUiEvent.ExportError)
    }

    @Test
    fun `onSaveAuthenticated prepares zip and publishes LaunchSavePicker`() = runTest {
        val preparedFile = tempFolder.newFile("save.zip")
        coEvery { exportFileStorage.prepareExportFile(any()) } returns preparedFile
        coEvery { exporter.exportToFile(preparedFile) } returns 1
        val viewModel = createViewModel()

        viewModel.onSaveAuthenticated()

        viewModel.uiState.value.isExporting shouldBe false
        val event = viewModel.uiState.value.events.single()
            .shouldBeInstanceOf<ExportQrCodesUiEvent.LaunchSavePicker>()
        event.filename shouldStartWith "QRCodes_"
        event.filename shouldEndWith ".zip"
    }

    @Test
    fun `onSaveAuthenticated publishes ExportError when exporter fails`() = runTest {
        val preparedFile = tempFolder.newFile("save-fail.zip")
        coEvery { exportFileStorage.prepareExportFile(any()) } returns preparedFile
        coEvery { exporter.exportToFile(preparedFile) } throws IllegalStateException("boom")
        val viewModel = createViewModel()

        viewModel.onSaveAuthenticated()

        viewModel.uiState.value.isExporting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(ExportQrCodesUiEvent.ExportError)
    }

    @Test
    fun `saveZipToUri copies prepared zip deletes cache file and publishes SaveSuccess`() = runTest {
        val destinationUri = "content://downloads/export.zip"
        val preparedFile = tempFolder.newFile("prepared.zip")
        coEvery { exportFileStorage.prepareExportFile(any()) } returns preparedFile
        coEvery { exporter.exportToFile(preparedFile) } returns 1
        val viewModel = createViewModel()

        viewModel.onSaveAuthenticated()
        viewModel.consumeEvent(viewModel.uiState.value.events.single())

        viewModel.saveZipToUri(destinationUri)

        viewModel.uiState.value.isExporting shouldBe false
        viewModel.uiState.value.events shouldBe listOf(ExportQrCodesUiEvent.SaveSuccess)
        coVerify(exactly = 1) { exportFileStorage.copyToDestination(preparedFile, destinationUri) }
        preparedFile.exists() shouldBe false
    }

    @Test
    fun `onSavePickerDismissed deletes prepared temp file`() = runTest {
        val preparedFile = tempFolder.newFile("dismissed.zip")
        coEvery { exportFileStorage.prepareExportFile(any()) } returns preparedFile
        coEvery { exporter.exportToFile(preparedFile) } returns 1
        val viewModel = createViewModel()

        viewModel.onSaveAuthenticated()
        preparedFile.exists() shouldBe true

        viewModel.onSavePickerDismissed()
        preparedFile.exists() shouldBe false
    }

    @Test
    fun `ignores concurrent export request while export is active`() = runTest {
        val gate = CompletableDeferred<Int>()
        val preparedFile = tempFolder.newFile("concurrent.zip")
        coEvery { exportFileStorage.prepareExportFile(any()) } returns preparedFile
        coEvery { exporter.exportToFile(preparedFile) } coAnswers { gate.await() }
        val viewModel = createViewModel()

        viewModel.onSaveAuthenticated()
        viewModel.uiState.value.isExporting shouldBe true

        viewModel.onSaveAuthenticated()
        viewModel.uiState.value.isExporting shouldBe true

        gate.complete(1)
        viewModel.uiState.value.isExporting shouldBe false
        coVerify(exactly = 1) { exporter.exportToFile(preparedFile) }
    }

    @Test
    fun `consumeEvent removes handled event`() = runTest {
        val preparedFile = tempFolder.newFile("consume.zip")
        coEvery { exportFileStorage.prepareExportFile(any()) } returns preparedFile
        coEvery { exporter.exportToFile(preparedFile) } returns 1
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