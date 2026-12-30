// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportqr

import android.net.Uri

internal data class ExportQrCodesUiState(
    val riskAccepted: Boolean = false,
    val hasLock: Boolean = false,
    val hasServices: Boolean = true,
    val isExporting: Boolean = false,
    val events: List<ExportQrCodesUiEvent> = emptyList(),
)

internal sealed interface ExportQrCodesUiEvent {
    data class ShowSharePicker(val uri: Uri, val filename: String) : ExportQrCodesUiEvent
    data class LaunchSavePicker(val filename: String) : ExportQrCodesUiEvent
    data object SaveSuccess : ExportQrCodesUiEvent
    data object ExportError : ExportQrCodesUiEvent
}