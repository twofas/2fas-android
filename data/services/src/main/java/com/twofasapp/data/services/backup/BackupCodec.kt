// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup

import com.twofasapp.cipher.backup.argon2.Argon2BackupCipher
import com.twofasapp.cipher.backup.argon2.Argon2KdfParams
import com.twofasapp.common.domain.BackupSyncStatus
import com.twofasapp.common.domain.Service
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.ktx.enumValueIgnoreCaseOrNull
import com.twofasapp.data.services.backup.model.BackupFile
import com.twofasapp.data.services.backup.model.BackupFileDeletedItem
import com.twofasapp.data.services.backup.model.BackupFileGroup
import com.twofasapp.data.services.backup.model.BackupFileHeader
import com.twofasapp.data.services.backup.model.BackupFileService
import com.twofasapp.data.services.domain.BackupDeletionRecord
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.domain.Group
import com.twofasapp.data.services.domain.Tint
import com.twofasapp.data.services.exceptions.DecryptWrongPassword
import com.twofasapp.data.services.exceptions.UnsupportedBackupSchemaException
import com.twofasapp.parsers.ServiceIcons
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import javax.crypto.AEADBadTagException

internal data class EncodedBackupResult(
    val serialized: String,
    val isEncrypted: Boolean,
    val keyEncoded: String? = null,
    val saltBase64: String? = null,
    val kdfParams: Argon2KdfParams? = null,
)

internal data class DecryptedBackupResult(
    val snapshot: BackupSnapshot,
    val keyEncoded: String,
    val saltBase64: String,
    val kdfParams: Argon2KdfParams,
)

