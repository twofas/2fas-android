// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.cipher.backup.argon2

data class Argon2BackupDecrypted(
    val plaintext: String,
    val keyEncoded: String,
    val saltBase64: String,
    val kdfParams: Argon2KdfParams,
)