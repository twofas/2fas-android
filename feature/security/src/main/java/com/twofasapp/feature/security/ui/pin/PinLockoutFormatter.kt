package com.twofasapp.feature.security.ui.pin

import com.twofasapp.data.session.domain.InvalidPinStatus
import java.util.Locale
import kotlin.math.ceil

internal fun InvalidPinStatus.formattedTimeLeft(): String {
    val totalSeconds = ceil(timeLeftMs.coerceAtLeast(0L) / 1000.0).toLong()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}