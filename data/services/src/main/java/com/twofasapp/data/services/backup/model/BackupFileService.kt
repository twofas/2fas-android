// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2027 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class BackupFileService(
    @SerialName("name")
    val name: String,
    @SerialName("secret")
    val secret: String,
    @SerialName("serviceTypeID")
    val serviceTypeId: String? = null,
    @SerialName("order")
    val order: Order,
    @SerialName("otp")
    val otp: Otp,
    @SerialName("updatedAt")
    val updatedAt: Long,
    @SerialName("badge")
    val badge: Badge? = null,
    @SerialName("icon")
    val icon: Icon,
    @SerialName("groupId")
    val groupId: String? = null,
) {
    @Serializable
    data class Order(
        @SerialName("position")
        val position: Int,
    )

    @Serializable
    data class Otp(
        @SerialName("account")
        val account: String? = null,
        @SerialName("issuer")
        val issuer: String? = null,
        @SerialName("digits")
        val digits: Int? = null,
        @SerialName("period")
        val period: Int? = null,
        @SerialName("algorithm")
        val algorithm: String? = null,
        @SerialName("counter")
        val counter: Int? = null,
        @SerialName("tokenType")
        val tokenType: String? = null,
        @SerialName("source")
        val source: String,
        @SerialName("link")
        val link: String? = null,
    )

    @Serializable
    data class Badge(
        @SerialName("color")
        val color: String,
    )

    @Serializable
    data class Icon(
        @SerialName("selected")
        val selected: String,
        @SerialName("label")
        val label: Label? = null,
        @SerialName("iconCollection")
        val iconCollection: IconCollection,
    )

    @Serializable
    data class Label(
        @SerialName("text")
        val text: String,
        @SerialName("backgroundColor")
        val backgroundColor: String,
    )

    @Serializable
    data class IconCollection(
        @SerialName("id")
        val id: String,
    )
}