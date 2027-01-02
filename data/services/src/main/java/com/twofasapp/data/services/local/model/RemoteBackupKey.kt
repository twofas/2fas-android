// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.local.model

import com.twofasapp.cipher.backup.argon2.Argon2KdfParams
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RemoteBackupKey(
    @SerialName("argon2KeyEncoded")
    val keyEncoded: String = "",
    @SerialName("argon2SaltEncoded")
    val saltEncoded: String = "",
    @SerialName("kdfVersion")
    val kdfVersion: Int = Argon2KdfParams.SupportedVersion,
    @SerialName("kdfIterations")
    val kdfIterations: Int = Argon2KdfParams.DefaultIterations,
    @SerialName("kdfMemoryKiB")
    val kdfMemoryKiB: Int = Argon2KdfParams.DefaultMemoryKiB,
    @SerialName("kdfParallelism")
    val kdfParallelism: Int = Argon2KdfParams.DefaultParallelism,
    @SerialName("kdfKeyLength")
    val kdfKeyLength: Int = Argon2KdfParams.SupportedKeyLength,
) {
    fun hasKey(): Boolean = saltEncoded.isNotBlank() && keyEncoded.isNotBlank()

    fun toKdfParams(): Argon2KdfParams = Argon2KdfParams(
        algorithm = Argon2KdfParams.SupportedAlgorithm,
        version = kdfVersion,
        iterations = kdfIterations,
        memoryKiB = kdfMemoryKiB,
        parallelism = kdfParallelism,
        keyLength = kdfKeyLength,
    )
}

fun RemoteBackupKey?.isSet(): Boolean = this != null && hasKey()