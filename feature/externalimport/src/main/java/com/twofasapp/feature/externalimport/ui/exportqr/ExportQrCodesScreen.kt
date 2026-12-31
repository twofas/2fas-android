// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportqr

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twofasapp.android.ktx.shareFile
import com.twofasapp.core.design.MdtIcons
import com.twofasapp.core.design.foundation.preview.PreviewTheme
import com.twofasapp.core.design.ktx.toastShort
import com.twofasapp.feature.externalimport.ui.export.ExportTokensContent
import com.twofasapp.locale.MdtLocale

@Composable
internal fun ExportQrCodesScreen(
    onBackClick: () -> Unit,
    onSecurityClick: () -> Unit,
    onAuthenticateShareClick: () -> Unit,
    onAuthenticateSaveClick: () -> Unit,
    viewModel: ExportQrCodesViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val strings = MdtLocale.strings

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            viewModel.saveZipToUri(uri.toString())
        } else {
            viewModel.onSavePickerDismissed()
        }
    }

    uiState.events.firstOrNull()?.let { event ->
        LaunchedEffect(event) {
            viewModel.consumeEvent(event)
            when (event) {
                is ExportQrCodesUiEvent.ShowSharePicker -> context.shareFile(
                    uri = event.uri.toUri(),
                    mimeType = "application/zip",
                    chooserTitle = strings.exportTokensTitle,
                    subject = event.filename,
                )

                is ExportQrCodesUiEvent.LaunchSavePicker -> saveLauncher.launch(event.filename)

                ExportQrCodesUiEvent.SaveSuccess -> {
                    context.toastShort(strings.backupDownloadSuccess)
                    onBackClick()
                }

                ExportQrCodesUiEvent.ExportError -> context.toastShort(strings.exportFileCreationError)
            }
        }
    }

    BackHandler(enabled = uiState.isExporting) {
        viewModel.cancelExport()
    }

    Content(
        uiState = uiState,
        onBackClick = onBackClick,
        onSecurityClick = onSecurityClick,
        onToggleRiskAccepted = { viewModel.toggleRiskAccepted() },
        onAuthenticateShareClick = onAuthenticateShareClick,
        onAuthenticateSaveClick = onAuthenticateSaveClick,
        onCancelExportClick = { viewModel.cancelExport() },
    )
}

@Composable
private fun Content(
    uiState: ExportQrCodesUiState,
    onBackClick: () -> Unit = {},
    onSecurityClick: () -> Unit = {},
    onToggleRiskAccepted: () -> Unit = {},
    onAuthenticateShareClick: () -> Unit = {},
    onAuthenticateSaveClick: () -> Unit = {},
    onCancelExportClick: () -> Unit = {},
) {
    val strings = MdtLocale.strings

    ExportTokensContent(
        title = strings.exportQrTitle,
        description = strings.exportQrDescription,
        targetIcon = MdtIcons.Qr,
        riskAccepted = uiState.riskAccepted,
        hasLock = uiState.hasLock,
        hasServices = uiState.hasServices,
        isExporting = uiState.isExporting,
        testTagPrefix = "exportQr",
        onBackClick = onBackClick,
        onSecurityClick = onSecurityClick,
        onToggleRiskAccepted = onToggleRiskAccepted,
        onAuthenticateShareClick = onAuthenticateShareClick,
        onAuthenticateSaveClick = onAuthenticateSaveClick,
        onCancelExportClick = onCancelExportClick,
    )
}

@Preview
@Composable
private fun PreviewExportQrCodes() {
    PreviewTheme {
        Content(
            uiState = ExportQrCodesUiState(
                riskAccepted = false,
                hasLock = true,
                hasServices = true,
            ),
        )
    }
}

@Preview
@Composable
private fun PreviewExportQrCodesAccepted() {
    PreviewTheme {
        Content(
            uiState = ExportQrCodesUiState(
                riskAccepted = true,
                hasLock = true,
                hasServices = true,
            ),
        )
    }
}