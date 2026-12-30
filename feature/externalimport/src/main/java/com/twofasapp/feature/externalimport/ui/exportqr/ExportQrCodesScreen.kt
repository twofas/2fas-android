// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.exportqr

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twofasapp.core.design.MdtIcons
import com.twofasapp.core.design.MdtTheme
import com.twofasapp.core.design.foundation.button.Button
import com.twofasapp.core.design.foundation.button.ButtonStyle
import com.twofasapp.core.design.foundation.checked.Switch
import com.twofasapp.core.design.foundation.dialog.InfoDialog
import com.twofasapp.core.design.foundation.dialog.LoadingDialog
import com.twofasapp.core.design.foundation.preview.PreviewTheme
import com.twofasapp.core.design.foundation.topbar.TopAppBar
import com.twofasapp.core.design.ktx.toastShort
import com.twofasapp.core.design.theme.RoundedShape12
import com.twofasapp.locale.MdtLocale
import com.twofasapp.locale.R as LocaleR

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
        uri?.let { viewModel.saveZipToUri(it) }
    }

    uiState.events.firstOrNull()?.let { event ->
        viewModel.consumeEvent(event)
        when (event) {
            is ExportQrCodesUiEvent.ShowSharePicker -> {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, event.uri)
                    putExtra(Intent.EXTRA_SUBJECT, event.filename)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, strings.exportTokensTitle))
            }

            is ExportQrCodesUiEvent.LaunchSavePicker -> saveLauncher.launch(event.filename)

            ExportQrCodesUiEvent.SaveSuccess -> {
                context.toastShort(strings.backupDownloadSuccess)
                onBackClick()
            }

            ExportQrCodesUiEvent.ExportError -> context.toastShort(strings.exportFileCreationError)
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
    var showNoLockDialog by remember { mutableStateOf(false) }
    val actionsEnabled = uiState.riskAccepted && uiState.hasServices && uiState.isExporting.not()

    Scaffold(
        topBar = {
            TopAppBar(title = strings.exportTokensTitle)
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MdtTheme.color.background)
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Image(
                        painter = painterResource(id = com.twofasapp.core.design.R.drawable.logo_auth),
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                    )

                    Icon(
                        painter = MdtIcons.ChevronRight,
                        contentDescription = null,
                        tint = MdtTheme.color.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )

                    Icon(
                        painter = MdtIcons.Qr,
                        contentDescription = null,
                        tint = MdtTheme.color.primary,
                        modifier = Modifier.size(44.dp),
                    )
                }

                Text(
                    text = strings.exportQrTitle,
                    style = MdtTheme.typo.xl.semiBold,
                    color = MdtTheme.color.onSurface,
                    textAlign = TextAlign.Center,
                )

                Text(
                    text = strings.exportQrDescription,
                    style = MdtTheme.typo.sm.normal,
                    color = MdtTheme.color.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedShape12)
                        .background(MdtTheme.color.surfaceContainer)
                        .clickable(role = Role.Switch) { onToggleRiskAccepted() }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.exportQrToggle,
                        style = MdtTheme.typo.sm.medium,
                        color = MdtTheme.color.onSurface,
                        modifier = Modifier.weight(1f),
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    Switch(
                        checked = uiState.riskAccepted,
                        onCheckedChange = null,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        text = strings.backupExportShareCta,
                        leadingIcon = MdtIcons.Share,
                        enabled = actionsEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("exportQrShareButton"),
                        onClick = {
                            if (uiState.hasLock) {
                                onAuthenticateShareClick()
                            } else {
                                showNoLockDialog = true
                            }
                        },
                    )

                    Button(
                        text = strings.backupExportCta,
                        leadingIcon = MdtIcons.Download,
                        enabled = actionsEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("exportQrSaveButton"),
                        onClick = {
                            if (uiState.hasLock) {
                                onAuthenticateSaveClick()
                            } else {
                                showNoLockDialog = true
                            }
                        },
                    )
                }

                Button(
                    text = strings.commonCancel,
                    style = ButtonStyle.Text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("exportQrCancelButton"),
                    onClick = onBackClick,
                )
            }
        }

        if (showNoLockDialog) {
            InfoDialog(
                onDismissRequest = { showNoLockDialog = false },
                title = strings.exportQrTitle,
                body = strings.exportPinNeeded,
                positive = stringResource(id = LocaleR.string.commons__set),
                onNegative = {},
                onPositive = onSecurityClick,
            )
        }

        if (uiState.isExporting) {
            LoadingDialog(
                onDismissRequest = {},
                title = strings.exportPleaseWait,
                onCancelClick = onCancelExportClick,
            )
        }
    }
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