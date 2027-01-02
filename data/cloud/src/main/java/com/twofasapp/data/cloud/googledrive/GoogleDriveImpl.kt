// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.cloud.googledrive

import android.app.Application
import com.google.android.gms.auth.GoogleAuthException
import com.google.android.gms.auth.GooglePlayServicesAvailabilityException
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAuthIOException
import com.google.api.client.googleapis.extensions.android.gms.auth.GooglePlayServicesAvailabilityIOException
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.http.ByteArrayContent
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.drive.Drive
import com.google.api.services.drive.DriveScopes
import com.google.api.services.drive.model.File
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.logger.Flog
import com.twofasapp.data.cloud.googleauth.AccountCredentials
import com.twofasapp.data.cloud.googleauth.GoogleAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.util.Collections

internal class GoogleDriveImpl(
    private val dispatchers: Dispatchers,
    private val context: Application,
    private val googleAuth: GoogleAuth,
) : GoogleDrive {

    companion object {
        private val backupVersions = listOf(
            "2fas-backup-v4.json",
            "2fas-backup-v3.json",
            "2fas-backup-v2.json",
            "2fas-backup.json",
        )
    }

    override suspend fun getBackupFile(): GoogleDriveFileResult {
        return withContext(dispatchers.io) {
            try {
                Timber.d("GetFile -> Starting...")

                val credentials = resolveCredentials()
                    ?: return@withContext GoogleDriveFileResult.Failure(error = GoogleDriveError.CredentialsNotFound)
                        .also { persistCredentialsNotFound("GetFile") }

                executeWithSilentReauth(credentials) { activeCredentials ->
                    val drive = getDrive(activeCredentials)
                    val backupFile = getFiles(drive)
                        ?.filter { backupVersions.contains(it.name) }
                        ?.firstOrNull()

                    val backupFileId = backupFile?.id

                    if (backupFileId != null) {
                        val fileContent = drive.files()[backupFileId]?.executeMediaAsInputStream()?.use { inputStream ->
                            BufferedReader(InputStreamReader(inputStream)).use { reader ->
                                reader.readText()
                            }
                        }
                        Timber.d("GetFile <- ${backupFile.name}")
                        Timber.d("GetFile <- \"$fileContent\"")
                        Timber.d("GetFile <- Success")

                        GoogleDriveFileResult.Success(fileContent.orEmpty())
                    } else {
                        Timber.d("GetFile <- Success")
                        GoogleDriveFileResult.Failure(error = GoogleDriveError.FileNotFound)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.d("GetFile <- Error: $e")
                persistError("GetFile", e)
                GoogleDriveFileResult.Failure(error = mapExceptionToErrorType(e))
            }
        }
    }

    override suspend fun updateBackupFile(backupContent: String): GoogleDriveResult {
        return withContext(dispatchers.io) {
            try {
                Timber.d("UpdateFile -> Starting...")
                val credentials = resolveCredentials()
                    ?: return@withContext GoogleDriveResult.Failure(error = GoogleDriveError.CredentialsNotFound)
                        .also { persistCredentialsNotFound("UpdateFile") }

                executeWithSilentReauth(credentials) { activeCredentials ->
                    val drive = getDrive(activeCredentials)
                    val backupFileId = getFiles(drive)?.firstOrNull { it.name == backupVersions.first() }?.id

                    if (backupFileId.isNullOrBlank().not()) {
                        drive.files().update(
                            backupFileId,
                            File().setName(backupVersions.first()),
                            ByteArrayContent.fromString("text/plain", backupContent),
                        ).execute()
                        Timber.d("UpdateFile <- $backupContent")
                        Timber.d("UpdateFile <- Success")
                        GoogleDriveResult.Success
                    } else {
                        val metadata = File()
                            .setParents(listOf("appDataFolder"))
                            .setMimeType("application/json")
                            .setName(backupVersions.first())
                        val contentStream = ByteArrayContent.fromString("text/plain", backupContent)

                        drive.files().create(metadata, contentStream)?.execute()

                        Timber.d("CreateFile <- \"$backupContent\"")
                        Timber.d("CreateFile <- Success")

                        GoogleDriveResult.Success
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.d("UpdateFile <- Error: $e")
                persistError("UpdateFile", e)
                GoogleDriveResult.Failure(
                    error = mapExceptionToErrorType(e),
                    throwable = e,
                )
            }
        }
    }

    override suspend fun deleteBackupFiles(): GoogleDriveResult {
        return withContext(dispatchers.io) {
            try {
                Timber.d("DeleteFile -> Starting...")

                val credentials = resolveCredentials()
                    ?: return@withContext GoogleDriveResult.Failure(error = GoogleDriveError.CredentialsNotFound)
                        .also { persistCredentialsNotFound("DeleteFile") }

                executeWithSilentReauth(credentials) { activeCredentials ->
                    val drive = getDrive(activeCredentials)

                    getFiles(drive)?.forEach { file ->
                        if (backupVersions.contains(file.name)) {
                            Timber.d("DeleteFile -> ${file.name}")
                            drive.files().delete(file.id).execute()
                        }
                    }

                    Timber.d("DeleteFile <- Success")
                    Flog.persist(tag = "GoogleDrive", message = "DeleteFile success")

                    GoogleDriveResult.Success
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.d("DeleteFile <- Error: $e")
                persistError("DeleteFile", e)
                GoogleDriveResult.Failure(error = mapExceptionToErrorType(e))
            }
        }
    }

    private suspend fun resolveCredentials(): AccountCredentials? {
        return googleAuth.accountCredentials() ?: googleAuth.silentSignIn()
    }

    private suspend fun <T> executeWithSilentReauth(
        credentials: AccountCredentials,
        block: (AccountCredentials) -> T,
    ): T {
        return try {
            block(credentials)
        } catch (e: GoogleAuthIOException) {
            if (e is GooglePlayServicesAvailabilityIOException) {
                throw e
            }
            val refreshed = googleAuth.silentSignIn() ?: throw e
            block(refreshed)
        }
    }

    private fun persistCredentialsNotFound(operation: String) {
        Flog.persist(tag = "GoogleDrive", message = "$operation failed: ${GoogleDriveError.CredentialsNotFound}")
    }

    private fun persistError(operation: String, e: Exception) {
        Flog.persist(
            tag = "GoogleDrive",
            message = "$operation failed: ${mapExceptionToErrorType(e)} (${e::class.simpleName})",
        )
    }

    internal fun mapExceptionToErrorType(e: Exception): GoogleDriveError {
        return when (e) {
            is GoogleJsonResponseException -> GoogleDriveError.HttpApiFailure
            is GooglePlayServicesAvailabilityException,
            is GooglePlayServicesAvailabilityIOException,
            -> GoogleDriveError.PlayServicesUnavailable
            is UserRecoverableAuthException,
            is UserRecoverableAuthIOException,
            -> GoogleDriveError.UserPermissionDenied
            is GoogleAuthException,
            is GoogleAuthIOException,
            -> GoogleDriveError.AuthFailure
            is IOException -> GoogleDriveError.NetworkUnavailable
            else -> GoogleDriveError.Unknown
        }
    }

    private fun getFiles(drive: Drive): List<File>? {
        return drive.files().list()
            .setSpaces("appDataFolder")
            .execute()
            ?.files
            ?.sortedByDescending { it.name.replace("2fas-backup-v", "").replace(".json", "").toIntOrNull() }
    }

    private fun getDrive(accountCredentials: AccountCredentials): Drive {
        val googleAccountCredential = GoogleAccountCredential
            .usingOAuth2(context, Collections.singleton(DriveScopes.DRIVE_APPDATA))
            .apply { selectedAccount = accountCredentials.account }

        return Drive.Builder(
            NetHttpTransport.Builder().build(),
            GsonFactory(),
            googleAccountCredential,
        )
            .setApplicationName("2FAS")
            .build()
    }
}