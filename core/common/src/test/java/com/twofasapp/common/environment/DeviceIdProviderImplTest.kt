// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.common.environment

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.twofasapp.common.storage.DataStoreOwner
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeviceIdProviderImplTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createProvider(fileName: String): DeviceIdProviderImpl {
        val dataStore = PreferenceDataStoreFactory.create(
            produceFile = { tempFolder.newFile(fileName) },
        )
        val owner = object : DataStoreOwner {
            override val dataStore = dataStore
            override val json = Json { ignoreUnknownKeys = true }
        }
        return DeviceIdProviderImpl(owner)
    }

    @Test
    fun `generates canonical UUID once and returns same value on subsequent calls`() = runTest {
        val provider = createProvider("device_id_test.preferences_pb")

        val first = provider.getDeviceId()
        val second = provider.getDeviceId()

        first shouldMatch Regex("^[0-9A-F]{8}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{12}$")
        second shouldBe first
    }
}