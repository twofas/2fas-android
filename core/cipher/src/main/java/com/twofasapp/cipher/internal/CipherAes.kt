// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.cipher.internal

import java.security.Key
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

internal class CipherAes {

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }

    fun encrypt(key: Key, data: ByteArray): CipherEncryptData {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(data)

        return CipherEncryptData(
            data = encrypted,
            iv = iv,
        )
    }

    fun decrypt(key: Key, iv: ByteArray, data: ByteArray): CipherDecryptData {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(128, iv)
        cipher.init(Cipher.DECRYPT_MODE, key, spec)
        val decrypted = cipher.doFinal(data)

        return CipherDecryptData(data = decrypted)
    }

    fun encryptWithNonceAndAad(key: Key, nonce: ByteArray, data: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(128, nonce)
        cipher.init(Cipher.ENCRYPT_MODE, key, spec)
        cipher.updateAAD(aad)
        return cipher.doFinal(data)
    }

    fun decryptWithAad(key: Key, nonce: ByteArray, data: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(128, nonce)
        cipher.init(Cipher.DECRYPT_MODE, key, spec)
        cipher.updateAAD(aad)
        return cipher.doFinal(data)
    }
}