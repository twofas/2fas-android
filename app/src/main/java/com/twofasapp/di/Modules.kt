// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.di

import com.twofasapp.android.di.AndroidModule
import com.twofasapp.cipher.di.CipherModule
import com.twofasapp.common.di.CommonModule
import com.twofasapp.data.browserext.di.DataBrowserExtModule
import com.twofasapp.data.cloud.di.CloudModule
import com.twofasapp.data.logs.di.DataLogsModule
import com.twofasapp.data.notifications.di.DataNotificationsModule
import com.twofasapp.data.push.di.DataPushModule
import com.twofasapp.data.services.di.DataServicesModule
import com.twofasapp.data.session.di.DataSessionModule
import com.twofasapp.feature.about.di.AboutModule
import com.twofasapp.feature.appsettings.di.CustomizationModule
import com.twofasapp.feature.backup.di.BackupModule
import com.twofasapp.feature.browserext.di.BrowserExtModule
import com.twofasapp.feature.developer.di.DeveloperModule
import com.twofasapp.feature.di.QrScanModule
import com.twofasapp.feature.externalimport.di.ExternalImportModule
import com.twofasapp.feature.home.di.HomeModule
import com.twofasapp.feature.security.di.SecurityModule
import com.twofasapp.feature.startup.di.StartupModule
import com.twofasapp.feature.trash.di.TrashModule
import com.twofasapp.feature.widget.di.WidgetModule
import com.twofasapp.network.di.NetworkModule
import org.koin.core.module.Module

object Modules {
    private val app = listOf(
        StartModule(),
        AppModule(),
        CommonModule(),
        AndroidModule(),
        NetworkModule(),
        CipherModule(),
        CloudModule(),
        StorageModule(),
    )

    private val data = listOf(
        DataNotificationsModule(),
        DataSessionModule(),
        DataServicesModule(),
        DataBrowserExtModule(),
        DataPushModule(),
        DataLogsModule(),
    )

    private val feature = listOf(
        MainModule(),
        StartupModule(),
        HomeModule(),
        ExternalImportModule(),
        CustomizationModule(),
        TrashModule(),
        AboutModule(),
        QrScanModule(),
        BackupModule(),
        WidgetModule(),
        BrowserExtModule(),
        SecurityModule(),
        DeveloperModule(),
    )

    fun provide(): List<Module> =
        buildList {
            addAll(app)
            addAll(data)
            addAll(feature)
        }.map { it.provide() }
}