// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.changepin

import androidx.lifecycle.ViewModel
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.common.logger.Flog
import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.domain.InvalidPinStatus
import com.twofasapp.locale.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlin.time.Duration.Companion.milliseconds

internal class ChangePinViewModel(
    private val securityRepository: SecurityRepository,
) : ViewModel() {

    val uiState = MutableStateFlow(ChangePinUiState())

    init {
        launchScoped {
            combine(
                securityRepository.observePinOptions(),
                securityRepository.observeInvalidPinStatus(),
            ) { options, invalidPinStatus ->
                options to invalidPinStatus
            }.collect { (options, invalidPinStatus) ->
                uiState.update { state ->
                    val lockoutEnded = state.invalidPinStatus.shouldBlock && !invalidPinStatus.shouldBlock
                    state.copy(
                        digits = options.digits,
                        invalidPinStatus = invalidPinStatus,
                        enteredPin = if (invalidPinStatus.shouldBlock) "" else state.enteredPin,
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

    fun onKeyClick(digit: Int) {
        val state = uiState.value
        if (state.verifying || state.invalidPinStatus.shouldBlock || state.enteredPin.length >= state.digits.value) return

        val pin = state.enteredPin + digit
        uiState.update { it.copy(enteredPin = pin, errorMessage = null) }

        if (pin.length == state.digits.value) {
            verify(pin)
        }
    }

    fun onBackspaceClick() {
        val state = uiState.value
        if (state.verifying || state.invalidPinStatus.shouldBlock) return

        uiState.update { it.copy(enteredPin = it.enteredPin.dropLast(1)) }
    }

    fun refreshBlockTimeLeft() {
        launchScoped {
            val refreshedStatus = securityRepository.observeInvalidPinStatus().first()
            uiState.update { state ->
                val lockoutEnded = state.invalidPinStatus.shouldBlock && !refreshedStatus.shouldBlock
                state.copy(
                    invalidPinStatus = refreshedStatus,
                    enteredPin = if (refreshedStatus.shouldBlock) "" else state.enteredPin,
                    errorMessage = if (lockoutEnded || refreshedStatus.shouldBlock) {
                        null
                    } else {
                        state.errorMessage
                    },
                )
            }
        }
    }

    private fun verify(pin: String) {
        launchScoped {
            uiState.update { it.copy(verifying = true) }

            if (pin == securityRepository.getPin()) {
                Flog.persist(tag = "Security", message = "Change PIN current pin: success")
                securityRepository.editInvalidPinStatus(InvalidPinStatus.Default)
                uiState.update { it.copy(currentPinVerified = true) }
            } else {
                delay(200.milliseconds)
                val updatedStatus = securityRepository.recordInvalidPinAttempt()
                Flog.persist(tag = "Security", message = "Change PIN current pin: invalid (attempts=${updatedStatus.attempts})")
                uiState.update {
                    it.copy(
                        verifying = false,
                        enteredPin = "",
                        invalidPinStatus = updatedStatus,
                        errorMessage = if (updatedStatus.shouldBlock) null else R.string.security__pin_error_incorrect,
                        invalidPinCount = it.invalidPinCount + 1,
                    )
                }
            }
        }
    }
}