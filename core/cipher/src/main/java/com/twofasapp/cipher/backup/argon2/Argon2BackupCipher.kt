// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.cipher.backup.argon2

interface Argon2BackupCipher {

    fun encrypt(
        plaintext: String,
        schemaVersion: Int,
        password: String? = null,
        keyEncoded: String? = null,
        saltBase64: String? = null,
        kdfParams: Argon2KdfParams = Argon2KdfParams(),
    ): Argon2BackupEncrypted

    fun decrypt(
        encryptedDataBase64: String,
        cipherName: String,
        kdfParams: Argon2KdfParams,
        saltBase64: String,
        nonceBase64: String,
        schemaVersion: Int,
        password: String? = null,
        keyEncoded: String? = null,
    ): Argon2BackupDecrypted

    fun verifyPasswordAgainstCachedKey(
        password: String,
        saltBase64: String,
        kdfParams: Argon2KdfParams,
        expectedKeyEncoded: String,
    ): Boolean

    companion object {
        const val CipherAes256Gcm = "aes-256-gcm"
    }
}