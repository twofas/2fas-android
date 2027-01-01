// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package com.twofasapp.data.services.backup

import com.twofasapp.cipher.backup.argon2.Argon2BackupCipher
import com.twofasapp.cipher.backup.argon2.Argon2BackupDecrypted
import com.twofasapp.cipher.backup.argon2.Argon2BackupEncrypted
import com.twofasapp.cipher.backup.argon2.Argon2KdfParams
import com.twofasapp.common.domain.BackupSyncStatus
import com.twofasapp.common.domain.Service
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.services.domain.BackupDeletionRecord
import com.twofasapp.data.services.domain.BackupFormat
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.domain.Group
import com.twofasapp.data.services.exceptions.DecryptWrongPassword
import com.twofasapp.data.services.exceptions.UnsupportedBackupSchemaException
import com.twofasapp.data.services.otp.ServiceCodeGenerator
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Test
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

class BackupCodecTest {

    private val appBuild: AppBuild = mockk {
        every { versionCode } returns 5000041
        every { versionName } returns "6.1.0"
    }

    private val testArgon2BackupCipher = object : Argon2BackupCipher {
        private val random = SecureRandom()

        private fun derive(password: String, salt: ByteArray, kdf: Argon2KdfParams): ByteArray {
            val normalized = Normalizer.normalize(password, Normalizer.Form.NFKD).toByteArray(Charsets.UTF_8)
            val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withIterations(kdf.iterations)
                .withMemoryAsKB(kdf.memoryKiB)
                .withParallelism(kdf.parallelism)
                .withSalt(salt)
                .build()
            val generator = Argon2BytesGenerator()
            generator.init(params)
            return ByteArray(kdf.keyLength).also { generator.generateBytes(normalized, it) }
        }

        override fun encrypt(
            plaintext: String,
            schemaVersion: Int,
            password: String?,
            keyEncoded: String?,
            saltBase64: String?,
            kdfParams: Argon2KdfParams,
        ): Argon2BackupEncrypted {
            kdfParams.validate()
            val salt = saltBase64?.let { Base64.Default.decode(it) } ?: ByteArray(16).also { random.nextBytes(it) }
            val key = keyEncoded?.let { Base64.Default.decode(it) } ?: derive(password!!, salt, kdfParams)
            val nonce = ByteArray(12).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD("2fas.exchange.v$schemaVersion".toByteArray(Charsets.UTF_8))
            val encrypted = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            return Argon2BackupEncrypted(
                encryptedDataBase64 = Base64.Default.encode(encrypted),
                cipher = Argon2BackupCipher.CipherAes256Gcm,
                kdfParams = kdfParams,
                saltBase64 = Base64.Default.encode(salt),
                nonceBase64 = Base64.Default.encode(nonce),
                keyEncoded = Base64.Default.encode(key),
            )
        }

        override fun decrypt(
            encryptedDataBase64: String,
            cipherName: String,
            kdfParams: Argon2KdfParams,
            saltBase64: String,
            nonceBase64: String,
            schemaVersion: Int,
            password: String?,
            keyEncoded: String?,
        ): Argon2BackupDecrypted {
            kdfParams.validate()
            val salt = Base64.Default.decode(saltBase64)
            val nonce = Base64.Default.decode(nonceBase64)
            val ciphertext = Base64.Default.decode(encryptedDataBase64)
            val key = keyEncoded?.let { Base64.Default.decode(it) } ?: derive(password!!, salt, kdfParams)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD("2fas.exchange.v$schemaVersion".toByteArray(Charsets.UTF_8))
            val plain = cipher.doFinal(ciphertext)
            return Argon2BackupDecrypted(
                plaintext = plain.toString(Charsets.UTF_8),
                keyEncoded = Base64.Default.encode(key),
                saltBase64 = saltBase64,
                kdfParams = kdfParams,
            )
        }

        override fun verifyPasswordAgainstCachedKey(
            password: String,
            saltBase64: String,
            kdfParams: Argon2KdfParams,
            expectedKeyEncoded: String,
        ): Boolean {
            val derived = derive(password, Base64.Default.decode(saltBase64), kdfParams)
            return MessageDigest.isEqual(derived, Base64.Default.decode(expectedKeyEncoded))
        }
    }

    private val codec = BackupCodec(
        appBuild = appBuild,
        argon2BackupCipher = testArgon2BackupCipher,
    )

    private val fastKdf = Argon2KdfParams(iterations = 1, memoryKiB = 8_192, parallelism = 1, keyLength = 32)
    private val nowMillis = 1_796_256_000_000L

