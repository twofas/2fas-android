// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.backupsettings

import androidx.activity.result.ActivityResult
import androidx.lifecycle.ViewModel
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.data.cloud.googleauth.GoogleAuth
import com.twofasapp.data.cloud.googleauth.SignInResult
import com.twofasapp.data.services.BackupRepository
import com.twofasapp.data.services.domain.CloudSyncStatus
import com.twofasapp.data.services.domain.CloudSyncTrigger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

internal class BackupSettingsViewModel(
    private val backupRepository: BackupRepository,
    private val googleAuth: GoogleAuth,
) : ViewModel() {

    val uiState: MutableStateFlow<BackupSettingsUiState> = MutableStateFlow(BackupSettingsUiState())
    private var manualSyncInProgress = false

    init {
        launchScoped {
            backupRepository.observeCloudBackupStatus().collect { cloudBackupStatus ->
                uiState.update {
                    it.copy(
                        syncActive = cloudBackupStatus.active,
                        account = cloudBackupStatus.account.orEmpty(),
                        encrypted = cloudBackupStatus.encrypted,
                        lastSyncMillis = cloudBackupStatus.lastSyncMillis,
                    )
                }
            }
        }

        launchScoped {
            backupRepository.observeCloudSyncStatus().collect { syncStatus ->
                if (syncStatus is CloudSyncStatus.Synced && syncStatus.trigger == CloudSyncTrigger.Manual && manualSyncInProgress) {
                    manualSyncInProgress = false
                    publishEvent(BackupSettingsUiEvent.ShowSyncSuccess)
                } else if (syncStatus is CloudSyncStatus.Error) {
                    manualSyncInProgress = false
                }

                uiState.update {
                    it.copy(syncStatus = syncStatus)
                }
            }
        }

        launchScoped {
            backupRepository.observePasswordForCloudSync().collect { pass ->
                uiState.update { it.copy(pass = pass) }
            }
        }
    }

    fun syncNow() {
        if (uiState.value.syncActive && uiState.value.syncStatus != CloudSyncStatus.Syncing) {
            manualSyncInProgress = true
            backupRepository.dispatchCloudSync(CloudSyncTrigger.Manual)
        }
    }

    fun enterDecryptPassword(password: String) {
        launchScoped {
            val isCorrect = backupRepository.checkCloudBackupPassword(password)

            if (isCorrect) {
                manualSyncInProgress = true
                backupRepository.dispatchCloudSync(trigger = CloudSyncTrigger.Manual, password = password)
            } else {
                publishEvent(BackupSettingsUiEvent.ShowDecryptPasswordDialogError)
            }
        }
    }

    fun reauthorize() {
        launchScoped {
            publishEvent(BackupSettingsUiEvent.SignInToGoogle(googleAuth.createSignInIntent()))
        }
    }

    fun handleSignInResult(result: ActivityResult) {
        launchScoped {
            when (val signInResult = googleAuth.handleSignInResult(result)) {
                is SignInResult.Success -> {
                    if (uiState.value.syncActive && uiState.value.account == signInResult.email) {
                        manualSyncInProgress = true
                        backupRepository.dispatchCloudSync(trigger = CloudSyncTrigger.Manual)
                    } else {
                        backupRepository.setCloudSyncActive(signInResult.email)
                        backupRepository.dispatchCloudSync(
                            trigger = CloudSyncTrigger.FirstConnect,
                            password = backupRepository.observePasswordForCloudSync().first(),
                        )
                        backupRepository.setPasswordForCloudSync(null)
                    }
                }

                is SignInResult.Canceled -> {
                    when (signInResult.reason) {
                        SignInResult.CancelReason.PermissionNotGranted -> publishEvent(BackupSettingsUiEvent.SignInPermissionError)
                        SignInResult.CancelReason.NetworkError -> publishEvent(BackupSettingsUiEvent.SignInNetworkError)
                        SignInResult.CancelReason.Canceled -> Unit
                    }
                }

                is SignInResult.Failure -> publishEvent(BackupSettingsUiEvent.SignInUnknownError(signInResult.reason.message))
            }
        }
    }

    fun setPassword(password: String) {
        if (uiState.value.syncActive) {
            backupRepository.dispatchCloudSync(CloudSyncTrigger.SetPassword, password)
        } else {
            backupRepository.setPasswordForCloudSync(password)
        }
    }

    fun removePassword(password: String) {
        launchScoped {
            if (uiState.value.syncActive.not()) {
                if (password == uiState.value.pass) {
                    backupRepository.setPasswordForCloudSync(null)
                } else {
                    publishEvent(BackupSettingsUiEvent.ShowRemovePasswordDialogError)
                }
                return@launchScoped
            }

            val isCorrect = backupRepository.checkCloudBackupPassword(password)

            if (isCorrect) {
                backupRepository.dispatchCloudSync(CloudSyncTrigger.RemovePassword, password)
            } else {
                publishEvent(BackupSettingsUiEvent.ShowRemovePasswordDialogError)
            }
        }
    }

    fun deleteBackup(password: String?) {
        launchScoped {
            if (uiState.value.encrypted) {
                val isCorrect = backupRepository.checkCloudBackupPassword(password)

                if (isCorrect) {
                    backupRepository.dispatchWipeData()
                    publishEvent(BackupSettingsUiEvent.Finish)
                } else {
                    publishEvent(BackupSettingsUiEvent.ShowWipePasswordDialogError)
                }
            } else {
                backupRepository.dispatchWipeData()
                publishEvent(BackupSettingsUiEvent.Finish)
            }
        }
    }

    fun consumeEvent(event: BackupSettingsUiEvent) {
        uiState.update { it.copy(events = it.events.minus(event)) }
    }

    private fun publishEvent(event: BackupSettingsUiEvent) {
        uiState.update { it.copy(events = it.events.plus(event)) }
    }
}