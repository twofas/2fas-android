// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.cipher.backup.argon2

data class Argon2BackupEncrypted(
    val encryptedDataBase64: String,
    val cipher: String,
    val kdfParams: Argon2KdfParams,
    val saltBase64: String,
    val nonceBase64: String,
    val keyEncoded: String,
)