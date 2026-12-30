// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.biometric

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.biometric.BiometricPrompt.PromptInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.twofasapp.core.design.ktx.currentActivity
import com.twofasapp.core.design.ktx.toastLong
import com.twofasapp.feature.security.biometric.BiometricCipherResult
import com.twofasapp.feature.security.biometric.BiometricKeyProvider

internal enum class BiometricDialogMode {
    Setup,
    Auth,
}

@Composable
internal fun BiometricDialog(
    title: String,
    subtitle: String,
    negative: String,
    mode: BiometricDialogMode,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit,
    onBiometricInvalidated: () -> Unit = {},
    onBiometricUnavailable: () -> Unit = {},
    biometricKeyProvider: BiometricKeyProvider,
) {
    val context = LocalContext.current
    val activity = LocalContext.currentActivity as? FragmentActivity

    if (activity == null) {
        context.toastLong("Could not find FragmentActivity. Restart the app and try again.")
        onDismiss()
        return
    }

    val executor = ContextCompat.getMainExecutor(activity)

    val promptInfo = PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
        .setNegativeButtonText(negative)
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .build()

    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            super.onAuthenticationSucceeded(result)
            onSuccess()
        }

        override fun onAuthenticationFailed() {
            super.onAuthenticationFailed()
            // Keep the system biometric prompt open so the user can retry.
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            super.onAuthenticationError(errorCode, errString)
            when (errorCode) {
                BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                BiometricPrompt.ERROR_USER_CANCELED,
                BiometricPrompt.ERROR_CANCELED,
                -> {
                    if (mode == BiometricDialogMode.Setup) {
                        biometricKeyProvider.deleteSecretKey()
                    }
                    onDismiss()
                }

                BiometricPrompt.ERROR_NO_BIOMETRICS -> {
                    if (mode == BiometricDialogMode.Auth) {
                        onBiometricInvalidated()
                    } else {
                        biometricKeyProvider.deleteSecretKey()
                        onBiometricUnavailable()
                    }
                    onDismiss()
                }

                else -> {
                    if (mode == BiometricDialogMode.Setup) {
                        biometricKeyProvider.deleteSecretKey()
                    }
                    context.toastLong(errString.toString())
                    onDismiss()
                }
            }
        }
    }

    val biometricPrompt = BiometricPrompt(activity, executor, callback)

    LaunchedEffect(Unit) {
        val result = when (mode) {
            BiometricDialogMode.Setup -> biometricKeyProvider.prepareCipherForSetup()
            BiometricDialogMode.Auth -> biometricKeyProvider.prepareCipherForAuth()
        }

        when (result) {
            is BiometricCipherResult.Ready -> {
                biometricPrompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(result.cipher))
            }

            BiometricCipherResult.Invalidated -> {
                onBiometricInvalidated()
                onDismiss()
            }

            BiometricCipherResult.NotEnrolled -> {
                if (mode == BiometricDialogMode.Auth) {
                    onBiometricInvalidated()
                } else {
                    onBiometricUnavailable()
                }
                onDismiss()
            }

            BiometricCipherResult.Unavailable,
            BiometricCipherResult.Error,
            -> {
                onBiometricUnavailable()
                onDismiss()
            }
        }
    }
}