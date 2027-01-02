// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.locale

import io.kotest.matchers.shouldBe
import org.junit.Test

class MdtLocaleTest {

    private val now = 1_700_000_000_000L

    @Test
    fun `returns 1 second for zero diff`() {
        MdtLocale.resolveDuration(millis = now, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Second)
    }

    @Test
    fun `returns 1 second for sub-second diff`() {
        MdtLocale.resolveDuration(millis = now - 500L, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Second)
    }

    @Test
    fun `clamps negative diff from clock skew to 1 second`() {
        MdtLocale.resolveDuration(millis = now + 10_000L, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Second)
    }

    @Test
    fun `returns exact seconds below minute threshold`() {
        MdtLocale.resolveDuration(millis = now - 1_000L, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Second)
        MdtLocale.resolveDuration(millis = now - 30_000L, nowMillis = now) shouldBe (30 to MdtLocale.TimeUnit.Second)
    }

    @Test
    fun `promotes 59_5 seconds to 1 minute`() {
        MdtLocale.resolveDuration(millis = now - 59_500L, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Minute)
    }

    @Test
    fun `rounds minutes at half unit boundary`() {
        val oneMin29s = 60_000L + 29_000L
        val oneMin30s = 60_000L + 30_000L
        MdtLocale.resolveDuration(millis = now - oneMin29s, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Minute)
        MdtLocale.resolveDuration(millis = now - oneMin30s, nowMillis = now) shouldBe (2 to MdtLocale.TimeUnit.Minute)
    }

    @Test
    fun `promotes 59m30s to 1 hour`() {
        val diff = 59 * 60_000L + 30_000L
        MdtLocale.resolveDuration(millis = now - diff, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Hour)
    }

    @Test
    fun `promotes 23h30m to 1 day`() {
        val diff = 23 * 3_600_000L + 30 * 60_000L
        MdtLocale.resolveDuration(millis = now - diff, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Day)
    }

    @Test
    fun `promotes 6d12h to 1 week`() {
        val diff = 6 * 86_400_000L + 12 * 3_600_000L
        MdtLocale.resolveDuration(millis = now - diff, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Week)
    }

    @Test
    fun `promotes 3w3d12h to 1 month`() {
        val diff = 3 * 7 * 86_400_000L + 3 * 86_400_000L + 12 * 3_600_000L
        MdtLocale.resolveDuration(millis = now - diff, nowMillis = now) shouldBe (1 to MdtLocale.TimeUnit.Month)
    }

    @Test
    fun `returns multiple months for long elapsed durations`() {
        val sixtyDays = 60L * 86_400_000L
        MdtLocale.resolveDuration(millis = now - sixtyDays, nowMillis = now) shouldBe (2 to MdtLocale.TimeUnit.Month)
    }
}