// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.home.ui.editservice

import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import com.twofasapp.common.domain.Service
import com.twofasapp.data.services.domain.Group

internal data class EditServiceUiState(
    val service: Service = Service.Empty,
    val persistedService: Service = Service.Empty,
    val finish: Boolean = false,
    val hasLock: Boolean = false,
    val isAuthenticated: Boolean = false,
    val isSecretVisible: Boolean = false,
    val isQrVisible: Boolean = false,
    val qrCodeBitmap: ImageBitmap? = null,
    val hasChanges: Boolean = false,
    val groups: List<Group> = emptyList(),
    val isInputNameValid: Boolean = true,
    val isInputInfoValid: Boolean = true,
    val events: List<EditServiceUiEvent> = emptyList(),
)

internal sealed interface EditServiceUiEvent {
    data class ShareQrCode(val uri: Uri, val filename: String) : EditServiceUiEvent
    data class LaunchSaveQrPicker(val filename: String) : EditServiceUiEvent
    data class CopyUri(val uri: String) : EditServiceUiEvent
    data object SaveQrSuccess : EditServiceUiEvent
    data object ExportQrError : EditServiceUiEvent
}