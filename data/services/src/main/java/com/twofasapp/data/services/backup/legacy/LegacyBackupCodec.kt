// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup.legacy

import com.twofasapp.cipher.backup.BackupCipher
import com.twofasapp.cipher.backup.DataEncrypted
import com.twofasapp.common.domain.Service
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.data.services.domain.BackupContent
import com.twofasapp.data.services.domain.BackupService
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.domain.Group
import com.twofasapp.data.services.exceptions.DecryptWrongPassword
import com.twofasapp.data.services.exceptions.UnsupportedBackupSchemaException
import com.twofasapp.data.services.mapper.asDomain
import com.twofasapp.parsers.LegacyTypeToId
import com.twofasapp.parsers.ServiceIcons
import kotlinx.serialization.json.Json
import javax.crypto.AEADBadTagException

internal data class DecryptedLegacyResult(
    val snapshot: BackupSnapshot,
    val reference: String?,
)

/**
 * Read-only codec for legacy 2FAS backup formats (v1–v4).
 */
internal class LegacyBackupCodec(
    private val appBuild: AppBuild,
    private val backupCipher: BackupCipher,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    fun decode(rawJson: String): BackupSnapshot {
        val backupContent = json.decodeFromString<BackupContent>(rawJson)
        if (backupContent.schemaVersion > BackupSnapshot.CurrentSchema) {
            throw UnsupportedBackupSchemaException(
                maxSupportedVersion = BackupSnapshot.CurrentSchema,
                fileSchemaVersion = backupContent.schemaVersion,
            )
        }
        if (backupContent.schemaVersion > BackupContent.CurrentSchema) {
            throw UnsupportedBackupSchemaException(
                maxSupportedVersion = BackupSnapshot.CurrentSchema,
                fileSchemaVersion = backupContent.schemaVersion,
            )
        }

        return if (backupContent.isEncrypted) {
            BackupSnapshot(
                schemaVersion = backupContent.schemaVersion,
                appVersionCode = backupContent.appVersionCode,
                updatedAt = backupContent.updatedAt,
                isEncrypted = true,
                rawEncryptedContent = rawJson,
            )
        } else {
            mapContentToSnapshot(backupContent)
        }
    }

    fun decrypt(
        rawJson: String,
        password: String? = null,
        keyEncoded: String? = null,
    ): DecryptedLegacyResult {
        val effectivePassword = password?.trim()
        if (password != null && effectivePassword.isNullOrEmpty()) {
            throw DecryptWrongPassword()
        }

        val backupContent = json.decodeFromString<BackupContent>(rawJson)
        val decrypted = try {
            backupCipher.decrypt(
                reference = DataEncrypted(backupContent.reference!!),
                services = DataEncrypted(backupContent.servicesEncrypted!!),
                password = effectivePassword,
                keyEncoded = keyEncoded,
            )
        } catch (e: Exception) {
            if (e is AEADBadTagException) {
                throw DecryptWrongPassword()
            } else {
                throw e
            }
        }

        val plainContent = backupContent.copy(
            services = json.decodeFromString<List<BackupService>>(decrypted.services),
            servicesEncrypted = null,
            reference = null,
        )

        return DecryptedLegacyResult(
            snapshot = mapContentToSnapshot(plainContent),
            reference = backupContent.reference,
        )
    }

    fun extractReference(rawJson: String): String? {
        return runCatching { json.decodeFromString<BackupContent>(rawJson).reference }.getOrNull()
    }

    fun verifyPasswordAgainstReference(password: String, referenceEncrypted: String): Pair<String, String>? {
        val effectivePassword = password.trim()
        if (effectivePassword.isEmpty()) return null

        return try {
            val result = backupCipher.decrypt(
                dataEncrypted = DataEncrypted(referenceEncrypted),
                password = effectivePassword,
                keyEncoded = null,
            )
            if (result.data == BackupContent.Reference) {
                result.saltEncoded to result.keyEncoded
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun mapContentToSnapshot(content: BackupContent): BackupSnapshot {
        val groups = content.groups.map { it.asDomain() }
        val services = content.services
            .sortedBy { it.order.position }
            .map { backupService ->
                val serviceTypeIdFromLegacy = backupService.type?.name?.let { type ->
                    LegacyTypeToId.serviceIds.getOrDefault(type, null)
                }
                var iconCollectionIdFromLegacy = ServiceIcons.getIconCollection(serviceTypeIdFromLegacy.orEmpty())
                val brandId = backupService.icon?.brand?.id?.name
                if (brandId.isNullOrBlank().not()) {
                    val serviceTypeIdForBrand = LegacyTypeToId.serviceIds.getOrDefault(brandId!!, null)
                    if (serviceTypeIdForBrand.isNullOrBlank().not()) {
                        iconCollectionIdFromLegacy = ServiceIcons.getIconCollection(serviceTypeIdForBrand!!)
                    }
                }
                if (iconCollectionIdFromLegacy.isBlank() || iconCollectionIdFromLegacy == ServiceIcons.defaultCollectionId) {
                    val serviceTypeIdForManualName = LegacyTypeToId.manualNames.getOrDefault(backupService.name.lowercase(), null)
                    if (serviceTypeIdForManualName.isNullOrBlank().not()) {
                        iconCollectionIdFromLegacy = ServiceIcons.getIconCollection(serviceTypeIdForManualName!!)
                    }
                }

                backupService.asDomain(
                    serviceTypeIdFromLegacy = serviceTypeIdFromLegacy,
                    iconCollectionIdFromLegacy = iconCollectionIdFromLegacy,
                )
            }

        return BackupSnapshot(
            schemaVersion = content.schemaVersion,
            appVersionCode = content.appVersionCode,
            updatedAt = content.updatedAt,
            isEncrypted = false,
            services = services,
            groups = groups,
        )
    }
}