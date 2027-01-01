// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.cipher.backup.argon2.internal

import java.security.Key

internal interface Argon2KeyGenerator {
    fun generate(
        passwordBytes: ByteArray,
        salt: ByteArray,
        iterations: Int,
        memoryKiB: Int,
        parallelism: Int,
        keyLength: Int,
    ): Key
}