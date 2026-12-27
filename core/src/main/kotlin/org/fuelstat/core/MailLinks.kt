package org.fuelstat.core

import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.util.Locale

/** What an entry link opens. */
public enum class EntryLinkKind(public val value: String) {
    FUEL("tanken"),
    CHARGE("laden"),
    EXPENSE("ausgabe"),
    ODOMETER("kilometerstand"),
    TRIP("fahrt"),
}

/**
 * Links that open the app: the `https` links in confirmation and reset mails and the app's own schemes
 * (`fuelstat://`, `biazu://`), which the web page uses to hand over and widgets and shortcuts use to open a form.
 *
 * `server` is always a normalized API base URL (see [ServerAddress]). Links come from outside: anything that names a
 * server without HTTPS is rejected as a whole, and the app must compare the server with [MailServer] before using it.
 */
public sealed interface AppLink {
    /** Confirmation link from the mail; the app sends [token] to `POST /auth/verify-email`. */
    public data class ConfirmEmail(val token: String, val server: String?) : AppLink {
        override fun toString(): String = "ConfirmEmail(server=$server)"
    }

    /** The address was already confirmed in the browser. */
    public data class EmailConfirmed(val server: String?) : AppLink

    public data class ResetPassword(val token: String, val server: String?) : AppLink {
        override fun toString(): String = "ResetPassword(server=$server)"
    }

    /** `fuelstat://erfassen?art=tanken&fahrzeug=<id>`; both parameters are optional. */
    public data class AddEntry(val kind: EntryLinkKind?, val vehicleId: String?) : AppLink {
        /** The link for widgets and app shortcuts. */
        val url: String
            get() = "$SCHEME://erfassen" +
                listOfNotNull(kind?.let { "art=${it.value}" }, vehicleId?.let { "fahrzeug=$it" })
                    .joinToString("&").let { if (it.isEmpty()) "" else "?$it" }
    }

    /** `fuelstat://vehicle/<id>` */
    public data class Vehicle(val id: String) : AppLink {
        val url: String get() = "$SCHEME://vehicle/$id"
    }

    public companion object {
        public const val SCHEME: String = "fuelstat"
        private val SCHEMES = setOf(SCHEME, "biazu")
        private const val CONFIRM_PAGE = "/pages/email_bestaetigen.php"
        private const val RESET_PAGE = "/pages/passwort_zuruecksetzen.php"
        private val ID = Regex("[A-Za-z0-9-]{1,64}")

        /** Null for anything that is not a link the app handles. */
        public fun parse(link: String): AppLink? {
            val uri = parseUri(link) ?: return null
            val query = queryOf(uri)
            return when (uri.scheme?.lowercase(Locale.ROOT)) {
                "https" -> parseWeb(uri, query)
                in SCHEMES -> parseCustom(uri, query)
                else -> null
            }
        }

        private fun parseWeb(uri: URI, query: Map<String, String>): AppLink? {
            val path = uri.rawPath.orEmpty()
            val page = listOf(CONFIRM_PAGE, RESET_PAGE).firstOrNull { path.endsWith(it) } ?: return null
            val token = validToken(query["token"]) ?: return null
            if (uri.rawUserInfo != null || uri.rawAuthority == null) return null
            // A self-hosted installation may live below a path; everything before /pages/ belongs to its address.
            val server = server("https://${uri.rawAuthority}${path.removeSuffix(page)}") ?: return null
            return if (page == CONFIRM_PAGE) ConfirmEmail(token, server) else ResetPassword(token, server)
        }

        private fun parseCustom(uri: URI, query: Map<String, String>): AppLink? {
            val named = query["server"]
            val server = named?.let { server(it) ?: return null }
            return when (uri.host?.lowercase(Locale.ROOT)) {
                "email-bestaetigt" -> when (val token = query["token"]) {
                    null -> EmailConfirmed(server)
                    else -> validToken(token)?.let { ConfirmEmail(it, server) }
                }
                "reset-password" -> validToken(query["token"])?.let { ResetPassword(it, server) }
                "erfassen" -> addEntry(query["art"], query["fahrzeug"]) { value -> EntryLinkKind.entries.find { it.value == value } }
                // Same link as in the iOS app
                "add" -> addEntry(query["kind"], query["vehicle"]) { value ->
                    mapOf("fuel" to EntryLinkKind.FUEL, "charge" to EntryLinkKind.CHARGE)[value]
                }
                "vehicle" -> uri.path.orEmpty().trim('/').takeIf(ID::matches)?.let(::Vehicle)
                else -> null
            }
        }

        private fun addEntry(kind: String?, vehicleId: String?, find: (String) -> EntryLinkKind?): AppLink? {
            val known = kind?.let { find(it.lowercase(Locale.ROOT)) ?: return null }
            // The id ends up in an API path, so nothing but an id may pass.
            if (vehicleId != null && !ID.matches(vehicleId)) return null
            return AddEntry(known, vehicleId)
        }

        private fun server(address: String): String? = ServerAddress.apiBaseUrl(address)?.let(ServerAddress::current)
    }
}

