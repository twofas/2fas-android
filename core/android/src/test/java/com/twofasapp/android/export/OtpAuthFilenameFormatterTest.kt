// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.export

import com.twofasapp.common.time.TimeFormat
import com.twofasapp.common.time.TimeFormatter
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

class OtpAuthFilenameFormatterTest {

    private val timeFormatter = mockk<TimeFormatter> {
        every { formatNow(TimeFormat.FileTimestamp) } returns "2026-12-30_16-34-34"
    }
    private val formatter: OtpAuthFilenameFormatter = OtpAuthFilenameFormatterImpl(
        timeFormatter = timeFormatter,
    )

    @Test
    fun `formats txt filename with expected timestamp pattern`() {
        formatter.formatTxtFilename() shouldBe "otpauth_2026-12-30_16-34-34.txt"
    }
}