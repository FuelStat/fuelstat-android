package org.fuelstat.core.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Account as admins see it (`GET /auth/users`). */
@Serializable
public data class AdminUser(
    val id: String,
    val email: String,
    val username: String? = null,
    @SerialName("mfa_enabled") val mfaEnabled: Boolean = false,
    @SerialName("profile_image_url") val profileImageUrl: String? = null,
    @SerialName("beta_tester") val betaTester: Boolean = false,
    @SerialName("email_verified") val emailVerified: Boolean = false,
    @SerialName("pending_email") val pendingEmail: String? = null,
    val plan: String? = null,
    @SerialName("plan_until") val planUntil: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("last_login_at") val lastLoginAt: String? = null,
    @SerialName("last_seen_at") val lastSeenAt: String? = null,
    @SerialName("last_entry_at") val lastEntryAt: String? = null,
    @SerialName("vehicle_count") val vehicleCount: Int = 0,
    @SerialName("fillup_count") val fillupCount: Int = 0,
    @SerialName("trip_count") val tripCount: Int = 0,
    @SerialName("expense_count") val expenseCount: Int = 0,
    /** Entries recorded in the last [entriesRecentDays] days. */
    @SerialName("entries_recent") val entriesRecent: Int = 0,
    @SerialName("entries_recent_days") val entriesRecentDays: Int = 30,
)

/** Plan of one account after [setPlan]. */
@Serializable
public data class PlanStatus(
    val id: String,
    val email: String? = null,
    val plan: String? = null,
    val planUntil: String? = null,
    val effectivePlan: String? = null,
)

/** Answer of [setPlans]: accounts found, and how many of them really changed. */
@Serializable
public data class BulkPlanResult(val updated: Int = 0, val changed: Int = 0)

@Serializable
public data class PlanChange(
    val oldPlan: String? = null,
    val oldPlanUntil: String? = null,
    val newPlan: String? = null,
    val newPlanUntil: String? = null,
    val source: String? = null,
    val changedBy: String? = null,
    val note: String? = null,
    val createdAt: String? = null,
)

@Serializable
private data class PlanHistory(val changes: List<PlanChange> = emptyList())

/** `GET /auth/registrations`: open registrations and mail limits. */
@Serializable
public data class RegistrationStatus(
    val mailsLastHour: Int = 0,
    val mailsPerHourLimit: Int? = null,
    val mailsPerAddressPerDayLimit: Int? = null,
    val blockedLast24h: Int = 0,
    val lastBlockedAt: String? = null,
    val pendingRegistrations: Int = 0,
    val unverifiedAccounts: Int = 0,
)

/** Requests to the API in one period. */
@Serializable
public data class RequestStats(
    val requests: Long = 0,
    val success: Long = 0,
    @SerialName("client_errors") val clientErrors: Long = 0,
    @SerialName("rate_limited") val rateLimited: Long = 0,
    @SerialName("server_errors") val serverErrors: Long = 0,
    @SerialName("avg_ms") val averageMs: Double? = null,
    @SerialName("p95_ms") val p95Ms: Double? = null,
)

@Serializable
public data class RouteStats(
    val route: String,
    val requests: Long = 0,
    val today: Long = 0,
    @SerialName("server_errors") val serverErrors: Long = 0,
    @SerialName("client_errors") val clientErrors: Long = 0,
    @SerialName("avg_ms") val averageMs: Double? = null,
    @SerialName("p95_ms") val p95Ms: Double? = null,
)

@Serializable
public data class ClientStats(val client: String? = null, val requests: Long = 0, val today: Long = 0)

@Serializable
public data class AccountStats(@SerialName("user_id") val userId: String, val email: String? = null, val requests: Long = 0)

@Serializable
public data class LastEvent(val at: String? = null, val route: String? = null, val status: Int? = null, val error: String? = null)