    private fun sampleService(
        name: String,
        secret: String,
        groupId: String? = null,
        algorithm: Service.Algorithm? = Service.Algorithm.SHA1,
        isDeleted: Boolean = false,
    ) = Service(
        id = 0L,
        serviceTypeId = null,
        secret = secret,
        name = name,
        info = "",
        authType = Service.AuthType.TOTP,
        link = "",
        issuer = "",
        period = 30,
        digits = 6,
        algorithm = algorithm,
        groupId = groupId,
        imageType = Service.ImageType.IconCollection,
        iconCollectionId = "a5b3fb65-4ec5-43e6-8ec1-49e24ca9e7ad",
        iconLight = "",
        iconDark = "",
        labelText = null,
        labelColor = null,
        badgeColor = null,
        tags = emptyList(),
        isDeleted = isDeleted,
        updatedAt = 1_796_250_000_000L,
        source = Service.Source.Manual,
        backupSyncStatus = BackupSyncStatus.NOT_SYNCED,
    )

    @Test
    fun `encode plain omits nulls, empty strings, deleted array, trashed services, and numbers position per group`() {
        val groupA = Group(id = "5C2B0A0E-3E61-4B7C-9B0C-7B1E8F0C1D11", name = "Work", isExpanded = true, updatedAt = 100L)
        val services = listOf(
            sampleService(name = "S1", secret = "jbsw-y3dp ehpk 3pxp==", groupId = null),
            sampleService(name = "S2", secret = "AAAABBBBCCCCDDDD", groupId = groupA.id, algorithm = Service.Algorithm.MD5),
            sampleService(name = "S3", secret = "EEEEFFFFGGGGHHHH", groupId = groupA.id),
            sampleService(name = "S4", secret = "IIIIJJJJKKKKLLLL", groupId = null),
            sampleService(name = "Trashed", secret = "TRASHEDSECRET", isDeleted = true),
        )

        val encoded = codec.encode(
            services = services,
            groups = listOf(Group(id = null, name = "Default", isExpanded = true), groupA),
            deleted = null,
            updatedAt = nowMillis,
            deviceId = "3F2B8C1E-7A54-4D0B-9E11-6C5A2F8D9B07",
            deviceName = "Pixel 9",
        )

        encoded.isEncrypted shouldBe false
        encoded.serialized shouldNotContain "\"null\""
        encoded.serialized shouldNotContain ":null"
        encoded.serialized shouldNotContain "\"deleted\""
        encoded.serialized shouldNotContain "Trashed"

        val root = Json.parseToJsonElement(encoded.serialized).jsonObject
        val data = root["data"]!!.jsonObject
        val encodedServices = data["services"]!!.jsonArray
        encodedServices shouldHaveSize 4
        encodedServices[0].jsonObject["secret"]!!.jsonPrimitive.content shouldBe "JBSWY3DPEHPK3PXP"
        encodedServices[0].jsonObject["order"]!!.jsonObject["position"]!!.jsonPrimitive.content shouldBe "0"
        encodedServices[1].jsonObject["order"]!!.jsonObject["position"]!!.jsonPrimitive.content shouldBe "0"
        encodedServices[2].jsonObject["order"]!!.jsonObject["position"]!!.jsonPrimitive.content shouldBe "1"
        encodedServices[3].jsonObject["order"]!!.jsonObject["position"]!!.jsonPrimitive.content shouldBe "1"
        encodedServices[1].jsonObject["otp"]!!.jsonObject["algorithm"]!!.jsonPrimitive.content shouldBe "MD5"
        encodedServices[0].jsonObject["otp"]!!.jsonObject.containsKey("account") shouldBe false
        encodedServices[0].jsonObject["otp"]!!.jsonObject.containsKey("issuer") shouldBe false
        encodedServices[0].jsonObject["otp"]!!.jsonObject.containsKey("link") shouldBe false
    }