/** Reads the token from what the user pasted: the code from the mail or the whole link. */
public object MailToken {
    public fun extract(input: String): String? {
        val text = input.trim()
        if (text.isEmpty() || text.any { it.isWhitespace() }) return null
        if ("://" in text || "?" in text) {
            val token = parseUri(text)?.let { queryOf(it)["token"] }
            // A link without a token is not a code.
            if (token != null || "://" in text) return validToken(token)
        }
        return validToken(text)
    }
}

/** Whether a link addresses the server the app uses. */
public object MailServer {
    /**
     * Compares only host and port. [linkServer] may be a bare host or an address; without it there is nothing to
     * compare. The former address of the hosted service counts as the current one.
     */
    public fun matches(linkServer: String?, currentApiBaseUrl: String): Boolean {
        val text = linkServer?.trim().orEmpty()
        if (text.isEmpty()) return true
        val link = endpoint(if ("://" in text) text else "https://$text") ?: return false
        return link == endpoint(currentApiBaseUrl)
    }

    private fun endpoint(address: String): Pair<String, Int>? {
        val uri = parseUri(address) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val port = if (uri.port != -1) uri.port else if (uri.scheme.equals("http", ignoreCase = true)) 80 else 443
        val hosted = parseUri(ServerAddress.current("https://$host${ServerAddress.API_PATH}"))?.host ?: host
        return hosted to port
    }
}

/** Whether a confirmation or reset concerned the signed-in account; for another one the session must stay untouched. */
public sealed interface MailAccount {
    public data object Own : MailAccount
    public data class Other(val email: String) : MailAccount

    /** The API did not say which address it was. */
    public data object Unknown : MailAccount

    public companion object {
        public fun compare(signedIn: String?, affected: String?): MailAccount {
            val email = affected?.trim().orEmpty()
            return when {
                email.isEmpty() -> Unknown
                email.equals(signedIn?.trim(), ignoreCase = true) -> Own
                else -> Other(email)
            }
        }
    }
}

/** The API rejects longer tokens as well. */
private const val MAX_TOKEN_LENGTH = 200

private fun validToken(token: String?): String? =
    token?.takeIf { it.isNotEmpty() && it.length <= MAX_TOKEN_LENGTH && it.none(Char::isWhitespace) }

private fun parseUri(text: String): URI? = try {
    URI(text.trim())
} catch (_: URISyntaxException) {
    null
}

/** Query parameters with a value; the first one wins when a name is repeated. */
private fun queryOf(uri: URI): Map<String, String> {
    val result = mutableMapOf<String, String>()
    uri.rawQuery.orEmpty().split('&').forEach { part ->
        val value = part.substringAfter('=', "")
        // A plus sign in a URL query is literal here, URLDecoder would turn it into a space.
        if (value.isNotEmpty()) result.putIfAbsent(part.substringBefore('='), URLDecoder.decode(value.replace("+", "%2B"), "UTF-8"))
    }
    return result
}