internal class BackupCodec(
    private val appBuild: AppBuild,
    private val argon2BackupCipher: Argon2BackupCipher,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        coerceInputValues = true
    }

    fun isCurrentFormatJson(rawJson: String): Boolean {
        val version = runCatching {
            json.decodeFromString<BackupFileHeader>(rawJson).metadata?.schemaVersion
        }.getOrNull() ?: return false
        return version >= BackupSnapshot.CurrentSchema
    }

    fun encode(
        services: List<Service>,
        groups: List<Group>,
        deleted: List<BackupDeletionRecord>?,
        updatedAt: Long,
        deviceId: String?,
        deviceName: String?,
        password: String? = null,
        keyEncoded: String? = null,
        saltBase64: String? = null,
        kdfParams: Argon2KdfParams = Argon2KdfParams(),
    ): EncodedBackupResult {
        val validGroups = groups.mapNotNull { group ->
            group.id?.takeIf { it.isNotBlank() }?.let { id -> id to group }
        }
        val groupIdsLower = validGroups.map { (id, _) -> id.lowercase(Locale.US) }.toSet()

        val activeServices = services.filter { !it.isDeleted }
        val positionByGroup = mutableMapOf<String?, Int>()

        val dtoServices = activeServices.map { s ->
            val rawGroupId = s.groupId?.takeIf { it.isNotBlank() && it.lowercase(Locale.US) in groupIdsLower }
            val groupKey = rawGroupId?.lowercase(Locale.US)
            val position = positionByGroup.getOrDefault(groupKey, 0)
            positionByGroup[groupKey] = position + 1

            BackupFileService(
                name = s.name,
                secret = BackupSecretNormalizer.normalizeSecret(s.secret),
                serviceTypeId = s.serviceTypeId?.takeIf { it.isNotBlank() },
                order = BackupFileService.Order(position = position),
                otp = BackupFileService.Otp(
                    account = s.info?.takeIf { it.isNotBlank() },
                    issuer = s.issuer?.takeIf { it.isNotBlank() },
                    digits = s.digits,
                    period = s.period,
                    algorithm = s.algorithm?.name,
                    counter = if (s.authType == Service.AuthType.HOTP) s.hotpCounter else null,
                    tokenType = s.authType.name,
                    source = s.source.name,
                    link = s.link?.takeIf { it.isNotBlank() },
                ),
                updatedAt = s.updatedAt,
                badge = s.badgeColor?.let { BackupFileService.Badge(color = it.name) },
                icon = BackupFileService.Icon(
                    selected = when (s.imageType) {
                        Service.ImageType.IconCollection -> "IconCollection"
                        Service.ImageType.Label -> "Label"
                    },
                    label = s.labelText?.takeIf { it.isNotBlank() }?.let { labelText ->
                        BackupFileService.Label(
                            text = labelText,
                            backgroundColor = s.labelColor?.name ?: Tint.LightBlue.name,
                        )
                    },
                    iconCollection = BackupFileService.IconCollection(
                        id = s.iconCollectionId.ifBlank { ServiceIcons.defaultCollectionId },
                    ),
                ),
                groupId = rawGroupId,
            )
        }

        val dtoGroups = validGroups.map { (id, g) ->
            BackupFileGroup(
                id = id,
                name = g.name.orEmpty(),
                isExpanded = g.isExpanded,
                updatedAt = g.updatedAt,
            )
        }

        val dtoDeleted = deleted?.map { record ->
            BackupFileDeletedItem(
                type = when (record.type) {
                    BackupDeletionRecord.Type.Service -> "service"
                    BackupDeletionRecord.Type.Group -> "group"
                },
                id = record.id,
                deletedAt = record.deletedAt,
            )
        }

        val data = BackupFile.Data(
            services = dtoServices,
            groups = dtoGroups,
            deleted = dtoDeleted,
        )

        val baseMetadata = BackupFile.Metadata(
            schemaVersion = BackupSnapshot.CurrentSchema,
            appOrigin = "android",
            appVersionCode = appBuild.versionCode,
            appVersionName = appBuild.versionName,
            updatedAt = updatedAt,
            deviceId = deviceId?.takeIf { it.isNotBlank() },
            deviceName = deviceName?.takeIf { it.isNotBlank() },
        )

        if (password == null && keyEncoded == null) {
            val file = BackupFile(
                metadata = baseMetadata,
                data = data,
                encryptedData = null,
            )
            return EncodedBackupResult(
                serialized = json.encodeToString(file),
                isEncrypted = false,
            )
        }

        val plaintextDataJson = json.encodeToString(data)
        val encrypted = argon2BackupCipher.encrypt(
            plaintext = plaintextDataJson,
            schemaVersion = BackupSnapshot.CurrentSchema,
            password = password,
            keyEncoded = keyEncoded,
            saltBase64 = saltBase64,
            kdfParams = kdfParams,
        )

        val file = BackupFile(
            metadata = baseMetadata.copy(
                encryption = BackupFile.Encryption(
                    cipher = encrypted.cipher,
                    kdf = BackupFile.Kdf(
                        algorithm = encrypted.kdfParams.algorithm,
                        version = encrypted.kdfParams.version,
                        iterations = encrypted.kdfParams.iterations,
                        memoryKiB = encrypted.kdfParams.memoryKiB,
                        parallelism = encrypted.kdfParams.parallelism,
                        keyLength = encrypted.kdfParams.keyLength,
                    ),
                    salt = encrypted.saltBase64,
                    nonce = encrypted.nonceBase64,
                ),
            ),
            data = null,
            encryptedData = encrypted.encryptedDataBase64,
        )

        return EncodedBackupResult(
            serialized = json.encodeToString(file),
            isEncrypted = true,
            keyEncoded = encrypted.keyEncoded,
            saltBase64 = encrypted.saltBase64,
            kdfParams = encrypted.kdfParams,
        )
    }

    fun decode(rawJson: String, nowMillis: Long): BackupSnapshot {
        val file = parseAndValidateEnvelope(rawJson)
        val meta = file.metadata

        val data = file.data
        return if (data == null) {
            BackupSnapshot(
                schemaVersion = meta.schemaVersion,
                appVersionCode = meta.appVersionCode,
                updatedAt = meta.updatedAt,
                isEncrypted = true,
                rawEncryptedContent = rawJson,
            )
        } else {
            mapDataToSnapshot(
                meta = meta,
                data = data,
                nowMillis = nowMillis,
            )
        }
    }

    fun decrypt(
        rawJson: String,
        nowMillis: Long,
        password: String? = null,
        keyEncoded: String? = null,
    ): DecryptedBackupResult {
        val file = parseAndValidateEnvelope(rawJson)
        val meta = file.metadata
        val encryption = meta.encryption ?: throw IllegalArgumentException("Backup v5 file is not encrypted")
        val encryptedData = file.encryptedData ?: throw IllegalArgumentException("Backup v5 missing encryptedData")

        val kdfParams = Argon2KdfParams(
            algorithm = encryption.kdf.algorithm,
            version = encryption.kdf.version,
            iterations = encryption.kdf.iterations,
            memoryKiB = encryption.kdf.memoryKiB,
            parallelism = encryption.kdf.parallelism,
            keyLength = encryption.kdf.keyLength,
        )

        val decrypted = try {
            argon2BackupCipher.decrypt(
                encryptedDataBase64 = encryptedData,
                cipherName = encryption.cipher,
                kdfParams = kdfParams,
                saltBase64 = encryption.salt,
                nonceBase64 = encryption.nonce,
                schemaVersion = meta.schemaVersion,
                password = password,
                keyEncoded = keyEncoded,
            )
        } catch (_: AEADBadTagException) {
            throw DecryptWrongPassword()
        }

        val data = json.decodeFromString<BackupFile.Data>(decrypted.plaintext)
        val snapshot = mapDataToSnapshot(
            meta = meta,
            data = data,
            nowMillis = nowMillis,
        )

        return DecryptedBackupResult(
            snapshot = snapshot,
            keyEncoded = decrypted.keyEncoded,
            saltBase64 = decrypted.saltBase64,
            kdfParams = decrypted.kdfParams,
        )
    }

    private fun parseAndValidateEnvelope(rawJson: String): BackupFile {
        val headerVersion = runCatching {
            json.decodeFromString<BackupFileHeader>(rawJson).metadata?.schemaVersion
        }.getOrNull()
        if (headerVersion != null && headerVersion > BackupSnapshot.CurrentSchema) {
            throw UnsupportedBackupSchemaException(
                maxSupportedVersion = BackupSnapshot.CurrentSchema,
                fileSchemaVersion = headerVersion,
            )
        }

        val file = json.decodeFromString<BackupFile>(rawJson)
        val schemaVersion = file.metadata.schemaVersion

        if (schemaVersion > BackupSnapshot.CurrentSchema) {
            throw UnsupportedBackupSchemaException(
                maxSupportedVersion = BackupSnapshot.CurrentSchema,
                fileSchemaVersion = schemaVersion,
            )
        }
        if (schemaVersion < BackupSnapshot.CurrentSchema) {
            throw IllegalArgumentException("Invalid v5 schemaVersion: $schemaVersion")
        }

        val isPlain = file.data != null && file.encryptedData == null && file.metadata.encryption == null
        val isEncrypted = file.data == null && file.encryptedData != null && file.metadata.encryption != null

        if (!isPlain && !isEncrypted) {
            throw IllegalArgumentException("Invalid v5 backup variant: expected plain data or encryptedData with metadata.encryption")
        }

        return file
    }

    private fun mapDataToSnapshot(
        meta: BackupFile.Metadata,
        data: BackupFile.Data,
        nowMillis: Long,
    ): BackupSnapshot {
        val groups = data.groups.map { g ->
            Group(
                id = g.id,
                name = g.name,
                isExpanded = g.isExpanded,
                updatedAt = g.updatedAt,
            )
        }

        val groupIdByLower = data.groups.associate { it.id.lowercase(Locale.US) to it.id }
        val groupOrderIndex = data.groups.mapIndexed { index, group ->
            group.id.lowercase(Locale.US) to (index + 1)
        }.toMap()

        val sortedServices = data.services.sortedWith(
            compareBy(
                { s ->
                    val gid = s.groupId?.lowercase(Locale.US)
                    if (gid != null && gid in groupIdByLower) groupOrderIndex[gid] ?: Int.MAX_VALUE else 0
                },
                { it.order.position },
            ),
        )

        val services = sortedServices.map { s ->
            val resolvedGroupId = s.groupId?.lowercase(Locale.US)?.let { groupIdByLower[it] }
            val authType = enumValueIgnoreCaseOrNull<Service.AuthType>(s.otp.tokenType) ?: Service.AuthType.TOTP
            val serviceTypeId = s.serviceTypeId?.takeIf { it.isNotBlank() }?.lowercase(Locale.US)
            val iconCollectionId = s.icon.iconCollection.id
                .ifBlank { ServiceIcons.defaultCollectionId }
                .lowercase(Locale.US)

            Service(
                id = 0L,
                serviceTypeId = serviceTypeId,
                secret = BackupSecretNormalizer.normalizeSecret(s.secret),
                name = s.name,
                info = s.otp.account?.takeIf { it.isNotBlank() },
                authType = authType,
                link = s.otp.link?.takeIf { it.isNotBlank() },
                issuer = s.otp.issuer?.takeIf { it.isNotBlank() },
                period = s.otp.period,
                digits = s.otp.digits,
                hotpCounter = if (authType == Service.AuthType.HOTP) s.otp.counter else null,
                hotpCounterTimestamp = null,
                algorithm = enumValueIgnoreCaseOrNull<Service.Algorithm>(s.otp.algorithm),
                groupId = resolvedGroupId,
                imageType = when {
                    s.icon.selected.equals("Label", ignoreCase = true) -> Service.ImageType.Label
                    else -> Service.ImageType.IconCollection
                },
                iconCollectionId = iconCollectionId,
                iconLight = ServiceIcons.getIcon(iconCollectionId, false),
                iconDark = ServiceIcons.getIcon(iconCollectionId, true),
                labelText = s.icon.label?.text?.takeIf { it.isNotBlank() },
                labelColor = s.icon.label?.backgroundColor?.let(::mapTintIgnoreCase),
                badgeColor = s.badge?.color?.let(::mapTintIgnoreCase),
                isDeleted = false,
                updatedAt = s.updatedAt,
                source = when {
                    s.otp.source.equals("link", ignoreCase = true) -> Service.Source.Link
                    else -> Service.Source.Manual
                },
                assignedDomains = emptyList(),
                backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
                tags = emptyList(),
                revealTimestamp = null,
            )
        }

        val deletedRecords = mapDeletionRecords(data.deleted.orEmpty(), nowMillis)

        return BackupSnapshot(
            schemaVersion = meta.schemaVersion,
            appVersionCode = meta.appVersionCode,
            updatedAt = meta.updatedAt,
            isEncrypted = false,
            services = services,
            groups = groups,
            deleted = deletedRecords,
        )
    }

    private fun mapDeletionRecords(
        raw: List<BackupFileDeletedItem>,
        nowMillis: Long,
    ): List<BackupDeletionRecord> {
        val cutoff = nowMillis - TombstoneTtlMillis
        val latestByKey = linkedMapOf<Pair<BackupDeletionRecord.Type, String>, BackupDeletionRecord>()

        for (record in raw) {
            if (record.deletedAt < cutoff) continue

            val type = when {
                record.type.equals("service", ignoreCase = true) -> BackupDeletionRecord.Type.Service
                record.type.equals("group", ignoreCase = true) -> BackupDeletionRecord.Type.Group
                else -> continue
            }

            val idLower = record.id.lowercase(Locale.US)
            val key = type to idLower
            val existing = latestByKey[key]
            if (existing == null || record.deletedAt > existing.deletedAt) {
                latestByKey[key] = BackupDeletionRecord(
                    type = type,
                    id = idLower,
                    deletedAt = record.deletedAt,
                )
            }
        }

        return latestByKey.values.toList()
    }

    private fun mapTintIgnoreCase(colorName: String?): Service.Tint? {
        if (colorName.isNullOrBlank()) return null
        if (colorName.equals("Blue", ignoreCase = true)) {
            return Service.Tint.LightBlue
        }
        return enumValueIgnoreCaseOrNull<Service.Tint>(colorName)
    }

    companion object {
        const val TombstoneTtlMillis = 365L * 24L * 60L * 60L * 1000L
    }
}