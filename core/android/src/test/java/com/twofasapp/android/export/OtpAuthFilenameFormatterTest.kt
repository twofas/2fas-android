// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.export

import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDateTime

class OtpAuthFilenameFormatterTest {

    private val formatter: OtpAuthFilenameFormatter = OtpAuthFilenameFormatterImpl()

    @Test
    fun `formats txt filename with expected timestamp pattern`() {
        val timestamp = LocalDateTime.of(2026, 12, 30, 16, 34, 34)
        formatter.formatTxtFilename(timestamp) shouldBe "otpauth_2026-12-30_16-34-34.txt"
    }
}