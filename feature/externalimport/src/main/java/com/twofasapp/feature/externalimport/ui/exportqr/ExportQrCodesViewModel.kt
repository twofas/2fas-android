// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportqr

import android.app.Application
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import com.twofasapp.android.qr.QrFilenameFormatter
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.common.ktx.runSafely
import com.twofasapp.common.logger.Flog
import com.twofasapp.data.services.ServicesRepository
import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.feature.externalimport.domain.QrCodesZipExporter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

internal class ExportQrCodesViewModel(
    private val context: Application,
    private val appBuild: AppBuild,
    private val dispatchers: Dispatchers,
    private val servicesRepository: ServicesRepository,
    private val securityRepository: SecurityRepository,
    private val qrCodesZipExporter: QrCodesZipExporter,
    private val qrFilenameFormatter: QrFilenameFormatter,
) : ViewModel() {

    val uiState = MutableStateFlow(
        ExportQrCodesUiState(
            hasLock = securityRepository.getLockMethod() != LockMethod.NoLock,
        ),
    )

    private var exportJob: Job? = null
    private var exportToken: Long = 0L

    init {
        launchScoped {
            combine(
                securityRepository.observeLockMethod(),
                servicesRepository.observeServices()
                    .map { it.isNotEmpty() }
                    .distinctUntilChanged(),
            ) { lockMethod, hasServices ->
                (lockMethod != LockMethod.NoLock) to hasServices
            }.collect { (hasLock, hasServices) ->
                uiState.update { it.copy(hasLock = hasLock, hasServices = hasServices) }
            }
        }
    }

    fun toggleRiskAccepted() {
        uiState.update { it.copy(riskAccepted = it.riskAccepted.not()) }
    }

    fun onShareAuthenticated() {
        if (exportJob?.isActive == true) return
        val token = ++exportToken
        uiState.update { it.copy(isExporting = true) }

        exportJob = launchScoped {
            try {
                runSafely {
                    withContext(dispatchers.io) {
                        val exportDir = File(context.cacheDir, "export")
                        exportDir.deleteRecursively()
                        exportDir.mkdirs()

                        val filename = qrFilenameFormatter.formatZipFilename()
                        val file = File(exportDir, filename)
                        val count = qrCodesZipExporter.exportToFile(file)
                        val uri = FileProvider.getUriForFile(context, appBuild.id, file)
                        Triple(uri, filename, count)
                    }
                }
                    .onSuccess { (uri, filename, count) ->
                        Flog.persist(tag = "ExportQr", message = "Export QR ZIP share: success count=$count")
                        publishEvent(ExportQrCodesUiEvent.ShowSharePicker(uri = uri, filename = filename))
                    }
                    .onFailure { e ->
                        Flog.persist(tag = "ExportQr", message = "Export QR ZIP share: failed error=${e::class.simpleName}")
                        publishEvent(ExportQrCodesUiEvent.ExportError)
                    }
            } finally {
                if (exportToken == token) {
                    exportJob = null
                    uiState.update { it.copy(isExporting = false) }
                }
            }
        }
    }

    fun onSaveAuthenticated() {
        publishEvent(ExportQrCodesUiEvent.LaunchSavePicker(qrFilenameFormatter.formatZipFilename()))
    }

    fun saveZipToUri(destinationUri: Uri) {
        if (exportJob?.isActive == true) return
        val token = ++exportToken
        uiState.update { it.copy(isExporting = true) }

        exportJob = launchScoped {
            val tempFile = File(File(context.cacheDir, "export"), "tmp_${qrFilenameFormatter.formatZipFilename()}")
            try {
                runSafely {
                    val count = qrCodesZipExporter.exportToFile(tempFile)
                    withContext(dispatchers.io) {
                        val outputStream = runCatching { context.contentResolver.openOutputStream(destinationUri, "wt") }.getOrNull()
                            ?: context.contentResolver.openOutputStream(destinationUri, "w")

                        requireNotNull(outputStream) { "Unable to open output stream" }
                        outputStream.use { stream ->
                            tempFile.inputStream().use { input ->
                                input.copyTo(stream)
                            }
                            (stream as? FileOutputStream)?.channel?.truncate(tempFile.length())
                        }
                    }
                    count
                }
                    .onSuccess { count ->
                        Flog.persist(tag = "ExportQr", message = "Export QR ZIP save: success count=$count")
                        publishEvent(ExportQrCodesUiEvent.SaveSuccess)
                    }
                    .onFailure { e ->
                        Flog.persist(tag = "ExportQr", message = "Export QR ZIP save: failed error=${e::class.simpleName}")
                        publishEvent(ExportQrCodesUiEvent.ExportError)
                    }
            } finally {
                tempFile.delete()
                if (exportToken == token) {
                    exportJob = null
                    uiState.update { it.copy(isExporting = false) }
                }
            }
        }
    }

    fun cancelExport() {
        exportToken++
        exportJob?.cancel()
        exportJob = null
        uiState.update { it.copy(isExporting = false) }
    }

    fun consumeEvent(event: ExportQrCodesUiEvent) {
        uiState.update { it.copy(events = it.events.minus(event)) }
    }

    private fun publishEvent(event: ExportQrCodesUiEvent) {
        uiState.update { it.copy(events = it.events.plus(event).distinct()) }
    }
}