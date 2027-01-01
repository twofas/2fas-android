// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.common.di

import com.twofasapp.common.coroutines.AppDispatchers
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.environment.DeviceIdProvider
import com.twofasapp.common.environment.DeviceIdProviderImpl
import com.twofasapp.common.time.TimeFormatter
import com.twofasapp.common.time.TimeFormatterImpl
import org.koin.core.module.Module
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

class CommonModule : KoinModule {

    override fun provide(): Module = module {
        singleOf(::AppDispatchers) { bind<Dispatchers>() }
        singleOf(::TimeFormatterImpl) { bind<TimeFormatter>() }
        singleOf(::DeviceIdProviderImpl) { bind<DeviceIdProvider>() }
    }
}