// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.di

import com.twofasapp.android.export.ExportFileStorage
import com.twofasapp.android.export.ExportFileStorageImpl
import com.twofasapp.android.export.OtpAuthFilenameFormatter
import com.twofasapp.android.export.OtpAuthFilenameFormatterImpl
import com.twofasapp.android.qr.QrFilenameFormatter
import com.twofasapp.android.qr.QrFilenameFormatterImpl
import com.twofasapp.android.qr.QrGenerator
import com.twofasapp.android.qr.QrGeneratorImpl
import com.twofasapp.android.qr.ServiceUriFormatter
import com.twofasapp.android.qr.ServiceUriFormatterImpl
import com.twofasapp.common.di.KoinModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

class AndroidModule : KoinModule {
    override fun provide() = module {
        singleOf(::QrGeneratorImpl) { bind<QrGenerator>() }
        singleOf(::QrFilenameFormatterImpl) { bind<QrFilenameFormatter>() }
        singleOf(::OtpAuthFilenameFormatterImpl) { bind<OtpAuthFilenameFormatter>() }
        singleOf(::ServiceUriFormatterImpl) { bind<ServiceUriFormatter>() }
        single<ExportFileStorage> {
            ExportFileStorageImpl(
                context = androidContext(),
                appBuild = get(),
                dispatchers = get(),
            )
        }
    }
}