// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.export

import android.content.Context
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.twofasapp.common.coroutines.Dispatchers
import com.twofasapp.common.environment.AppBuild
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

internal class ExportFileStorageImpl(
    private val context: Context,
    private val appBuild: AppBuild,
    private val dispatchers: Dispatchers,
) : ExportFileStorage {

    override suspend fun saveToShareCache(filename: String, bytes: ByteArray): String = withContext(dispatchers.io) {
        val file = prepareExportFileInternal(filename)
        file.writeBytes(bytes)
        FileProvider.getUriForFile(context, appBuild.id, file).toString()
    }

    override suspend fun writeToDestination(destinationUri: String, bytes: ByteArray) {
        withContext(dispatchers.io) {
            val outputStream = openTruncatingOutputStream(destinationUri)
            outputStream.use { stream ->
                stream.write(bytes)
                (stream as? FileOutputStream)?.channel?.truncate(bytes.size.toLong())
            }
        }
    }

    override suspend fun prepareExportFile(filename: String): File = withContext(dispatchers.io) {
        prepareExportFileInternal(filename)
    }

    override fun getShareUri(file: File): String = FileProvider.getUriForFile(context, appBuild.id, file).toString()

    override suspend fun copyToDestination(sourceFile: File, destinationUri: String) {
        withContext(dispatchers.io) {
            val outputStream = openTruncatingOutputStream(destinationUri)
            outputStream.use { stream ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(stream)
                }
                (stream as? FileOutputStream)?.channel?.truncate(sourceFile.length())
            }
        }
    }

    private fun prepareExportFileInternal(filename: String): File {
        val exportDir = File(context.cacheDir, EXPORT_DIR_NAME)
        exportDir.deleteRecursively()
        exportDir.mkdirs()
        return File(exportDir, filename)
    }

    private fun openTruncatingOutputStream(destinationUri: String) =
        run {
            val uri = destinationUri.toUri()
            runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
                ?: context.contentResolver.openOutputStream(uri, "w")
                ?: error("Unable to open output stream")
        }

    private companion object {
        const val EXPORT_DIR_NAME = "export"
    }
}