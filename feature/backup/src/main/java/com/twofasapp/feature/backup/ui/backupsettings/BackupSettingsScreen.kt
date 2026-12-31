// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.backupsettings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.twofasapp.android.navigation.Navigator
import com.twofasapp.core.design.MdtIcons
import com.twofasapp.core.design.feature.settings.OptionEntry
import com.twofasapp.core.design.feature.settings.OptionHeader
import com.twofasapp.core.design.foundation.dialog.ConfirmDialog
import com.twofasapp.core.design.foundation.dialog.InfoDialog
import com.twofasapp.core.design.foundation.dialog.PasswordDialog
import com.twofasapp.core.design.foundation.preview.PreviewTheme
import com.twofasapp.core.design.foundation.topbar.TopAppBar
import com.twofasapp.core.design.ktx.ConnectionState
import com.twofasapp.core.design.ktx.currentConnectivityState
import com.twofasapp.data.services.domain.CloudSyncError
import com.twofasapp.data.services.domain.CloudSyncStatus
import com.twofasapp.data.services.domain.CloudSyncTrigger
import com.twofasapp.locale.MdtLocale
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

private const val SyncTimestampRefreshIntervalMillis = 15_000L

@Composable
internal fun BackupSettingsScreen(
    viewModel: BackupSettingsViewModel = koinViewModel(),
    navigator: Navigator = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BackupSettingsScreenContent(
        uiState = uiState,
        onSyncNow = { viewModel.syncNow() },
        onReauthorize = { viewModel.reauthorize() },
        onSignInResult = { viewModel.handleSignInResult(it) },
        onSetPassword = { viewModel.setPassword(it) },
        onRemovePassword = { viewModel.removePassword(it) },
        onDeleteBackup = { viewModel.deleteBackup(it) },
        onFinish = { navigator.back() },
        onEventConsumed = { viewModel.consumeEvent(it) },
    )
}

