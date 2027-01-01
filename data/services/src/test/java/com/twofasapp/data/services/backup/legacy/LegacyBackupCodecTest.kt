// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2027 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup.legacy

import com.twofasapp.cipher.backup.BackupCipher
import com.twofasapp.cipher.backup.BackupDecrypted
import com.twofasapp.common.environment.AppBuild
import com.twofasapp.data.services.exceptions.DecryptWrongPassword
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class LegacyBackupCodecTest {

    private val appBuild: AppBuild = mockk {
        every { versionCode } returns 100
        every { versionName } returns "6.1.0"
    }
    private val backupCipher: BackupCipher = mockk(relaxed = true)
    private val codec = LegacyBackupCodec(
        appBuild = appBuild,
        backupCipher = backupCipher,
    )

    private val encryptedV4Json = """
        {
          "services": [],
          "groups": [],
          "updatedAt": 1000,
          "schemaVersion": 4,
          "appVersionCode": 100,
          "appVersionName": "6.1.0",
          "appOrigin": "android",
          "servicesEncrypted": "svc:salt:iv",
          "reference": "ref:salt:iv"
        }
    """.trimIndent()

    @Test
    fun `decrypt throws DecryptWrongPassword for whitespace-only password without calling cipher`() {
        shouldThrow<DecryptWrongPassword> {
            codec.decrypt(rawJson = encryptedV4Json, password = "   ")
        }

        verify(exactly = 0) { backupCipher.decrypt(any(), any(), any(), any()) }
    }

    @Test
    fun `decrypt trims password before calling cipher`() {
        every {
            backupCipher.decrypt(any(), any(), "Test123", null)
        } returns BackupDecrypted(
            reference = "2fas_reference",
            services = "[]",
        )

        val result = codec.decrypt(rawJson = encryptedV4Json, password = "  Test123  ")

        result.snapshot.services shouldBe emptyList()
        verify(exactly = 1) { backupCipher.decrypt(any(), any(), "Test123", null) }
    }
}