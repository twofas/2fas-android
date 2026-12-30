// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.export

import java.io.File

interface ExportFileStorage {
    suspend fun saveToShareCache(filename: String, bytes: ByteArray): String
    suspend fun writeToDestination(destinationUri: String, bytes: ByteArray)
    suspend fun prepareExportFile(filename: String): File
    fun getShareUri(file: File): String
    suspend fun copyToDestination(sourceFile: File, destinationUri: String)
}