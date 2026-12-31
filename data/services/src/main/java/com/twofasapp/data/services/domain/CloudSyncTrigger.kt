// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2023 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.domain

enum class CloudSyncTrigger {
    FirstConnect,
    ServicesChanged,
    GroupsChanged,
    AppStart,
    AppBackground,
    EnterPassword,
    SetPassword,
    RemovePassword,
    Manual,
}