// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.export

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twofasapp.android.ktx.shareFile
import com.twofasapp.android.navigation.Navigator
import com.twofasapp.core.design.MdtIcons
import com.twofasapp.core.design.MdtTheme
import com.twofasapp.core.design.feature.settings.OptionSwitch
import com.twofasapp.core.design.foundation.button.Button
import com.twofasapp.core.design.foundation.dialog.LoadingDialog
import com.twofasapp.core.design.foundation.dialog.PasswordDialog
import com.twofasapp.core.design.foundation.preview.PreviewTheme
import com.twofasapp.core.design.foundation.topbar.TopAppBar
import com.twofasapp.core.design.ktx.strings
import com.twofasapp.core.design.ktx.toastShort
import com.twofasapp.locale.MdtLocale
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
internal fun BackupExportScreen(
    viewModel: BackupExportViewModel = koinViewModel(),
    navigator: Navigator = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val strings = LocalContext.strings

    val downloadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        uri?.let { viewModel.downloadBackup(it) }
    }

    uiState.events.firstOrNull()?.let { event ->
        LaunchedEffect(event) {
            viewModel.consumeEvent(event)
            when (event) {
                is BackupExportUiEvent.ShowSharePicker -> context.showSharePicker(
                    appId = event.appId,
                    content = event.content,
                )

                BackupExportUiEvent.LaunchDownloadPicker -> downloadLauncher.launch(generateFilename())
                BackupExportUiEvent.DownloadError -> context.toastShort(strings.backupDownloadError)
                BackupExportUiEvent.DownloadSuccess -> {
                    context.toastShort(strings.backupDownloadSuccess)
                    navigator.back()
                }

                BackupExportUiEvent.ShareError -> context.toastShort(strings.backupShareError)
            }
        }
    }

    ScreenContent(
        uiState = uiState,
        onPasswordCheckedChange = { viewModel.togglePassword() },
        onShareClick = {
            if (uiState.passwordChecked) {
                viewModel.setPendingExportMethod(ExportMethod.Share)
            } else {
                viewModel.shareBackup()
            }
        },
        onDownloadClick = {
            if (uiState.passwordChecked) {
                viewModel.setPendingExportMethod(ExportMethod.Download)
            } else {
                viewModel.startDownload()
            }
        },
        onPasswordDismiss = { viewModel.setPendingExportMethod(null) },
        onPasswordConfirm = { password ->
            viewModel.updatePassword(password)
            when (uiState.pendingExportMethod) {
                ExportMethod.Share -> viewModel.shareBackup(passwordOverride = password)
                ExportMethod.Download -> viewModel.startDownload(passwordOverride = password)
                null -> Unit
            }
        },
    )
}

@Composable
private fun ScreenContent(
    uiState: BackupExportUiState,
    onPasswordCheckedChange: () -> Unit = {},
    onShareClick: () -> Unit = {},
    onDownloadClick: () -> Unit = {},
    onPasswordDismiss: () -> Unit = {},
    onPasswordConfirm: (String) -> Unit = {},
) {
    Scaffold(
        topBar = { TopAppBar(title = MdtLocale.strings.backupExportFile) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                BackupExportHeader()

                Spacer(modifier = Modifier.height(16.dp))

                BackupExportOptions(
                    passwordChecked = uiState.passwordChecked,
                    enabled = !uiState.isExporting,
                    onPasswordCheckedChange = onPasswordCheckedChange,
                )
            }

            BackupExportActions(
                enabled = !uiState.isExporting,
                onShareClick = onShareClick,
                onDownloadClick = onDownloadClick,
            )
        }
    }

    if (uiState.pendingExportMethod != null) {
        PasswordDialog(
            onDismissRequest = onPasswordDismiss,
            title = MdtLocale.strings.backupSetPassword,
            body = MdtLocale.strings.backupSetPasswordDescription,
            trimPassword = false,
            validation = null,
            onPositive = onPasswordConfirm,
        )
    }

    if (uiState.isExporting) {
        LoadingDialog(
            onDismissRequest = {},
            title = MdtLocale.strings.exportPleaseWait,
        )
    }
}

@Composable
private fun BackupExportHeader() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Image(
            painter = painterResource(id = com.twofasapp.core.design.R.drawable.illustration_2fas_export),
            contentDescription = null,
            modifier = Modifier.height(124.dp),
        )

        Text(
            text = MdtLocale.strings.backupExportHeader,
            textAlign = TextAlign.Center,
            color = MdtTheme.color.onSurface,
            style = MdtTheme.typo.xl.normal,
        )

        Text(
            text = MdtLocale.strings.backupExportMsg,
            textAlign = TextAlign.Center,
            color = MdtTheme.color.onSurface,
            style = MdtTheme.typo.sm.normal,
        )
    }
}

@Composable
private fun BackupExportOptions(
    passwordChecked: Boolean,
    enabled: Boolean,
    onPasswordCheckedChange: () -> Unit,
) {
    val strings = MdtLocale.strings

    OptionSwitch(
        title = strings.backupExportPassMsg,
        icon = MdtIcons.Lock,
        checked = passwordChecked,
        enabled = enabled,
        onToggle = { onPasswordCheckedChange() },
    )
}

@Composable
private fun BackupExportActions(
    enabled: Boolean,
    onShareClick: () -> Unit,
    onDownloadClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            text = MdtLocale.strings.backupExportShareCta,
            leadingIcon = MdtIcons.Share,
            enabled = enabled,
            modifier = Modifier.weight(1f),
            onClick = onShareClick,
        )
        Button(
            text = MdtLocale.strings.backupExportCta,
            leadingIcon = MdtIcons.Download,
            enabled = enabled,
            modifier = Modifier.weight(1f),
            onClick = onDownloadClick,
        )
    }
}

private fun Context.showSharePicker(
    appId: String,
    content: String,
) {
    val filename = generateFilename()
    val backupDir = File(cacheDir, "backup")

    backupDir.deleteRecursively()
    backupDir.mkdirs()

    val file = File(backupDir, filename)
    FileOutputStream(file).use { outputStream ->
        outputStream.write(content.toByteArray(Charsets.UTF_8))
    }

    val uri = FileProvider.getUriForFile(this, appId, file)

    shareFile(
        uri = uri,
        mimeType = "*/*",
        chooserTitle = "2FAS Backup File",
        subject = filename,
    )
}

private fun generateFilename() =
    "2fas-backup-${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))}.2fas"

@Preview
@Composable
private fun Preview() {
    PreviewTheme {
        ScreenContent(
            uiState = BackupExportUiState(),
        )
    }
}