    @Test
    fun `encode and decrypt encrypted roundtrip preserves groups, services, and deletion records`() {
        val group = Group(id = "5C2B0A0E-3E61-4B7C-9B0C-7B1E8F0C1D11", name = "Work", isExpanded = false, updatedAt = 500L)
        val deletion = BackupDeletionRecord(
            type = BackupDeletionRecord.Type.Service,
            id = "ada46520482793041314cd7e87a883f8bce78ce24dac252bc3dd91aa52f12732",
            deletedAt = nowMillis - 10_000L,
        )

        val encoded = codec.encode(
            services = listOf(sampleService(name = "WorkMail", secret = "JBSWY3DPEHPK3PXP", groupId = group.id, algorithm = Service.Algorithm.MD5)),
            groups = listOf(group),
            deleted = listOf(deletion),
            updatedAt = nowMillis,
            deviceId = null,
            deviceName = "Pixel",
            password = "pass phrase",
            kdfParams = fastKdf,
        )

        encoded.isEncrypted shouldBe true
        codec.isCurrentFormatJson(encoded.serialized) shouldBe true

        val envelope = codec.decode(encoded.serialized, nowMillis)
        envelope.isEncrypted shouldBe true
        envelope.format shouldBe BackupFormat.Current

        shouldThrow<DecryptWrongPassword> {
            codec.decrypt(encoded.serialized, nowMillis, password = "wrong")
        }

        val decrypted = codec.decrypt(encoded.serialized, nowMillis, password = "pass phrase")
        decrypted.snapshot.isEncrypted shouldBe false
        decrypted.snapshot.groups shouldHaveSize 1
        decrypted.snapshot.services shouldHaveSize 1
        decrypted.snapshot.services.first().algorithm shouldBe Service.Algorithm.MD5
        decrypted.snapshot.deleted shouldHaveSize 1
        decrypted.snapshot.deleted.first().id shouldBe deletion.id
    }

    @Test
    fun `decode handles case-insensitive enums, Blue color alias, orphan groupId, and UUID case`() {
        val raw = """
            {
              "metadata": {
                "schemaVersion": 5,
                "appOrigin": "IOS",
                "appVersionCode": 60006,
                "appVersionName": "6.0.6",
                "updatedAt": $nowMillis
              },
              "data": {
                "services": [
                  {
                    "name": "CaseTest",
                    "secret": "jbsw y3dp",
                    "order": { "position": 0 },
                    "otp": {
                      "algorithm": "md5",
                      "tokenType": "totp",
                      "source": "link"
                    },
                    "updatedAt": 1000,
                    "badge": { "color": "blue" },
                    "icon": {
                      "selected": "label",
                      "label": { "text": "CT", "backgroundColor": "BLUE" },
                      "iconCollection": { "id": "a5b3fb65-4ec5-43e6-8ec1-49e24ca9e7ad" }
                    },
                    "groupId": "5c2b0a0e-3e61-4b7c-9b0c-7b1e8f0c1d11"
                  },
                  {
                    "name": "Orphan",
                    "secret": "ZZZZYYYY",
                    "order": { "position": 0 },
                    "otp": { "source": "manual" },
                    "updatedAt": 1000,
                    "icon": {
                      "selected": "iconcollection",
                      "iconCollection": { "id": "a5b3fb65-4ec5-43e6-8ec1-49e24ca9e7ad" }
                    },
                    "groupId": "00000000-0000-0000-0000-000000000000"
                  }
                ],
                "groups": [
                  {
                    "id": "5C2B0A0E-3E61-4B7C-9B0C-7B1E8F0C1D11",
                    "name": "Work",
                    "isExpanded": true,
                    "updatedAt": 1000
                  }
                ],
                "deleted": [
                  { "type": "unknown", "id": "abc", "deletedAt": $nowMillis },
                  { "type": "SERVICE", "id": "AAAA", "deletedAt": ${nowMillis - 5_000L} },
                  { "type": "service", "id": "aaaa", "deletedAt": ${nowMillis - 1_000L} },
                  { "type": "group", "id": "OLD", "deletedAt": ${nowMillis - BackupCodec.TombstoneTtlMillis - 10_000L} }
                ]
              }
            }
        """.trimIndent()

        val snapshot = codec.decode(raw, nowMillis)
        snapshot.groups shouldHaveSize 1
        snapshot.services shouldHaveSize 2

        val caseTest = snapshot.services.first { it.name == "CaseTest" }
        caseTest.secret shouldBe "JBSWY3DP"
        caseTest.algorithm shouldBe Service.Algorithm.MD5
        caseTest.authType shouldBe Service.AuthType.TOTP
        caseTest.source shouldBe Service.Source.Link
        caseTest.imageType shouldBe Service.ImageType.Label
        caseTest.labelColor shouldBe Service.Tint.LightBlue
        caseTest.badgeColor shouldBe Service.Tint.LightBlue
        caseTest.groupId shouldBe "5C2B0A0E-3E61-4B7C-9B0C-7B1E8F0C1D11"

        val orphan = snapshot.services.first { it.name == "Orphan" }
        orphan.groupId shouldBe null

        snapshot.deleted shouldHaveSize 1
        snapshot.deleted.first().id shouldBe "aaaa"
        snapshot.deleted.first().deletedAt shouldBe nowMillis - 1_000L
    }

