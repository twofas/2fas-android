// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.common.time

sealed interface TimeFormat {
    data object IsoInstant : TimeFormat
    data object IsoUtcMillis : TimeFormat
    data object FileTimestamp : TimeFormat
    data object CompactTimestamp : TimeFormat
    data object Date : TimeFormat
    data object DateTime : TimeFormat
    data object DateTimeMillis : TimeFormat
    data class Custom(val pattern: String) : TimeFormat
}