@Composable
private fun BackupSettingsScreenContent(
    uiState: BackupSettingsUiState,
    onSyncNow: () -> Unit = {},
    onReauthorize: () -> Unit = {},
    onSignInResult: (ActivityResult) -> Unit = {},
    onSetPassword: (String) -> Unit = {},
    onRemovePassword: (String) -> Unit = {},
    onDeleteBackup: (String?) -> Unit = {},
    onFinish: () -> Unit = {},
    onEventConsumed: (BackupSettingsUiEvent) -> Unit = {},
) {
    val context = LocalContext.current
    val strings = MdtLocale.strings
    var showConfirmDeleteDialog by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<InfoDialogState?>(null) }
    var showSetPasswordDialog by remember { mutableStateOf(false) }
    var showRemovePasswordDialog by remember { mutableStateOf(false) }
    var showWipePasswordDialog by remember { mutableStateOf(false) }
    var showPasswordError by remember { mutableStateOf(false) }

    val signInLauncher = rememberLauncherForActivityResult(StartActivityForResult()) { onSignInResult(it) }

    uiState.events.firstOrNull()?.let { event ->
        LaunchedEffect(event) {
            onEventConsumed(event)

            when (event) {
                BackupSettingsUiEvent.Finish -> onFinish()
                BackupSettingsUiEvent.ShowWipePasswordDialogError -> {
                    showWipePasswordDialog = true
                    showPasswordError = true
                }

                BackupSettingsUiEvent.ShowRemovePasswordDialogError -> {
                    showRemovePasswordDialog = true
                    showPasswordError = true
                }

                is BackupSettingsUiEvent.SignInToGoogle -> signInLauncher.launch(event.signInIntent)
                BackupSettingsUiEvent.SignInPermissionError -> {
                    infoDialog = InfoDialogState(
                        title = strings.backupSignInPermissionErrorTitle,
                        body = strings.backupSignInPermissionErrorMsg,
                    )
                }

                BackupSettingsUiEvent.SignInNetworkError -> {
                    infoDialog = InfoDialogState(
                        title = strings.backupSignInInternetErrorTitle,
                        body = strings.backupSignInInternetErrorMsg,
                    )
                }

                is BackupSettingsUiEvent.SignInUnknownError -> {
                    infoDialog = InfoDialogState(
                        title = strings.commonError,
                        body = event.msg.orEmpty(),
                    )
                }
            }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = strings.backupSettingsTitle) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
        ) {
            if (uiState.syncActive) {
                val isAuthError = (uiState.syncStatus as? CloudSyncStatus.Error)?.error?.isAuthError == true

                item {
                    OptionEntry(
                        title = if (isAuthError) strings.backupErrorReauthCta else strings.backupSettingsSyncNowTitle,
                        subtitle = if (isAuthError) strings.backupSettingsReauthMsg else strings.backupSettingsSyncNowMsg,
                        icon = MdtIcons.Refresh,
                        modifier = Modifier.testTag("backup_settings_sync_now"),
                        enabled = uiState.syncStatus != CloudSyncStatus.Syncing,
                        onClick = {
                            when (context.currentConnectivityState) {
                                ConnectionState.Available -> if (isAuthError) onReauthorize() else onSyncNow()
                                ConnectionState.Unavailable -> {
                                    infoDialog = InfoDialogState(
                                        title = strings.backupSyncInternetErrorTitle,
                                        body = strings.backupSyncInternetErrorMsg,
                                    )
                                }
                            }
                        },
                    )
                }
            }

            if (uiState.encrypted || uiState.pass.isNullOrBlank().not()) {
                item {
                    OptionEntry(
                        title = strings.backupSettingsRemovePasswordTitle,
                        subtitle = strings.backupSettingsRemovePasswordMsg,
                        icon = MdtIcons.LockOpen,
                        enabled = uiState.syncStatus != CloudSyncStatus.Syncing,
                        onClick = { showRemovePasswordDialog = true },
                    )
                }
            } else {
                item {
                    OptionEntry(
                        title = strings.backupSettingsSetPasswordTitle,
                        subtitle = strings.backupSettingsSetPasswordMsg,
                        icon = MdtIcons.Lock,
                        enabled = uiState.syncStatus != CloudSyncStatus.Syncing,
                        onClick = { showSetPasswordDialog = true },
                    )
                }
            }

            if (uiState.syncActive) {
                item {
                    OptionEntry(
                        title = strings.backupSettingsDeleteBackupTitle,
                        subtitle = strings.backupSettingsDeleteBackupMsg,
                        icon = MdtIcons.Delete,
                        enabled = uiState.syncStatus != CloudSyncStatus.Syncing,
                        onClick = { showConfirmDeleteDialog = true },
                    )
                }

                item {
                    OptionHeader(text = strings.commonInfo)
                }

                item {
                    OptionEntry(
                        title = strings.backupSettingsAccountTitle,
                        subtitle = uiState.account,
                    )
                }

                item {
                    LastSyncOptionEntry(
                        title = strings.backupSettingsSyncTitle,
                        syncStatus = uiState.syncStatus,
                        lastSyncMillis = uiState.lastSyncMillis,
                    )
                }
            }
        }

        BackupSettingsDialogs(
            encrypted = uiState.encrypted,
            showConfirmDeleteDialog = showConfirmDeleteDialog,
            infoDialog = infoDialog,
            showSetPasswordDialog = showSetPasswordDialog,
            showRemovePasswordDialog = showRemovePasswordDialog,
            showWipePasswordDialog = showWipePasswordDialog,
            showPasswordError = showPasswordError,
            onDismissConfirmDelete = { showConfirmDeleteDialog = false },
            onConfirmDelete = {
                when (context.currentConnectivityState) {
                    ConnectionState.Available -> {
                        if (uiState.encrypted) {
                            showWipePasswordDialog = true
                        } else {
                            onDeleteBackup(null)
                        }
                    }

                    ConnectionState.Unavailable -> {
                        infoDialog = InfoDialogState(
                            title = strings.backupDeleteInternetErrorTitle,
                            body = strings.backupDeleteInternetErrorMsg,
                        )
                    }
                }
            },
            onDismissInfoDialog = { infoDialog = null },
            onDismissSetPassword = {
                showSetPasswordDialog = false
                showPasswordError = false
            },
            onSetPassword = onSetPassword,
            onDismissRemovePassword = {
                showRemovePasswordDialog = false
                showPasswordError = false
            },
            onRemovePassword = onRemovePassword,
            onDismissWipePassword = {
                showWipePasswordDialog = false
                showPasswordError = false
            },
            onDeleteBackup = onDeleteBackup,
        )
    }
}

private data class InfoDialogState(
    val title: String,
    val body: String,
)

@Composable
private fun LastSyncOptionEntry(
    title: String,
    syncStatus: CloudSyncStatus,
    lastSyncMillis: Long,
) {
    val nowMillis = rememberCurrentTimeMillis(intervalMillis = SyncTimestampRefreshIntervalMillis)

    OptionEntry(
        title = title,
        subtitle = lastSyncSubtitle(
            syncStatus = syncStatus,
            lastSyncMillis = lastSyncMillis,
            nowMillis = nowMillis,
        ),
    )
}

@Composable
private fun rememberCurrentTimeMillis(intervalMillis: Long): Long {
    val lifecycleOwner = LocalLifecycleOwner.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(lifecycleOwner, intervalMillis) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(intervalMillis)
            }
        }
    }

    return nowMillis
}

