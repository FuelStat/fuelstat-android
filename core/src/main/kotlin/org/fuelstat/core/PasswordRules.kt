package org.fuelstat.core

import java.util.Locale

/** Hints while typing a new password. They never block sending: the API decides and its message is shown. */
public object PasswordRules {
    public const val MIN_CHARACTERS: Int = 8
    public const val MAX_BYTES: Int = 72

    public enum class Hint { TOO_SHORT, TOO_LONG, COMMON }

    /** Null when there is nothing to say. Spaces at both ends do not count towards the length. */
    public fun hint(password: String): Hint? = when {
        password.toByteArray(Charsets.UTF_8).size > MAX_BYTES -> Hint.TOO_LONG
        password.lowercase(Locale.ROOT) in COMMON -> Hint.COMMON
        password.trim().length < MIN_CHARACTERS -> Hint.TOO_SHORT
        else -> null
    }

    /** Same list as `js/passwort-hinweis.js` of the web app. */
    private val COMMON = setOf(
        "passwort", "passwort1", "passwort123", "password", "password1", "password123", "passw0rt", "p@ssw0rt",
        "12345678", "123456789", "1234567890", "87654321", "11111111", "00000000", "123123123", "qwertz123", "qwertzui",
        "qwerty123", "qwertyui", "asdfghjk", "abc12345", "hallo123", "geheim123", "willkommen", "willkommen1", "iloveyou",
        "letmein1", "admin123", "test1234", "fussball", "schalke04", "sommer2026", "winter2026", "biazu123", "biazu2026",
    )
}
