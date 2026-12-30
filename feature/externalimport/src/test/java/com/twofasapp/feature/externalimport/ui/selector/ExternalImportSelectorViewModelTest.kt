// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.ui.selector

import com.twofasapp.common.domain.Service
import com.twofasapp.data.services.ServicesRepository
import com.twofasapp.feature.externalimport.testutil.MainDispatcherRule
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class ExternalImportSelectorViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `updates hasServices reactively when services change`() = runTest {
        val servicesFlow = MutableStateFlow<List<Service>>(emptyList())
        val repository = mockk<ServicesRepository> {
            every { observeServices() } returns servicesFlow
        }

        val viewModel = ExternalImportSelectorViewModel(servicesRepository = repository)
        viewModel.uiState.value.hasServices shouldBe false

        servicesFlow.value = listOf(Service.Preview.copy(id = 1L))
        viewModel.uiState.value.hasServices shouldBe true

        servicesFlow.value = emptyList()
        viewModel.uiState.value.hasServices shouldBe false
    }
}