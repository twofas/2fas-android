// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.qr

import java.time.LocalDateTime

interface QrFilenameFormatter {
    fun formatSinglePngFilename(name: String, info: String?): String
    fun formatUniquePngFilenames(entries: List<Pair<String, String?>>): List<String>
    fun formatZipFilename(now: LocalDateTime = LocalDateTime.now()): String
}