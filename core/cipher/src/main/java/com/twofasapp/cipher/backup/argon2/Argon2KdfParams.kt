// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.cipher.backup.argon2

class InvalidEncryptionParamsException(message: String) : IllegalArgumentException(message)

data class Argon2KdfParams(
    val algorithm: String = SupportedAlgorithm,
    val version: Int = SupportedVersion,
    val iterations: Int = DefaultIterations,
    val memoryKiB: Int = DefaultMemoryKiB,
    val parallelism: Int = DefaultParallelism,
    val keyLength: Int = SupportedKeyLength,
) {
    fun validate() {
        if (!algorithm.equals(SupportedAlgorithm, ignoreCase = true)) {
            throw InvalidEncryptionParamsException("Unsupported KDF algorithm: $algorithm")
        }
        if (version != SupportedVersion) {
            throw InvalidEncryptionParamsException("Unsupported Argon2 version: $version")
        }
        if (iterations !in MinIterations..MaxIterations) {
            throw InvalidEncryptionParamsException("Argon2 iterations out of range: $iterations")
        }
        if (memoryKiB !in MinMemoryKiB..MaxMemoryKiB) {
            throw InvalidEncryptionParamsException("Argon2 memoryKiB out of range: $memoryKiB")
        }
        if (parallelism !in MinParallelism..MaxParallelism) {
            throw InvalidEncryptionParamsException("Argon2 parallelism out of range: $parallelism")
        }
        if (keyLength != SupportedKeyLength) {
            throw InvalidEncryptionParamsException("Unsupported Argon2 keyLength: $keyLength")
        }
    }

    companion object {
        const val SupportedAlgorithm = "argon2id"
        const val SupportedVersion = 19
        const val DefaultIterations = 3
        const val DefaultMemoryKiB = 65_536
        const val DefaultParallelism = 4
        const val SupportedKeyLength = 32

        const val MinIterations = 1
        const val MaxIterations = 64
        const val MinMemoryKiB = 8_192
        const val MaxMemoryKiB = 1_048_576
        const val MinParallelism = 1
        const val MaxParallelism = 16
    }
}