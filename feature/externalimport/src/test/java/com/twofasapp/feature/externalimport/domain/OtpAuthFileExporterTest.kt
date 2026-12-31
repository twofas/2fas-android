// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.domain

import com.twofasapp.android.qr.ServiceUriFormatter
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.domain.Service
import com.twofasapp.data.services.ServicesRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

class OtpAuthFileExporterTest {

    @Test
    fun `exports all services separated by newline without trailing newline`() = runTest {
        val services = listOf(
            Service.Preview.copy(id = 1L, name = "2FAS", secret = "2FAS"),
            Service.Preview.copy(id = 2L, name = "GitHub", secret = "GITHUB"),
            Service.Preview.copy(id = 3L, name = "Coinbase", secret = "COINBASE"),
        )
        val repository = mockk<ServicesRepository> {
            coEvery { getServices() } returns services
        }
        val serviceUriFormatter = mockk<ServiceUriFormatter> {
            every { format(any()) } answers {
                val service = firstArg<Service>()
                "otpauth://totp/yourname@mail.com?secret=${service.secret}"
            }
        }
        val exporter = OtpAuthFileExporter(
            servicesRepository = repository,
            dispatchers = testDispatchers(StandardTestDispatcher(testScheduler)),
            serviceUriFormatter = serviceUriFormatter,
        )

        val result = exporter.export()

        result.count shouldBe 3
        result.content shouldBe listOf(
            "otpauth://totp/yourname@mail.com?secret=2FAS",
            "otpauth://totp/yourname@mail.com?secret=GITHUB",
            "otpauth://totp/yourname@mail.com?secret=COINBASE",
        ).joinToString(separator = "\n")
    }

    @Test
    fun `exports single service without newline`() = runTest {
        val repository = mockk<ServicesRepository> {
            coEvery { getServices() } returns listOf(Service.Preview.copy(id = 1L, secret = "ONLY"))
        }
        val serviceUriFormatter = mockk<ServiceUriFormatter> {
            every { format(any()) } returns "otpauth://totp/only?secret=ONLY"
        }
        val exporter = OtpAuthFileExporter(
            servicesRepository = repository,
            dispatchers = testDispatchers(StandardTestDispatcher(testScheduler)),
            serviceUriFormatter = serviceUriFormatter,
        )

        val result = exporter.export()

        result.count shouldBe 1
        result.content shouldBe "otpauth://totp/only?secret=ONLY"
    }

    @Test
    fun `throws when there are no services to export`() = runTest {
        val repository = mockk<ServicesRepository> {
            coEvery { getServices() } returns emptyList()
        }
        val exporter = OtpAuthFileExporter(
            servicesRepository = repository,
            dispatchers = testDispatchers(StandardTestDispatcher(testScheduler)),
            serviceUriFormatter = mockk(),
        )

        shouldThrow<IllegalStateException> {
            exporter.export()
        }
    }

    private fun testDispatchers(dispatcher: CoroutineDispatcher) = object : Dispatchers {
        override val io: CoroutineDispatcher = dispatcher
    }
}