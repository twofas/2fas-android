// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.local.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DeletionRecordsEntity(
    @SerialName("records")
    val records: List<DeletionRecordEntity> = emptyList(),
)

@Serializable
data class DeletionRecordEntity(
    @SerialName("type")
    val type: Type,
    @SerialName("id")
    val id: String,
    @SerialName("deletedAt")
    val deletedAt: Long,
) {
    @Serializable
    enum class Type {
        @SerialName("Service")
        Service,

        @SerialName("Group")
        Group,
    }
}