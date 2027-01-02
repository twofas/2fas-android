// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2027 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class BackupFileGroup(
    @SerialName("id")
    val id: String,
    @SerialName("name")
    val name: String,
    @SerialName("isExpanded")
    val isExpanded: Boolean,
    @SerialName("updatedAt")
    val updatedAt: Long,
)