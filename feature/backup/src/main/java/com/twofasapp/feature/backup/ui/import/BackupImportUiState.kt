// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.import

import android.net.Uri

internal data class BackupImportUiState(
    val fileUri: Uri? = null,
    val screenState: ScreenState? = null,
    val decrypting: Boolean = false,
    val importing: Boolean = false,
    val events: List<BackupImportUiEvent> = emptyList(),
)

internal sealed interface ScreenState {
    data class BackupRead(val servicesToImport: Int) : ScreenState
    data object BackupReadEncrypted : ScreenState
    data class ErrorInvalidFile(val reason: String?) : ScreenState
    data class ErrorUnsupportedVersion(val fileVersion: Int) : ScreenState
    data object ErrorInvalidFileSize : ScreenState
}

internal sealed interface BackupImportUiEvent {
    data object ShowFilePicker : BackupImportUiEvent
    data object WrongPassword : BackupImportUiEvent
    data object DecryptError : BackupImportUiEvent
    data object ImportSuccess : BackupImportUiEvent
    data class ImportError(val msg: String?) : BackupImportUiEvent
}