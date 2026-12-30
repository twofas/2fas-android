// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.security

import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.data.session.domain.PinDigits
import com.twofasapp.data.session.domain.PinTimeout
import com.twofasapp.data.session.domain.PinTrials
import com.twofasapp.feature.security.biometric.BiometricAvailability

internal data class SecurityUiState(
    val lockMethod: LockMethod = LockMethod.NoLock,
    val pinTrials: PinTrials = PinTrials.Trials3,
    val pinTimeout: PinTimeout = PinTimeout.Timeout5,
    val pinDigits: PinDigits = PinDigits.Code4,
    val allowScreenshots: Boolean = false,
    val biometricAvailability: BiometricAvailability = BiometricAvailability.Unavailable,
    val events: List<SecurityUiEvent> = emptyList(),
)

internal sealed interface SecurityUiEvent {
    data object ShowBiometricInvalidatedDialog : SecurityUiEvent
}