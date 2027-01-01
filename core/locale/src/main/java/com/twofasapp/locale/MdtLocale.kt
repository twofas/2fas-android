// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.locale

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object MdtLocale {
    private val timeUnits = TimeUnit.entries.reversed()

    val strings: Strings
        @Composable
        get() = Strings(LocalContext.current)

    val links: Links = Links()

    @Composable
    fun formatDuration(
        millis: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val (quantity, unit) = resolveDuration(millis = millis, nowMillis = nowMillis)
        return LocalResources.current.getQuantityString(
            unit.pastStringRes,
            quantity,
            quantity,
        )
    }

    internal fun resolveDuration(
        millis: Long,
        nowMillis: Long,
    ): Pair<Int, TimeUnit> {
        val diff = (nowMillis - millis).coerceAtLeast(0L)

        timeUnits.forEachIndexed { index, timeUnit ->
            val diffInUnit = diff / timeUnit.millis
            val diffInUnitModulo = diff % timeUnit.millis
            val timeUnitHalf = timeUnit.millis / 2

            if (diffInUnit >= 1) {
                val rounded = if (diffInUnitModulo >= timeUnitHalf) diffInUnit + 1 else diffInUnit
                if (index > 0 && rounded * timeUnit.millis >= timeUnits[index - 1].millis) {
                    return 1 to timeUnits[index - 1]
                }

                return rounded.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() to timeUnit
            }
        }

        return 1 to TimeUnit.Second
    }

    fun formatDate(instant: Instant): String {
        return LocalDateTime.ofInstant(instant, ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
    }

    fun formatDateTime(instant: Instant): String {
        return LocalDateTime.ofInstant(instant, ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
    }

    internal enum class TimeUnit(val millis: Long, val pastStringRes: Int) {
        Second(1_000L, R.plurals.past_duration_seconds),
        Minute(60 * 1_000L, R.plurals.past_duration_minutes),
        Hour(60 * 60 * 1_000L, R.plurals.past_duration_hours),
        Day(24 * 60 * 60 * 1_000L, R.plurals.past_duration_days),
        Week(7 * 24 * 60 * 60 * 1_000L, R.plurals.past_duration_weeks),
        Month(4 * 7 * 24 * 60 * 60 * 1_000L, R.plurals.past_duration_months),
    }
}