    @Test
    fun `decode rejects schemaVersion greater than 5 and invalid variants`() {
        val futureSchema = """{"metadata":{"schemaVersion":6,"appOrigin":"ios","appVersionCode":1,"appVersionName":"7.0","updatedAt":1},"data":{"services":[],"groups":[]}}"""
        val error = shouldThrow<UnsupportedBackupSchemaException> {
            codec.decode(futureSchema, nowMillis)
        }
        error.fileSchemaVersion shouldBe 6

        val bothPresent = """{"metadata":{"schemaVersion":5,"appOrigin":"ios","appVersionCode":1,"appVersionName":"6.0","updatedAt":1},"data":{"services":[],"groups":[]},"encryptedData":"abc"}"""
        shouldThrow<IllegalArgumentException> {
            codec.decode(bothPresent, nowMillis)
        }

        val missingEncryption = """{"metadata":{"schemaVersion":5,"appOrigin":"ios","appVersionCode":1,"appVersionName":"6.0","updatedAt":1},"encryptedData":"abc"}"""
        shouldThrow<IllegalArgumentException> {
            codec.decode(missingEncryption, nowMillis)
        }
    }

    @Test
    fun `decode handles real iOS v5 plain quirks and every service generates OTP codes`() {
        val raw = """
            {
              "metadata": {
                "appVersionCode": 60006,
                "updatedAt": 1798744114105,
                "appVersionName": "6.0.6",
                "schemaVersion": 5,
                "appOrigin": "ios"
              },
              "data": {
                "groups": [],
                "services": [
                  {
                    "otp": { "digits": 8, "counter": 1, "tokenType": "HOTP", "algorithm": "SHA384", "issuer": "HotpIssuer", "period": 30, "account": "user@example.com", "source": "Link" },
                    "name": "HotpService",
                    "order": { "position": 0 },
                    "secret": "JBSWY3DPEHPK3PXP",
                    "updatedAt": 1796406279274,
                    "icon": { "iconCollection": { "id": "88639AF3-E04B-45B6-926D-F7791998B823" }, "selected": "Label", "label": { "backgroundColor": "Green", "text": "HS" } },
                    "serviceTypeID": "F79B5297-C5BA-499D-B91B-00ECA37DA6BB",
                    "badge": { "color": "LightBlue" }
                  },
                  {
                    "otp": { "digits": 6, "tokenType": "TOTP", "counter": 0, "algorithm": "SHA1", "period": 30, "account": "", "source": "Manual" },
                    "name": "TotpEmptyAccount",
                    "order": { "position": 1 },
                    "secret": "JBSWY3DPEHPK3PXP",
                    "updatedAt": 1796938506682,
                    "icon": { "label": { "text": "TE", "backgroundColor": "Indigo" }, "iconCollection": { "id": "5BEFD7AE-B6AE-481B-863E-22783C95A493" }, "selected": "IconCollection" },
                    "badge": { "color": "Default" }
                  },
                  {
                    "otp": { "digits": 5, "tokenType": "STEAM", "counter": 0, "algorithm": "SHA384", "issuer": "SteamIssuer", "period": 30, "source": "Manual" },
                    "name": "SteamSha384",
                    "order": { "position": 2 },
                    "secret": "JBSWY3DPEHPK3PXP",
                    "updatedAt": 1796379328834,
                    "icon": { "iconCollection": { "id": "D4933CE4-1942-416A-AEA0-97E802B741CC" }, "selected": "IconCollection", "label": { "backgroundColor": "Purple", "text": "ST" } },
                    "serviceTypeID": "80FFDC39-F0BA-40A1-826A-0AFB5084F8A0",
                    "badge": { "color": "Default" }
                  },
                  {
                    "otp": { "digits": 7, "counter": 0, "tokenType": "TOTP", "algorithm": "MD5", "issuer": "Md5Issuer", "period": 90, "account": "md5@example.com", "source": "Manual" },
                    "name": "Md5Totp90",
                    "order": { "position": 3 },
                    "secret": "JBSWY3DPEHPK3PXP",
                    "updatedAt": 1796379328849,
                    "icon": { "iconCollection": { "id": "DA353611-99CC-41A0-B01C-280843D9C9B8" }, "selected": "IconCollection", "label": { "backgroundColor": "LightBlue", "text": "MD" } },
                    "serviceTypeID": "0F80C3FB-86D2-42CD-8C59-059A35B5083D",
                    "badge": { "color": "Default" }
                  },
                  {
                    "otp": { "digits": 6, "tokenType": "TOTP", "counter": 0, "link": "otpauth://totp/test@example.com?secret=[hidden]", "algorithm": "SHA1", "period": 30, "account": "test@example.com", "source": "Link" },
                    "name": "HiddenSecretLink",
                    "order": { "position": 4 },
                    "secret": "JBSWY3DPEHPK3PXP",
                    "updatedAt": 1797282174188,
                    "icon": { "label": { "text": "HS", "backgroundColor": "Yellow" }, "iconCollection": { "id": "A5B3FB65-4EC5-43E6-8EC1-49E24CA9E7AD" }, "selected": "Label" },
                    "badge": { "color": "Default" }
                  }
                ]
              }
            }
        """.trimIndent()

        val snapshot = codec.decode(raw, nowMillis)
        snapshot.isEncrypted shouldBe false
        snapshot.services shouldHaveSize 5

        val hotp = snapshot.services.first { it.name == "HotpService" }
        hotp.hotpCounter shouldBe 1
        hotp.serviceTypeId shouldBe "f79b5297-c5ba-499d-b91b-00eca37da6bb"
        hotp.iconCollectionId shouldBe "88639af3-e04b-45b6-926d-f7791998b823"

        val totp = snapshot.services.first { it.name == "TotpEmptyAccount" }
        totp.info shouldBe null
        totp.hotpCounter shouldBe null
        totp.badgeColor shouldBe Service.Tint.Default
        totp.iconCollectionId shouldBe "5befd7ae-b6ae-481b-863e-22783c95a493"

        val steam = snapshot.services.first { it.name == "SteamSha384" }
        steam.hotpCounter shouldBe null
        steam.serviceTypeId shouldBe "80ffdc39-f0ba-40a1-826a-0afb5084f8a0"

        val md5 = snapshot.services.first { it.name == "Md5Totp90" }
        md5.hotpCounter shouldBe null
        md5.algorithm shouldBe Service.Algorithm.MD5
        md5.period shouldBe 90
        md5.digits shouldBe 7

        val hiddenLink = snapshot.services.first { it.name == "HiddenSecretLink" }
        hiddenLink.link shouldBe "otpauth://totp/test@example.com?secret=[hidden]"
        hiddenLink.iconCollectionId shouldBe "a5b3fb65-4ec5-43e6-8ec1-49e24ca9e7ad"

        val timeProvider: TimeProvider = mockk {
            every { realCurrentTime() } returns 1_798_744_114_105L
        }
        val codeGenerator = ServiceCodeGenerator(timeProvider)
        snapshot.services.forEach { service ->
            val generated = codeGenerator.generate(service)
            generated.code!!.current.isNotBlank() shouldBe true
        }
    }