/** Calls to an external service (fuel prices, charging stations) in one period. */
@Serializable
public data class ServiceStats(
    val calls: Long = 0,
    @SerialName("cache_hits") val cacheHits: Long = 0,
    val ok: Long = 0,
    val timeout: Long = 0,
    @SerialName("http_error") val httpError: Long = 0,
    val invalid: Long = 0,
    @SerialName("quota_exhausted") val quotaExhausted: Long = 0,
    @SerialName("blocked_by_limit") val blockedByLimit: Long = 0,
    @SerialName("avg_ms") val averageMs: Double? = null,
    @SerialName("p95_ms") val p95Ms: Double? = null,
)

@Serializable
public data class ExternalService(
    val service: String,
    @SerialName("daily_limit") val dailyLimit: Int? = null,
    @SerialName("quota_used_percent") val quotaUsedPercent: Int? = null,
    val today: ServiceStats = ServiceStats(),
    val week: ServiceStats = ServiceStats(),
    val month: ServiceStats = ServiceStats(),
    val total: ServiceStats = ServiceStats(),
    @SerialName("last_success") val lastSuccess: LastEvent? = null,
    @SerialName("last_error") val lastError: LastEvent? = null,
)

/** `GET /admin/metrics`. */
@Serializable
public data class ApiMetrics(
    val day: String? = null,
    val timezone: String? = null,
    /** Keys `today`, `week`, `month`, `total`. */
    val periods: Map<String, RequestStats> = emptyMap(),
    @SerialName("last_success") val lastSuccess: LastEvent? = null,
    @SerialName("last_error") val lastError: LastEvent? = null,
    val routes: List<RouteStats> = emptyList(),
    val clients: List<ClientStats> = emptyList(),
    @SerialName("top_accounts") val topAccounts: List<AccountStats> = emptyList(),
    val external: List<ExternalService> = emptyList(),
)

/** `GET /auth/users`; [activeDays] (1 to 365) keeps only accounts active in that period. */
public suspend fun FuelstatApi.users(page: Int = 1, perPage: Int = 25, activeDays: Int? = null): Page<AdminUser> =
    get("auth/users", Page.serializer(AdminUser.serializer()), pageQuery(page, perPage) + ("active_days" to activeDays))

private fun JsonObjectBuilder.putPlan(plan: String, planUntil: String?, note: String?) {
    put("plan", plan)
    put("planUntil", planUntil)
    if (note != null) put("note", note)
}

/** `PUT /auth/users/:id/plan`; [planUntil] is an ISO date, null means unlimited. */
public suspend fun FuelstatApi.setPlan(
    userId: String,
    plan: String,
    planUntil: String? = null,
    note: String? = null,
): PlanStatus =
    send("PUT", "auth/users/$userId/plan", buildJsonObject { putPlan(plan, planUntil, note) }, PlanStatus.serializer())

/** `PUT /auth/plans`: the same plan for up to 1000 accounts. */
public suspend fun FuelstatApi.setPlans(
    userIds: Collection<String>,
    plan: String,
    planUntil: String? = null,
    note: String? = null,
): BulkPlanResult {
    val body = buildJsonObject {
        putJsonArray("userIds") { userIds.forEach { add(it) } }
        putPlan(plan, planUntil, note)
    }
    return send("PUT", "auth/plans", body, BulkPlanResult.serializer())
}

/** `PUT /auth/users/:id/beta`. */
public suspend fun FuelstatApi.setBetaTester(userId: String, betaTester: Boolean): Unit =
    sendUnit("PUT", "auth/users/$userId/beta", buildJsonObject { put("betaTester", betaTester) })

/** `GET /auth/users/:id/plan-history`, newest first. */
public suspend fun FuelstatApi.planHistory(userId: String): List<PlanChange> =
    get("auth/users/$userId/plan-history", PlanHistory.serializer()).changes

public suspend fun FuelstatApi.registrationStatus(): RegistrationStatus =
    get("auth/registrations", RegistrationStatus.serializer())

public suspend fun FuelstatApi.apiMetrics(): ApiMetrics = get("admin/metrics", ApiMetrics.serializer())
