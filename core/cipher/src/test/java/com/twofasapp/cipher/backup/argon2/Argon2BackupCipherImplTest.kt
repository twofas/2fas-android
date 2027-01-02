// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.cipher.backup.argon2

import com.twofasapp.cipher.backup.argon2.internal.Argon2KeyGenerator
import com.twofasapp.cipher.internal.CipherAes
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Test
import java.security.Key
import javax.crypto.AEADBadTagException
import javax.crypto.spec.SecretKeySpec

class Argon2BackupCipherImplTest {

    private val testKeyGenerator = object : Argon2KeyGenerator {
        override fun generate(
            passwordBytes: ByteArray,
            salt: ByteArray,
            iterations: Int,
            memoryKiB: Int,
            parallelism: Int,
            keyLength: Int,
        ): Key {
            val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withIterations(iterations)
                .withMemoryAsKB(memoryKiB)
                .withParallelism(parallelism)
                .withSalt(salt)
                .build()
            val generator = Argon2BytesGenerator()
            generator.init(params)
            val output = ByteArray(keyLength)
            generator.generateBytes(passwordBytes, output)
            return SecretKeySpec(output, "AES")
        }
    }

    private val cipher = Argon2BackupCipherImpl(
        cipherAes = CipherAes(),
        keyGenerator = testKeyGenerator,
    )

    private val fastKdfParams = Argon2KdfParams(
        iterations = 1,
        memoryKiB = 8_192,
        parallelism = 1,
        keyLength = 32,
    )

    @Test
    fun `encrypt and decrypt roundtrip succeeds with NFKD normalization and untrimmed spaces`() {
        val plaintext = """{"services":[],"groups":[]}"""
        // "e\u0301" (NFD/NFKD decomposed) vs "\u00e9" (NFC composed) + leading/trailing spaces
        val passwordComposed = "  caf\u00e9  "
        val passwordDecomposed = "  cafe\u0301  "

        val encrypted = cipher.encrypt(
            plaintext = plaintext,
            schemaVersion = 5,
            password = passwordComposed,
            kdfParams = fastKdfParams,
        )

        val decrypted = cipher.decrypt(
            encryptedDataBase64 = encrypted.encryptedDataBase64,
            cipherName = encrypted.cipher,
            kdfParams = encrypted.kdfParams,
            saltBase64 = encrypted.saltBase64,
            nonceBase64 = encrypted.nonceBase64,
            schemaVersion = 5,
            password = passwordDecomposed,
        )

        decrypted.plaintext shouldBe plaintext
        decrypted.keyEncoded shouldBe encrypted.keyEncoded

        // Trimmed password must NOT match!
        shouldThrow<AEADBadTagException> {
            cipher.decrypt(
                encryptedDataBase64 = encrypted.encryptedDataBase64,
                cipherName = encrypted.cipher,
                kdfParams = encrypted.kdfParams,
                saltBase64 = encrypted.saltBase64,
                nonceBase64 = encrypted.nonceBase64,
                schemaVersion = 5,
                password = "caf\u00e9",
            )
        }
    }

    @Test
    fun `encrypt with cached key produces fresh nonce and decrypts cleanly`() {
        val first = cipher.encrypt(
            plaintext = """{"a":1}""",
            schemaVersion = 5,
            password = "secret",
            kdfParams = fastKdfParams,
        )
        val second = cipher.encrypt(
            plaintext = """{"a":2}""",
            schemaVersion = 5,
            keyEncoded = first.keyEncoded,
            saltBase64 = first.saltBase64,
            kdfParams = first.kdfParams,
        )

        second.nonceBase64 shouldNotBe first.nonceBase64
        second.saltBase64 shouldBe first.saltBase64

        val decrypted = cipher.decrypt(
            encryptedDataBase64 = second.encryptedDataBase64,
            cipherName = second.cipher,
            kdfParams = second.kdfParams,
            saltBase64 = second.saltBase64,
            nonceBase64 = second.nonceBase64,
            schemaVersion = 5,
            password = "secret",
        )
        decrypted.plaintext shouldBe """{"a":2}"""
    }

    @Test
    fun `decrypt fails with AEADBadTagException when schemaVersion AAD is altered`() {
        val encrypted = cipher.encrypt(
            plaintext = """{"services":[],"groups":[]}""",
            schemaVersion = 5,
            password = "password",
            kdfParams = fastKdfParams,
        )

        shouldThrow<AEADBadTagException> {
            cipher.decrypt(
                encryptedDataBase64 = encrypted.encryptedDataBase64,
                cipherName = encrypted.cipher,
                kdfParams = encrypted.kdfParams,
                saltBase64 = encrypted.saltBase64,
                nonceBase64 = encrypted.nonceBase64,
                schemaVersion = 6,
                password = "password",
            )
        }
    }

    @Test
    fun `rejects out-of-range Argon2id parameters before running KDF`() {
        val tooMuchMemory = fastKdfParams.copy(memoryKiB = 2_000_000)
        val tooLittleMemory = fastKdfParams.copy(memoryKiB = 4_096)
        val badIterations = fastKdfParams.copy(iterations = 65)
        val badParallelism = fastKdfParams.copy(parallelism = 17)
        val badVersion = fastKdfParams.copy(version = 16)
        val badKeyLength = fastKdfParams.copy(keyLength = 16)

        listOf(tooMuchMemory, tooLittleMemory, badIterations, badParallelism, badVersion, badKeyLength).forEach { invalid ->
            shouldThrow<InvalidEncryptionParamsException> {
                cipher.decrypt(
                    encryptedDataBase64 = "AAAAAAAAAAAAAAAAAAAAAA==",
                    cipherName = Argon2BackupCipher.CipherAes256Gcm,
                    kdfParams = invalid,
                    saltBase64 = "q83vEjRWeJCrze8SNFZ4kA==",
                    nonceBase64 = "AAECAwQFBgcICQoL",
                    schemaVersion = 5,
                    password = "password",
                )
            }
        }
    }

    @Test
    fun `verifyPasswordAgainstCachedKey returns true for matching password and false otherwise`() {
        val encrypted = cipher.encrypt(
            plaintext = """{}""",
            schemaVersion = 5,
            password = "my pass",
            kdfParams = fastKdfParams,
        )

        cipher.verifyPasswordAgainstCachedKey(
            password = "my pass",
            saltBase64 = encrypted.saltBase64,
            kdfParams = encrypted.kdfParams,
            expectedKeyEncoded = encrypted.keyEncoded,
        ) shouldBe true

        cipher.verifyPasswordAgainstCachedKey(
            password = "wrong pass",
            saltBase64 = encrypted.saltBase64,
            kdfParams = encrypted.kdfParams,
            expectedKeyEncoded = encrypted.keyEncoded,
        ) shouldBe false
    }
}