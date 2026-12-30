// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.qr

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal class QrFilenameFormatterImpl : QrFilenameFormatter {

    override fun formatSinglePngFilename(name: String, info: String?): String = "${formatBaseName(name, info)}.png"

    override fun formatUniquePngFilenames(entries: List<Pair<String, String?>>): List<String> {
        val usedLowercase = mutableSetOf<String>()

        return entries.map { (name, info) ->
            val base = formatBaseName(name, info)
            var candidate = base
            var counter = 2

            while (!usedLowercase.add(candidate.lowercase(Locale.ROOT))) {
                candidate = "$base ($counter)"
                counter++
            }

            "$candidate.png"
        }
    }

    override fun formatZipFilename(now: LocalDateTime): String = "QRCodes_${now.format(ZIP_DATE_FORMATTER)}.zip"

    private fun formatBaseName(name: String, info: String?): String {
        val parts = listOfNotNull(
            sanitizePart(name).takeIf { it.isNotBlank() },
            info?.let(::sanitizePart)?.takeIf { it.isNotBlank() },
        )

        val joined = if (parts.isEmpty()) FALLBACK_NAME else parts.joinToString("_")
        val truncated = joined.take(MAX_BASE_LENGTH).trim('.', ' ', '_')

        return truncated.ifBlank { FALLBACK_NAME }
    }

    private fun sanitizePart(raw: String): String =
        raw
            .replace(INVALID_CHARS_REGEX, "_")
            .replace(WHITESPACE_REGEX, " ")
            .replace(UNDERSCORES_REGEX, "_")
            .trim('.', ' ', '_')

    private companion object {
        const val MAX_BASE_LENGTH = 80
        const val FALLBACK_NAME = "token"
        val INVALID_CHARS_REGEX = Regex("[/\\\\:*?\"<>|\\u0000-\\u001F]")
        val WHITESPACE_REGEX = Regex("\\s+")
        val UNDERSCORES_REGEX = Regex("_+")
        val ZIP_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
    }
}