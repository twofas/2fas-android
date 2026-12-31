// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.notifications.remote

import com.twofasapp.common.time.TimeFormat
import com.twofasapp.common.time.TimeFormatter
import com.twofasapp.data.notifications.remote.model.NotificationJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import java.time.Instant
import java.util.Locale

internal class NotificationsRemoteSource(
    private val client: HttpClient,
    private val timeFormatter: TimeFormatter,
) {

    suspend fun fetchNotifications(
        appInstallTime: Instant?,
        noCompanionAppFromTime: Instant?,
    ): List<NotificationJson> {
        return client.get("https://notify.2fas.com") {
            parameter("platform", "android")
            parameter("app", "auth")
            parameter("lang", Locale.getDefault().toString())

            appInstallTime?.let {
                parameter("published_after", timeFormatter.format(it, TimeFormat.IsoInstant))
            }

            noCompanionAppFromTime?.let {
                parameter("no_companion_app_from", timeFormatter.format(it, TimeFormat.IsoInstant))
            }
        }.body()
    }
}