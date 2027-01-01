// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.common.ktx

private val camelRegex = "(?<=[a-zA-Z])[A-Z]".toRegex()
private val snakeRegex = "_[a-zA-Z]".toRegex()

fun String.snakeCaseLower(): String {
    return replace(camelRegex) { "_${it.value}" }.lowercase()
}

fun String.snakeCaseUpper(): String {
    return replace(camelRegex) { "_${it.value}" }.uppercase()
}

fun String.camelCase(): String {
    return replace(snakeRegex) { it.value.replace("_", "").uppercase() }
}

fun String.camelCaseBeginLower(): String {
    return camelCase().replaceFirstChar { it.lowercase() }
}

fun String.camelCaseBeginUpper(): String {
    return camelCase().replaceFirstChar { it.uppercase() }
}

inline fun <reified T : Enum<*>> legacyEnumValueOrNull(name: String?): T? =
    T::class.java.enumConstants?.firstOrNull { it.name == name }

inline fun <reified T : Enum<*>> enumValueIgnoreCaseOrNull(name: String?): T? =
    T::class.java.enumConstants?.firstOrNull { it.name.equals(name, ignoreCase = true) }

fun String.insert(insertAt: Int, string: String): String {
    return this.substring(0, insertAt) + string + this.substring(insertAt, this.length)
}

fun String.removeWhiteCharacters(): String {
    return replace(" ", "")
}

inline fun <reified T : Enum<*>> enumValueOrNull(name: String?): T? =
    T::class.java.enumConstants?.firstOrNull { it.name == name }

fun <T : Enum<*>> enumValueOrNull(cls: Class<T>, name: String?): T? {
    return cls.enumConstants?.firstOrNull { it.name == name }
}