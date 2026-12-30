// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.feature.externalimport.domain

import com.twofasapp.android.qr.QrFilenameFormatter
import com.twofasapp.android.qr.QrGenerator
import com.twofasapp.android.qr.ServiceUriFormatter
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.domain.Service
import com.twofasapp.data.services.ServicesRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class QrCodesZipExporterTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val qrFilenameFormatter = mockk<QrFilenameFormatter> {
        every { formatUniquePngFilenames(any()) } answers {
            val used = mutableSetOf<String>()
            firstArg<List<Pair<String, String?>>>().map { (name, info) ->
                val base = listOfNotNull(name, info).joinToString("_")
                var candidate = base
                var counter = 2
                while (!used.add(candidate.lowercase())) {
                    candidate = "$base ($counter)"
                    counter++
                }
                "$candidate.png"
            }
        }
    }

    @Test
    fun `exports all services as unique png entries in zip`() = runTest {
        val services = listOf(
            Service.Preview.copy(id = 1L, name = "GitHub", info = "dev@example.com"),
            Service.Preview.copy(id = 2L, name = "GitHub", info = "dev@example.com"),
            Service.Preview.copy(id = 3L, name = "Google", info = null),
        )
        val repository = mockk<ServicesRepository> {
            coEvery { getServices() } returns services
        }
        val serviceUriFormatter = mockk<ServiceUriFormatter> {
            every { format(any()) } answers { "otpauth://totp/${firstArg<Service>().id}" }
        }
        val qrGenerator = mockk<QrGenerator> {
            every { generatePngBytes(any()) } answers { "png:${firstArg<String>()}".toByteArray() }
        }
        val exporter = QrCodesZipExporter(
            servicesRepository = repository,
            dispatchers = testDispatchers(StandardTestDispatcher(testScheduler)),
            qrGenerator = qrGenerator,
            qrFilenameFormatter = qrFilenameFormatter,
            serviceUriFormatter = serviceUriFormatter,
        )

        val output = ByteArrayOutputStream()
        val count = exporter.exportToStream(output)

        count shouldBe 3
        val entries = readZipEntries(output.toByteArray())
        entries.keys shouldBe setOf(
            "GitHub_dev@example.com.png",
            "GitHub_dev@example.com (2).png",
            "Google.png",
        )
        entries["GitHub_dev@example.com.png"] shouldBe "png:otpauth://totp/1"
        entries["GitHub_dev@example.com (2).png"] shouldBe "png:otpauth://totp/2"
        entries["Google.png"] shouldBe "png:otpauth://totp/3"
    }

    @Test
    fun `throws when there are no services to export`() = runTest {
        val repository = mockk<ServicesRepository> {
            coEvery { getServices() } returns emptyList()
        }
        val exporter = QrCodesZipExporter(
            servicesRepository = repository,
            dispatchers = testDispatchers(StandardTestDispatcher(testScheduler)),
            qrGenerator = mockk(),
            qrFilenameFormatter = qrFilenameFormatter,
            serviceUriFormatter = mockk(),
        )

        shouldThrow<IllegalStateException> {
            exporter.exportToStream(ByteArrayOutputStream())
        }
    }

    @Test
    fun `deletes partial target file when generation fails`() = runTest {
        val repository = mockk<ServicesRepository> {
            coEvery { getServices() } returns listOf(Service.Preview.copy(id = 1L))
        }
        val serviceUriFormatter = mockk<ServiceUriFormatter> {
            every { format(any()) } returns "otpauth://totp/1"
        }
        val qrGenerator = mockk<QrGenerator> {
            every { generatePngBytes(any()) } throws IllegalStateException("QR failure")
        }
        val exporter = QrCodesZipExporter(
            servicesRepository = repository,
            dispatchers = testDispatchers(StandardTestDispatcher(testScheduler)),
            qrGenerator = qrGenerator,
            qrFilenameFormatter = qrFilenameFormatter,
            serviceUriFormatter = serviceUriFormatter,
        )
        val target = tempFolder.newFile("export.zip")

        shouldThrow<IllegalStateException> {
            exporter.exportToFile(target)
        }

        target.exists() shouldBe false
    }

    @Test
    fun `propagates cancellation and deletes partial target file`() = runTest {
        val repository = mockk<ServicesRepository> {
            coEvery { getServices() } returns listOf(Service.Preview.copy(id = 1L))
        }
        val serviceUriFormatter = mockk<ServiceUriFormatter> {
            every { format(any()) } returns "otpauth://totp/1"
        }
        val qrGenerator = mockk<QrGenerator> {
            every { generatePngBytes(any()) } throws CancellationException("cancelled")
        }
        val exporter = QrCodesZipExporter(
            servicesRepository = repository,
            dispatchers = testDispatchers(StandardTestDispatcher(testScheduler)),
            qrGenerator = qrGenerator,
            qrFilenameFormatter = qrFilenameFormatter,
            serviceUriFormatter = serviceUriFormatter,
        )
        val target = tempFolder.newFile("cancelled.zip")

        shouldThrow<CancellationException> {
            exporter.exportToFile(target)
        }

        target.exists() shouldBe false
    }

    private fun testDispatchers(dispatcher: CoroutineDispatcher) = object : Dispatchers {
        override val io: CoroutineDispatcher = dispatcher
    }

    private fun readZipEntries(bytes: ByteArray): Map<String, String> {
        val result = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zipIn ->
            var entry = zipIn.nextEntry
            while (entry != null) {
                result[entry.name] = zipIn.readBytes().decodeToString()
                zipIn.closeEntry()
                entry = zipIn.nextEntry
            }
        }
        return result
    }
}