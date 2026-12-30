// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.selector

import androidx.lifecycle.ViewModel
import com.twofasapp.common.ktx.launchScoped
import com.twofasapp.data.services.ServicesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update

internal class ExternalImportSelectorViewModel(
    private val servicesRepository: ServicesRepository,
) : ViewModel() {

    val uiState = MutableStateFlow(ExternalImportSelectorUiState())

    init {
        launchScoped {
            servicesRepository.observeServices()
                .distinctUntilChangedBy { it.isNotEmpty() }
                .collect { services ->
                    uiState.update { it.copy(hasServices = services.isNotEmpty()) }
                }
        }
    }
}