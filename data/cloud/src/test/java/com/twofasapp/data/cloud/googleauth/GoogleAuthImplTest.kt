// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.cloud.googleauth

import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.Test

class GoogleAuthImplTest {

    @Test
    fun `mapNonOkSignInResult maps null status to Canceled`() {
        GoogleAuthImpl.mapNonOkSignInResult(null) shouldBe SignInResult.Canceled(SignInResult.CancelReason.Canceled)
    }

    @Test
    fun `mapNonOkSignInResult maps NETWORK_ERROR to NetworkError`() {
        val result = GoogleAuthImpl.mapNonOkSignInResult(Status(CommonStatusCodes.NETWORK_ERROR))

        result shouldBe SignInResult.Canceled(SignInResult.CancelReason.NetworkError)
    }

    @Test
    fun `mapNonOkSignInResult maps SIGN_IN_CANCELLED and CANCELED to Canceled`() {
        GoogleAuthImpl.mapNonOkSignInResult(Status(GoogleSignInStatusCodes.SIGN_IN_CANCELLED)) shouldBe
            SignInResult.Canceled(SignInResult.CancelReason.Canceled)
        GoogleAuthImpl.mapNonOkSignInResult(Status(CommonStatusCodes.CANCELED)) shouldBe
            SignInResult.Canceled(SignInResult.CancelReason.Canceled)
    }

    @Test
    fun `mapNonOkSignInResult maps DEVELOPER_ERROR and SIGN_IN_FAILED to Failure with ApiException`() {
        val devError = GoogleAuthImpl.mapNonOkSignInResult(Status(CommonStatusCodes.DEVELOPER_ERROR))
            .shouldBeInstanceOf<SignInResult.Failure>()
        val devException = devError.reason.shouldBeInstanceOf<ApiException>()
        devException.statusCode shouldBe CommonStatusCodes.DEVELOPER_ERROR

        val signInFailed = GoogleAuthImpl.mapNonOkSignInResult(Status(GoogleSignInStatusCodes.SIGN_IN_FAILED))
            .shouldBeInstanceOf<SignInResult.Failure>()
        val signInException = signInFailed.reason.shouldBeInstanceOf<ApiException>()
        signInException.statusCode shouldBe GoogleSignInStatusCodes.SIGN_IN_FAILED
    }
}