// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.android.qr

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap

interface QrGenerator {
    fun generateBitmap(content: String, size: Int = 768): Bitmap
    fun generateImageBitmap(content: String, size: Int = 768): ImageBitmap
    fun generatePngBytes(content: String, size: Int = 768): ByteArray
}