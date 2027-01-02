// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.export

internal enum class ExportMethod {
    Share,
    Download,
}

internal data class BackupExportUiState(
    val passwordChecked: Boolean = true,
    val password: String = "",
    val pendingExportMethod: ExportMethod? = null,
    val isExporting: Boolean = false,
    val events: List<BackupExportUiEvent> = emptyList(),
)

internal sealed interface BackupExportUiEvent {
    data class ShowSharePicker(
        val appId: String,
        val content: String,
    ) : BackupExportUiEvent

    data object LaunchDownloadPicker : BackupExportUiEvent
    data object ShareError : BackupExportUiEvent
    data object DownloadError : BackupExportUiEvent
    data object DownloadSuccess : BackupExportUiEvent
}