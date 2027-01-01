// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.cipher.di

import com.twofasapp.cipher.backup.BackupCipher
import com.twofasapp.cipher.backup.BackupCipherImpl
import com.twofasapp.cipher.backup.argon2.Argon2BackupCipher
import com.twofasapp.cipher.backup.argon2.Argon2BackupCipherImpl
import com.twofasapp.cipher.backup.argon2.internal.Argon2KeyGenerator
import com.twofasapp.cipher.backup.argon2.internal.Argon2KeyGeneratorImpl
import com.twofasapp.cipher.backup.internal.BackupKeyGenerator
import com.twofasapp.cipher.backup.internal.BackupKeyGeneratorPbkdf
import com.twofasapp.cipher.backup.internal.BackupSaltGenerator
import com.twofasapp.cipher.backup.internal.BackupSaltGeneratorRandom
import com.twofasapp.cipher.internal.CipherAes
import com.twofasapp.common.di.KoinModule
import org.koin.core.module.Module
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

class CipherModule : KoinModule {
    override fun provide(): Module = module {
        // Shared
        singleOf(::CipherAes)

        // Backup v4 (Legacy)
        singleOf(::BackupKeyGeneratorPbkdf) { bind<BackupKeyGenerator>() }
        singleOf(::BackupSaltGeneratorRandom) { bind<BackupSaltGenerator>() }
        singleOf(::BackupCipherImpl) { bind<BackupCipher>() }

        // Backup (Argon2id)
        singleOf(::Argon2KeyGeneratorImpl) { bind<Argon2KeyGenerator>() }
        singleOf(::Argon2BackupCipherImpl) { bind<Argon2BackupCipher>() }
    }
}