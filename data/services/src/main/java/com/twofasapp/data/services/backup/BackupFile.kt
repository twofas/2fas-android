// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Minimal header decoded first to route format versions and reject future schemas
 * before attempting full payload deserialization.
 */
@Serializable
internal data class BackupFileHeader(
    @SerialName("metadata")
    val metadata: Metadata? = null,
) {
    @Serializable
    data class Metadata(
        @SerialName("schemaVersion")
        val schemaVersion: Int? = null,
    )
}

@Serializable
internal data class BackupFile(
    @SerialName("metadata")
    val metadata: BackupFileMetadata,
    @SerialName("data")
    val data: BackupFileData? = null,
    @SerialName("encryptedData")
    val encryptedData: String? = null,
)

@Serializable
internal data class BackupFileMetadata(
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
    val encryption: BackupFileEncryption? = null,
)

@Serializable
internal data class BackupFileEncryption(
    @SerialName("cipher")
    val cipher: String,
    @SerialName("kdf")
    val kdf: BackupFileKdf,
    @SerialName("salt")
    val salt: String,
    @SerialName("nonce")
    val nonce: String,
)

@Serializable
internal data class BackupFileKdf(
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
internal data class BackupFileData(
    @SerialName("services")
    val services: List<BackupFileService> = emptyList(),
    @SerialName("groups")
    val groups: List<BackupFileGroup> = emptyList(),
    @SerialName("deleted")
    val deleted: List<BackupFileDeletedItem>? = null,
)

@Serializable
internal data class BackupFileService(
    @SerialName("name")
    val name: String,
    @SerialName("secret")
    val secret: String,
    @SerialName("serviceTypeID")
    val serviceTypeId: String? = null,
    @SerialName("order")
    val order: BackupFileOrder,
    @SerialName("otp")
    val otp: BackupFileOtp,
    @SerialName("updatedAt")
    val updatedAt: Long,
    @SerialName("badge")
    val badge: BackupFileBadge? = null,
    @SerialName("icon")
    val icon: BackupFileIcon,
    @SerialName("groupId")
    val groupId: String? = null,
)

@Serializable
internal data class BackupFileOrder(
    @SerialName("position")
    val position: Int,
)

@Serializable
internal data class BackupFileOtp(
    @SerialName("account")
    val account: String? = null,
    @SerialName("issuer")
    val issuer: String? = null,
    @SerialName("digits")
    val digits: Int? = null,
    @SerialName("period")
    val period: Int? = null,
    @SerialName("algorithm")
    val algorithm: String? = null,
    @SerialName("counter")
    val counter: Int? = null,
    @SerialName("tokenType")
    val tokenType: String? = null,
    @SerialName("source")
    val source: String,
    @SerialName("link")
    val link: String? = null,
)

@Serializable
internal data class BackupFileBadge(
    @SerialName("color")
    val color: String,
)

@Serializable
internal data class BackupFileIcon(
    @SerialName("selected")
    val selected: String,
    @SerialName("label")
    val label: BackupFileLabel? = null,
    @SerialName("iconCollection")
    val iconCollection: BackupFileIconCollection,
)

@Serializable
internal data class BackupFileLabel(
    @SerialName("text")
    val text: String,
    @SerialName("backgroundColor")
    val backgroundColor: String,
)

@Serializable
internal data class BackupFileIconCollection(
    @SerialName("id")
    val id: String,
)

@Serializable
internal data class BackupFileGroup(
    @SerialName("id")
    val id: String,
    @SerialName("name")
    val name: String,
    @SerialName("isExpanded")
    val isExpanded: Boolean,
    @SerialName("updatedAt")
    val updatedAt: Long,
)

@Serializable
internal data class BackupFileDeletedItem(
    @SerialName("type")
    val type: String,
    @SerialName("id")
    val id: String,
    @SerialName("deletedAt")
    val deletedAt: Long,
)