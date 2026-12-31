// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.common.domain

import io.kotest.matchers.shouldBe
import org.junit.Test

class ServiceToUriTest {

    @Test
    fun `encodes spaces in path and issuer and omits default totp parameters`() {
        val service = Service.Preview.copy(
            name = "Service 004528",
            info = "user@test.com",
            secret = "5BVFOOOLG2CNHWOM",
            issuer = "Service 004528",
            authType = Service.AuthType.TOTP,
            digits = Service.DefaultDigits,
            period = Service.DefaultPeriod,
            algorithm = Service.DefaultAlgorithm,
        )

        service.toUri() shouldBe
            "otpauth://totp/Service%20004528:user@test.com?secret=5BVFOOOLG2CNHWOM&issuer=Service%20004528"
    }

    @Test
    fun `formats name only when info and issuer are null or blank`() {
        val serviceWithNulls = Service.Preview.copy(
            name = "GitHub",
            info = null,
            secret = "GITHUB",
            issuer = null,
        )
        val serviceWithBlanks = serviceWithNulls.copy(
            info = "   ",
            issuer = "",
        )

        serviceWithNulls.toUri() shouldBe "otpauth://totp/GitHub?secret=GITHUB"
        serviceWithBlanks.toUri() shouldBe "otpauth://totp/GitHub?secret=GITHUB"
    }

    @Test
    fun `percent encodes special characters while preserving path separator and at sign`() {
        val service = Service.Preview.copy(
            name = "A?B#C/D:E%F&G=H[I]<J> K",
            info = "u?1#2@mail.com",
            secret = "SECRET",
            issuer = "Issuer?&#/=%[]<> ",
        )

        service.toUri() shouldBe
            "otpauth://totp/A%3FB%23C%2FD%3AE%25F%26G%3DH%5BI%5D%3CJ%3E%20K:u%3F1%232@mail.com" +
            "?secret=SECRET&issuer=Issuer%3F%26%23%2F%3D%25%5B%5D%3C%3E%20"
    }

    @Test
    fun `encodes plus sign as percent 2B and space as percent 20`() {
        val service = Service.Preview.copy(
            name = "A+B C",
            info = "user+tag@test.com",
            secret = "SECRET",
            issuer = "X+Y Z",
        )

        service.toUri() shouldBe
            "otpauth://totp/A%2BB%20C:user%2Btag@test.com?secret=SECRET&issuer=X%2BY%20Z"
    }

    @Test
    fun `percent encodes utf8 non ascii characters`() {
        val service = Service.Preview.copy(
            name = "Główny",
            info = "użytkownik@test.com",
            secret = "SECRET",
            issuer = null,
        )

        service.toUri() shouldBe "otpauth://totp/G%C5%82%C3%B3wny:u%C5%BCytkownik@test.com?secret=SECRET"
    }

    @Test
    fun `includes counter only for hotp`() {
        val hotp = Service.Preview.copy(
            name = "HOTP",
            info = "user@test.com",
            secret = "XUDYOHB3FCPFFAT2",
            issuer = "HOTP",
            authType = Service.AuthType.HOTP,
            hotpCounter = 1,
        )
        val totp = hotp.copy(authType = Service.AuthType.TOTP)

        hotp.toUri() shouldBe "otpauth://hotp/HOTP:user@test.com?secret=XUDYOHB3FCPFFAT2&issuer=HOTP&counter=1"
        totp.toUri() shouldBe "otpauth://totp/HOTP:user@test.com?secret=XUDYOHB3FCPFFAT2&issuer=HOTP"
    }

    @Test
    fun `uses steam authority for steam auth type`() {
        val service = Service.Preview.copy(
            name = "Steam",
            info = "user@test.com",
            secret = "XGBMLRHBB2T5IJFE",
            issuer = "Steam",
            authType = Service.AuthType.STEAM,
        )

        service.toUri() shouldBe "otpauth://steam/Steam:user@test.com?secret=XGBMLRHBB2T5IJFE&issuer=Steam"
    }

    @Test
    fun `includes non default digits period and algorithm`() {
        val service = Service.Preview.copy(
            name = "Custom",
            info = "user@test.com",
            secret = "SECRET",
            issuer = "Custom",
            digits = 7,
            period = 15,
            algorithm = Service.Algorithm.SHA256,
        )

        service.toUri() shouldBe
            "otpauth://totp/Custom:user@test.com?secret=SECRET&issuer=Custom&digits=7&period=15&algorithm=SHA256"
    }
}