// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportqr

import androidx.lifecycle.ViewModel
import com.twofasapp.android.export.ExportFileStorage
import com.twofasapp.android.qr.QrFilenameFormatter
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
import java.io.File

internal class ExportQrCodesViewModel(
    private val servicesRepository: ServicesRepository,
    private val securityRepository: SecurityRepository,
    private val qrCodesZipExporter: QrCodesZipExporter,
    private val qrFilenameFormatter: QrFilenameFormatter,
    private val exportFileStorage: ExportFileStorage,
) : ViewModel() {

    val uiState = MutableStateFlow(
        ExportQrCodesUiState(
            hasLock = securityRepository.getLockMethod() != LockMethod.NoLock,
        ),
    )

    private var exportJob: Job? = null
    private var exportToken: Long = 0L
    private var pendingSaveFile: File? = null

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
                    val filename = qrFilenameFormatter.formatZipFilename()
                    val file = exportFileStorage.prepareExportFile(filename)
                    val count = qrCodesZipExporter.exportToFile(file)
                    val uri = exportFileStorage.getShareUri(file)
                    Triple(uri, filename, count)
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
        if (exportJob?.isActive == true) return
        val token = ++exportToken
        uiState.update { it.copy(isExporting = true) }

        exportJob = launchScoped {
            try {
                runSafely {
                    val filename = qrFilenameFormatter.formatZipFilename()
                    val file = exportFileStorage.prepareExportFile(filename)
                    val count = qrCodesZipExporter.exportToFile(file)
                    file to (filename to count)
                }
                    .onSuccess { (file, meta) ->
                        val (filename, count) = meta
                        pendingSaveFile = file
                        Flog.persist(tag = "ExportQr", message = "Export QR ZIP prepare save: success count=$count")
                        publishEvent(ExportQrCodesUiEvent.LaunchSavePicker(filename))
                    }
                    .onFailure { e ->
                        Flog.persist(tag = "ExportQr", message = "Export QR ZIP prepare save: failed error=${e::class.simpleName}")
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

    fun saveZipToUri(destinationUri: String) {
        if (exportJob?.isActive == true) return
        val token = ++exportToken
        val preparedFile = pendingSaveFile
        pendingSaveFile = null
        val needsGeneration = preparedFile == null || !preparedFile.exists()

        if (needsGeneration) {
            uiState.update { it.copy(isExporting = true) }
        }

        exportJob = launchScoped {
            try {
                runSafely {
                    val sourceFile = if (!needsGeneration) {
                        preparedFile!!
                    } else {
                        val file = exportFileStorage.prepareExportFile("tmp_${qrFilenameFormatter.formatZipFilename()}")
                        qrCodesZipExporter.exportToFile(file)
                        file
                    }

                    try {
                        exportFileStorage.copyToDestination(sourceFile, destinationUri)
                    } finally {
                        sourceFile.delete()
                    }
                }
                    .onSuccess {
                        Flog.persist(tag = "ExportQr", message = "Export QR ZIP save: success")
                        publishEvent(ExportQrCodesUiEvent.SaveSuccess)
                    }
                    .onFailure { e ->
                        Flog.persist(tag = "ExportQr", message = "Export QR ZIP save: failed error=${e::class.simpleName}")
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

    fun onSavePickerDismissed() {
        pendingSaveFile?.delete()
        pendingSaveFile = null
    }

    fun cancelExport() {
        exportToken++
        exportJob?.cancel()
        exportJob = null
        pendingSaveFile?.delete()
        pendingSaveFile = null
        uiState.update { it.copy(isExporting = false) }
    }

    override fun onCleared() {
        pendingSaveFile?.delete()
        pendingSaveFile = null
        super.onCleared()
    }

    fun consumeEvent(event: ExportQrCodesUiEvent) {
        uiState.update { it.copy(events = it.events.minus(event)) }
    }

    private fun publishEvent(event: ExportQrCodesUiEvent) {
        uiState.update { it.copy(events = it.events.plus(event).distinct()) }
    }
}