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
import com.twofasapp.data.services.ServicesRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal class QrCodesZipExporter(
    private val servicesRepository: ServicesRepository,
    private val dispatchers: Dispatchers,
    private val qrGenerator: QrGenerator,
    private val qrFilenameFormatter: QrFilenameFormatter,
    private val serviceUriFormatter: ServiceUriFormatter,
) {
    suspend fun exportToStream(outputStream: OutputStream): Int = withContext(dispatchers.io) {
        val services = servicesRepository.getServices()
        check(services.isNotEmpty()) { "No services to export" }

        val filenames = qrFilenameFormatter.formatUniquePngFilenames(
            entries = services.map { it.name to it.info },
        )

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zipOut ->
            services.forEachIndexed { index, service ->
                currentCoroutineContext().ensureActive()
                val pngBytes = qrGenerator.generatePngBytes(serviceUriFormatter.format(service))
                zipOut.putNextEntry(ZipEntry(filenames[index]))
                zipOut.write(pngBytes)
                zipOut.closeEntry()
            }
        }

        services.size
    }

    suspend fun exportToFile(targetFile: File): Int = withContext(dispatchers.io) {
        targetFile.parentFile?.mkdirs()
        try {
            FileOutputStream(targetFile).use { exportToStream(it) }
        } catch (e: Throwable) {
            targetFile.delete()
            throw e
        }
    }
}