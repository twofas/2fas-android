// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.navigation

import androidx.compose.runtime.Composable
import com.twofasapp.android.navigation.Navigator
import com.twofasapp.android.navigation.Screen
import com.twofasapp.feature.externalimport.domain.ImportType
import com.twofasapp.feature.externalimport.ui.exportfile.ExportOtpAuthFileScreen
import com.twofasapp.feature.externalimport.ui.exportfile.ExportOtpAuthFileViewModel
import com.twofasapp.feature.externalimport.ui.exportqr.ExportQrCodesScreen
import com.twofasapp.feature.externalimport.ui.exportqr.ExportQrCodesViewModel
import com.twofasapp.feature.externalimport.ui.main.ExternalImportScreen
import com.twofasapp.feature.externalimport.ui.result.ExternalImportResultScreen
import com.twofasapp.feature.externalimport.ui.scan.ExternalImportScanScreen
import com.twofasapp.feature.externalimport.ui.selector.ExternalImportSelectorScreen
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@Composable
fun ExternalImportSelectorRoute() {
    ExternalImportSelectorScreen()
}

@Composable
fun ExternalImportRoute(
    importType: ImportType,
) {
    ExternalImportScreen(importType = importType)
}

@Composable
fun ExternalImportScanRoute(
    importType: ImportType,
    initialContent: String?,
    fromGallery: Boolean,
) {
    ExternalImportScanScreen(
        importType = importType,
        initialContent = initialContent,
        fromGallery = fromGallery,
    )
}

@Composable
fun ExternalImportResultRoute(
    importType: ImportType,
    importFileUri: String?,
    importFileContent: String?,
) {
    ExternalImportResultScreen(
        importType = importType,
        importFileUri = importFileUri,
        importFileContent = importFileContent,
    )
}

@Composable
fun ExportOtpAuthFileRoute(
    openAuth: (successCallback: () -> Unit) -> Unit,
    navigator: Navigator = koinInject(),
) {
    val viewModel: ExportOtpAuthFileViewModel = koinViewModel()

    ExportOtpAuthFileScreen(
        onBackClick = { navigator.back() },
        onSecurityClick = { navigator.open(Screen.Security) },
        onAuthenticateShareClick = { openAuth { viewModel.onShareAuthenticated() } },
        onAuthenticateSaveClick = { openAuth { viewModel.onSaveAuthenticated() } },
        viewModel = viewModel,
    )
}

@Composable
fun ExportQrCodesRoute(
    openAuth: (successCallback: () -> Unit) -> Unit,
    navigator: Navigator = koinInject(),
) {
    val viewModel: ExportQrCodesViewModel = koinViewModel()

    ExportQrCodesScreen(
        onBackClick = { navigator.back() },
        onSecurityClick = { navigator.open(Screen.Security) },
        onAuthenticateShareClick = { openAuth { viewModel.onShareAuthenticated() } },
        onAuthenticateSaveClick = { openAuth { viewModel.onSaveAuthenticated() } },
        viewModel = viewModel,
    )
}