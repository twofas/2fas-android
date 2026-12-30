// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.qr

import io.kotest.matchers.shouldBe
import org.junit.Test
import java.time.LocalDateTime

class QrFilenameFormatterTest {

    private val formatter: QrFilenameFormatter = QrFilenameFormatterImpl()

    @Test
    fun `formats single filename with name only`() {
        formatter.formatSinglePngFilename(name = "GitHub", info = null) shouldBe "GitHub.png"
    }

    @Test
    fun `formats single filename with name and info`() {
        formatter.formatSinglePngFilename(
            name = "Selma",
            info = "personal@example.com",
        ) shouldBe "Selma_personal@example.com.png"
    }

    @Test
    fun `replaces invalid filesystem characters and trims edges`() {
        formatter.formatSinglePngFilename(
            name = "  My/App:Name*?\"<>|\\  ",
            info = "...user@mail.com...",
        ) shouldBe "My_App_Name_user@mail.com.png"
    }

    @Test
    fun `falls back to token when name and info are blank or only invalid chars`() {
        formatter.formatSinglePngFilename(name = "   ", info = null) shouldBe "token.png"
        formatter.formatSinglePngFilename(name = "///", info = "...") shouldBe "token.png"
    }

    @Test
    fun `caps base filename length to 80 characters`() {
        val longName = "a".repeat(120)
        val result = formatter.formatSinglePngFilename(name = longName, info = null)
        result shouldBe "${"a".repeat(80)}.png"
    }

    @Test
    fun `deduplicates exact and case insensitive collisions while preserving order`() {
        val result = formatter.formatUniquePngFilenames(
            listOf(
                "GitHub" to null,
                "github" to null,
                "GitHub" to null,
                "Google" to "a@b.com",
                "google" to "a@b.com",
            ),
        )

        result shouldBe listOf(
            "GitHub.png",
            "github (2).png",
            "GitHub (3).png",
            "Google_a@b.com.png",
            "google_a@b.com (2).png",
        )
    }

    @Test
    fun `formats zip filename with expected timestamp pattern`() {
        val timestamp = LocalDateTime.of(2026, 12, 30, 14, 15, 34)
        formatter.formatZipFilename(timestamp) shouldBe "QRCodes_2026-12-30_14-15-34.zip"
    }
}