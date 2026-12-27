package org.fuelstat.core

import org.fuelstat.core.PasswordRules.Hint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PasswordRulesTest {
    @Test
    fun `length ignores spaces at both ends`() {
        assertEquals(Hint.TOO_SHORT, PasswordRules.hint("  abcdefg  "))
        assertEquals(Hint.TOO_SHORT, PasswordRules.hint("        "))
        assertNull(PasswordRules.hint("abcdefgh"))
    }

    @Test
    fun `the upper limit counts bytes`() {
        assertNull(PasswordRules.hint("ä".repeat(36)))
        assertEquals(Hint.TOO_LONG, PasswordRules.hint("ä".repeat(36) + "a"))
    }

    @Test
    fun `common passwords get a hint`() = assertEquals(Hint.COMMON, PasswordRules.hint("Passwort123"))
}
