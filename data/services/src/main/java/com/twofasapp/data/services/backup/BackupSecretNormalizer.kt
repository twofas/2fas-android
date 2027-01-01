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
    fun normalizeSecret(secret: String): String {
        val sb = StringBuilder(secret.length)
        for (ch in secret) {
            if (!ch.isWhitespace() && ch != '=' && ch != '-' && ch != '\\') {
                sb.append(ch)
            }
        }
        return sb.toString().uppercase(Locale.US)
    }

    /**
     * Spec section 5.3:
     * id = hex( SHA-256( ASCII "2fas.service.v1" || 0x00 || ASCII normalized_secret ) )
     */
    fun computeServiceId(secret: String): String {
        val normalized = normalizeSecret(secret)
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(ServiceIdPrefix)
        digest.update(normalized.toByteArray(Charsets.UTF_8))
        return digest.digest().toHexLower()
    }

    private fun ByteArray.toHexLower(): String {
        val chars = "0123456789abcdef"
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = chars[v ushr 4]
            out[i * 2 + 1] = chars[v and 0x0F]
        }
        return String(out)
    }
}