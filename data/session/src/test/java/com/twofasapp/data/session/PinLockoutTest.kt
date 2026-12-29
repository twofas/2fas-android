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

    @Test
    fun `computeInvalidPinStatus does not block below trial limit`() {
        val status = InvalidPinStatusEntity(attempts = 2, lastAttemptSinceBootMs = 1_000L)

        val result = computeInvalidPinStatus(status = status, options = defaultOptions, now = 2_000L)

        result.shouldBlock shouldBe false
        result.timeLeftMs shouldBe 0L
        result.timeLeftMin shouldBe 0
    }

    @Test
    fun `computeInvalidPinStatus blocks at trial limit with remaining time`() {
        val status = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 10_000L)

        val result = computeInvalidPinStatus(status = status, options = defaultOptions, now = 70_000L)

        result.shouldBlock shouldBe true
        result.timeLeftMs shouldBe 240_000L
        result.timeLeftMin shouldBe 4
    }

    @Test
    fun `computeInvalidPinStatus unblocks at exact timeout boundary`() {
        val status = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 10_000L)

        val result = computeInvalidPinStatus(
            status = status,
            options = defaultOptions,
            now = 10_000L + defaultOptions.timeout,
        )

        result.shouldBlock shouldBe false
        result.timeLeftMs shouldBe 0L
        result.timeLeftMin shouldBe 0
    }

    @Test
    fun `computeInvalidPinStatus does not block when trials is NoLimit`() {
        val status = InvalidPinStatusEntity(attempts = 10, lastAttemptSinceBootMs = 10_000L)
        val noLimitOptions = defaultOptions.copy(trials = -1)

        val result = computeInvalidPinStatus(status = status, options = noLimitOptions, now = 11_000L)

        result.shouldBlock shouldBe false
        result.timeLeftMs shouldBe 0L
    }

    @Test
    fun `computeInvalidPinStatus does not block after device restart`() {
        val status = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 50_000L)

        val result = computeInvalidPinStatus(status = status, options = defaultOptions, now = 5_000L)

        result.shouldBlock shouldBe false
        result.timeLeftMs shouldBe 0L
    }

    @Test
    fun `nextInvalidPinStatusEntity increments attempts before lockout`() {
        val current = InvalidPinStatusEntity(attempts = 1, lastAttemptSinceBootMs = 1_000L)

        val updated = nextInvalidPinStatusEntity(current = current, options = defaultOptions, now = 2_000L)

        updated shouldBe InvalidPinStatusEntity(attempts = 2, lastAttemptSinceBootMs = 2_000L)
    }

    @Test
    fun `nextInvalidPinStatusEntity resets attempts to 1 after lockout expires`() {
        val current = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 10_000L)
        val now = 10_000L + defaultOptions.timeout

        val updated = nextInvalidPinStatusEntity(current = current, options = defaultOptions, now = now)

        updated shouldBe InvalidPinStatusEntity(attempts = 1, lastAttemptSinceBootMs = now)
    }

    @Test
    fun `nextInvalidPinStatusEntity resets attempts to 1 after device restart`() {
        val current = InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = 50_000L)

        val updated = nextInvalidPinStatusEntity(current = current, options = defaultOptions, now = 1_000L)

        updated shouldBe InvalidPinStatusEntity(attempts = 1, lastAttemptSinceBootMs = 1_000L)
    }

    @Test
    fun `nextInvalidPinStatusEntity returns default when trials is NoLimit`() {
        val current = InvalidPinStatusEntity(attempts = 2, lastAttemptSinceBootMs = 1_000L)
        val noLimitOptions = defaultOptions.copy(trials = -1)

        val updated = nextInvalidPinStatusEntity(current = current, options = noLimitOptions, now = 2_000L)

        updated shouldBe InvalidPinStatusEntity()
    }

    @Test
    fun `invalidPinStatusFlow emits once when not blocked`() = runTest {
        val baseTime = 1_000L
        val timeProvider = object : TimeProvider {
            override fun systemCurrentTime(): Long = baseTime + testScheduler.currentTime
            override fun systemElapsedTime(): Long = baseTime + testScheduler.currentTime
            override fun realCurrentTime(): Long = baseTime + testScheduler.currentTime
        }
        val statusFlow = MutableStateFlow(InvalidPinStatusEntity(attempts = 1, lastAttemptSinceBootMs = baseTime))
        val optionsFlow = MutableStateFlow(defaultOptions)

        invalidPinStatusFlow(statusFlow, optionsFlow, timeProvider).test {
            val item = awaitItem()
            item.shouldBlock shouldBe false
            item.timeLeftMs shouldBe 0L
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `invalidPinStatusFlow ticks down every second and unblocks when timeout elapses`() = runTest {
        val baseTime = 1_000L
        val timeProvider = object : TimeProvider {
            override fun systemCurrentTime(): Long = baseTime + testScheduler.currentTime
            override fun systemElapsedTime(): Long = baseTime + testScheduler.currentTime
            override fun realCurrentTime(): Long = baseTime + testScheduler.currentTime
        }
        val statusFlow = MutableStateFlow(InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = baseTime))
        val optionsFlow = MutableStateFlow(PinOptionsEntity(digits = 4, trials = 3, timeout = 3_000))

        invalidPinStatusFlow(statusFlow, optionsFlow, timeProvider).test {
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
    fun `invalidPinStatusFlow reacts immediately when pin options change`() = runTest {
        val baseTime = 1_000L
        val timeProvider = object : TimeProvider {
            override fun systemCurrentTime(): Long = baseTime + testScheduler.currentTime
            override fun systemElapsedTime(): Long = baseTime + testScheduler.currentTime
            override fun realCurrentTime(): Long = baseTime + testScheduler.currentTime
        }
        val statusFlow = MutableStateFlow(InvalidPinStatusEntity(attempts = 3, lastAttemptSinceBootMs = baseTime))
        val optionsFlow = MutableStateFlow(PinOptionsEntity(digits = 4, trials = 5, timeout = 3_000))

        invalidPinStatusFlow(statusFlow, optionsFlow, timeProvider).test {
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