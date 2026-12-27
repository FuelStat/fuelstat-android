package org.fuelstat.android.reminders

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.Reminder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de")
class ReminderNotificationsTest {
    private val context: Application = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun notice(status: DueStatus, days: Int) =
        DueNotice("key", "golf", "Golf", Reminder("TÜV", "TUV", dueDate = "2027-01-01", status = status, days = days))

    @Test
    fun withoutPermissionNothingHappens() {
        ReminderNotifications.showDue(context, notice(DueStatus.SOON, 5))
        assertEquals(0, shadowOf(manager).size())
    }

    @Test
    fun lockScreenVersionHasNoDetailsAndOverdueReplacesSoon() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ReminderNotifications.showDue(context, notice(DueStatus.SOON, 5))
        ReminderNotifications.showDue(context, notice(DueStatus.OVERDUE, -1))
        val shown = shadowOf(manager).allNotifications.single()
        assertEquals("TÜV: Golf", shown.extras.getCharSequence(NotificationCompat.EXTRA_TITLE).toString())
        assertEquals("Seit 1 Tag überfällig (01.01.2027)", shown.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
        assertEquals("Ein Termin steht an.", shown.publicVersion.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
        val intent = shadowOf(shown.contentIntent).savedIntent
        assertEquals("biazu://vehicle/golf?ansicht=service", intent.dataString)
        assertEquals("org.fuelstat.android.MainActivity", intent.component?.className)
    }
}
