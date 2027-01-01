// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.domain

sealed interface CloudBackupGetResult {
    data class Success(
        val snapshot: BackupSnapshot,
        val sourceSchemaVersion: Int = BackupSnapshot.CurrentSchema,
    ) : CloudBackupGetResult

    data class Failure(
        val error: CloudSyncError,
    ) : CloudBackupGetResult
}