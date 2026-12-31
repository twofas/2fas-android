// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.selector

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.twofasapp.android.navigation.Navigator
import com.twofasapp.android.navigation.Screen
import com.twofasapp.core.design.MdtIcons
import com.twofasapp.core.design.R
import com.twofasapp.core.design.feature.settings.OptionEntry
import com.twofasapp.core.design.feature.settings.OptionHeader
import com.twofasapp.core.design.feature.settings.OptionHeaderContentPaddingFirst
import com.twofasapp.core.design.foundation.preview.PreviewTheme
import com.twofasapp.core.design.foundation.topbar.TopAppBar
import com.twofasapp.feature.externalimport.domain.ImportType
import com.twofasapp.locale.MdtLocale
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

@Composable
internal fun ExternalImportSelectorScreen(
    viewModel: ExternalImportSelectorViewModel = koinViewModel(),
    navigator: Navigator = koinInject(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Content(
        uiState = uiState,
        onImportTypeSelected = { navigator.open(Screen.ExternalImport(importType = it.name)) },
        onExportOtpAuthFileClick = { navigator.open(Screen.ExportOtpAuthFile) },
        onExportQrCodesClick = { navigator.open(Screen.ExportQrCodes) },
    )
}

@Composable
private fun Content(
    uiState: ExternalImportSelectorUiState = ExternalImportSelectorUiState(hasServices = true),
    onImportTypeSelected: (ImportType) -> Unit = {},
    onExportOtpAuthFileClick: () -> Unit = {},
    onExportQrCodesClick: () -> Unit = {},
) {
    Scaffold(
        topBar = { TopAppBar(MdtLocale.strings.settingsTransfer) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            item {
                OptionEntry(
                    title = null,
                    subtitle = MdtLocale.strings.externalImportNotice,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                )
            }

            item {
                OptionHeader(
                    text = MdtLocale.strings.transferImportSectionTitle,
                    contentPadding = OptionHeaderContentPaddingFirst,
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportGoogleAuthenticator,
                    image = painterResource(id = R.drawable.logo_google_authenticator),
                    onClick = { onImportTypeSelected(ImportType.GoogleAuthenticator) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportLastPass,
                    image = painterResource(id = R.drawable.logo_lastpass),
                    onClick = { onImportTypeSelected(ImportType.LastPass) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportOnePassword,
                    image = painterResource(id = R.drawable.logo_onepassword),
                    onClick = { onImportTypeSelected(ImportType.OnePassword) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportAegis,
                    image = painterResource(id = R.drawable.logo_aegis),
                    onClick = { onImportTypeSelected(ImportType.Aegis) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportProtonAuthenticator,
                    image = painterResource(id = R.drawable.logo_proton_authenticator),
                    onClick = { onImportTypeSelected(ImportType.ProtonAuthenticator) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportBitwarden,
                    image = painterResource(id = R.drawable.logo_bitwarden),
                    onClick = { onImportTypeSelected(ImportType.Bitwarden) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportEnte,
                    image = painterResource(id = R.drawable.logo_ente),
                    onClick = { onImportTypeSelected(ImportType.Ente) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportAuthenticatorPro,
                    image = painterResource(id = R.drawable.logo_authenticatorpro),
                    onClick = { onImportTypeSelected(ImportType.AuthenticatorPro) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportAndOtp,
                    image = painterResource(id = R.drawable.logo_andotp),
                    onClick = { onImportTypeSelected(ImportType.AndOtp) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportRaivo,
                    image = painterResource(id = R.drawable.logo_raivo),
                    onClick = { onImportTypeSelected(ImportType.Raivo) },
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.externalImportOtpAuthFile,
                    icon = MdtIcons.Document,
                    onClick = { onImportTypeSelected(ImportType.OtpAuthFile) },
                )
            }

            item {
                OptionHeader(
                    text = MdtLocale.strings.transferExportSectionTitle,
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.transferExportOtpFile,
                    icon = MdtIcons.Document,
                    enabled = uiState.hasServices,
                    onClick = onExportOtpAuthFileClick,
                )
            }

            item {
                OptionEntry(
                    title = MdtLocale.strings.transferExportOtpQr,
                    icon = MdtIcons.Qr,
                    enabled = uiState.hasServices,
                    onClick = onExportQrCodesClick,
                )
            }
        }
    }
}

@Preview
@Composable
private fun Preview() {
    PreviewTheme {
        Content()
    }
}