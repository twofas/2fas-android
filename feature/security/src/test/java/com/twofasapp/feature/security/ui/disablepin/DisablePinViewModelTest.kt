// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.disablepin

import com.twofasapp.data.session.SecurityRepository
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
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class DisablePinViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val pinOptionsFlow = MutableStateFlow(
        PinOptions(digits = PinDigits.Code4, trials = PinTrials.Trials3, timeout = PinTimeout.Timeout5),
    )

    private val securityRepository: SecurityRepository = mockk(relaxed = true) {
        every { observePinOptions() } returns pinOptionsFlow
        coEvery { getPin() } returns "1234"
    }

    private val biometricKeyProvider: BiometricKeyProvider = mockk(relaxed = true)

    @Test
    fun `correct pin clears pin deletes biometric key and finishes`() = runTest {
        val viewModel = DisablePinViewModel(securityRepository, biometricKeyProvider)

        viewModel.onKeyClick(1)
        viewModel.onKeyClick(2)
        viewModel.onKeyClick(3)
        viewModel.onKeyClick(4)
        advanceUntilIdle()

        coVerify(exactly = 1) { securityRepository.editPin("") }
        verify(exactly = 1) { biometricKeyProvider.deleteSecretKey() }
        viewModel.uiState.value.finished shouldBe true
    }

    @Test
    fun `incorrect pin does not clear pin or delete biometric key`() = runTest {
        val viewModel = DisablePinViewModel(securityRepository, biometricKeyProvider)

        viewModel.onKeyClick(0)
        viewModel.onKeyClick(0)
        viewModel.onKeyClick(0)
        viewModel.onKeyClick(0)
        advanceUntilIdle()

        coVerify(exactly = 0) { securityRepository.editPin(any()) }
        verify(exactly = 0) { biometricKeyProvider.deleteSecretKey() }
        viewModel.uiState.value.finished shouldBe false
        viewModel.uiState.value.errorMessage shouldBe R.string.security__pin_error_incorrect
    }
}