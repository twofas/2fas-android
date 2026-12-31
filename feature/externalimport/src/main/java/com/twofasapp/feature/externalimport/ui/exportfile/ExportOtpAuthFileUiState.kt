// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportfile

internal data class ExportOtpAuthFileUiState(
    val riskAccepted: Boolean = false,
    val hasLock: Boolean = false,
    val hasServices: Boolean = true,
    val isExporting: Boolean = false,
    val events: List<ExportOtpAuthFileUiEvent> = emptyList(),
)

internal sealed interface ExportOtpAuthFileUiEvent {
    data class ShowSharePicker(val uri: String, val filename: String) : ExportOtpAuthFileUiEvent
    data class LaunchSavePicker(val filename: String) : ExportOtpAuthFileUiEvent
    data object SaveSuccess : ExportOtpAuthFileUiEvent
    data object ExportError : ExportOtpAuthFileUiEvent
}