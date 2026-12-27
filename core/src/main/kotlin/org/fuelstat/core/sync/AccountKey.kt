package org.fuelstat.core.sync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.fuelstat.core.api.FuelstatJson
import java.util.Base64

/**
 * Names the account that stored data belongs to: server plus user ID from the access token. The token is only read, not
 * checked (that is the server's job); it is known without a request, so this also works offline.
 */
public fun accountKey(apiBaseUrl: String, accessToken: String): String {
    val userId = runCatching {
        val payload = Base64.getUrlDecoder().decode(accessToken.split('.')[1]).toString(Charsets.UTF_8)
        (FuelstatJson.decodeFromString(JsonObject.serializer(), payload)["sub"] as? JsonPrimitive)?.contentOrNull
    }.getOrNull()
    return "$apiBaseUrl|${userId.orEmpty()}"
}
