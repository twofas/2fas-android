// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.base

import io.kotest.matchers.shouldBe
import org.junit.Test

class AuthTrackerTest {

    @Test
    fun `keeps session valid on browser ext request when already authenticated`() {
        val tracker = AuthTracker(fakeLockMethodProvider(isNoLock = false))
        tracker.onAppCreate()
        tracker.onAuthenticated()

        tracker.onBrowserExtRequest()

        tracker.shouldAuthenticate() shouldBe AuthenticationStatus.Valid
    }

    @Test
    fun `keeps session valid on browser ext request after enabling lock`() {
        val tracker = AuthTracker(fakeLockMethodProvider(isNoLock = false))
        tracker.onAppCreate()
        tracker.onChangingLockStatus()

        tracker.onBrowserExtRequest()

        tracker.shouldAuthenticate() shouldBe AuthenticationStatus.Valid
    }

    @Test
    fun `requires authentication on browser ext request after cold start`() {
        val tracker = AuthTracker(fakeLockMethodProvider(isNoLock = false))
        tracker.onAppCreate()

        tracker.onBrowserExtRequest()
        tracker.onMovingToForeground()

        tracker.shouldAuthenticate() shouldBe AuthenticationStatus.Expired
    }

    @Test
    fun `requires authentication on browser ext request when returning from background within validity window`() {
        val tracker = AuthTracker(fakeLockMethodProvider(isNoLock = false))
        tracker.onAppCreate()
        tracker.onAuthenticated()
        tracker.onMovingToBackground()

        tracker.onBrowserExtRequest()
        tracker.onMovingToForeground()

        tracker.shouldAuthenticate() shouldBe AuthenticationStatus.Expired
    }

    @Test
    fun `keeps session valid when returning from background within validity window without browser ext request`() {
        val tracker = AuthTracker(fakeLockMethodProvider(isNoLock = false))
        tracker.onAppCreate()
        tracker.onAuthenticated()
        tracker.onMovingToBackground()

        tracker.onMovingToForeground()

        tracker.shouldAuthenticate() shouldBe AuthenticationStatus.Valid
    }

    @Test
    fun `requires authentication on browser ext request while lock screen is active`() {
        val tracker = AuthTracker(fakeLockMethodProvider(isNoLock = false))
        tracker.onAppCreate()
        tracker.onAuthenticated()
        tracker.onAuthenticateScreen()

        tracker.onBrowserExtRequest()

        tracker.shouldAuthenticate() shouldBe AuthenticationStatus.Expired
    }

    @Test
    fun `returns valid on browser ext request when no lock is configured`() {
        val tracker = AuthTracker(fakeLockMethodProvider(isNoLock = true))
        tracker.onAppCreate()

        tracker.onBrowserExtRequest()

        tracker.shouldAuthenticate() shouldBe AuthenticationStatus.Valid
    }

    private fun fakeLockMethodProvider(isNoLock: Boolean) = object : LockMethodProvider {
        override fun isNoLock(): Boolean = isNoLock
    }
}