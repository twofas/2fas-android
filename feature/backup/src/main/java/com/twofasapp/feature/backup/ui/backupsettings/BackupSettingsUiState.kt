// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.backupsettings

import android.content.Intent
import com.twofasapp.data.services.domain.CloudSyncStatus

internal data class BackupSettingsUiState(
    val syncActive: Boolean = false,
    val syncStatus: CloudSyncStatus = CloudSyncStatus.Default,
    val encrypted: Boolean = false,
    val account: String = "",
    val lastSyncMillis: Long = 0L,
    val events: List<BackupSettingsUiEvent> = emptyList(),
    val pass: String? = null,
)

internal sealed interface BackupSettingsUiEvent {
    data object Finish : BackupSettingsUiEvent
    data object ShowSyncSuccess : BackupSettingsUiEvent
    data object ShowDecryptPasswordDialogError : BackupSettingsUiEvent
    data object ShowWipePasswordDialogError : BackupSettingsUiEvent
    data object ShowRemovePasswordDialogError : BackupSettingsUiEvent
    data class SignInToGoogle(val signInIntent: Intent) : BackupSettingsUiEvent
    data object SignInPermissionError : BackupSettingsUiEvent
    data object SignInNetworkError : BackupSettingsUiEvent
    data class SignInUnknownError(val msg: String?) : BackupSettingsUiEvent
}