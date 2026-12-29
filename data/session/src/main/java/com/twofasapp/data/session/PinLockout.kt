package com.twofasapp.data.session

import com.twofasapp.common.time.TimeProvider
import com.twofasapp.data.session.domain.InvalidPinStatus
import com.twofasapp.data.session.local.model.InvalidPinStatusEntity
import com.twofasapp.data.session.local.model.PinOptionsEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.transformLatest
import kotlin.math.ceil

internal fun computeInvalidPinStatus(
    status: InvalidPinStatusEntity,
    options: PinOptionsEntity,
    now: Long,
): InvalidPinStatus {
    val elapsedSinceLastAttempt = now - status.lastAttemptSinceBootMs
    val rawTimeLeftMs = options.timeout - elapsedSinceLastAttempt

    val shouldBlock = when {
        options.trials <= 0 -> false
        status.attempts < options.trials -> false
        now < status.lastAttemptSinceBootMs -> false // User restarted device
        rawTimeLeftMs <= 0L -> false // Timeout elapsed
        else -> true
    }

    val timeLeftMs = if (shouldBlock) rawTimeLeftMs else 0L

    return InvalidPinStatus(
        attempts = status.attempts,
        lastAttemptSinceBootMs = status.lastAttemptSinceBootMs,
        shouldBlock = shouldBlock,
        timeLeftMs = timeLeftMs,
        timeLeftMin = ceil(timeLeftMs / 1000.0 / 60.0).toInt(),
    )
}

internal fun nextInvalidPinStatusEntity(
    current: InvalidPinStatusEntity,
    options: PinOptionsEntity,
    now: Long,
): InvalidPinStatusEntity {
    if (options.trials <= 0) {
        return InvalidPinStatusEntity()
    }

    val isDeviceRestarted = now < current.lastAttemptSinceBootMs
    val isExpiredLockout = current.attempts >= options.trials &&
        now - current.lastAttemptSinceBootMs >= options.timeout
    val nextAttempts = if (isDeviceRestarted || isExpiredLockout) 1 else current.attempts + 1

    return InvalidPinStatusEntity(
        attempts = nextAttempts,
        lastAttemptSinceBootMs = now,
    )
}

internal fun invalidPinStatusFlow(
    invalidPinStatusFlow: Flow<InvalidPinStatusEntity>,
    pinOptionsFlow: Flow<PinOptionsEntity>,
    timeProvider: TimeProvider,
): Flow<InvalidPinStatus> = combine(
    invalidPinStatusFlow,
    pinOptionsFlow,
) { status, options ->
    status to options
}.transformLatest { (status, options) ->
    while (true) {
        val computed = computeInvalidPinStatus(
            status = status,
            options = options,
            now = timeProvider.systemElapsedTime(),
        )
        emit(computed)
        if (!computed.shouldBlock) break

        val remainderMs = computed.timeLeftMs % 1_000L
        val nextDelayMs = (if (remainderMs == 0L) 1_000L else remainderMs).coerceAtLeast(1L)
        delay(nextDelayMs)
    }
}