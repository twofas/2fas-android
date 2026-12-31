// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.di

import com.twofasapp.common.di.KoinModule
import com.twofasapp.feature.externalimport.domain.AegisImporter
import com.twofasapp.feature.externalimport.domain.AndOtpImporter
import com.twofasapp.feature.externalimport.domain.AuthenticatorProImporter
import com.twofasapp.feature.externalimport.domain.BitwardenImporter
import com.twofasapp.feature.externalimport.domain.EnteImporter
import com.twofasapp.feature.externalimport.domain.GoogleAuthenticatorImporter
import com.twofasapp.feature.externalimport.domain.ImportType
import com.twofasapp.feature.externalimport.domain.LastPassImporter
import com.twofasapp.feature.externalimport.domain.OnePasswordImporter
import com.twofasapp.feature.externalimport.domain.OtpAuthFileExporter
import com.twofasapp.feature.externalimport.domain.OtpAuthFileImporter
import com.twofasapp.feature.externalimport.domain.ProtonAuthenticatorImporter
import com.twofasapp.feature.externalimport.domain.QrCodesZipExporter
import com.twofasapp.feature.externalimport.domain.RaivoImporter
import com.twofasapp.feature.externalimport.ui.exportfile.ExportOtpAuthFileViewModel
import com.twofasapp.feature.externalimport.ui.exportqr.ExportQrCodesViewModel
import com.twofasapp.feature.externalimport.ui.main.ExternalImportViewModel
import com.twofasapp.feature.externalimport.ui.result.ExternalImportResultViewModel
import com.twofasapp.feature.externalimport.ui.scan.ExternalImportScanViewModel
import com.twofasapp.feature.externalimport.ui.selector.ExternalImportSelectorViewModel
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

class ExternalImportModule : KoinModule {

    override fun provide() = module {
        viewModel { (importType: ImportType, importFileUri: String?, importFileContent: String?) ->
            ExternalImportResultViewModel(
                importType = importType,
                importFileUri = importFileUri,
                importFileContent = importFileContent,
                servicesRepository = get(),
                readQrFromImage = get(),
                googleAuthenticatorImporter = get(),
                aegisImporter = get(),
                raivoImporter = get(),
                lastPassImporter = get(),
                authenticatorProImporter = get(),
                andOtpImporter = get(),
                bitwardenImporter = get(),
                protonAuthenticatorImporter = get(),
                onePasswordImporter = get(),
                enteImporter = get(),
                otpAuthFileImporter = get(),
            )
        }
        viewModel { (initialContent: String?, fromGallery: Boolean) ->
            ExternalImportScanViewModel(
                initialContent = initialContent,
                fromGallery = fromGallery,
                readQrFromImage = get(),
                googleAuthenticatorImporter = get(),
            )
        }
        viewModel { (importType: ImportType) ->
            ExternalImportViewModel(
                importType = importType,
                readQrFromImage = get(),
                googleAuthenticatorImporter = get(),
            )
        }

        factoryOf(::GoogleAuthenticatorImporter)
        factoryOf(::AegisImporter)
        factoryOf(::RaivoImporter)
        factoryOf(::LastPassImporter)
        factoryOf(::AuthenticatorProImporter)
        factoryOf(::AndOtpImporter)
        factoryOf(::BitwardenImporter)
        factoryOf(::ProtonAuthenticatorImporter)
        factoryOf(::OnePasswordImporter)
        factoryOf(::EnteImporter)
        factoryOf(::OtpAuthFileExporter)
        factoryOf(::OtpAuthFileImporter)
        factoryOf(::QrCodesZipExporter)

        viewModelOf(::ExternalImportSelectorViewModel)
        viewModelOf(::ExportOtpAuthFileViewModel)
        viewModelOf(::ExportQrCodesViewModel)
    }
}