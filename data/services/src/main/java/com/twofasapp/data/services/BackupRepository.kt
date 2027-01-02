// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services

import android.net.Uri
import com.twofasapp.data.services.domain.BackupContent
import com.twofasapp.data.services.domain.BackupContentCreateResult
import com.twofasapp.data.services.domain.BackupSnapshot
import com.twofasapp.data.services.domain.CloudBackupGetResult
import com.twofasapp.data.services.domain.CloudBackupStatus
import com.twofasapp.data.services.domain.CloudBackupUpdateResult
import com.twofasapp.data.services.domain.CloudSyncStatus
import com.twofasapp.data.services.domain.CloudSyncTrigger
import com.twofasapp.data.services.exceptions.DecryptWrongPassword
import com.twofasapp.data.services.local.model.RemoteBackupKey
import kotlinx.coroutines.flow.Flow

interface BackupRepository {
    /**
     * Dispatch worker which syncs local services with cloud.
     */
    fun dispatchCloudSync(trigger: CloudSyncTrigger, password: String? = null)

    /**
     * Dispatch worker which wipes data from cloud and revoke access.
     */
    fun dispatchWipeData()

    /**
     * Create a local backup file serialized in the latest format.
     * Local backups never contain deletion records (`deleted`) or trashed services.
     */
    suspend fun createBackupFileSerialized(
        password: String? = null,
    ): String

    /**
     * Read a local backup file with automatic v5 / legacy v1–v4 format detection.
     * @exception com.twofasapp.data.services.exceptions.FileTooBigException
     * @exception com.twofasapp.data.services.exceptions.UnsupportedBackupSchemaException
     */
    suspend fun readBackupFile(
        fileUri: Uri,
    ): BackupSnapshot

    /**
     * Decrypt a local backup snapshot using [password].
     * @exception DecryptWrongPassword
     */
    suspend fun decryptBackupFile(
        snapshot: BackupSnapshot,
        password: String,
    ): BackupSnapshot

    /**
     * Import a decrypted backup snapshot into the local database.
     * Always ignores deletion records (`deleted`).
     */
    suspend fun import(snapshot: BackupSnapshot)

    /**
     * Legacy v4 backup content creation (kept for backwards compatibility).
     */
    suspend fun createBackupContent(
        password: String? = null,
        keyEncoded: String? = null,
        saltEncoded: String? = null,
        account: String? = null,
    ): BackupContentCreateResult

    /**
     * Legacy v4 backup content serialization.
     */
    suspend fun createBackupContentSerialized(
        password: String? = null,
        keyEncoded: String? = null,
        saltEncoded: String? = null,
        account: String? = null,
    ): String

    /**
     * Read legacy v4 BackupContent from a file.
     * @return plain or encrypted content
     * @exception FileTooBigException
     */
    suspend fun readBackupContent(
        fileUri: Uri,
    ): BackupContent

    /**
     * Decrypt legacy v4 BackupContent using password or provided encryption key.
     * @return plain content
     * @exception DecryptWrongPassword
     */
    suspend fun decryptBackupContent(
        backupContent: BackupContent,
        password: String? = null,
        keyEncoded: String? = null,
    ): BackupContent

    /**
     * Import legacy v4 BackupContent into local database.
     * If service/group already exists on local storage it will be skipped.
     */
    suspend fun import(backupContent: BackupContent)

    /**
     * Mark cloud sync as active.
     */
    suspend fun setCloudSyncActive(email: String)

    /**
     * Mark cloud sync as not configured.
     */
    suspend fun setCloudSyncNotConfigured()

    /**
     * Get BackupSnapshot from cloud provider (reads latest format first, falls back to legacy once).
     * @return Success or Failure. Handle CloudSyncError.
     */
    suspend fun getCloudBackup(password: String? = null): CloudBackupGetResult

    /**
     * Update cloud backup in the latest format.
     * @return Success or Failure. Handle CloudSyncError.
     */
    suspend fun updateCloudBackup(
        password: String? = null,
        firstConnect: Boolean,
        updatedAt: Long,
        removeEncryption: Boolean = false,
    ): CloudBackupUpdateResult

    /**
     * Check if cloud backup password is correct (supports cached Argon2id key, remote v5, and legacy v4).
     * @return true if correct
     */
    suspend fun checkCloudBackupPassword(password: String?): Boolean

    /**
     * Observe cloud backup status
     */
    fun observeCloudBackupStatus(): Flow<CloudBackupStatus>

    /**
     * Observe whether cloud backup is enabled (active)
     */
    fun observeBackupEnabled(): Flow<Boolean>

    /**
     * Observe cloud sync status
     */
    fun observeCloudSyncStatus(): Flow<CloudSyncStatus>

    /**
     * Publish clouds sync status
     */
    fun publishCloudSyncStatus(status: CloudSyncStatus)

    /**
     * Set password for cloud sync. The password is used to create local encryption key
     * and used for cloud sync (once enabled).
     */
    fun setPasswordForCloudSync(password: String?)

    fun observePasswordForCloudSync(): Flow<String?>

    suspend fun getRemoteBackupKey(): RemoteBackupKey
    suspend fun deleteRemoteBackupKey()
}