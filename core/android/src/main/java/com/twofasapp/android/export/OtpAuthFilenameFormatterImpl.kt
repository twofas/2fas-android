// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.export

import com.twofasapp.common.time.TimeFormat
import com.twofasapp.common.time.TimeFormatter

internal class OtpAuthFilenameFormatterImpl(
    private val timeFormatter: TimeFormatter,
) : OtpAuthFilenameFormatter {

    override fun formatTxtFilename(): String = "otpauth_${timeFormatter.formatNow(TimeFormat.FileTimestamp)}.txt"
}