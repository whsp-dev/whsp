package dev.whsp.ui.signup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The same cases as the web's password.test.ts: both clients rate a password alike. */
class PasswordStrengthTest {
    @Test
    fun `anything under the minimum is too short and nothing else is required`() {
        assertEquals(StrengthLevel.TooShort, passwordStrength("a".repeat(PASSWORD_MIN - 1)).level)
        assertNotEquals(StrengthLevel.TooShort, passwordStrength("plainlowercasewords").level)
    }

    @Test
    fun `a long passphrase of plain words is strong without digits or symbols`() {
        assertEquals(StrengthLevel.Strong, passwordStrength("correct horse battery staple").level)
    }

    @Test
    fun `a strong password gets no advice beside its level`() {
        assertNull(passwordStrength("correct horse battery staple").hint)
    }

    @Test
    fun `a common password with a little added is weak`() {
        assertEquals(StrengthLevel.Weak, passwordStrength("Password123").level)
    }

    @Test
    fun `repeats and keyboard runs count for little`() {
        assertEquals(StrengthLevel.Weak, passwordStrength("aaaaaaaaaaaa").level)
        assertEquals(StrengthLevel.Weak, passwordStrength("qwertyuiop12345").level)
    }

    @Test
    fun `the email in the password makes it weak`() {
        val rating = passwordStrength("adalovelace-1815-engine", "adalovelace@example.com")
        assertEquals(StrengthLevel.Weak, rating.level)
        assertEquals(StrengthHint.HasEmail, rating.hint)
    }

    @Test
    fun `characters outside ascii count by code point`() {
        assertEquals(StrengthLevel.TooShort, passwordStrength("éèêëēėę").level)
        assertTrue(passwordStrength("日本語のパスワードです").score >= 3)
    }
}
