// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.feature.security.biometric.BiometricKeyProvider
import com.twofasapp.feature.security.ui.pin.PinScreen
import com.twofasapp.feature.security.ui.pin.formattedTimeLeft
import com.twofasapp.feature.security.ui.pin.notifyInvalidPin
import com.twofasapp.feature.security.ui.pin.rememberCurrentPinState
import com.twofasapp.locale.R
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@Composable
internal fun LockScreen(
    viewModel: LockViewModel = koinViewModel(),
    biometricKeyProvider: BiometricKeyProvider = koinInject(),
    onSuccess: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentPinState = rememberCurrentPinState()

    uiState.events.firstOrNull()?.let {
        when (it) {
            LockUiEvent.ClearCurrentPin -> currentPinState.reset()
            LockUiEvent.Finish -> onSuccess.invoke()
            LockUiEvent.NotifyInvalidPin -> notifyInvalidPin(LocalHapticFeedback.current)
        }

        viewModel.consumeEvent(it)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshBlockTimeLeft()
    }

    PinScreen(
        message = stringResource(id = R.string.security__enter_pin),
        errorMessage = when {
            uiState.invalidPinStatus.shouldBlock -> stringResource(
                id = R.string.security__too_many_attempts_try_again_after,
                uiState.invalidPinStatus.formattedTimeLeft(),
            )

            else -> uiState.errorMessage?.let { stringResource(id = it) }.orEmpty()
        },
        digits = uiState.digits.value,
        showLogo = true,
        showBiometrics = uiState.lockMethod == LockMethod.Biometrics,
        isEnabled = uiState.invalidPinStatus.shouldBlock.not(),
        state = uiState.pinScreenState,
        currentPinState = currentPinState,
        onPinEntered = { viewModel.pinEntered(it) },
        onBiometricsVerified = { viewModel.biometricsVerified() },
        onBiometricsInvalidated = {
            biometricKeyProvider.deleteSecretKey()
            viewModel.disableBiometric()
        },
        biometricKeyProvider = biometricKeyProvider,
    )
}