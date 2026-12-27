package org.fuelstat.android.reminders

import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.NotificationChannels
import org.fuelstat.core.api.NotificationPreferences
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleRole
import org.fuelstat.core.api.VehicleStatus
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReminderPlannerTest {
    private val golf = Vehicle(id = "golf", name = "Golf")
    private val now = Instant.parse("2026-12-27T09:00:00Z")

    private fun reminder(status: DueStatus, days: Int?, date: String = "2027-01-01", group: String = "deadline", km: Int? = null) =
        Reminder("TÜV", "TUV", dueDate = date, status = status, days = days, group = group, dueKm = km)

    private fun due(vararg reminders: Reminder, vehicle: Vehicle = golf, lead: Int = 7, sent: Set<String> = emptySet()) =
        ReminderPlanner.due(vehicle, reminders.toList(), lead, serverLeadDays = 30, sent)

    @Test
    fun announcesInsideTheLeadTimeOfThisDevice() {
        assertEquals(1, due(reminder(DueStatus.SOON, 7)).size)
        assertEquals(0, due(reminder(DueStatus.SOON, 8)).size)
        // Longer lead time than the one of the account
        assertEquals(1, due(reminder(DueStatus.OK, 45), lead = 60).size)
    }

    @Test
    fun announcesEachStateOnce() {
        val soon = due(reminder(DueStatus.SOON, 3)).single()
        assertEquals(0, due(reminder(DueStatus.SOON, 2), sent = setOf(soon.key)).size)
        val overdue = due(reminder(DueStatus.OVERDUE, -1), sent = setOf(soon.key)).single()
        assertTrue(overdue.overdue)
        assertEquals(soon.slot, overdue.slot)
        assertEquals(0, due(reminder(DueStatus.OVERDUE, -9), sent = setOf(soon.key, overdue.key)).size)
        // Next period after the service was done
        assertEquals(1, due(reminder(DueStatus.SOON, 5, date = "2029-01-01"), sent = setOf(soon.key, overdue.key)).size)
    }

    @Test
    fun dueByKilometresCountsAlthoughTheDateIsFar() {
        assertEquals(1, due(reminder(DueStatus.SOON, 200, km = 60_000)).size)
    }

    @Test
    fun ignoresEstimatesInfoUnknownAndArchived() {
        assertEquals(0, due(reminder(DueStatus.OVERDUE, -5, group = "estimate")).size)
        assertEquals(0, due(reminder(DueStatus.OVERDUE, -5).copy(source = "lebensdauer", group = "part")).size)
        assertEquals(0, due(reminder(DueStatus.UNKNOWN, null).copy(kind = "info")).size)
        assertEquals(0, due(reminder(DueStatus.UNKNOWN, null)).size)
        assertEquals(0, due(reminder(DueStatus.OVERDUE, -5), vehicle = golf.copy(status = VehicleStatus.SOLD)).size)
    }

    @Test
    fun pushCoversOnlyWithADeviceAndForItsOccasion() {
        val preferences = NotificationPreferences(
            occasions = mapOf("reminders" to NotificationChannels(push = true), "odometer" to NotificationChannels(email = true)),
            pushAvailable = true, pushDevices = 1,
        )
        assertTrue(ReminderPlanner.coveredByPush(preferences, NotificationPreferences.REMINDERS))
        assertFalse(ReminderPlanner.coveredByPush(preferences, NotificationPreferences.ODOMETER))
        assertFalse(ReminderPlanner.coveredByPush(preferences.copy(pushDevices = 0), NotificationPreferences.REMINDERS))
        assertFalse(ReminderPlanner.coveredByPush(preferences.copy(pushAvailable = false), NotificationPreferences.REMINDERS))
    }

    @Test
    fun keepsKeysOfExistingVehicles() {
        assertEquals(setOf("a:TUV:x:soon"), ReminderPlanner.prune(setOf("a:TUV:x:soon", "b:TUV:x:soon"), listOf("a")))
    }

    private fun fillup(id: String, at: String, created: String = at, by: String? = "me") =
        TimelineItem("fillup", EntryKind.FUEL, id, at, createdAt = created, createdBy = by)

    private fun missing(vararg items: TimelineItem, vehicle: Vehicle = golf, sent: Set<String> = emptySet()) =
        ReminderPlanner.missingOdometer(vehicle, items.toList(), "me", now, sent)

    @Test
    fun remindsOfRecentOwnFillupsWithoutOdometer() {
        val notice = missing(
            fillup("ok", "2026-12-26T09:00:00Z"),
            fillup("too_new", "2026-12-27T08:00:00Z"),
            fillup("imported_now", "2026-12-20T08:00:00Z", created = "2026-12-27T08:30:00Z"),
            fillup("old", "2026-06-28T07:00:00Z", created = "2026-12-27T01:00:00Z"),
            fillup("someone_else", "2026-12-26T09:00:00Z", by = "other"),
        )
        assertEquals(setOf("ok"), notice?.keys)
    }

    @Test
    fun odometerReminderComesOncePerFillup() {
        val first = fillup("a", "2026-12-26T09:00:00Z")
        assertNull(missing(first, sent = setOf("a")))
        assertNull(missing())
        assertEquals(setOf("a", "b"), missing(first, fillup("b", "2026-12-26T12:00:00Z"), sent = setOf("a"))?.keys)
        assertNull(missing(first, vehicle = golf.copy(role = VehicleRole.VIEWER)))
    }

    @Test
    fun runsAtNineOClock() {
        fun delay(time: String) = ReminderPlanner.delayUntilNextRun(ZonedDateTime.parse("2026-12-27T$time+01:00[Europe/Berlin]"))
        assertEquals(Duration.ofHours(2), delay("07:00:00"))
        assertEquals(Duration.ofHours(24), delay("09:00:00"))
        assertEquals(Duration.ofHours(14), delay("19:00:00"))
    }
}
