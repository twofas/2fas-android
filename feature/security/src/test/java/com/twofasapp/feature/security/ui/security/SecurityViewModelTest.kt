// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.security.ui.security

import com.twofasapp.data.session.SecurityRepository
import com.twofasapp.data.session.SettingsRepository
import com.twofasapp.data.session.domain.AppSettings
import com.twofasapp.data.session.domain.LockMethod
import com.twofasapp.data.session.domain.PinDigits
import com.twofasapp.data.session.domain.PinOptions
import com.twofasapp.data.session.domain.PinTimeout
import com.twofasapp.data.session.domain.PinTrials
import com.twofasapp.data.session.work.DisableScreenshotsWorkDispatcher
import com.twofasapp.feature.security.biometric.BiometricAvailability
import com.twofasapp.feature.security.biometric.BiometricKeyProvider
import com.twofasapp.feature.security.biometric.BiometricKeyState
import com.twofasapp.feature.security.testutil.MainDispatcherRule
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

class SecurityViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val lockMethodFlow = MutableStateFlow(LockMethod.Pin)
    private val pinOptionsFlow = MutableStateFlow(
        PinOptions(digits = PinDigits.Code4, trials = PinTrials.Trials3, timeout = PinTimeout.Timeout5),
    )
    private val appSettingsFlow = MutableStateFlow(AppSettings())

    private val securityRepository: SecurityRepository = mockk(relaxed = true) {
        every { observeLockMethod() } returns lockMethodFlow
        every { observePinOptions() } returns pinOptionsFlow
        every { getLockMethod() } answers { lockMethodFlow.value }
        io.mockk.coEvery { editLockMethod(any()) } answers { lockMethodFlow.value = firstArg() }
    }

    private val settingsRepository: SettingsRepository = mockk(relaxed = true) {
        every { observeAppSettings() } returns appSettingsFlow
    }

    private val disableScreenshotsWorkDispatcher: DisableScreenshotsWorkDispatcher = mockk(relaxed = true)

    private val biometricKeyProvider: BiometricKeyProvider = mockk(relaxed = true) {
        every { getAvailability() } returns BiometricAvailability.Available
        every { validateActiveBiometrics() } returns BiometricKeyState.Valid
    }

    private fun createViewModel() = SecurityViewModel(
        securityRepository = securityRepository,
        settingsRepository = settingsRepository,
        disableScreenshotsWorkDispatcher = disableScreenshotsWorkDispatcher,
        biometricKeyProvider = biometricKeyProvider,
    )

    @Test
    fun `refreshBiometricState updates availability for Available NotEnrolled and Unavailable`() = runTest {
        every { biometricKeyProvider.getAvailability() } returns BiometricAvailability.Available
        val viewModel = createViewModel()
        advanceUntilIdle()
        viewModel.uiState.value.biometricAvailability shouldBe BiometricAvailability.Available

        every { biometricKeyProvider.getAvailability() } returns BiometricAvailability.NotEnrolled
        viewModel.refreshBiometricState()
        advanceUntilIdle()
        viewModel.uiState.value.biometricAvailability shouldBe BiometricAvailability.NotEnrolled

        every { biometricKeyProvider.getAvailability() } returns BiometricAvailability.Unavailable
        viewModel.refreshBiometricState()
        advanceUntilIdle()
        viewModel.uiState.value.biometricAvailability shouldBe BiometricAvailability.Unavailable
    }

    @Test
    fun `invalidated biometrics deletes key switches to pin and emits dialog event once`() = runTest {
        lockMethodFlow.value = LockMethod.Biometrics
        every { biometricKeyProvider.getAvailability() } returns BiometricAvailability.NotEnrolled
        every { biometricKeyProvider.validateActiveBiometrics() } returns BiometricKeyState.Invalidated
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.refreshBiometricState()
        advanceUntilIdle()

        verify(exactly = 1) { biometricKeyProvider.deleteSecretKey() }
        coVerify(exactly = 1) { securityRepository.editLockMethod(LockMethod.Pin) }
        viewModel.uiState.value.lockMethod shouldBe LockMethod.Pin
        viewModel.uiState.value.biometricAvailability shouldBe BiometricAvailability.NotEnrolled
        viewModel.uiState.value.events shouldBe listOf(SecurityUiEvent.ShowBiometricInvalidatedDialog)
    }

    @Test
    fun `valid or temporarily unavailable biometrics keep biometric lock enabled`() = runTest {
        lockMethodFlow.value = LockMethod.Biometrics
        every { biometricKeyProvider.validateActiveBiometrics() } returns BiometricKeyState.Valid
        val viewModel = createViewModel()
        advanceUntilIdle()

        every { biometricKeyProvider.validateActiveBiometrics() } returns BiometricKeyState.TemporarilyUnavailable
        viewModel.refreshBiometricState()
        advanceUntilIdle()

        verify(exactly = 0) { biometricKeyProvider.deleteSecretKey() }
        coVerify(exactly = 0) { securityRepository.editLockMethod(LockMethod.Pin) }
        viewModel.uiState.value.lockMethod shouldBe LockMethod.Biometrics
        viewModel.uiState.value.events shouldBe emptyList()
    }

    @Test
    fun `updateBiometricLock false deletes key and switches to pin`() = runTest {
        lockMethodFlow.value = LockMethod.Biometrics
        val viewModel = createViewModel()

        viewModel.updateBiometricLock(false)
        advanceUntilIdle()

        verify(exactly = 1) { biometricKeyProvider.deleteSecretKey() }
        coVerify(exactly = 1) { securityRepository.editLockMethod(LockMethod.Pin) }
    }

    @Test
    fun `updateBiometricLock true does not delete key and switches to biometrics`() = runTest {
        lockMethodFlow.value = LockMethod.Pin
        val viewModel = createViewModel()

        viewModel.updateBiometricLock(true)
        advanceUntilIdle()

        verify(exactly = 0) { biometricKeyProvider.deleteSecretKey() }
        coVerify(exactly = 1) { securityRepository.editLockMethod(LockMethod.Biometrics) }
    }

    @Test
    fun `consumeEvent removes the event from uiState`() = runTest {
        lockMethodFlow.value = LockMethod.Biometrics
        every { biometricKeyProvider.validateActiveBiometrics() } returns BiometricKeyState.Invalidated
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.uiState.value.events shouldBe listOf(SecurityUiEvent.ShowBiometricInvalidatedDialog)

        viewModel.consumeEvent(SecurityUiEvent.ShowBiometricInvalidatedDialog)
        viewModel.uiState.value.events shouldBe emptyList()
    }
}