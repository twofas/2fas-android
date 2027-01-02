// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.local.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class RemoteBackupStatusEntity(
    @SerialName("syncProvider")
    val syncProvider: SyncProvider = SyncProvider.GOOGLE_DRIVE,
    @SerialName("state")
    val state: State = State.NOT_CONFIGURED,
    @SerialName("account")
    val account: String? = null,
    @SerialName("lastSyncMillis")
    val lastSyncMillis: Long = 0,
    @SerialName("schemaVersion")
    val schemaVersion: Int?,
    @SerialName("reference")
    val reference: String? = null,
    @SerialName("isEncrypted")
    val isEncrypted: Boolean = false,
) {
    enum class SyncProvider {
        GOOGLE_DRIVE,
    }

    enum class State {
        NOT_CONFIGURED,
        NOT_ACTIVE,
        ACTIVE,
    }
}