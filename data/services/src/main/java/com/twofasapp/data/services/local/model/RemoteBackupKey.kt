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
    @SerialName("saltEncoded")
    val saltEncoded: String = "",
    @SerialName("keyEncoded")
    val keyEncoded: String = "",
    @SerialName("v5KeyEncoded")
    val v5KeyEncoded: String = "",
    @SerialName("v5SaltEncoded")
    val v5SaltEncoded: String = "",
    @SerialName("v5KdfVersion")
    val v5KdfVersion: Int = Argon2KdfParams.SupportedVersion,
    @SerialName("v5KdfIterations")
    val v5KdfIterations: Int = Argon2KdfParams.DefaultIterations,
    @SerialName("v5KdfMemoryKiB")
    val v5KdfMemoryKiB: Int = Argon2KdfParams.DefaultMemoryKiB,
    @SerialName("v5KdfParallelism")
    val v5KdfParallelism: Int = Argon2KdfParams.DefaultParallelism,
    @SerialName("v5KdfKeyLength")
    val v5KdfKeyLength: Int = Argon2KdfParams.SupportedKeyLength,
) {
    fun hasV4Key(): Boolean = saltEncoded.isNotBlank() && keyEncoded.isNotBlank()
    fun hasV5Key(): Boolean = v5SaltEncoded.isNotBlank() && v5KeyEncoded.isNotBlank()

    fun toV5KdfParams(): Argon2KdfParams = Argon2KdfParams(
        algorithm = Argon2KdfParams.SupportedAlgorithm,
        version = v5KdfVersion,
        iterations = v5KdfIterations,
        memoryKiB = v5KdfMemoryKiB,
        parallelism = v5KdfParallelism,
        keyLength = v5KdfKeyLength,
    )
}

fun RemoteBackupKey?.isSet(): Boolean = this != null && (hasV4Key() || hasV5Key())