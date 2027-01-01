// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.import

import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.common.ktx.runSafely
import com.twofasapp.common.logger.Flog
import com.twofasapp.core.design.foundation.dialog.formatErrorDetails
import com.twofasapp.data.services.BackupRepository
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.exceptions.DecryptWrongPassword
import com.twofasapp.data.services.exceptions.FileTooBigException
import com.twofasapp.data.services.exceptions.UnsupportedBackupSchemaException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class BackupImportViewModel(
    importFileUri: String?,
    private val backupRepository: BackupRepository,
) : ViewModel() {

    val uiState: MutableStateFlow<BackupImportUiState> = MutableStateFlow(BackupImportUiState())
    private var loadedSnapshot: BackupSnapshot? = null

    init {
        if (importFileUri == null) {
            publishEvent(BackupImportUiEvent.ShowFilePicker)
        } else {
            fileOpened(importFileUri.toUri())
        }
    }

    fun consumeEvent(event: BackupImportUiEvent) {
        uiState.update { it.copy(events = it.events.minus(event)) }
    }

    private fun publishEvent(event: BackupImportUiEvent) {
        uiState.update { it.copy(events = it.events.plus(event)) }
    }

    fun fileOpened(fileUri: Uri) {
        loadedSnapshot = null
        uiState.update { it.copy(fileUri = fileUri, decrypting = false, importing = false) }

        launchScoped {
            runSafely { backupRepository.readBackupFile(fileUri) }
                .onSuccess { snapshot ->
                    Flog.persist(
                        tag = "Backup",
                        message = "Import read: success encrypted=${snapshot.isEncrypted} schema=${snapshot.schemaVersion}",
                    )
                    loadedSnapshot = snapshot

                    if (snapshot.isEncrypted) {
                        uiState.update { it.copy(screenState = ScreenState.BackupReadEncrypted) }
                    } else {
                        uiState.update { it.copy(screenState = ScreenState.BackupRead(snapshot.services.size)) }
                    }
                }
                .onFailure { e ->
                    // Exception details are not persisted as they may contain backup content
                    Flog.persist(tag = "Backup", message = "Import read: failed (${e::class.simpleName})")

                    when (e) {
                        is FileTooBigException -> uiState.update { it.copy(screenState = ScreenState.ErrorInvalidFileSize) }
                        is UnsupportedBackupSchemaException -> uiState.update {
                            it.copy(screenState = ScreenState.ErrorUnsupportedVersion(fileVersion = e.fileSchemaVersion))
                        }

                        else -> uiState.update { it.copy(screenState = ScreenState.ErrorInvalidFile(reason = e.formatErrorDetails())) }
                    }
                }
        }
    }

    fun import(password: String? = null) {
        val currentState = uiState.value
        val snapshot = loadedSnapshot ?: return
        if (currentState.decrypting || currentState.importing) return

        if (snapshot.isEncrypted.not()) {
            startImport(snapshot)
            return
        }

        if (password.isNullOrEmpty()) return

        uiState.update { it.copy(decrypting = true) }

        launchScoped {
            runSafely {
                backupRepository.decryptBackupFile(
                    snapshot = snapshot,
                    password = password,
                )
            }
                .onSuccess { decrypted ->
                    uiState.update { it.copy(decrypting = false) }
                    startImport(decrypted)
                }
                .onFailure { exception ->
                    Flog.persist(tag = "Backup", message = "Import decrypt: failed (${exception::class.simpleName})")
                    uiState.update { it.copy(decrypting = false) }

                    when (exception) {
                        is DecryptWrongPassword -> publishEvent(BackupImportUiEvent.WrongPassword)
                        else -> publishEvent(BackupImportUiEvent.DecryptError)
                    }
                }
        }
    }

    private fun startImport(snapshot: BackupSnapshot) {
        uiState.update { it.copy(importing = true) }

        launchScoped {
            runSafely { backupRepository.import(snapshot) }
                .onSuccess { publishEvent(BackupImportUiEvent.ImportSuccess) }
                .onFailure { e ->
                    Flog.persist(
                        tag = "Backup",
                        message = "Import: failed (${e::class.simpleName}) schema=${snapshot.schemaVersion}",
                    )
                    uiState.update { it.copy(importing = false) }
                    publishEvent(BackupImportUiEvent.ImportError(e.stackTraceToString()))
                }
        }
    }
}