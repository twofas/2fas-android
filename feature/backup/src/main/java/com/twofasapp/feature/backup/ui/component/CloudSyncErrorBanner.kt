// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.backup.ui.component

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.twofasapp.core.design.MdtTheme
import com.twofasapp.core.design.foundation.button.Button
import com.twofasapp.core.design.foundation.button.ButtonHeight
import com.twofasapp.core.design.foundation.button.ButtonStyle
import com.twofasapp.core.design.foundation.preview.PreviewTheme
import com.twofasapp.core.design.theme.RoundedShape12
import com.twofasapp.data.services.domain.CloudSyncError
import com.twofasapp.locale.MdtLocale
import com.twofasapp.locale.R

@Composable
internal fun CloudSyncErrorBanner(
    error: CloudSyncError,
    modifier: Modifier = Modifier,
    onReauthorize: (() -> Unit)? = null,
    onEnterPassword: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
) {
    val strings = MdtLocale.strings
    val isPasswordError = error == CloudSyncError.DecryptNoPassword || error == CloudSyncError.DecryptWrongPassword
    val isUnsupportedSchema = error == CloudSyncError.UnsupportedSchemaVersion

    val actionLabelAndCallback: Pair<String, () -> Unit>? = when {
        error.isAuthError && onReauthorize != null -> strings.backupErrorReauthCta to onReauthorize
        isPasswordError && onEnterPassword != null -> strings.backupEnterPassword to onEnterPassword
        !error.isAuthError && !isPasswordError && !isUnsupportedSchema && onRetry != null -> strings.commonTryAgain to onRetry
        else -> null
    }

    Column(
        modifier = modifier
            .border(1.dp, MdtTheme.color.primary, RoundedShape12)
            .padding(16.dp),
    ) {
        Text(
            text = stringResource(id = formatCloudSyncErrorMsg(error)),
            style = MdtTheme.typo.sm.normal,
            color = MdtTheme.color.primary,
        )

        if (shouldShowCloudSyncErrorCode(error)) {
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = "Error code: ${error.code}",
                style = MdtTheme.typo.xs.normal,
                color = MdtTheme.color.primary,
            )
        }

        actionLabelAndCallback?.let { (label, onClick) ->
            Spacer(modifier = Modifier.height(12.dp))

            Button(
                text = label,
                onClick = onClick,
                style = ButtonStyle.Outlined,
                size = ButtonHeight.Small,
            )
        }
    }
}

private fun formatCloudSyncErrorMsg(type: CloudSyncError): Int =
    when (type) {
        CloudSyncError.GooglePlayServicesUnavailable,
        CloudSyncError.JsonParsingFailure,
        CloudSyncError.SyncFailure,
        CloudSyncError.HttpApiFailure,
        CloudSyncError.FileNotFound,
        CloudSyncError.Unknown,
        -> R.string.backup_error_unknown

        CloudSyncError.NetworkUnavailable -> R.string.backup_error_network

        CloudSyncError.GoogleUserPermissionDenied,
        CloudSyncError.CredentialsNotFound,
        CloudSyncError.GoogleAuthFailure,
        -> R.string.backup_error_auth

        CloudSyncError.EncryptUnknownFailure -> R.string.backup_error_encrypt_unknown
        CloudSyncError.DecryptNoPassword -> R.string.backup_error_no_password
        CloudSyncError.DecryptWrongPassword -> R.string.backup_error_wrong_password
        CloudSyncError.DecryptUnknownFailure -> R.string.backup_error_decrypt_unknown
        CloudSyncError.UnsupportedSchemaVersion -> R.string.backup_error_unsupported_schema
    }

private fun shouldShowCloudSyncErrorCode(type: CloudSyncError) =
    when (type) {
        CloudSyncError.DecryptWrongPassword,
        CloudSyncError.DecryptNoPassword,
        CloudSyncError.UnsupportedSchemaVersion,
        -> false

        else -> true
    }

@Preview
@Composable
private fun PreviewAuthError() {
    PreviewTheme {
        CloudSyncErrorBanner(
            error = CloudSyncError.GoogleAuthFailure,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            onReauthorize = {},
        )
    }
}

@Preview
@Composable
private fun PreviewPasswordError() {
    PreviewTheme {
        CloudSyncErrorBanner(
            error = CloudSyncError.DecryptNoPassword,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            onEnterPassword = {},
        )
    }
}

@Preview
@Composable
private fun PreviewNetworkError() {
    PreviewTheme {
        CloudSyncErrorBanner(
            error = CloudSyncError.NetworkUnavailable,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            onRetry = {},
        )
    }
}