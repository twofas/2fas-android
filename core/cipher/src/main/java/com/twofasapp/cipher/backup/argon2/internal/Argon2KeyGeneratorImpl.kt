// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.cipher.backup.argon2.internal

import com.lambdapioneer.argon2kt.Argon2Kt
import com.lambdapioneer.argon2kt.Argon2Mode
import com.lambdapioneer.argon2kt.Argon2Version
import java.security.Key
import javax.crypto.spec.SecretKeySpec

internal class Argon2KeyGeneratorImpl : Argon2KeyGenerator {

    private val argon2Kt: Argon2Kt by lazy { Argon2Kt() }

    override fun generate(
        passwordBytes: ByteArray,
        salt: ByteArray,
        iterations: Int,
        memoryKiB: Int,
        parallelism: Int,
        keyLength: Int,
    ): Key {
        val keyBytes = argon2Kt.hash(
            mode = Argon2Mode.ARGON2_ID,
            password = passwordBytes,
            salt = salt,
            tCostInIterations = iterations,
            mCostInKibibyte = memoryKiB,
            parallelism = parallelism,
            hashLengthInBytes = keyLength,
            version = Argon2Version.V13,
        ).rawHashAsByteArray()

        return SecretKeySpec(keyBytes, "AES")
    }
}