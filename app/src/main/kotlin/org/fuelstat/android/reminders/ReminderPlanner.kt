package org.fuelstat.android.reminders

import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.NotificationPreferences
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.Vehicle
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZonedDateTime

/** A due date to announce. [key] is stored after showing it, so it is announced once per state. */
data class DueNotice(val key: String, val vehicleId: String, val vehicleName: String, val reminder: Reminder) {
    val overdue: Boolean get() = reminder.status == DueStatus.OVERDUE

    /** Same for "soon" and "overdue": the later message replaces the earlier one. */
    val slot: String get() = "$vehicleId:${reminder.category}"
}

/** Fill-ups of one vehicle without a real odometer value. */
data class OdometerNotice(val vehicleId: String, val vehicleName: String, val items: List<TimelineItem>) {
    val keys: Set<String> get() = items.mapTo(mutableSetOf()) { it.id }
}

/** Decides what to announce. Dates and states come from the API; nothing about them is calculated here. */
object ReminderPlanner {
    val NOTIFY_AT: LocalTime = LocalTime.of(9, 0)

    /** Same rules as the messages of the server: not right after the fill-up and not for old imports. */
    val ODOMETER_DELAY: Duration = Duration.ofHours(3)
    private val ODOMETER_MAX_AGE = Duration.ofDays(14)

    /** The account already gets this occasion by push on a device. */
    fun coveredByPush(preferences: NotificationPreferences, occasion: String): Boolean =
        preferences.pushAvailable && preferences.pushDevices > 0 && preferences.occasions[occasion]?.push == true

    /**
     * @param leadDays lead time of this device
     * @param serverLeadDays lead time the API used for the status "bald"
     * @param sent keys already announced
     */
    fun due(vehicle: Vehicle, reminders: List<Reminder>, leadDays: Int, serverLeadDays: Int, sent: Set<String>): List<DueNotice> {
        if (vehicle.isArchived) return emptyList()
        return reminders
            .filter { it.kind == "due" && !it.isEstimate && isDue(it, leadDays, serverLeadDays) }
            .map { DueNotice(key(vehicle.id, it), vehicle.id, vehicle.name, it) }
            .filter { it.key !in sent }
    }

    private fun isDue(reminder: Reminder, leadDays: Int, serverLeadDays: Int): Boolean {
        val days = reminder.days
        return when {
            reminder.status == DueStatus.OVERDUE -> true
            reminder.status == DueStatus.UNKNOWN || days == null || days < 0 -> false
            days <= leadDays -> true
            // Still far away by date, so the API says "bald" because of the kilometres
            else -> reminder.status == DueStatus.SOON && days > serverLeadDays
        }
    }

    private val Reminder.isEstimate: Boolean get() = group == "estimate" || source == "lebensdauer"

    /** A new due date (after the service was done) or the change to overdue gives a new key. */
    private fun key(vehicleId: String, reminder: Reminder): String {
        val state = if (reminder.status == DueStatus.OVERDUE) "overdue" else "soon"
        return "$vehicleId:${reminder.category}:${reminder.dueDate}:$state"
    }

    /** Announced keys worth keeping: those of vehicles that still exist. */
    fun prune(sent: Set<String>, vehicleIds: Collection<String>): Set<String> =
        sent.filterTo(mutableSetOf()) { it.substringBefore(':') in vehicleIds }

    /** [userId]: only own fill-ups, nobody can add the value for someone else's. */
    fun missingOdometer(vehicle: Vehicle, items: List<TimelineItem>, userId: String?, now: Instant, sent: Set<String>): OdometerNotice? {
        if (!vehicle.canAddEntries) return null
        val open = items.filter { item ->
            val at = instant(item.at)
            val created = instant(item.createdAt) ?: at
            (item.createdBy == null || userId == null || item.createdBy == userId) &&
                at != null && at >= now - ODOMETER_MAX_AGE &&
                created != null && created <= now - ODOMETER_DELAY
        }
        return if (open.all { it.id in sent }) null else OdometerNotice(vehicle.id, vehicle.name, open)
    }

    /** Time until the next [NOTIFY_AT]. */
    fun delayUntilNextRun(now: ZonedDateTime): Duration {
        val today = now.with(NOTIFY_AT)
        return Duration.between(now, if (today.isAfter(now)) today else now.plusDays(1).with(NOTIFY_AT))
    }

    private fun instant(value: String?): Instant? = try {
        value?.let { OffsetDateTime.parse(it).toInstant() }
    } catch (_: DateTimeException) {
        null
    }
}
