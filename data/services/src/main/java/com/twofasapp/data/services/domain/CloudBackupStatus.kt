// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.domain

/**
 * Describes if cloud backup is active or not.
 * Created from RemoteBackupStatusEntity.
 */
data class CloudBackupStatus(
    val active: Boolean,
    val account: String? = null,
    val lastSyncMillis: Long = 0L,
    val reference: String? = null,
    val isEncrypted: Boolean = false,
) {
    val encrypted: Boolean
        get() = isEncrypted || reference.isNullOrBlank().not()
}