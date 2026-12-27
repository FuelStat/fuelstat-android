package org.fuelstat.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MailLinksTest {
    private val hosted = "https://biazu.de/api/v1"

    @Test
    fun `mail links carry token and server`() {
        assertEquals(
            AppLink.ConfirmEmail("a-b_c", hosted),
            AppLink.parse("https://biazu.de/pages/email_bestaetigen.php?token=a-b_c&quelle=app"),
        )
        assertEquals(
            AppLink.ResetPassword("a/b+c", "https://auto.example.org:8443/tanken/api/v1"),
            AppLink.parse("https://auto.example.org:8443/tanken/pages/passwort_zuruecksetzen.php?token=a%2Fb+c"),
        )
    }

    @Test
    fun `the former address leads to the current one`() {
        assertEquals(AppLink.ResetPassword("t", hosted), AppLink.parse("https://tanken.1emc.de/pages/passwort_zuruecksetzen.php?token=t"))
        assertEquals(AppLink.EmailConfirmed(hosted), AppLink.parse("fuelstat://email-bestaetigt?server=tanken.1emc.de"))
    }

    @Test
    fun `both custom schemes work`() {
        for (scheme in listOf("fuelstat", "biazu", "BIAZU")) {
            assertEquals(AppLink.EmailConfirmed(null), AppLink.parse("$scheme://email-bestaetigt"))
            assertEquals(AppLink.ConfirmEmail("t", hosted), AppLink.parse("$scheme://email-bestaetigt?token=t&server=biazu.de"))
            assertEquals(
                AppLink.ResetPassword("abc", hosted),
                AppLink.parse("$scheme://reset-password?token=abc&server=https%3A%2F%2Fbiazu.de"),
            )
        }
    }

    @Test
    fun `unsafe and incomplete links are rejected`() {
        listOf(
            "http://biazu.de/pages/email_bestaetigen.php?token=t",
            "https://biazu.de/pages/email_bestaetigen.php",
            "https://biazu.de/pages/email_bestaetigen.php?token=",
            "https://user@biazu.de/pages/email_bestaetigen.php?token=t",
            "https://biazu.de/pages/statistik.php?token=t",
            "fuelstat://reset-password",
            "fuelstat://reset-password?token=t&server=http%3A%2F%2Fbiazu.de",
            "fuelstat://reset-password?token=${"x".repeat(201)}",
            "fuelstat://unknown",
            "fuelstat://vehicle/",
            "fuelstat://vehicle/..%2Fwhoami",
            "fuelstat://erfassen?art=diesel",
            "fuelstat://erfassen?fahrzeug=a%2Fb",
            "kein link",
            "",
        ).forEach { assertNull(AppLink.parse(it), it) }
    }

    @Test
    fun `entry links round trip`() {
        EntryLinkKind.entries.forEach { kind ->
            val link = AppLink.AddEntry(kind, "3f2a-1")
            assertEquals("fuelstat://erfassen?art=${kind.value}&fahrzeug=3f2a-1", link.url)
            assertEquals(link, AppLink.parse(link.url))
        }
        val empty = AppLink.AddEntry(null, null)
        assertEquals("fuelstat://erfassen", empty.url)
        assertEquals(empty, AppLink.parse(empty.url))
        assertEquals(AppLink.Vehicle("3f2a"), AppLink.parse(AppLink.Vehicle("3f2a").url))
        assertEquals(AppLink.AddEntry(EntryLinkKind.CHARGE, "v1"), AppLink.parse("fuelstat://add?kind=charge&vehicle=v1"))
    }

    @Test
    fun `links do not print their token`() {
        assertFalse("geheim" in AppLink.parse("fuelstat://reset-password?token=geheim").toString())
    }

    @Test
    fun `token is taken from pasted text`() {
        assertEquals("abc_DEF-123", MailToken.extract("  abc_DEF-123  "))
        assertEquals("abc123", MailToken.extract("https://biazu.de/pages/email_bestaetigen.php?token=abc123&quelle=app"))
        assertEquals("a/b", MailToken.extract("https://example.org/pages/x.php?token=a%2Fb"))
        listOf("", "  \n", "das ist kein code", "https://example.org/ohne-token").forEach { assertNull(MailToken.extract(it)) }
    }

    @Test
    fun `servers are compared by host and port`() {
        assertTrue(MailServer.matches("biazu.de", hosted))
        assertTrue(MailServer.matches("https://BIAZU.de:443/", hosted))
        assertTrue(MailServer.matches("tanken.1emc.de", hosted))
        assertTrue(MailServer.matches(null, hosted) && MailServer.matches("", hosted))
        assertFalse(MailServer.matches("other.example.org", hosted))
        assertFalse(MailServer.matches("https://biazu.de:8443", hosted))
    }

    @Test
    fun `accounts are compared ignoring case`() {
        assertEquals(MailAccount.Own, MailAccount.compare("Max@Beispiel.de", " max@beispiel.de "))
        assertEquals(MailAccount.Other("anna@b.de"), MailAccount.compare("max@b.de", "anna@b.de"))
        assertEquals(MailAccount.Other("anna@b.de"), MailAccount.compare(null, "anna@b.de"))
        assertEquals(MailAccount.Unknown, MailAccount.compare("max@b.de", null))
    }
}
