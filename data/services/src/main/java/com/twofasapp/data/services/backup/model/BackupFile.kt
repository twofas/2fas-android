// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class BackupFile(
    @SerialName("metadata")
    val metadata: Metadata,
    @SerialName("data")
    val data: Data? = null,
    @SerialName("encryptedData")
    val encryptedData: String? = null,
) {
    @Serializable
    data class Metadata(
        @SerialName("schemaVersion")
        val schemaVersion: Int,
        @SerialName("appOrigin")
        val appOrigin: String,
        @SerialName("appVersionCode")
        val appVersionCode: Int,
        @SerialName("appVersionName")
        val appVersionName: String,
        @SerialName("updatedAt")
        val updatedAt: Long,
        @SerialName("deviceId")
        val deviceId: String? = null,
        @SerialName("deviceName")
        val deviceName: String? = null,
        @SerialName("encryption")
        val encryption: Encryption? = null,
    )

    @Serializable
    data class Encryption(
        @SerialName("cipher")
        val cipher: String,
        @SerialName("kdf")
        val kdf: Kdf,
        @SerialName("salt")
        val salt: String,
        @SerialName("nonce")
        val nonce: String,
    )

    @Serializable
    data class Kdf(
        @SerialName("algorithm")
        val algorithm: String,
        @SerialName("version")
        val version: Int,
        @SerialName("iterations")
        val iterations: Int,
        @SerialName("memoryKiB")
        val memoryKiB: Int,
        @SerialName("parallelism")
        val parallelism: Int,
        @SerialName("keyLength")
        val keyLength: Int,
    )

    @Serializable
    data class Data(
        @SerialName("services")
        val services: List<BackupFileService> = emptyList(),
        @SerialName("groups")
        val groups: List<BackupFileGroup> = emptyList(),
        @SerialName("deleted")
        val deleted: List<BackupFileDeletedItem>? = null,
    )
}