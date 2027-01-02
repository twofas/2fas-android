// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.otp

data class OtpData(
    val counter: Long,
    val secret: String,
    val digits: Int,
    val period: Int,
    val algorithm: Algorithm,
    val calculateModule: Boolean, // Do not calculate for Steam codes
) {
    enum class Algorithm { SHA1, SHA224, SHA256, SHA384, SHA512, MD5 }
}