    @Test
    fun `decode handles iOS v5 encrypted envelope structure and rejects wrong password`() {
        val raw = """
            {
              "encryptedData": "q83vEjRWeJCrze8SNFZ4kKq7zN0=",
              "metadata": {
                "updatedAt": 1798744098159,
                "appOrigin": "ios",
                "schemaVersion": 5,
                "appVersionCode": 60006,
                "encryption": {
                  "salt": "q83vEjRWeJCrze8SNFZ4kA==",
                  "nonce": "AAECAwQFBgcICQoL",
                  "cipher": "aes-256-gcm",
                  "kdf": {
                    "iterations": 1,
                    "memoryKiB": 8192,
                    "keyLength": 32,
                    "version": 19,
                    "algorithm": "argon2id",
                    "parallelism": 1
                  }
                },
                "appVersionName": "6.0.6"
              }
            }
        """.trimIndent()

        codec.isCurrentFormatJson(raw) shouldBe true
        val envelope = codec.decode(raw, nowMillis)
        envelope.isEncrypted shouldBe true
        envelope.format shouldBe BackupFormat.Current
        envelope.schemaVersion shouldBe 5

        shouldThrow<DecryptWrongPassword> {
            codec.decrypt(raw, nowMillis, password = "wrong-password")
        }
    }

    @Test
    fun `isCurrentFormatJson returns false when metadata has no schemaVersion`() {
        codec.isCurrentFormatJson("""{"metadata":{}}""") shouldBe false
        codec.isCurrentFormatJson("""{"metadata":{"schemaVersion":4}}""") shouldBe false
    }

    @Test
    fun `future schemaVersion with changed fields is routed and throws UnsupportedBackupSchemaException`() {
        val futureJson = """{"metadata":{"schemaVersion":6,"futureField":true},"payload":"opaque"}"""

        codec.isCurrentFormatJson(futureJson) shouldBe true
        val exception = shouldThrow<UnsupportedBackupSchemaException> {
            codec.decode(futureJson, nowMillis)
        }
        exception.fileSchemaVersion shouldBe 6
        exception.maxSupportedVersion shouldBe BackupSnapshot.CurrentSchema
    }
}