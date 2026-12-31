// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportfile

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
internal fun ExportOtpAuthFileScreen(
    onBackClick: () -> Unit,
    onSecurityClick: () -> Unit,
    onAuthenticateShareClick: () -> Unit,
    onAuthenticateSaveClick: () -> Unit,
    viewModel: ExportOtpAuthFileViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val strings = MdtLocale.strings

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            viewModel.saveFileToUri(uri.toString())
        }
    }

    uiState.events.firstOrNull()?.let { event ->
        LaunchedEffect(event) {
            viewModel.consumeEvent(event)
            when (event) {
                is ExportOtpAuthFileUiEvent.ShowSharePicker -> context.shareFile(
                    uri = event.uri.toUri(),
                    mimeType = "text/plain",
                    chooserTitle = strings.exportTokensTitle,
                    subject = event.filename,
                )

                is ExportOtpAuthFileUiEvent.LaunchSavePicker -> saveLauncher.launch(event.filename)

                ExportOtpAuthFileUiEvent.SaveSuccess -> {
                    context.toastShort(strings.backupDownloadSuccess)
                    onBackClick()
                }

                ExportOtpAuthFileUiEvent.ExportError -> context.toastShort(strings.exportFileCreationError)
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
    uiState: ExportOtpAuthFileUiState,
    onBackClick: () -> Unit = {},
    onSecurityClick: () -> Unit = {},
    onToggleRiskAccepted: () -> Unit = {},
    onAuthenticateShareClick: () -> Unit = {},
    onAuthenticateSaveClick: () -> Unit = {},
    onCancelExportClick: () -> Unit = {},
) {
    val strings = MdtLocale.strings

    ExportTokensContent(
        title = strings.exportFileTitle,
        description = strings.exportFileDescription,
        targetIcon = MdtIcons.Document,
        riskAccepted = uiState.riskAccepted,
        hasLock = uiState.hasLock,
        hasServices = uiState.hasServices,
        isExporting = uiState.isExporting,
        testTagPrefix = "exportFile",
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
private fun PreviewExportOtpAuthFile() {
    PreviewTheme {
        Content(
            uiState = ExportOtpAuthFileUiState(
                riskAccepted = false,
                hasLock = true,
                hasServices = true,
            ),
        )
    }
}

@Preview
@Composable
private fun PreviewExportOtpAuthFileAccepted() {
    PreviewTheme {
        Content(
            uiState = ExportOtpAuthFileUiState(
                riskAccepted = true,
                hasLock = true,
                hasServices = true,
            ),
        )
    }
}