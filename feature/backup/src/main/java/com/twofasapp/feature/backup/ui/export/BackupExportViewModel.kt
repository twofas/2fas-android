// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.export

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModel
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.common.ktx.runSafely
import com.twofasapp.common.logger.Flog
import com.twofasapp.data.services.BackupRepository
import com.twofasapp.data.session.SessionRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.FileOutputStream

internal class BackupExportViewModel(
    private val context: Application,
    private val appBuild: AppBuild,
    private val backupRepository: BackupRepository,
    private val sessionRepository: SessionRepository,
) : ViewModel() {

    val uiState: MutableStateFlow<BackupExportUiState> = MutableStateFlow(BackupExportUiState())

    fun togglePassword() {
        uiState.update { it.copy(passwordChecked = it.passwordChecked.not()) }
    }

    fun setPendingExportMethod(method: ExportMethod?) {
        uiState.update { it.copy(pendingExportMethod = method) }
    }

    fun updatePassword(password: String) {
        uiState.update { it.copy(password = password) }
    }

    fun shareBackup(passwordOverride: String? = null) {
        val state = uiState.value
        if (state.isExporting) return

        val effectivePassword = if (state.passwordChecked) (passwordOverride ?: state.password) else null
        uiState.update { it.copy(isExporting = true, pendingExportMethod = null) }

        launchScoped {
            runSafely {
                backupRepository.createBackupFileSerialized(
                    password = effectivePassword,
                )
            }
                .onSuccess { content ->
                    Flog.persist(
                        tag = "Backup",
                        message = "Export share: success encrypted=${state.passwordChecked}",
                    )
                    uiState.update { it.copy(isExporting = false) }
                    publishEvent(
                        BackupExportUiEvent.ShowSharePicker(
                            appId = appBuild.id,
                            content = content,
                        ),
                    )
                }
                .onFailure { e ->
                    Flog.persist(tag = "Backup", message = "Export share: failed (${e::class.simpleName})")
                    uiState.update { it.copy(isExporting = false) }
                    publishEvent(BackupExportUiEvent.ShareError)
                }
        }
    }

    fun startDownload(passwordOverride: String? = null) {
        val state = uiState.value
        if (state.isExporting) return

        if (passwordOverride != null) {
            uiState.update { it.copy(password = passwordOverride, pendingExportMethod = null) }
        } else {
            uiState.update { it.copy(pendingExportMethod = null) }
        }
        publishEvent(BackupExportUiEvent.LaunchDownloadPicker)
    }

    fun downloadBackup(fileUri: Uri) {
        val state = uiState.value
        if (state.isExporting) return

        val effectivePassword = if (state.passwordChecked) state.password else null
        uiState.update { it.copy(isExporting = true) }

        launchScoped {
            runSafely {
                val content = backupRepository.createBackupFileSerialized(
                    password = effectivePassword,
                )

                val bytes = content.toByteArray(Charsets.UTF_8)

                val outputStream = runCatching { context.contentResolver.openOutputStream(fileUri, "wt") }.getOrNull()
                    ?: context.contentResolver.openOutputStream(fileUri, "w")

                outputStream?.use { stream ->
                    stream.write(bytes)
                    (stream as? FileOutputStream)?.channel?.truncate(bytes.size.toLong())
                }
            }
                .onSuccess {
                    Flog.persist(
                        tag = "Backup",
                        message = "Export download: success encrypted=${state.passwordChecked}",
                    )
                    uiState.update { it.copy(isExporting = false) }
                    publishEvent(BackupExportUiEvent.DownloadSuccess)
                }
                .onFailure { e ->
                    Flog.persist(tag = "Backup", message = "Export download: failed (${e::class.simpleName})")
                    uiState.update { it.copy(isExporting = false) }
                    publishEvent(BackupExportUiEvent.DownloadError)
                }
        }
    }

    fun consumeEvent(event: BackupExportUiEvent) {
        uiState.update { it.copy(events = it.events.minus(event)) }
    }

    private fun publishEvent(event: BackupExportUiEvent) {
        uiState.update { it.copy(events = it.events.plus(event)) }
    }
}