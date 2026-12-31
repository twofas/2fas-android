// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.common.time

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

internal class TimeFormatterImpl(
    private val timeProvider: TimeProvider,
) : TimeFormatter {

    override fun format(instant: Instant, format: TimeFormat): String =
        format(instant, format, ZoneId.systemDefault())

    override fun format(instant: Instant, format: TimeFormat, zoneId: ZoneId): String = when (format) {
        TimeFormat.IsoInstant -> DateTimeFormatter.ISO_INSTANT.format(instant)
        TimeFormat.IsoUtcMillis -> instant.atZone(ZoneOffset.UTC).format(ISO_UTC_MILLIS_FORMATTER)
        TimeFormat.FileTimestamp -> instant.atZone(zoneId).format(FILE_TIMESTAMP_FORMATTER)
        TimeFormat.CompactTimestamp -> instant.atZone(zoneId).format(COMPACT_TIMESTAMP_FORMATTER)
        TimeFormat.Date -> instant.atZone(zoneId).format(DATE_FORMATTER)
        TimeFormat.DateTime -> instant.atZone(zoneId).format(DATE_TIME_FORMATTER)
        TimeFormat.DateTimeMillis -> instant.atZone(zoneId).format(DATE_TIME_MILLIS_FORMATTER)
        is TimeFormat.Custom -> instant.atZone(zoneId).format(DateTimeFormatter.ofPattern(format.pattern))
    }

    override fun format(timestampMillis: Long, format: TimeFormat): String =
        format(Instant.ofEpochMilli(timestampMillis), format)

    override fun format(timestampMillis: Long, format: TimeFormat, zoneId: ZoneId): String =
        format(Instant.ofEpochMilli(timestampMillis), format, zoneId)

    override fun formatNow(format: TimeFormat): String =
        format(timeProvider.systemCurrentTime(), format)

    override fun formatNow(format: TimeFormat, zoneId: ZoneId): String =
        format(timeProvider.systemCurrentTime(), format, zoneId)

    private companion object {
        val ISO_UTC_MILLIS_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
        val FILE_TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
        val COMPACT_TIMESTAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
        val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val DATE_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        val DATE_TIME_MILLIS_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
    }
}