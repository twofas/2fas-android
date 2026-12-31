// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.cloud.googleauth

import android.app.Activity
import android.app.Application
import android.content.Intent
import androidx.activity.result.ActivityResult
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.common.api.Status
import com.google.api.services.drive.DriveScopes
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.ktx.resumeIfActive
import com.twofasapp.common.logger.Flog
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

internal class GoogleAuthImpl(
    private val dispatchers: Dispatchers,
    private val context: Application,
) : GoogleAuth {

    companion object {
        private val scope: Scope by lazy { Scope(DriveScopes.DRIVE_APPDATA) }

        internal fun mapNonOkSignInResult(status: Status?): SignInResult {
            return when (status?.statusCode) {
                null,
                GoogleSignInStatusCodes.SIGN_IN_CANCELLED,
                CommonStatusCodes.CANCELED,
                -> SignInResult.Canceled(SignInResult.CancelReason.Canceled)

                CommonStatusCodes.NETWORK_ERROR -> SignInResult.Canceled(SignInResult.CancelReason.NetworkError)

                else -> SignInResult.Failure(reason = ApiException(status))
            }
        }
    }

    override suspend fun createSignInIntent(): Intent {
        return withContext(dispatchers.io) {
            GoogleSignIn.getClient(context, buildSignInOptions()).signInIntent
        }
    }

    override suspend fun handleSignInResult(result: ActivityResult): SignInResult {
        return withContext(dispatchers.io) {
            suspendCancellableCoroutine { continuation ->
                // The extras hold GMS parcelables; without the app class loader unparceling them can fail with
                // ClassNotFoundException (com.google.android.gms.common.api.Status).
                result.data?.setExtrasClassLoader(GoogleSignIn::class.java.classLoader)

                if (result.resultCode != Activity.RESULT_OK) {
                    continuation.resumeIfActive(mapNonOkSignInResult(extractStatus(result.data)))
                    return@suspendCancellableCoroutine
                }

                val task = try {
                    GoogleSignIn.getSignedInAccountFromIntent(result.data)
                } catch (e: Exception) {
                    continuation.resumeIfActive(SignInResult.Failure(reason = e))
                    return@suspendCancellableCoroutine
                }

                task
                    .addOnSuccessListener {
                        if (it.grantedScopes.contains(scope)) {
                            continuation.resumeIfActive(SignInResult.Success(email = it.email.orEmpty()))
                        } else {
                            continuation.resumeIfActive(SignInResult.Canceled(SignInResult.CancelReason.PermissionNotGranted))
                        }
                    }
                    .addOnCanceledListener { continuation.resumeIfActive(mapNonOkSignInResult(extractStatus(result.data))) }
                    .addOnFailureListener { continuation.resumeIfActive(SignInResult.Failure(reason = it)) }
            }
        }.also { signInResult ->
            when (signInResult) {
                is SignInResult.Success -> Flog.persist(tag = "GoogleAuth", message = "Sign in success")
                is SignInResult.Canceled -> Flog.persist(tag = "GoogleAuth", message = "Sign in canceled: ${signInResult.reason}")
                is SignInResult.Failure -> {
                    val statusSuffix = (signInResult.reason as? ApiException)?.let { " statusCode=${it.statusCode}" }.orEmpty()
                    Flog.persist(
                        tag = "GoogleAuth",
                        message = "Sign in failed: ${signInResult.reason::class.simpleName}$statusSuffix",
                    )
                }
            }
        }
    }

    override suspend fun silentSignIn(): AccountCredentials? {
        return withContext(dispatchers.io) {
            suspendCancellableCoroutine { continuation ->
                GoogleSignIn.getClient(context, buildSignInOptions())
                    .silentSignIn()
                    .addOnSuccessListener { account ->
                        val email = account.email
                        val androidAccount = account.account
                        val credentials = if (account.grantedScopes.contains(scope) && email != null && androidAccount != null) {
                            AccountCredentials(email = email, account = androidAccount)
                        } else {
                            null
                        }
                        Flog.persist(
                            tag = "GoogleAuth",
                            message = if (credentials != null) "Silent sign in success" else "Silent sign in missing scope or account",
                        )
                        continuation.resumeIfActive(credentials)
                    }
                    .addOnCanceledListener {
                        Flog.persist(tag = "GoogleAuth", message = "Silent sign in canceled")
                        continuation.resumeIfActive(null)
                    }
                    .addOnFailureListener { e ->
                        val statusSuffix = (e as? ApiException)?.let { " statusCode=${it.statusCode}" }.orEmpty()
                        Flog.persist(
                            tag = "GoogleAuth",
                            message = "Silent sign in failed: ${e::class.simpleName}$statusSuffix",
                        )
                        continuation.resumeIfActive(null)
                    }
            }
        }
    }

    override suspend fun signOut() {
        return withContext(dispatchers.io) {
            suspendCancellableCoroutine { continuation ->
                GoogleSignIn.getClient(context, buildSignInOptions()).signOut()
                    .addOnSuccessListener { continuation.resumeIfActive(Unit) }
                    .addOnCanceledListener { continuation.resumeIfActive(Unit) }
                    .addOnFailureListener { continuation.resumeIfActive(Unit) }
            }
        }
    }

    override suspend fun revokeAccess() {
        Flog.persist(tag = "GoogleAuth", message = "Revoke access")
        return withContext(dispatchers.io) {
            suspendCancellableCoroutine { continuation ->
                GoogleSignIn.getClient(context, buildSignInOptions()).revokeAccess()
                    .addOnSuccessListener { continuation.resumeIfActive(Unit) }
                    .addOnCanceledListener { continuation.resumeIfActive(Unit) }
                    .addOnFailureListener { continuation.resumeIfActive(Unit) }
            }
        }
    }

    override fun accountCredentials(): AccountCredentials? {
        return GoogleSignIn.getLastSignedInAccount(context)?.let {
            val email = it.email ?: return@let null
            val account = it.account ?: return@let null
            AccountCredentials(
                email = email,
                account = account,
            )
        }
    }

    private fun buildSignInOptions(): GoogleSignInOptions {
        return GoogleSignInOptions.Builder()
            .requestEmail()
            .requestScopes(scope)
            .build()
    }

    @Suppress("DEPRECATION")
    private fun extractStatus(resultData: Intent?): Status? {
        return try {
            resultData?.getParcelableExtra("googleSignInStatus")
        } catch (e: Exception) {
            null
        }
    }
}