// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.domain

data class BackupDeletionRecord(
    val type: Type,
    val id: String,
    val deletedAt: Long,
) {
    enum class Type {
        Service,
        Group,
    }
}