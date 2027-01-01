// SPDX-License-Identifier: GPL-3.0-only
//
// Copyright © 2026 Two Factor Authentication Service, Inc.
// Licensed under the GNU General Public License v3.0
// See LICENSE file for full terms

package com.twofasapp.data.services.backup

import io.kotest.matchers.shouldBe
import org.junit.Test

class BackupSecretNormalizerTest {

    @Test
    fun `normalizeSecret removes only whitespace, equals, hyphen, and backslash and uppercases`() {
        BackupSecretNormalizer.normalizeSecret(" jbsw-y3dp ehpk\\3pxp=== ") shouldBe "JBSWY3DPEHPK3PXP"
        // Spec 5.4: non-Base32 characters outside whitespace/'='/'-'/'\' MUST be preserved
        BackupSecretNormalizer.normalizeSecret("abc1!@#def") shouldBe "ABC1!@#DEF"
    }

    @Test
    fun `computeServiceId matches spec 5_3 test vector`() {
        // Test vector from backup-format-v5.en.md section 5.3
        BackupSecretNormalizer.computeServiceId("JBSWY3DPEHPK3PXP") shouldBe
            "ada46520482793041314cd7e87a883f8bce78ce24dac252bc3dd91aa52f12732"

        // Normalized variant produces identical identifier
        BackupSecretNormalizer.computeServiceId("jbsw y3dp-ehpk\\3pxp==") shouldBe
            "ada46520482793041314cd7e87a883f8bce78ce24dac252bc3dd91aa52f12732"
    }
}