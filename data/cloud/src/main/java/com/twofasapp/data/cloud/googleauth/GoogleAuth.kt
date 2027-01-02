// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.cloud.googleauth

import android.content.Intent
import androidx.activity.result.ActivityResult

interface GoogleAuth {
    suspend fun createSignInIntent(): Intent
    suspend fun handleSignInResult(result: ActivityResult): SignInResult
    suspend fun silentSignIn(): AccountCredentials?
    suspend fun signOut()
    suspend fun revokeAccess()
    fun accountCredentials(): AccountCredentials?
}