// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.security

import androidx.lifecycle.ViewModel
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.common.logger.Flog
import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.SettingsRepository
import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.data.session.domain.PinOptions
import com.twofasapp.data.session.domain.PinTimeout
import com.twofasapp.data.session.domain.PinTrials
import com.twofasapp.data.session.work.DisableScreenshotsWorkDispatcher
import com.twofasapp.feature.security.biometric.BiometricKeyProvider
import com.twofasapp.feature.security.biometric.BiometricKeyState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update

internal class SecurityViewModel(
    private val securityRepository: SecurityRepository,
    private val settingsRepository: SettingsRepository,
    private val disableScreenshotsWorkDispatcher: DisableScreenshotsWorkDispatcher,
    private val biometricKeyProvider: BiometricKeyProvider,
) : ViewModel() {

    val uiState = MutableStateFlow(
        SecurityUiState(
            biometricAvailability = biometricKeyProvider.getAvailability(),
        ),
    )

    init {
        launchScoped {
            combine(
                securityRepository.observeLockMethod(),
                securityRepository.observePinOptions(),
            ) { a, b -> Pair(a, b) }
                .collect { (lockMethod, pinOptions) ->
                    uiState.update { state ->
                        state.copy(
                            lockMethod = lockMethod,
                            pinTrials = pinOptions.trials,
                            pinTimeout = pinOptions.timeout,
                            pinDigits = pinOptions.digits,
                        )
                    }
                }
        }

        launchScoped {
            settingsRepository.observeAppSettings().collect { appSettings ->
                uiState.update { it.copy(allowScreenshots = appSettings.allowScreenshots) }
            }
        }

        refreshBiometricState()
    }

    fun refreshBiometricState() {
        launchScoped {
            val availability = biometricKeyProvider.getAvailability()
            val currentLockMethod = securityRepository.getLockMethod()

            if (currentLockMethod == LockMethod.Biometrics &&
                biometricKeyProvider.validateActiveBiometrics() == BiometricKeyState.Invalidated
            ) {
                Flog.persist(tag = "Security", message = "Biometrics invalidated, falling back to pin")
                biometricKeyProvider.deleteSecretKey()
                securityRepository.editLockMethod(LockMethod.Pin)
                uiState.update { state ->
                    val event = SecurityUiEvent.ShowBiometricInvalidatedDialog
                    state.copy(
                        lockMethod = LockMethod.Pin,
                        biometricAvailability = availability,
                        events = if (event in state.events) state.events else state.events + event,
                    )
                }
            } else {
                uiState.update { it.copy(biometricAvailability = availability) }
            }
        }
    }

    fun updatePinTrails(pinTrials: PinTrials) {
        updatePinOptions { it.copy(trials = pinTrials) }
    }

    fun updatePinTimeout(pinTimeout: PinTimeout) {
        updatePinOptions { it.copy(timeout = pinTimeout) }
    }

    fun updateBiometricLock(isEnabled: Boolean) {
        launchScoped {
            if (!isEnabled) {
                biometricKeyProvider.deleteSecretKey()
            }
            val method = if (isEnabled) LockMethod.Biometrics else LockMethod.Pin
            securityRepository.editLockMethod(method)
        }
    }

    fun toggleScreenshots() {
        val isAllowed = uiState.value.allowScreenshots.not()

        launchScoped {
            settingsRepository.setAllowScreenshots(isAllowed)
        }

        if (isAllowed) {
            disableScreenshotsWorkDispatcher.dispatch()
        }
    }

    fun consumeEvent(event: SecurityUiEvent) {
        uiState.update { it.copy(events = it.events.minus(event)) }
    }

    private fun updatePinOptions(action: (PinOptions) -> PinOptions) {
        launchScoped {
            securityRepository.editPinOptions(
                action.invoke(
                    PinOptions(
                        digits = uiState.value.pinDigits,
                        trials = uiState.value.pinTrials,
                        timeout = uiState.value.pinTimeout,
                    ),
                ),
            )
        }
    }
}