// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.domain

import com.twofasapp.data.cloud.googledrive.GoogleDriveError

enum class CloudSyncError(val code: Int) {
    Unknown(1),
    NetworkUnavailable(2),
    GoogleUserPermissionDenied(3),
    GooglePlayServicesUnavailable(4),
    GoogleAuthFailure(5),
    JsonParsingFailure(6),
    SyncFailure(7),
    HttpApiFailure(8),
    FileNotFound(9),
    CredentialsNotFound(10),
    EncryptUnknownFailure(11),
    DecryptNoPassword(12),
    DecryptWrongPassword(13),
    DecryptUnknownFailure(14),
    UnsupportedSchemaVersion(15),
    ;

    val isAuthError: Boolean
        get() = this == GoogleUserPermissionDenied || this == CredentialsNotFound || this == GoogleAuthFailure
}

internal fun GoogleDriveError.asDomain(): CloudSyncError {
    return when (this) {
        GoogleDriveError.NetworkUnavailable -> CloudSyncError.NetworkUnavailable
        GoogleDriveError.UserPermissionDenied -> CloudSyncError.GoogleUserPermissionDenied
        GoogleDriveError.PlayServicesUnavailable -> CloudSyncError.GooglePlayServicesUnavailable
        GoogleDriveError.AuthFailure -> CloudSyncError.GoogleAuthFailure
        GoogleDriveError.HttpApiFailure -> CloudSyncError.HttpApiFailure
        GoogleDriveError.FileNotFound -> CloudSyncError.FileNotFound
        GoogleDriveError.CredentialsNotFound -> CloudSyncError.CredentialsNotFound
        GoogleDriveError.Unknown -> CloudSyncError.Unknown
    }
}