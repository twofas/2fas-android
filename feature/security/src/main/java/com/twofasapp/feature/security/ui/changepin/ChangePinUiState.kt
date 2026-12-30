// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.changepin

import com.twofasapp.data.session.domain.InvalidPinStatus
import com.twofasapp.data.session.domain.PinDigits

internal data class ChangePinUiState(
    val digits: PinDigits = PinDigits.Code4,
    val enteredPin: String = "",
    val invalidPinStatus: InvalidPinStatus = InvalidPinStatus.Default,
    val errorMessage: Int? = null,
    val verifying: Boolean = false,
    val invalidPinCount: Int = 0,
    val currentPinVerified: Boolean = false,
)