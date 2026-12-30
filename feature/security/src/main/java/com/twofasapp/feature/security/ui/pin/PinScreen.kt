// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.pin

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.twofasapp.core.design.MdtTheme
import com.twofasapp.core.design.foundation.preview.PreviewTheme
import com.twofasapp.core.design.foundation.progress.CircularProgressIndicator
import com.twofasapp.feature.security.biometric.BiometricKeyProvider
import com.twofasapp.feature.security.ui.biometric.BiometricDialog
import com.twofasapp.feature.security.ui.biometric.BiometricDialogMode
import com.twofasapp.locale.R

internal sealed interface PinScreenState {
    object Loading : PinScreenState
    object Default : PinScreenState
    object Verifying : PinScreenState
}

@Composable
internal fun PinScreen(
    message: String = "",
    errorMessage: String = "",
    digits: Int = 4,
    showLogo: Boolean = false,
    showBiometrics: Boolean = false,
    isEnabled: Boolean = true,
    state: PinScreenState = PinScreenState.Loading,
    currentPinState: CurrentPinState = rememberCurrentPinState(),
    modifier: Modifier = Modifier,
    onPinEntered: (String) -> Unit = {},
    onBiometricsVerified: () -> Unit = {},
    onBiometricsInvalidated: () -> Unit = {},
    biometricKeyProvider: BiometricKeyProvider? = null,
) {
    var showBiometricDialog by remember { mutableStateOf(true) }

    if (state == PinScreenState.Loading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MdtTheme.color.background)
                .safeContentPadding(),
        ) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }

    AnimatedVisibility(
        visible = state != PinScreenState.Loading,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MdtTheme.color.background)
                .safeContentPadding(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showLogo) {
                Image(
                    painter = painterResource(id = com.twofasapp.core.design.R.drawable.logo_auth),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(16.dp)
                        .size(48.dp),
                )
            }

            Text(
                text = errorMessage.ifBlank { message },
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MdtTheme.typo.material.bodyLarge,
                color = if (errorMessage.isNotBlank()) MdtTheme.color.primary else MdtTheme.color.onSurface,
            )

            PinInput(
                modifier = Modifier.padding(vertical = 32.dp),
                digits = digits,
                enteredDigits = currentPinState.pin.value.length,
                loading = state == PinScreenState.Verifying,
            )

            PinKeyboard(
                showBiometrics = showBiometrics,
                enabled = state != PinScreenState.Verifying && isEnabled,
                onBiometricsClick = { showBiometricDialog = true },
                onBackspaceClick = {
                    if (currentPinState.pin.value.isNotEmpty()) {
                        currentPinState.pin.value = currentPinState.pin.value.dropLast(1)
                    }
                },
                onKeyClick = {
                    if (currentPinState.pin.value.length < digits) {
                        val isFullyEntered = currentPinState.pin.value.length == digits - 1
                        currentPinState.pin.value += it

                        if (isFullyEntered) {
                            onPinEntered.invoke(currentPinState.pin.value)
                        }
                    }
                },
            )
        }
    }

    if (showBiometricDialog && showBiometrics && isEnabled && state == PinScreenState.Default && biometricKeyProvider != null) {
        BiometricDialog(
            title = stringResource(id = R.string.biometric_dialog_auth_title),
            subtitle = stringResource(id = R.string.biometric_dialog_auth_subtitle),
            negative = stringResource(id = R.string.biometric_dialog_auth_cancel),
            onSuccess = {
                onBiometricsVerified.invoke()
                showBiometricDialog = false
            },
            onDismiss = {
                showBiometricDialog = false
            },
            onBiometricInvalidated = { onBiometricsInvalidated() },
            mode = BiometricDialogMode.Auth,
            biometricKeyProvider = biometricKeyProvider,
        )
    }
}

@Stable
internal class CurrentPinState(
    val pin: MutableState<String>,
) {
    fun reset() {
        pin.value = ""
    }
}

@Composable
internal fun rememberCurrentPinState(
    currentPin: MutableState<String> = remember { mutableStateOf("") },
): CurrentPinState = remember {
    CurrentPinState(currentPin)
}

@Composable
@PreviewLightDark
fun PreviewPinScreen() {
    PreviewTheme {
        PinScreen(
            message = "Please enter your PIN",
            state = PinScreenState.Default,
        )
    }
}