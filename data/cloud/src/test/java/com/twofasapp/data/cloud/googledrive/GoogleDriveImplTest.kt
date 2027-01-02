// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.cloud.googledrive

import android.app.Application
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAuthIOException
import com.google.api.client.googleapis.extensions.android.gms.auth.GooglePlayServicesAvailabilityIOException
import com.google.api.client.googleapis.extensions.android.gms.auth.UserRecoverableAuthIOException
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.data.cloud.googleauth.GoogleAuth
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class GoogleDriveImplTest {

    private val context: Application = mockk(relaxed = true)
    private val googleAuth: GoogleAuth = mockk(relaxed = true)

    private fun createDrive(scheduler: TestCoroutineScheduler): GoogleDriveImpl {
        val testDispatcher = StandardTestDispatcher(scheduler)
        val dispatchers = object : Dispatchers {
            override val io: CoroutineDispatcher = testDispatcher
        }

        return GoogleDriveImpl(
            dispatchers = dispatchers,
            context = context,
            googleAuth = googleAuth,
        )
    }

    @Test
    fun `mapExceptionToErrorType maps most specific subclasses accurately`() = runTest {
        val drive = createDrive(testScheduler)

        drive.mapExceptionToErrorType(mockk<GooglePlayServicesAvailabilityIOException>()) shouldBe GoogleDriveError.PlayServicesUnavailable
        drive.mapExceptionToErrorType(mockk<UserRecoverableAuthIOException>()) shouldBe GoogleDriveError.UserPermissionDenied
        drive.mapExceptionToErrorType(mockk<GoogleAuthIOException>()) shouldBe GoogleDriveError.AuthFailure
        drive.mapExceptionToErrorType(IOException("network down")) shouldBe GoogleDriveError.NetworkUnavailable
        drive.mapExceptionToErrorType(mockk<GoogleJsonResponseException>()) shouldBe GoogleDriveError.HttpApiFailure
    }

    @Test
    fun `getBackupFile attempts silentSignIn when accountCredentials returns null`() = runTest {
        val drive = createDrive(testScheduler)
        every { googleAuth.accountCredentials() } returns null
        coEvery { googleAuth.silentSignIn() } returns null

        val result = drive.getBackupFile()

        result shouldBe GoogleDriveFileResult.Failure(error = GoogleDriveError.CredentialsNotFound)
        coVerify(exactly = 1) { googleAuth.silentSignIn() }
    }
}