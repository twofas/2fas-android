// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.session

import app.cash.turbine.test
import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.session.local.model.InvalidPinStatusEntity
import com.twofasapp.data.session.local.model.PinOptionsEntity
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PinLockoutTest {

    private val defaultOptions = PinOptionsEntity(
        digits = 4,
        trials = 3,
        timeout = 5 * 60 * 1000,
    )

    private fun createPinLockout(nowProvider: () -> Long = { 0L }) = PinLockout(
        timeProvider = object : TimeProvider {
            override fun systemCurrentTime(): Long = nowProvider()
            override fun systemElapsedTime(): Long = nowProvider()
            override fun realCurrentTime(): Long = nowProvider()
        },
    )

    @Test
    fun `compute does not block below trial limit`() {
        val pinLockout = createPinLockout { 2_000L }
        val status = InvalidPinStatusEntity(attempts = 2, lastAttemptSinceBootMs = 1_000L)

        val result = pinLockout.compute(status = status, options = defaultOptions)

        result.shouldBlock shouldBe false
        result.timeLeftMs shouldBe 0L
        result.timeLeftMin shouldBe 0
    }

    @Test
    fun `compute blocks at trial limit with remaining time`() {
        val pinLockout = createPinLockout { 70_000L }
        val status = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 10_000L)

        val result = pinLockout.compute(status = status, options = defaultOptions)

        result.shouldBlock shouldBe true
        result.timeLeftMs shouldBe 240_000L
        result.timeLeftMin shouldBe 4
    }

    @Test
    fun `compute unblocks at exact timeout boundary`() {
        val pinLockout = createPinLockout { 10_000L + defaultOptions.timeout }
        val status = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 10_000L)

        val result = pinLockout.compute(status = status, options = defaultOptions)

        result.shouldBlock shouldBe false
        result.timeLeftMs shouldBe 0L
        result.timeLeftMin shouldBe 0
    }

    @Test
    fun `compute does not block when trials is NoLimit`() {
        val pinLockout = createPinLockout { 11_000L }
        val status = InvalidPinStatusEntity(attempts = 10, lastAttemptSinceBootMs = 10_000L)
        val noLimitOptions = defaultOptions.copy(trials = -1)

        val result = pinLockout.compute(status = status, options = noLimitOptions)

        result.shouldBlock shouldBe false
        result.timeLeftMs shouldBe 0L
    }

    @Test
    fun `compute does not block after device restart`() {
        val pinLockout = createPinLockout { 5_000L }
        val status = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 50_000L)

        val result = pinLockout.compute(status = status, options = defaultOptions)

        result.shouldBlock shouldBe false
        result.timeLeftMs shouldBe 0L
    }

    @Test
    fun `nextAttempt increments attempts before lockout`() {
        val pinLockout = createPinLockout { 2_000L }
        val current = InvalidPinStatusEntity(attempts = 1, lastAttemptSinceBootMs = 1_000L)

        val updated = pinLockout.nextAttempt(current = current, options = defaultOptions)

        updated shouldBe InvalidPinStatusEntity(attempts = 2, lastAttemptSinceBootMs = 2_000L)
    }

    @Test
    fun `nextAttempt resets attempts to 1 after lockout expires`() {
        val now = 10_000L + defaultOptions.timeout
        val pinLockout = createPinLockout { now }
        val current = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 10_000L)

        val updated = pinLockout.nextAttempt(current = current, options = defaultOptions)

        updated shouldBe InvalidPinStatusEntity(attempts = 1, lastAttemptSinceBootMs = now)
    }

    @Test
    fun `nextAttempt resets attempts to 1 after device restart`() {
        val pinLockout = createPinLockout { 1_000L }
        val current = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 50_000L)

        val updated = pinLockout.nextAttempt(current = current, options = defaultOptions)

        updated shouldBe InvalidPinStatusEntity(attempts = 1, lastAttemptSinceBootMs = 1_000L)
    }

    @Test
    fun `nextAttempt returns default when trials is NoLimit`() {
        val pinLockout = createPinLockout { 2_000L }
        val current = InvalidPinStatusEntity(attempts = 2, lastAttemptSinceBootMs = 1_000L)
        val noLimitOptions = defaultOptions.copy(trials = -1)

        val updated = pinLockout.nextAttempt(current = current, options = noLimitOptions)

        updated shouldBe InvalidPinStatusEntity()
    }

    @Test
    fun `observe emits once when not blocked`() = runTest {
        val baseTime = 1_000L
        val pinLockout = createPinLockout { baseTime + testScheduler.currentTime }
        val statusFlow = MutableStateFlow(InvalidPinStatusEntity(attempts = 1, lastAttemptSinceBootMs = baseTime))
        val optionsFlow = MutableStateFlow(defaultOptions)

        pinLockout.observe(statusFlow, optionsFlow).test {
            val item = awaitItem()
            item.shouldBlock shouldBe false
            item.timeLeftMs shouldBe 0L
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observe ticks down every second and unblocks when timeout elapses`() = runTest {
        val baseTime = 1_000L
        val pinLockout = createPinLockout { baseTime + testScheduler.currentTime }
        val statusFlow = MutableStateFlow(InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = baseTime))
        val optionsFlow = MutableStateFlow(PinOptionsEntity(digits = 4, trials = 3, timeout = 3_000))

        pinLockout.observe(statusFlow, optionsFlow).test {
            awaitItem().let {
                it.shouldBlock shouldBe true
                it.timeLeftMs shouldBe 3_000L
            }
            awaitItem().let {
                it.shouldBlock shouldBe true
                it.timeLeftMs shouldBe 2_000L
            }
            awaitItem().let {
                it.shouldBlock shouldBe true
                it.timeLeftMs shouldBe 1_000L
            }
            awaitItem().let {
                it.shouldBlock shouldBe false
                it.timeLeftMs shouldBe 0L
            }
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observe reacts immediately when pin options change`() = runTest {
        val baseTime = 1_000L
        val pinLockout = createPinLockout { baseTime + testScheduler.currentTime }
        val statusFlow = MutableStateFlow(InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = baseTime))
        val optionsFlow = MutableStateFlow(PinOptionsEntity(digits = 4, trials = 5, timeout = 3_000))

        pinLockout.observe(statusFlow, optionsFlow).test {
            awaitItem().shouldBlock shouldBe false

            optionsFlow.value = PinOptionsEntity(digits = 4, trials = 3, timeout = 3_000)
            awaitItem().let {
                it.shouldBlock shouldBe true
                it.timeLeftMs shouldBe 3_000L
            }

            cancelAndIgnoreRemainingEvents()
        }
    }
}