package org.fuelstat.android.widget

import android.os.Looper
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.Reminder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h800dp-xhdpi")
class WidgetTest {
    private val golf = WidgetSnapshot(
        "golf", "VW Golf Variant", odometerKm = 84_312, metricValue = 6.42, metricUnit = "l", monthCost = 1182.4,
        due = WidgetSnapshot.Due("Wartung / Inspektion", days = 12), fetchedAt = 1_798_376_400_000,
    )
    private val hybrid = golf.copy(vehicleId = "phev", metricUnit = WidgetSnapshot.COST_UNIT, metricValue = 7.891, due = WidgetSnapshot.Due("TÜV", -5, overdue = true))

    @Test
    fun stateFollowsSessionAndCache() {
        val cache = WidgetCache(mapOf("golf" to golf, "phev" to hybrid), mapOf(1 to "phev", 2 to "sold"), "golf", loaded = true)
        fun state(id: Int, c: WidgetCache = cache, signedIn: Boolean = true) = stateOf(c, id, signedIn, hideAmounts = false)
        assertEquals(WidgetState.SignedOut, state(1, signedIn = false))
        assertEquals("phev", (state(1) as WidgetState.Data).snapshot.vehicleId)
        assertEquals("golf", (state(2) as WidgetState.Data).snapshot.vehicleId)
        assertEquals("golf", (state(3) as WidgetState.Data).snapshot.vehicleId)
        assertEquals(true, (state(3, cache.copy(failed = true)) as WidgetState.Data).outdated)
        assertEquals(WidgetState.Loading, state(1, WidgetCache()))
        assertEquals(WidgetState.Failed, state(1, WidgetCache(failed = true)))
        assertEquals(WidgetState.NoVehicle, state(1, WidgetCache(loaded = true)))
    }

    @Test
    fun nextDueIsOverdueFirstThenNearestWithoutEstimates() {
        fun reminder(title: String, status: DueStatus, days: Int?, group: String = "deadline") =
            Reminder(title, title, status = status, days = days, group = group)
        val list = listOf(
            reminder("TÜV", DueStatus.OK, 400), reminder("Versicherung", DueStatus.SOON, 5),
            reminder("Bremsen", DueStatus.OVERDUE, -90, "estimate"), reminder("Wartung", DueStatus.UNKNOWN, null),
        )
        assertEquals("Versicherung", nextDue(list)?.title)
        // Overdue by kilometres although the date is still ahead
        assertEquals("Steuer", nextDue(list + reminder("Steuer", DueStatus.OVERDUE, 100))?.title)
        assertEquals(null, nextDue(emptyList()))
    }

    @Test
    fun light() = pictures("light")

    @Test
    @Config(qualifiers = "+night")
    fun dark() = pictures("dark")

    private fun pictures(theme: String) {
        val data = WidgetState.Data(golf, outdated = false, hideAmounts = false)
        capture("small-$theme", DpSize(110.dp, 72.dp), data)
        capture("compact-$theme", DpSize(230.dp, 110.dp), data)
        capture("medium-$theme", DpSize(280.dp, 150.dp), data)
        capture("large-$theme", DpSize(280.dp, 230.dp), data.copy(snapshot = hybrid, outdated = true))
        capture("locked-$theme", DpSize(280.dp, 230.dp), data.copy(snapshot = hybrid, hideAmounts = true))
        capture("signedout-$theme", DpSize(280.dp, 110.dp), WidgetState.SignedOut)
    }

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    private fun capture(name: String, size: DpSize, state: WidgetState) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val views = runBlocking { GlanceRemoteViews().compose(activity, size) { WidgetContent(state) }.remoteViews }
        val density = activity.resources.displayMetrics.density
        val root = FrameLayout(activity)
        val parent = FrameLayout(activity)
        root.addView(parent, FrameLayout.LayoutParams((size.width.value * density).toInt(), (size.height.value * density).toInt()))
        parent.addView(views.apply(activity, parent))
        activity.setContentView(root)
        shadowOf(Looper.getMainLooper()).idle()
        parent.captureRoboImage("build/outputs/roborazzi/widget-$name.png")
    }
}
