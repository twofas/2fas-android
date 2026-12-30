// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.qr

import com.twofasapp.common.domain.Service

internal class ServiceUriFormatterImpl : ServiceUriFormatter {
    override fun format(service: Service): String = service.toUri()
}