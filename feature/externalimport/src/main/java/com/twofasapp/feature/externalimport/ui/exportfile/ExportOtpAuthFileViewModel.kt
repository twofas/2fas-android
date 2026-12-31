// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportfile

import androidx.lifecycle.ViewModel
import com.twofasapp.android.export.ExportFileStorage
import com.twofasapp.android.export.OtpAuthFilenameFormatter
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.common.ktx.runSafely
import com.twofasapp.common.logger.Flog
import com.twofasapp.data.services.ServicesRepository
import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.feature.externalimport.domain.OtpAuthFileExporter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal class ExportOtpAuthFileViewModel(
    private val servicesRepository: ServicesRepository,
    private val securityRepository: SecurityRepository,
    private val otpAuthFileExporter: OtpAuthFileExporter,
    private val otpAuthFilenameFormatter: OtpAuthFilenameFormatter,
    private val exportFileStorage: ExportFileStorage,
) : ViewModel() {

    val uiState = MutableStateFlow(
        ExportOtpAuthFileUiState(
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
                    val filename = otpAuthFilenameFormatter.formatTxtFilename()
                    val exported = otpAuthFileExporter.export()
                    val uri = exportFileStorage.saveToShareCache(
                        filename = filename,
                        bytes = exported.content.toByteArray(Charsets.UTF_8),
                    )
                    Triple(uri, filename, exported.count)
                }
                    .onSuccess { (uri, filename, count) ->
                        Flog.persist(tag = "ExportOtpAuth", message = "Export OTPAuth file share: success count=$count")
                        publishEvent(ExportOtpAuthFileUiEvent.ShowSharePicker(uri = uri, filename = filename))
                    }
                    .onFailure { e ->
                        Flog.persist(tag = "ExportOtpAuth", message = "Export OTPAuth file share: failed error=${e::class.simpleName}")
                        publishEvent(ExportOtpAuthFileUiEvent.ExportError)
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
        publishEvent(ExportOtpAuthFileUiEvent.LaunchSavePicker(otpAuthFilenameFormatter.formatTxtFilename()))
    }

    fun saveFileToUri(destinationUri: String) {
        if (exportJob?.isActive == true) return
        val token = ++exportToken
        uiState.update { it.copy(isExporting = true) }

        exportJob = launchScoped {
            try {
                runSafely {
                    val exported = otpAuthFileExporter.export()
                    exportFileStorage.writeToDestination(
                        destinationUri = destinationUri,
                        bytes = exported.content.toByteArray(Charsets.UTF_8),
                    )
                    exported.count
                }
                    .onSuccess { count ->
                        Flog.persist(tag = "ExportOtpAuth", message = "Export OTPAuth file save: success count=$count")
                        publishEvent(ExportOtpAuthFileUiEvent.SaveSuccess)
                    }
                    .onFailure { e ->
                        Flog.persist(tag = "ExportOtpAuth", message = "Export OTPAuth file save: failed error=${e::class.simpleName}")
                        publishEvent(ExportOtpAuthFileUiEvent.ExportError)
                    }
            } finally {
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

    fun consumeEvent(event: ExportOtpAuthFileUiEvent) {
        uiState.update { it.copy(events = it.events.minus(event)) }
    }

    private fun publishEvent(event: ExportOtpAuthFileUiEvent) {
        uiState.update { it.copy(events = it.events.plus(event).distinct()) }
    }
}