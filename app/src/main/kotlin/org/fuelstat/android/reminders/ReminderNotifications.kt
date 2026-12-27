package org.fuelstat.android.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.fuelstat.android.R
import org.fuelstat.android.shortcuts.EntryLinks
import org.fuelstat.core.api.Reminder
import org.fuelstat.core.formatDate
import org.fuelstat.core.formatKm

/** Channels and appearance of the messages this device shows by itself. */
object ReminderNotifications {
    private const val CHANNEL_DUE = "termine"
    private const val CHANNEL_ODOMETER = "kilometerstand"
    private const val ID_DUE = 1
    private const val ID_ODOMETER = 2

    /** Permission granted (Android 13+) and not switched off in the system settings. */
    fun allowed(context: Context): Boolean = permissionGranted(context) &&
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun permissionGranted(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun createChannels(context: Context) {
        fun channel(id: String, name: Int, description: Int) =
            NotificationChannelCompat.Builder(id, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(name))
                .setDescription(context.getString(description))
                .build()
        NotificationManagerCompat.from(context).createNotificationChannelsCompat(
            listOf(
                channel(CHANNEL_DUE, R.string.notify_channel_due, R.string.notify_channel_due_text),
                channel(CHANNEL_ODOMETER, R.string.notify_channel_odometer, R.string.notify_channel_odometer_text),
            ),
        )
    }

    fun showDue(context: Context, notice: DueNotice) = show(
        context, CHANNEL_DUE, notice.slot, ID_DUE,
        title = context.getString(R.string.notify_due_title, notice.reminder.title, notice.vehicleName),
        text = dueText(context, notice.reminder, notice.overdue),
        publicText = context.getString(R.string.notify_due_public),
        link = EntryLinks.service(notice.vehicleId),
    )

    fun showOdometer(context: Context, notice: OdometerNotice) = show(
        context, CHANNEL_ODOMETER, notice.vehicleId, ID_ODOMETER,
        title = context.getString(R.string.notify_odometer_title),
        text = when (val single = notice.items.singleOrNull()) {
            null -> context.getString(R.string.notify_odometer_many, notice.vehicleName, notice.items.size)
            else -> context.getString(
                if (single.unit == "kwh") R.string.notify_odometer_charge else R.string.notify_odometer_fuel,
                notice.vehicleName, formatDate(single.at),
            )
        },
        publicText = context.getString(R.string.notify_odometer_title),
        link = EntryLinks.missingOdometer(notice.vehicleId),
    )

    internal fun dueText(context: Context, reminder: Reminder, overdue: Boolean): String {
        val days = reminder.days
        val whenText = when {
            overdue && days != null && days < 0 -> context.resources.getQuantityString(R.plurals.notify_overdue_days, -days, -days)
            overdue -> context.getString(R.string.notify_overdue)
            days == null -> context.getString(R.string.notify_due_soon)
            days == 0 -> context.getString(R.string.notify_due_today)
            else -> context.resources.getQuantityString(R.plurals.notify_due_days, days, days)
        }
        val date = reminder.dueDate?.let { formatDate(it) }
        val km = reminder.dueKm?.let { formatKm(it) }
        return when {
            date != null && km != null -> context.getString(R.string.notify_due_date_km, whenText, date, km)
            date != null -> context.getString(R.string.notify_due_date, whenText, date)
            else -> whenText
        }
    }

    fun cancelAll(context: Context) = NotificationManagerCompat.from(context).cancelAll()

    // allowed() checks the permission; lint does not see through it
    @SuppressLint("MissingPermission")
    private fun show(
        context: Context, channel: String, tag: String, id: Int,
        title: String, text: String, publicText: String, link: String,
    ) {
        if (!allowed(context)) return
        createChannels(context)
        val intent = PendingIntent.getActivity(
            context, 0, EntryLinks.intent(context, link),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun builder() = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_car)
            .setColor(ContextCompat.getColor(context, R.color.brand_navy))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
        // On a locked screen that hides sensitive content only the occasion is shown
        val public = builder().setContentTitle(context.getString(R.string.app_name)).setContentText(publicText).build()
        val notification = builder()
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(intent)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .build()
        NotificationManagerCompat.from(context).notify(tag, id, notification)
    }
}
