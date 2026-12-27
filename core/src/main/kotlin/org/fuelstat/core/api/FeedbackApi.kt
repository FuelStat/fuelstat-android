package org.fuelstat.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

public enum class FeedbackCategory(public val apiValue: String) {
    BUG("fehler"),
    IDEA("idee"),
    PRAISE("lob"),
    OTHER("sonstiges"),
    ;

    public companion object {
        public fun fromApi(value: String): FeedbackCategory = entries.firstOrNull { it.apiValue == value } ?: OTHER
    }
}

/** Feedback of a user, for admins. */
@Serializable
public data class FeedbackItem(
    val id: String,
    @SerialName("category") val categoryValue: String,
    val message: String,
    val page: String? = null,
    @SerialName("user_agent") val userAgent: String? = null,
    val done: Boolean = false,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("user_email") val userEmail: String? = null,
    val username: String? = null,
    @SerialName("beta_tester") val betaTester: Boolean? = null,
) {
    val category: FeedbackCategory get() = FeedbackCategory.fromApi(categoryValue)
}

/** `POST /feedback`; [page] names the screen it is about. */
public suspend fun FuelstatApi.sendFeedback(category: FeedbackCategory, message: String, page: String? = null) {
    val body = buildJsonObject {
        put("category", category.apiValue)
        put("message", message)
        if (page != null) put("page", page)
    }
    sendUnit("POST", "feedback", body)
}

/** `GET /feedback` (admins): open items first, newest first. */
public suspend fun FuelstatApi.feedback(page: Int = 1, perPage: Int = 25): Page<FeedbackItem> =
    get("feedback", Page.serializer(FeedbackItem.serializer()), pageQuery(page, perPage))

/** `PATCH /feedback/:id` (admins). */
public suspend fun FuelstatApi.setFeedbackDone(id: String, done: Boolean): Unit =
    sendUnit("PATCH", "feedback/$id", buildJsonObject { put("done", done) })
