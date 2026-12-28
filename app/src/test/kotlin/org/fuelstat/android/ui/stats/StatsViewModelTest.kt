package org.fuelstat.android.ui.stats

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.fuelstat.android.data.DataChanges
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.NoTokens
import org.fuelstat.core.api.Vehicle
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {
    private val server = MockWebServer()
    private val requests = CopyOnWriteArrayList<String>()
    @Volatile private var failing: String? = null

    private val golf = Vehicle("golf", "Golf")
    private val tesla = Vehicle("tesla", "Tesla")
    private val active = MutableStateFlow<List<Vehicle>?>(listOf(golf, tesla))
    private val selected = MutableStateFlow<Vehicle?>(golf)
    private val changes = DataChanges()

    @Before
    fun start() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.target
                requests += "${request.method} ${path.substringAfter("/api/v1/")}"
                if (failing?.let { it in path } == true) {
                    return MockResponse(403, body = """{"error":"plan_required","message":"Nicht im Tarif."}""")
                }
                val name = if ("tesla" in path) "electric" else "petrol"
                val file = if ("categories" in path) "categories" else "$name-${path.substringAfterLast('/').substringBefore('?')}"
                return MockResponse(body = Fixtures.text(file))
            }
        }
        server.start()
    }

    @After
    fun stop() {
        server.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(saved: SavedStateHandle = SavedStateHandle()): StatsViewModel {
        val api = FuelstatApi(server.url("/api/v1").toString(), OkHttpClient(), "test", "android/test", NoTokens)
        return StatsViewModel(StatsSource(active, selected, changes, {}, {}, { api }), saved)
    }

    private fun StatsViewModel.await(condition: (StatsState) -> Boolean): StatsState =
        runBlocking { withTimeout(10_000) { state.first(condition) } }

    @Test
    fun `loads only the open part and the year on demand`() {
        val model = viewModel()
        model.await { it.data.consumption.data != null && it.data.stats.data != null && it.data.costs.data != null }
        assertTrue(requests.none { "tco" in it || "budget" in it }, requests.toString())

        model.selectPart(StatsPart.COSTS)
        model.selectYear(2025)
        model.await { it.data.yearCosts.data != null && it.data.tco.data != null && it.data.budget.data != null }
        assertTrue("GET vehicles/golf/costs?year=2025" in requests, requests.toString())
        assertEquals(1, requests.count { it == "GET vehicles/golf/costs" })
    }

    @Test
    fun `a failing section does not block the others`() {
        failing = "/tco"
        val model = viewModel(SavedStateHandle(mapOf("costs_part" to true)))
        val state = model.await { it.data.tco.error != null && it.data.budget.data != null && it.data.costs.data != null }
        assertEquals("Nicht im Tarif.", state.data.tco.error?.plain)
        failing = null
        model.retry()
        assertNull(model.await { it.data.tco.data != null }.data.tco.error)
    }

    @Test
    fun `switching the vehicle drops old values and the year, a restored year stays`() {
        val model = viewModel(SavedStateHandle(mapOf("year" to 2025)))
        assertEquals(2025, model.await { it.data.consumption.data != null }.year)
        selected.value = tesla
        assertNull(model.state.value.year)
        val state = model.await { it.data.consumption.data != null }
        assertEquals(listOf("electricity"), state.data.consumption.data?.energies)
    }

    @Test
    fun `changes elsewhere reload`() {
        val model = viewModel()
        model.await { it.data.consumption.data != null && !it.data.costs.loading && !it.data.stats.loading }
        changes.notifyChanged()
        model.await { requests.count { it.endsWith("golf/consumption") } == 2 && !it.data.consumption.loading }
    }

    @Test
    fun `saving a budget closes the form, an error keeps it open`() {
        val model = viewModel(SavedStateHandle(mapOf("costs_part" to true)))
        model.await { it.data.budget.data != null }
        failing = "/budget"
        model.openBudgetForm()
        model.saveBudget(BudgetInput(100.0, emptyMap()))
        assertEquals("Nicht im Tarif.", assertNotNull(model.await { it.budgetForm?.error != null }.budgetForm).error?.plain)
        failing = null
        model.saveBudget(BudgetInput(100.0, mapOf("fix" to 20.0)))
        model.await { it.budgetForm == null }
        // Reported right after the form closes, on the thread of the response
        runBlocking { withTimeout(10_000) { changes.version.first { it == 1 } } }
        assertEquals(2, requests.count { it == "PUT vehicles/golf/budget" })
    }
}
