// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.pin

import com.twofasapp.data.session.domain.InvalidPinStatus
import io.kotest.matchers.shouldBe
import org.junit.Test

class PinLockoutFormatterTest {

    @Test
    fun `formats remaining time as MM SS with ceiling seconds`() {
        InvalidPinStatus(timeLeftMs = 300_000L).formattedTimeLeft() shouldBe "05:00"
        InvalidPinStatus(timeLeftMs = 299_001L).formattedTimeLeft() shouldBe "05:00"
        InvalidPinStatus(timeLeftMs = 299_000L).formattedTimeLeft() shouldBe "04:59"
        InvalidPinStatus(timeLeftMs = 60_000L).formattedTimeLeft() shouldBe "01:00"
        InvalidPinStatus(timeLeftMs = 59_000L).formattedTimeLeft() shouldBe "00:59"
        InvalidPinStatus(timeLeftMs = 1L).formattedTimeLeft() shouldBe "00:01"
        InvalidPinStatus(timeLeftMs = 0L).formattedTimeLeft() shouldBe "00:00"
        InvalidPinStatus(timeLeftMs = 600_000L).formattedTimeLeft() shouldBe "10:00"
    }
}