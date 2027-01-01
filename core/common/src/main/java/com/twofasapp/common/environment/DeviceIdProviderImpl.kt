// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.common.environment

import com.twofasapp.common.storage.DataStoreOwner
import com.twofasapp.common.storage.stringPrefNullable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.UUID

internal class DeviceIdProviderImpl(
    dataStoreOwner: DataStoreOwner,
) : DeviceIdProvider, DataStoreOwner by dataStoreOwner {

    private val deviceIdPref by stringPrefNullable(name = "deviceId", encrypted = false)
    private val mutex = Mutex()

    override suspend fun getDeviceId(): String = mutex.withLock {
        val existing = deviceIdPref.get()
        if (existing != null && existing.isCanonicalUuid()) {
            return@withLock existing
        }

        val generated = UUID.randomUUID().toString().uppercase(Locale.US)
        deviceIdPref.set(generated)
        generated
    }

    private fun String.isCanonicalUuid(): Boolean {
        if (!UuidRegex.matches(this)) return false
        return runCatching { UUID.fromString(this) }.isSuccess
    }

    private companion object {
        val UuidRegex = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    }
}