@Composable
private fun lastSyncSubtitle(
    syncStatus: CloudSyncStatus,
    lastSyncMillis: Long,
    nowMillis: Long,
): String {
    val strings = MdtLocale.strings
    val formattedLastSync = if (lastSyncMillis == 0L) {
        strings.backupSyncStatusWaiting
    } else {
        MdtLocale.formatDuration(millis = lastSyncMillis, nowMillis = nowMillis)
    }

    return when (syncStatus) {
        is CloudSyncStatus.Syncing -> strings.backupSyncStatusSyncing
        is CloudSyncStatus.Default,
        is CloudSyncStatus.Synced,
        -> formattedLastSync

        is CloudSyncStatus.Error -> {
            when {
                syncStatus.error.isAuthError -> strings.backupSyncStatusAuthRequired
                syncStatus.trigger == CloudSyncTrigger.SetPassword ||
                    syncStatus.trigger == CloudSyncTrigger.RemovePassword -> formattedLastSync

                else -> strings.backupSyncStatusError
            }
        }
    }
}

@Composable
private fun BackupSettingsDialogs(
    encrypted: Boolean,
    showConfirmDeleteDialog: Boolean,
    infoDialog: InfoDialogState?,
    showSetPasswordDialog: Boolean,
    showRemovePasswordDialog: Boolean,
    showWipePasswordDialog: Boolean,
    showPasswordError: Boolean,
    onDismissConfirmDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissInfoDialog: () -> Unit,
    onDismissSetPassword: () -> Unit,
    onSetPassword: (String) -> Unit,
    onDismissRemovePassword: () -> Unit,
    onRemovePassword: (String) -> Unit,
    onDismissWipePassword: () -> Unit,
    onDeleteBackup: (String?) -> Unit,
) {
    val strings = MdtLocale.strings

    if (showConfirmDeleteDialog) {
        ConfirmDialog(
            onDismissRequest = onDismissConfirmDelete,
            title = strings.backupDeleteConfirmTitle,
            body = strings.backupDeleteConfirmMsg,
            icon = MdtIcons.Warning,
            positive = strings.commonDelete,
            negative = strings.commonCancel,
            onPositive = onConfirmDelete,
        )
    }

    if (infoDialog != null) {
        InfoDialog(
            onDismissRequest = onDismissInfoDialog,
            title = infoDialog.title,
            body = infoDialog.body,
        )
    }

    if (showWipePasswordDialog && encrypted) {
        PasswordDialog(
            onDismissRequest = onDismissWipePassword,
            confirmRequired = false,
            title = strings.backupDeleteEnterPasswordTitle,
            body = strings.backupDeleteEnterPasswordMsg,
            positive = strings.commonContinue,
            error = if (showPasswordError) strings.backupIncorrectPassword else null,
            onPositive = { onDeleteBackup(it) },
        )
    }

    if (showSetPasswordDialog) {
        PasswordDialog(
            onDismissRequest = onDismissSetPassword,
            title = strings.backupSetCloudPasswordTitle,
            body = strings.backupSetCloudPasswordMsg,
            positive = strings.commonContinue,
            onPositive = { onSetPassword(it) },
        )
    }

    if (showRemovePasswordDialog) {
        PasswordDialog(
            onDismissRequest = onDismissRemovePassword,
            confirmRequired = false,
            title = strings.backupRemoveCloudPasswordTitle,
            body = strings.backupRemoveCloudPasswordMsg,
            positive = strings.commonContinue,
            error = if (showPasswordError) strings.backupIncorrectPassword else null,
            onPositive = { onRemovePassword(it) },
        )
    }
}

@Preview
@Composable
private fun Preview() {
    PreviewTheme {
        BackupSettingsScreenContent(
            uiState = BackupSettingsUiState(
                account = "mail@test.com",
                syncActive = true,
                syncStatus = CloudSyncStatus.Synced(CloudSyncTrigger.Manual),
                lastSyncMillis = System.currentTimeMillis() - 5 * 60 * 1_000L,
            ),
        )
    }
}

@Preview
@Composable
private fun PreviewSyncing() {
    PreviewTheme {
        BackupSettingsScreenContent(
            uiState = BackupSettingsUiState(
                account = "mail@test.com",
                syncActive = true,
                syncStatus = CloudSyncStatus.Syncing,
            ),
        )
    }
}

@Preview
@Composable
private fun PreviewInactive() {
    PreviewTheme {
        BackupSettingsScreenContent(
            uiState = BackupSettingsUiState(
                syncActive = false,
            ),
        )
    }
}

@Preview
@Composable
private fun PreviewError() {
    PreviewTheme {
        BackupSettingsScreenContent(
            uiState = BackupSettingsUiState(
                account = "mail@test.com",
                syncActive = true,
                syncStatus = CloudSyncStatus.Error(
                    trigger = CloudSyncTrigger.AppBackground,
                    error = CloudSyncError.Unknown,
                ),
            ),
        )
    }
}