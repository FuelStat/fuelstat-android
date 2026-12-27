package org.fuelstat.android.data.offline

import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.runBlocking
import org.fuelstat.android.FuelstatApplication
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** The real container and WorkManager, without a session. */
@RunWith(RobolectricTestRunner::class)
@Config(application = FuelstatApplication::class)
class OfflineWiringTest {
    private val application = ApplicationProvider.getApplicationContext<FuelstatApplication>()

    @Test
    fun `starts signed out and plans one unique job`() = runBlocking {
        assertEquals(0, application.container.outbox.pendingCount())
        // Robolectric does not run the initializer from the manifest.
        WorkManager.initialize(application, Configuration.Builder().build())
        val scheduler = WorkManagerScheduler(application)
        val manager = WorkManager.getInstance(application)
        fun jobs() = manager.getWorkInfosForUniqueWork("outbox").get().map { it.state }

        scheduler.schedule()
        scheduler.schedule(90)
        scheduler.schedule(restart = true)
        assertEquals(listOf(WorkInfo.State.ENQUEUED), jobs())
        scheduler.cancel()
        manager.cancelUniqueWork("outbox").result.get()
        assertEquals(listOf(WorkInfo.State.CANCELLED), jobs())
    }
}
