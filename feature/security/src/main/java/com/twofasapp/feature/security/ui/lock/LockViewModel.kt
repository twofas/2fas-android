// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.lock

import androidx.lifecycle.ViewModel
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.common.logger.Flog
import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.domain.InvalidPinStatus
import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.feature.security.biometric.BiometricKeyProvider
import com.twofasapp.feature.security.ui.pin.PinScreenState
import com.twofasapp.locale.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlin.time.Duration.Companion.milliseconds

internal class LockViewModel(
    private val securityRepository: SecurityRepository,
    private val biometricKeyProvider: BiometricKeyProvider,
) : ViewModel() {

    val uiState = MutableStateFlow(LockUiState())

    init {
        launchScoped {
            combine(
                securityRepository.observeLockMethod(),
                securityRepository.observePinOptions(),
                securityRepository.observeInvalidPinStatus(),
            ) { a, b, c -> Triple(a, b, c) }
                .collect { (lockMethod, pinOptions, invalidPinStatus) ->
                    uiState.update { state ->
                        val lockoutEnded = state.invalidPinStatus.shouldBlock && !invalidPinStatus.shouldBlock
                        state.copy(
                            lockMethod = lockMethod,
                            invalidPinStatus = invalidPinStatus,
                            digits = pinOptions.digits,
                            pinScreenState = if (state.pinScreenState == PinScreenState.Loading) {
                                PinScreenState.Default
                            } else {
                                state.pinScreenState
                            },
                            errorMessage = if (lockoutEnded || invalidPinStatus.shouldBlock) {
                                null
                            } else {
                                state.errorMessage
                            },
                        )
                    }
                }
        }
    }

    fun pinEntered(pin: String) {
        if (uiState.value.invalidPinStatus.shouldBlock || uiState.value.pinScreenState == PinScreenState.Verifying) return

        launchScoped {
            uiState.update { it.copy(pinScreenState = PinScreenState.Verifying) }

            if (pin == securityRepository.getPin()) {
                Flog.persist(tag = "Lock", message = "Unlock with pin: success")
                securityRepository.editInvalidPinStatus(InvalidPinStatus.Default)
                publishEvent(LockUiEvent.Finish)
            } else {
                delay(150.milliseconds)

                val updatedStatus = securityRepository.recordInvalidPinAttempt()
                Flog.persist(tag = "Lock", message = "Unlock with pin: invalid (attempts=${updatedStatus.attempts})")

                uiState.update {
                    it.copy(
                        pinScreenState = PinScreenState.Default,
                        invalidPinStatus = updatedStatus,
                        errorMessage = if (updatedStatus.shouldBlock) null else R.string.security__pin_error_incorrect,
                    )
                }
                publishEvent(LockUiEvent.NotifyInvalidPin)
                publishEvent(LockUiEvent.ClearCurrentPin)
            }
        }
    }

    fun biometricsVerified() {
        launchScoped {
            Flog.persist(tag = "Lock", message = "Unlock with biometrics: success")
            securityRepository.editInvalidPinStatus(InvalidPinStatus.Default)
            publishEvent(LockUiEvent.Finish)
        }
    }

    fun refreshBlockTimeLeft() {
        launchScoped {
            val refreshedStatus = securityRepository.observeInvalidPinStatus().first()
            uiState.update { state ->
                val lockoutEnded = state.invalidPinStatus.shouldBlock && !refreshedStatus.shouldBlock
                state.copy(
                    invalidPinStatus = refreshedStatus,
                    errorMessage = if (lockoutEnded || refreshedStatus.shouldBlock) {
                        null
                    } else {
                        state.errorMessage
                    },
                )
            }
        }
    }

    fun disableBiometric() {
        launchScoped {
            Flog.persist(tag = "Lock", message = "Biometrics invalidated, falling back to pin")
            biometricKeyProvider.deleteSecretKey()
            securityRepository.editLockMethod(LockMethod.Pin)
            uiState.update { it.copy(errorMessage = R.string.fingerprint__biometric_invalidated) }
        }
    }

    fun consumeEvent(event: LockUiEvent) {
        uiState.update { it.copy(events = it.events.minus(event)) }
    }

    private fun publishEvent(event: LockUiEvent) {
        uiState.update { it.copy(events = it.events.plus(event)) }
    }
}