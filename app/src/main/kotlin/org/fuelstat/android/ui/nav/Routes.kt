package org.fuelstat.android.ui.nav

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

// All destinations of the signed-in app (shared design document, section 7). Areas navigate to each other only
// through these routes; the screens behind them live in one package per area.

@Serializable data object StartRoute

@Serializable data class EntriesRoute(
    /** Opens the list already filtered, e.g. from a cost category in Statistik. */
    val query: String? = null,
    /** Shown instead of [query] when that is a key of the API, e.g. the name of the category. */
    val label: String? = null,
    val year: Int? = null,
    val missingOdometer: Boolean = false,
)

@Serializable data object StatsRoute

@Serializable data object ProfileRoute

/** [type] is `fillup`, `entry` or `trip`, as delivered by the timeline. */
@Serializable data class EntryDetailRoute(val vehicleId: String, val type: String, val id: String)

/** Quick entry (section 7.3). [editId] opens an existing record. [category] presets an expense category. */
@Serializable data class CaptureRoute(
    val kind: CaptureKind,
    val vehicleId: String,
    val editId: String? = null,
    val category: String? = null,
    val part: String? = null,
)

// Navigation looks the enum up by its class name, which R8 would otherwise change (crash in release builds only).
@Keep
@Serializable enum class CaptureKind { FUEL, CHARGE, EXPENSE, ODOMETER, TRIP }

@Serializable data class ServiceRoute(val vehicleId: String)
@Serializable data class TripsRoute(val vehicleId: String)
@Serializable data class VehicleDataRoute(val vehicleId: String)
@Serializable data class VehicleFormRoute(val vehicleId: String? = null)
@Serializable data class VehicleSharingRoute(val vehicleId: String)

@Serializable data object VehiclesRoute
@Serializable data object InvitationsRoute
@Serializable data object CategoriesRoute

@Serializable data class ExportRoute(val vehicleId: String)
@Serializable data class ImportRoute(val vehicleId: String)
@Serializable data class ReportRoute(val vehicleId: String, val totalCostOnly: Boolean = false)

@Serializable data object AccountRoute
@Serializable data object PasswordRoute
@Serializable data object TwoFactorRoute
@Serializable data object PasskeysRoute
@Serializable data object DevicesRoute
@Serializable data object AppLockRoute
@Serializable data object PlanRoute
@Serializable data object DeleteAccountRoute

@Serializable data object NotificationsRoute
@Serializable data object MailSettingsRoute

@Serializable data object AboutRoute
@Serializable data object ReleaseNotesRoute
@Serializable data object FeedbackRoute
@Serializable data object LicensesRoute
@Serializable data object AppearanceRoute

@Serializable data object AdminRoute
@Serializable data class AdminUserRoute(val userId: String)
@Serializable data object AdminFeedbackRoute

@Serializable data object OnboardingRoute

/** Entries that wait for transmission (offline). */
@Serializable data object OutboxRoute
