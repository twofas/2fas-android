// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.domain

import com.twofasapp.common.domain.Service

data class BackupSnapshot(
    val schemaVersion: Int,
    val appVersionCode: Int = 0,
    val updatedAt: Long = 0L,
    val isEncrypted: Boolean = false,
    val services: List<Service> = emptyList(),
    val groups: List<Group> = emptyList(),
    val deleted: List<BackupDeletionRecord> = emptyList(),
    internal val rawEncryptedContent: String? = null,
) {
    internal val format: BackupFormat
        get() = if (schemaVersion < CurrentSchema) BackupFormat.Legacy else BackupFormat.Current

    companion object {
        const val CurrentSchema = 5

        val Empty
            get() = BackupSnapshot(
                schemaVersion = CurrentSchema,
            )
    }
}