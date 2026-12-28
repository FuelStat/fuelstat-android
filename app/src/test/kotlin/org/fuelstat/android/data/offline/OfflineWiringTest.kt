package org.fuelstat.android.data.offline

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.fuelstat.android.AppContainer
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** The real container and WorkManager, without a session. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class OfflineWiringTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()

    // Not the scope of FuelstatApplication (main thread): Robolectric drops what is still waiting for the main thread
    // when a test ends. A read of the session could then keep the lock of the DataStore, which all tests in this JVM
    // share, and the next test that needs the session waited forever.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val container = AppContainer(application, scope)

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `starts signed out and plans one unique job`() = runBlocking {
        assertEquals(0, container.outbox.pendingCount())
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
