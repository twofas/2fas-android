// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.pin

import com.twofasapp.data.session.domain.InvalidPinStatus
import java.util.Locale
import kotlin.math.ceil

internal fun InvalidPinStatus.formattedTimeLeft(): String {
    val totalSeconds = ceil(timeLeftMs.coerceAtLeast(0L) / 1000.0).toLong()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}