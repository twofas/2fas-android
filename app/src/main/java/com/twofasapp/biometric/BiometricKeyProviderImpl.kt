// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.biometric

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import com.twofasapp.common.logger.Flog
import com.twofasapp.feature.security.biometric.BiometricAvailability
import com.twofasapp.feature.security.biometric.BiometricCipherResult
import com.twofasapp.feature.security.biometric.BiometricKeyProvider
import com.twofasapp.feature.security.biometric.BiometricKeyState
import java.security.InvalidAlgorithmParameterException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

internal class BiometricKeyProviderImpl(
    private val context: Context,
) : BiometricKeyProvider {

    companion object {
        private const val KeyStoreProvider = "AndroidKeyStore"
        private const val KeyAlias = "BiometricKey"
    }

    override fun getAvailability(): BiometricAvailability {
        return when (canAuthenticate()) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.Available
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NotEnrolled
            else -> BiometricAvailability.Unavailable
        }
    }

    override fun validateActiveBiometrics(): BiometricKeyState {
        return when (canAuthenticate()) {
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED,
            -> BiometricKeyState.Invalidated

            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED,
            BiometricManager.BIOMETRIC_STATUS_UNKNOWN,
            -> BiometricKeyState.TemporarilyUnavailable

            BiometricManager.BIOMETRIC_SUCCESS -> {
                try {
                    val secretKey = loadExistingSecretKey() ?: return BiometricKeyState.Invalidated
                    initEncryptCipher(secretKey)
                    BiometricKeyState.Valid
                } catch (e: KeyPermanentlyInvalidatedException) {
                    Flog.persist(tag = "Biometric", message = "Key permanently invalidated")
                    BiometricKeyState.Invalidated
                } catch (e: Exception) {
                    Flog.persist(tag = "Biometric", message = "Validate key failed (${e::class.simpleName})")
                    BiometricKeyState.TemporarilyUnavailable
                }
            }

            else -> BiometricKeyState.TemporarilyUnavailable
        }
    }

    override fun prepareCipherForSetup(): BiometricCipherResult {
        when (getAvailability()) {
            BiometricAvailability.NotEnrolled -> return BiometricCipherResult.NotEnrolled
            BiometricAvailability.Unavailable -> return BiometricCipherResult.Unavailable
            BiometricAvailability.Available -> Unit
        }

        return try {
            deleteSecretKey()
            val secretKey = generateSecretKey()
            BiometricCipherResult.Ready(initEncryptCipher(secretKey))
        } catch (e: InvalidAlgorithmParameterException) {
            Flog.persist(tag = "Biometric", message = "Create key failed (${e::class.simpleName})")
            if (e.cause is IllegalStateException) {
                BiometricCipherResult.NotEnrolled
            } else {
                BiometricCipherResult.Error
            }
        } catch (e: Exception) {
            Flog.persist(tag = "Biometric", message = "Prepare setup cipher failed (${e::class.simpleName})")
            BiometricCipherResult.Error
        }
    }

    override fun prepareCipherForAuth(): BiometricCipherResult {
        when (canAuthenticate()) {
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED,
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED,
            -> return BiometricCipherResult.Invalidated

            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED,
            BiometricManager.BIOMETRIC_STATUS_UNKNOWN,
            -> return BiometricCipherResult.Unavailable

            BiometricManager.BIOMETRIC_SUCCESS -> Unit
            else -> return BiometricCipherResult.Unavailable
        }

        return try {
            val secretKey = loadExistingSecretKey()
            if (secretKey == null) {
                Flog.persist(tag = "Biometric", message = "Key missing during auth")
                return BiometricCipherResult.Invalidated
            }
            BiometricCipherResult.Ready(initEncryptCipher(secretKey))
        } catch (e: KeyPermanentlyInvalidatedException) {
            Flog.persist(tag = "Biometric", message = "Key permanently invalidated during auth")
            BiometricCipherResult.Invalidated
        } catch (e: Exception) {
            Flog.persist(tag = "Biometric", message = "Prepare auth cipher failed (${e::class.simpleName})")
            BiometricCipherResult.Error
        }
    }

    override fun deleteSecretKey() {
        try {
            val keyStore = KeyStore.getInstance(KeyStoreProvider)
            keyStore.load(null)
            if (keyStore.containsAlias(KeyAlias)) {
                Flog.persist(tag = "Biometric", message = "Delete key")
                keyStore.deleteEntry(KeyAlias)
            }
        } catch (e: Exception) {
            Flog.persist(tag = "Biometric", message = "Delete key failed (${e::class.simpleName})")
        }
    }

    private fun canAuthenticate(): Int {
        return BiometricManager.from(context).canAuthenticate(Authenticators.BIOMETRIC_STRONG)
    }

    private fun loadExistingSecretKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(KeyStoreProvider)
        keyStore.load(null)
        if (!keyStore.containsAlias(KeyAlias)) return null
        return keyStore.getKey(KeyAlias, null) as? SecretKey
    }

    private fun generateSecretKey(): SecretKey {
        Flog.persist(tag = "Biometric", message = "Creating new key")

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KeyStoreProvider,
        )

        val keyGenParameterSpec = KeyGenParameterSpec.Builder(
            KeyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    setInvalidatedByBiometricEnrollment(true)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                }
            }
            .build()

        keyGenerator.init(keyGenParameterSpec)
        return keyGenerator.generateKey()
    }

    private fun initEncryptCipher(secretKey: SecretKey): Cipher {
        val cipher = Cipher.getInstance(BiometricKeyProvider.TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        return cipher
    }
}