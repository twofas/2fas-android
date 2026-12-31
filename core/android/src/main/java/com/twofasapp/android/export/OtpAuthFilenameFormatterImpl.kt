// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.export

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

internal class OtpAuthFilenameFormatterImpl : OtpAuthFilenameFormatter {

    override fun formatTxtFilename(now: LocalDateTime): String = "otpauth_${now.format(TXT_DATE_FORMATTER)}.txt"

    private companion object {
        val TXT_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
    }
}