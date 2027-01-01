// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.cloud.googledrive

interface GoogleDrive {
    suspend fun getBackupFile(): GoogleDriveFileResult
    suspend fun updateBackupFile(backupContent: String): GoogleDriveResult
    suspend fun deleteBackupFiles(): GoogleDriveResult
}