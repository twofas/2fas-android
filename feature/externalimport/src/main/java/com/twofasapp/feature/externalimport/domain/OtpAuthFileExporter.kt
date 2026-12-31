// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.domain

import com.twofasapp.android.qr.ServiceUriFormatter
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.data.services.ServicesRepository
import kotlinx.coroutines.withContext

internal data class ExportedOtpAuthFile(
    val content: String,
    val count: Int,
)

internal class OtpAuthFileExporter(
    private val servicesRepository: ServicesRepository,
    private val dispatchers: Dispatchers,
    private val serviceUriFormatter: ServiceUriFormatter,
) {
    suspend fun export(): ExportedOtpAuthFile = withContext(dispatchers.io) {
        val services = servicesRepository.getServices()
        check(services.isNotEmpty()) { "No services to export" }

        val content = services.joinToString(separator = "\n") { serviceUriFormatter.format(it) }
        ExportedOtpAuthFile(
            content = content,
            count = services.size,
        )
    }
}