// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.biometric

import javax.crypto.Cipher

enum class BiometricAvailability {
    Available,
    NotEnrolled,
    Unavailable,
}

enum class BiometricKeyState {
    Valid,
    Invalidated,
    TemporarilyUnavailable,
}

sealed interface BiometricCipherResult {
    data class Ready(val cipher: Cipher) : BiometricCipherResult
    data object NotEnrolled : BiometricCipherResult
    data object Unavailable : BiometricCipherResult
    data object Invalidated : BiometricCipherResult
    data object Error : BiometricCipherResult
}

interface BiometricKeyProvider {
    companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }

    fun getAvailability(): BiometricAvailability
    fun validateActiveBiometrics(): BiometricKeyState
    fun prepareCipherForSetup(): BiometricCipherResult
    fun prepareCipherForAuth(): BiometricCipherResult
    fun deleteSecretKey()
}