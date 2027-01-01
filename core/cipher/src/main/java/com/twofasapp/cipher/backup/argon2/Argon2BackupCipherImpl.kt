// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package com.twofasapp.cipher.backup.argon2

import com.twofasapp.cipher.backup.argon2.internal.Argon2KeyGenerator
import com.twofasapp.cipher.internal.CipherAes
import java.security.Key
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64

internal class Argon2BackupCipherImpl(
    private val cipherAes: CipherAes,
    private val keyGenerator: Argon2KeyGenerator,
) : Argon2BackupCipher {

    private val secureRandom = SecureRandom()

    override fun encrypt(
        plaintext: String,
        schemaVersion: Int,
        password: String?,
        keyEncoded: String?,
        saltBase64: String?,
        kdfParams: Argon2KdfParams,
    ): Argon2BackupEncrypted {
        kdfParams.validate()

        val saltBytes: ByteArray
        val secretKey: Key

        when {
            password != null -> {
                saltBytes = randomBytes(SaltLengthBytes)
                secretKey = generateKey(password, saltBytes, kdfParams)
            }

            keyEncoded != null && saltBase64 != null -> {
                secretKey = createSecretKey(keyEncoded)
                saltBytes = decodeSalt(saltBase64)
            }

            else -> throw InvalidEncryptionParamsException("No encryption method provided")
        }

        val nonceBytes = randomBytes(NonceLengthBytes)
        val ciphertextAndTag = cipherAes.encryptWithNonceAndAad(
            key = secretKey,
            nonce = nonceBytes,
            data = plaintext.toByteArray(Charsets.UTF_8),
            aad = aad(schemaVersion),
        )

        return Argon2BackupEncrypted(
            encryptedDataBase64 = Base64.Default.encode(ciphertextAndTag),
            cipher = Argon2BackupCipher.CipherAes256Gcm,
            kdfParams = kdfParams.copy(algorithm = Argon2KdfParams.SupportedAlgorithm),
            saltBase64 = Base64.Default.encode(saltBytes),
            nonceBase64 = Base64.Default.encode(nonceBytes),
            keyEncoded = Base64.Default.encode(secretKey.encoded),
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
        if (!cipherName.equals(Argon2BackupCipher.CipherAes256Gcm, ignoreCase = true)) {
            throw InvalidEncryptionParamsException("Unsupported cipher: $cipherName")
        }

        kdfParams.validate()

        val ciphertext = decodeBase64Strict(encryptedDataBase64, "encryptedData")
        if (ciphertext.size < GcmTagLengthBytes) {
            throw InvalidEncryptionParamsException("Encrypted data too short")
        }

        val saltBytes = decodeSalt(saltBase64)

        val nonceBytes = decodeBase64Strict(nonceBase64, "nonce")
        if (nonceBytes.size != NonceLengthBytes) {
            throw InvalidEncryptionParamsException("Invalid nonce length: ${nonceBytes.size}")
        }

        val secretKey = when {
            password != null -> generateKey(password, saltBytes, kdfParams)
            keyEncoded != null -> createSecretKey(keyEncoded)
            else -> throw InvalidEncryptionParamsException("No decryption method provided")
        }

        val plaintextBytes = cipherAes.decryptWithAad(
            key = secretKey,
            nonce = nonceBytes,
            data = ciphertext,
            aad = aad(schemaVersion),
        )

        return Argon2BackupDecrypted(
            plaintext = plaintextBytes.toString(Charsets.UTF_8),
            keyEncoded = Base64.Default.encode(secretKey.encoded),
            saltBase64 = Base64.Default.encode(saltBytes),
            kdfParams = kdfParams.copy(algorithm = Argon2KdfParams.SupportedAlgorithm),
        )
    }

    override fun verifyPasswordAgainstCachedKey(
        password: String,
        saltBase64: String,
        kdfParams: Argon2KdfParams,
        expectedKeyEncoded: String,
    ): Boolean {
        return try {
            kdfParams.validate()
            val saltBytes = decodeSalt(saltBase64)
            val expectedKey = createSecretKey(expectedKeyEncoded).encoded
            val derivedKey = generateKey(password, saltBytes, kdfParams)

            MessageDigest.isEqual(derivedKey.encoded, expectedKey)
        } catch (_: Exception) {
            false
        }
    }

    internal fun normalizePassword(password: String): ByteArray {
        return Normalizer.normalize(password, Normalizer.Form.NFKD).toByteArray(Charsets.UTF_8)
    }

    internal fun aad(schemaVersion: Int): ByteArray {
        return "2fas.exchange.v$schemaVersion".toByteArray(Charsets.UTF_8)
    }

    private fun generateKey(password: String, saltBytes: ByteArray, kdfParams: Argon2KdfParams): Key {
        return keyGenerator.generate(
            passwordBytes = normalizePassword(password),
            salt = saltBytes,
            iterations = kdfParams.iterations,
            memoryKiB = kdfParams.memoryKiB,
            parallelism = kdfParams.parallelism,
            keyLength = kdfParams.keyLength,
        )
    }

    private fun createSecretKey(keyEncoded: String): Key {
        val keyBytes = decodeBase64Strict(keyEncoded, "key")
        if (keyBytes.size != KeyLengthBytes) {
            throw InvalidEncryptionParamsException("Invalid cached key length: ${keyBytes.size}")
        }
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun decodeSalt(saltBase64: String): ByteArray {
        val saltBytes = decodeBase64Strict(saltBase64, "salt")
        if (saltBytes.isEmpty()) {
            throw InvalidEncryptionParamsException("Salt must not be empty")
        }
        return saltBytes
    }

    private fun randomBytes(size: Int): ByteArray {
        return ByteArray(size).also { secureRandom.nextBytes(it) }
    }

    private fun decodeBase64Strict(value: String, fieldName: String): ByteArray {
        return try {
            Base64.Default.decode(value)
        } catch (_: IllegalArgumentException) {
            throw InvalidEncryptionParamsException("Invalid Base64 in $fieldName")
        }
    }

    private companion object {
        const val SaltLengthBytes = 16
        const val NonceLengthBytes = 12
        const val KeyLengthBytes = 32
        const val GcmTagLengthBytes = 16
    }
}