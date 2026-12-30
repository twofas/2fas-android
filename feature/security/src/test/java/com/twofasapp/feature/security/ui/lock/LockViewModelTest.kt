// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.lock

import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.domain.InvalidPinStatus
import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.data.session.domain.PinDigits
import com.twofasapp.data.session.domain.PinOptions
import com.twofasapp.data.session.domain.PinTimeout
import com.twofasapp.data.session.domain.PinTrials
import com.twofasapp.feature.security.biometric.BiometricKeyProvider
import com.twofasapp.feature.security.testutil.MainDispatcherRule
import com.twofasapp.locale.R
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class LockViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val lockMethodFlow = MutableStateFlow(LockMethod.Pin)
    private val pinOptionsFlow = MutableStateFlow(
        PinOptions(digits = PinDigits.Code4, trials = PinTrials.Trials3, timeout = PinTimeout.Timeout5),
    )
    private val invalidPinStatusFlow = MutableStateFlow(InvalidPinStatus.Default)

    private val biometricKeyProvider: BiometricKeyProvider = mockk(relaxed = true)

    private val securityRepository: SecurityRepository = mockk(relaxed = true) {
        every { observeLockMethod() } returns lockMethodFlow
        every { observePinOptions() } returns pinOptionsFlow
        every { observeInvalidPinStatus() } returns invalidPinStatusFlow
        coEvery { getPin() } returns "1234"
    }

    @Test
    fun `incorrect pin records attempt and shows error message`() = runTest {
        val attemptStatus = InvalidPinStatus(attempts = 1, lastAttemptSinceBootMs = 1_000L, shouldBlock = false)
        coEvery { securityRepository.recordInvalidPinAttempt() } returns attemptStatus
        val viewModel = LockViewModel(securityRepository, biometricKeyProvider)

        viewModel.pinEntered("0000")
        advanceUntilIdle()

        coVerify(exactly = 1) { securityRepository.recordInvalidPinAttempt() }
        viewModel.uiState.value.errorMessage shouldBe R.string.security__pin_error_incorrect
        viewModel.uiState.value.invalidPinStatus shouldBe attemptStatus
        viewModel.uiState.value.events shouldBe listOf(LockUiEvent.NotifyInvalidPin, LockUiEvent.ClearCurrentPin)
    }

    @Test
    fun `reaching lockout threshold blocks input clears error and ignores further attempts`() = runTest {
        val lockedStatus = InvalidPinStatus(
            attempts = 3,
            lastAttemptSinceBootMs = 1_000L,
            shouldBlock = true,
            timeLeftMs = 300_000L,
            timeLeftMin = 5,
        )
        coEvery { securityRepository.recordInvalidPinAttempt() } answers {
            invalidPinStatusFlow.value = lockedStatus
            lockedStatus
        }
        val viewModel = LockViewModel(securityRepository, biometricKeyProvider)

        viewModel.pinEntered("0000")
        advanceUntilIdle()

        viewModel.uiState.value.invalidPinStatus.shouldBlock shouldBe true
        viewModel.uiState.value.errorMessage shouldBe null

        viewModel.pinEntered("1234")
        advanceUntilIdle()

        coVerify(exactly = 1) { securityRepository.recordInvalidPinAttempt() }
        coVerify(exactly = 0) { securityRepository.editInvalidPinStatus(InvalidPinStatus.Default) }
    }

    @Test
    fun `countdown expiry automatically clears error and re-enables pin entry`() = runTest {
        invalidPinStatusFlow.value = InvalidPinStatus(
            attempts = 3,
            lastAttemptSinceBootMs = 1_000L,
            shouldBlock = true,
            timeLeftMs = 1_000L,
            timeLeftMin = 1,
        )
        val viewModel = LockViewModel(securityRepository, biometricKeyProvider)

        viewModel.uiState.value.invalidPinStatus.shouldBlock shouldBe true

        invalidPinStatusFlow.value = InvalidPinStatus(
            attempts = 3,
            lastAttemptSinceBootMs = 1_000L,
            shouldBlock = false,
            timeLeftMs = 0L,
            timeLeftMin = 0,
        )

        viewModel.uiState.value.invalidPinStatus.shouldBlock shouldBe false
        viewModel.uiState.value.errorMessage shouldBe null

        viewModel.pinEntered("1234")
        advanceUntilIdle()

        coVerify(exactly = 1) { securityRepository.editInvalidPinStatus(InvalidPinStatus.Default) }
        viewModel.uiState.value.events shouldBe listOf(LockUiEvent.Finish)
    }

    @Test
    fun `correct pin resets invalid pin status and finishes`() = runTest {
        val viewModel = LockViewModel(securityRepository, biometricKeyProvider)

        viewModel.pinEntered("1234")
        advanceUntilIdle()

        coVerify(exactly = 1) { securityRepository.editInvalidPinStatus(InvalidPinStatus.Default) }
        viewModel.uiState.value.events shouldBe listOf(LockUiEvent.Finish)
    }

    @Test
    fun `refreshBlockTimeLeft updates status and clears lockout when expired`() = runTest {
        invalidPinStatusFlow.value = InvalidPinStatus(
            attempts = 3,
            lastAttemptSinceBootMs = 1_000L,
            shouldBlock = true,
            timeLeftMs = 60_000L,
            timeLeftMin = 1,
        )
        val viewModel = LockViewModel(securityRepository, biometricKeyProvider)
        val expiredStatus = InvalidPinStatus(
            attempts = 3,
            lastAttemptSinceBootMs = 1_000L,
            shouldBlock = false,
            timeLeftMs = 0L,
            timeLeftMin = 0,
        )
        invalidPinStatusFlow.value = expiredStatus

        viewModel.refreshBlockTimeLeft()

        viewModel.uiState.value.invalidPinStatus shouldBe expiredStatus
        viewModel.uiState.value.errorMessage shouldBe null
    }

    @Test
    fun `disableBiometric deletes key switches to pin and shows invalidated message`() = runTest {
        lockMethodFlow.value = LockMethod.Biometrics
        val viewModel = LockViewModel(securityRepository, biometricKeyProvider)

        viewModel.disableBiometric()
        advanceUntilIdle()

        coVerify(exactly = 1) { biometricKeyProvider.deleteSecretKey() }
        coVerify(exactly = 1) { securityRepository.editLockMethod(LockMethod.Pin) }
        viewModel.uiState.value.errorMessage shouldBe R.string.fingerprint__biometric_invalidated
    }
}