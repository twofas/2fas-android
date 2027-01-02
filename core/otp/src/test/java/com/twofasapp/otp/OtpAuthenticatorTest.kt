// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.otp

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldHaveLength
import org.junit.Test

class OtpAuthenticatorTest {

    private val authenticator = OtpAuthenticator()

    @Test
    fun `generates 6-digit code using HmacMD5 across offsets including 13 to 15`() {
        for (counter in 0L..63L) {
            val code = authenticator.generateOtpCode(
                OtpData(
                    counter = counter,
                    secret = "JBSWY3DPEHPK3PXP",
                    digits = 6,
                    period = 30,
                    algorithm = OtpData.Algorithm.MD5,
                    calculateModule = true,
                ),
            )

            code shouldHaveLength 6
            code.all { it.isDigit() } shouldBe true
        }
    }
}