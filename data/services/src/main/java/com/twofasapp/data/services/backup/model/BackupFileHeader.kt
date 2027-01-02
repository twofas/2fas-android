// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2027 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Minimal header decoded first to route format versions and reject future schemas
 * before attempting full payload deserialization.
 */
@Serializable
internal data class BackupFileHeader(
    @SerialName("metadata")
    val metadata: Metadata? = null,
) {
    @Serializable
    data class Metadata(
        @SerialName("schemaVersion")
        val schemaVersion: Int? = null,
    )
}