// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.common.time

import java.time.Instant
import java.time.ZoneId

interface TimeFormatter {
    fun format(instant: Instant, format: TimeFormat): String
    fun format(instant: Instant, format: TimeFormat, zoneId: ZoneId): String
    fun format(timestampMillis: Long, format: TimeFormat): String
    fun format(timestampMillis: Long, format: TimeFormat, zoneId: ZoneId): String
    fun formatNow(format: TimeFormat): String
    fun formatNow(format: TimeFormat, zoneId: ZoneId): String
}