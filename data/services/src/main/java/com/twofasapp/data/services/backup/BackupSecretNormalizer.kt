// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup

import java.security.MessageDigest
import java.util.Locale

internal object BackupSecretNormalizer {
    private val ServiceIdPrefix = "2fas.service.v1".toByteArray(Charsets.US_ASCII) + byteArrayOf(0x00)

    /**
     * Spec section 5.4:
     * 1. remove whitespace and the characters '=', '-', '\'
     * 2. convert to uppercase
     * No other character is removed.
     */
    fun normalizeSecret(secret: String): String = secret
        .filterNot { it.isWhitespace() || it == '=' || it == '-' || it == '\\' }
        .uppercase(Locale.US)

    /**
     * Spec section 5.3:
     * id = hex( SHA-256( ASCII "2fas.service.v1" || 0x00 || ASCII normalized_secret ) )
     */
    fun computeServiceId(secret: String): String {
        val normalized = normalizeSecret(secret)
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(ServiceIdPrefix)
        digest.update(normalized.toByteArray(Charsets.UTF_8))
        return digest.digest().toHexString()
    }
}