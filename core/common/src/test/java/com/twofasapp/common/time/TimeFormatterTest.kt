// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.common.time

import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class TimeFormatterTest {

    private val sampleInstant = Instant.parse("2026-12-30T15:34:34.123Z")
    private val sampleMillis = sampleInstant.toEpochMilli()
    private val warsawZone = ZoneId.of("Europe/Warsaw")

    private val fakeTimeProvider = object : TimeProvider {
        override fun systemCurrentTime(): Long = sampleMillis
        override fun systemElapsedTime(): Long = 0L
        override fun realCurrentTime(): Long = sampleMillis
    }

    private val formatter: TimeFormatter = TimeFormatterImpl(
        timeProvider = fakeTimeProvider,
    )

    @Test
    fun `formats iso instant and iso utc millis always in utc`() {
        formatter.format(sampleInstant, TimeFormat.IsoInstant) shouldBe "2026-12-30T15:34:34.123Z"
        formatter.format(sampleInstant, TimeFormat.IsoInstant, warsawZone) shouldBe "2026-12-30T15:34:34.123Z"
        formatter.format(sampleInstant, TimeFormat.IsoUtcMillis) shouldBe "2026-12-30T15:34:34.123Z"
        formatter.format(sampleMillis, TimeFormat.IsoUtcMillis, warsawZone) shouldBe "2026-12-30T15:34:34.123Z"
    }

    @Test
    fun `formats preset patterns using explicit zone`() {
        formatter.format(sampleInstant, TimeFormat.FileTimestamp, warsawZone) shouldBe "2026-12-30_16-34-34"
        formatter.format(sampleInstant, TimeFormat.FileTimestamp, ZoneOffset.UTC) shouldBe "2026-12-30_15-34-34"
        formatter.format(sampleInstant, TimeFormat.CompactTimestamp, ZoneOffset.UTC) shouldBe "20261230153434"
        formatter.format(sampleInstant, TimeFormat.Date, warsawZone) shouldBe "2026-12-30"
        formatter.format(sampleInstant, TimeFormat.DateTime, warsawZone) shouldBe "2026-12-30 16:34:34"
        formatter.format(sampleInstant, TimeFormat.DateTimeMillis, warsawZone) shouldBe "2026-12-30 16:34:34.123"
    }

    @Test
    fun `formats custom pattern from timestamp millis`() {
        formatter.format(sampleMillis, TimeFormat.Custom("dd.MM.yyyy HH:mm"), warsawZone) shouldBe "30.12.2026 16:34"
        formatter.format(sampleMillis, TimeFormat.Custom("dd.MM.yyyy HH:mm"), ZoneOffset.UTC) shouldBe "30.12.2026 15:34"
    }

    @Test
    fun `default zone overloads match system default zone`() {
        val systemZone = ZoneId.systemDefault()
        formatter.format(sampleInstant, TimeFormat.FileTimestamp) shouldBe formatter.format(sampleInstant, TimeFormat.FileTimestamp, systemZone)
        formatter.format(sampleMillis, TimeFormat.DateTimeMillis) shouldBe formatter.format(sampleMillis, TimeFormat.DateTimeMillis, systemZone)
        formatter.formatNow(TimeFormat.FileTimestamp) shouldBe formatter.formatNow(TimeFormat.FileTimestamp, systemZone)
    }

    @Test
    fun `formatNow uses time provider with explicit zone`() {
        formatter.formatNow(TimeFormat.FileTimestamp, warsawZone) shouldBe "2026-12-30_16-34-34"
        formatter.formatNow(TimeFormat.CompactTimestamp, ZoneOffset.UTC) shouldBe "20261230153434"
    }
}