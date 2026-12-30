// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.changepin

import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.domain.InvalidPinStatus
import com.twofasapp.data.session.domain.PinDigits
import com.twofasapp.data.session.domain.PinOptions
import com.twofasapp.data.session.domain.PinTimeout
import com.twofasapp.data.session.domain.PinTrials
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

class ChangePinViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val pinOptionsFlow = MutableStateFlow(
        PinOptions(digits = PinDigits.Code4, trials = PinTrials.Trials3, timeout = PinTimeout.Timeout5),
    )
    private val invalidPinStatusFlow = MutableStateFlow(InvalidPinStatus.Default)

    private val securityRepository: SecurityRepository = mockk(relaxed = true) {
        every { observePinOptions() } returns pinOptionsFlow
        every { observeInvalidPinStatus() } returns invalidPinStatusFlow
        coEvery { getPin() } returns "1234"
    }

    @Test
    fun `incorrect current pin records attempt clears enteredPin increments count and shows error`() = runTest {
        val attemptStatus = InvalidPinStatus(attempts = 1, lastAttemptSinceBootMs = 1_000L, shouldBlock = false)
        coEvery { securityRepository.recordInvalidPinAttempt() } returns attemptStatus
        val viewModel = ChangePinViewModel(securityRepository)

        enterPin(viewModel, "0000")
        advanceUntilIdle()

        coVerify(exactly = 1) { securityRepository.recordInvalidPinAttempt() }
        viewModel.uiState.value.enteredPin shouldBe ""
        viewModel.uiState.value.invalidPinCount shouldBe 1
        viewModel.uiState.value.invalidPinStatus shouldBe attemptStatus
        viewModel.uiState.value.errorMessage shouldBe R.string.security__pin_error_incorrect
    }

    @Test
    fun `reaching lockout threshold blocks key clicks and backspace and clears error message`() = runTest {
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
        val viewModel = ChangePinViewModel(securityRepository)

        enterPin(viewModel, "0000")
        advanceUntilIdle()

        viewModel.uiState.value.invalidPinStatus.shouldBlock shouldBe true
        viewModel.uiState.value.errorMessage shouldBe null
        viewModel.uiState.value.enteredPin shouldBe ""

        viewModel.onKeyClick(1)
        viewModel.onBackspaceClick()

        viewModel.uiState.value.enteredPin shouldBe ""
        coVerify(exactly = 1) { securityRepository.recordInvalidPinAttempt() }
    }

    @Test
    fun `countdown expiry unlocks input automatically`() = runTest {
        invalidPinStatusFlow.value = InvalidPinStatus(
            attempts = 3,
            lastAttemptSinceBootMs = 1_000L,
            shouldBlock = true,
            timeLeftMs = 1_000L,
            timeLeftMin = 1,
        )
        val viewModel = ChangePinViewModel(securityRepository)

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

        enterPin(viewModel, "1234")
        advanceUntilIdle()

        coVerify(exactly = 1) { securityRepository.editInvalidPinStatus(InvalidPinStatus.Default) }
        viewModel.uiState.value.currentPinVerified shouldBe true
    }

    @Test
    fun `correct current pin resets invalid pin status and sets currentPinVerified`() = runTest {
        val viewModel = ChangePinViewModel(securityRepository)

        enterPin(viewModel, "1234")
        advanceUntilIdle()

        coVerify(exactly = 1) { securityRepository.editInvalidPinStatus(InvalidPinStatus.Default) }
        viewModel.uiState.value.currentPinVerified shouldBe true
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
        val viewModel = ChangePinViewModel(securityRepository)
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

    private fun enterPin(viewModel: ChangePinViewModel, pin: String) {
        pin.forEach { digit -> viewModel.onKeyClick(digit.digitToInt()) }
    }
}