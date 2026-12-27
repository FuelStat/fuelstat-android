package org.fuelstat.android.ui.stats

import org.fuelstat.core.NO_VALUE
import org.fuelstat.core.api.BudgetGroup
import org.fuelstat.core.api.CostShare
import org.fuelstat.core.api.MonthCosts
import org.fuelstat.core.api.VehicleConsumption
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.VehicleStatus
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Uses Robolectric only for the real German texts. */
@RunWith(RobolectricTestRunner::class)
class StatsMappingTest {
    private val t = Texts { id, args -> RuntimeEnvironment.getApplication().getString(id, *args) }
    private val names = CostNames(Fixtures.catalog(), t)
    private val petrol = Fixtures.consumption("petrol")
    private val phev = Fixtures.consumption("phev")

    private fun List<StatRow>.value(label: String) = single { it.label == label }.value

    @Test
    fun `key figure is the one of the API`() {
        primaryTile(petrol, null, t).let { assertEquals("6,1" to "l/100 km", it.value to it.unit) }
        primaryTile(Fixtures.consumption("electric"), null, t).let { assertEquals("17,2" to "kWh/100 km", it.value to it.unit) }
        primaryTile(phev, null, t).let {
            assertEquals("9,67" to "€/100 km", it.value to it.unit)
            assertEquals("insgesamt 1.727,29 € · davon Strom 25 %", it.trend)
        }
        // Energy costs are not shown a second time below a key figure that already is a cost.
        assertTrue(energyCostTiles(phev, null, t).isEmpty())
        assertEquals("10,32", energyCostTiles(petrol, null, t).first().value)
    }

    @Test
    fun `a year uses the yearly values of the API`() {
        assertEquals("6,3", primaryTile(petrol, 2025, t).value)
        val rows = energyCards(phev, null, 2025, t).first { it.title == "Benzin" }.rows
        assertEquals("4,0 l/100 km", rows.value("Ø Verbrauch"))
        assertEquals("292 kg", rows.value("CO₂"))
        assertNull(primaryTile(petrol, 1999, t).value)
        assertTrue(consumptionIsEmpty(petrol, 1999))
        assertFalse(consumptionIsEmpty(petrol, 2025))
        assertEquals(listOf(2026, 2025), availableYears(Fixtures.costs("petrol"), petrol))
    }

    @Test
    fun `energies keep their units and minor ones have no consumption`() {
        val cards = energyCards(phev, Fixtures.stats("phev"), null, t)
        assertEquals(listOf("Benzin", "Strom"), cards.map { it.title })
        assertEquals("7,3 kWh/100 km", cards[1].rows.value("Ø Verbrauch"))
        assertEquals("6,3 kWh/100 km", cards[1].rows.value("Aktueller Verbrauch"))
        assertEquals("25 %", cards[1].rows.value("Anteil an den Energiekosten"))

        val minor = phev.copy(byEnergy = phev.byEnergy.mapValues { (key, e) -> e.copy(minor = key == "petrol") })
        assertEquals(NO_VALUE, energyCards(minor, null, null, t).first().rows.value("Ø Verbrauch"))
        assertEquals(1, monthCharts(minor, null, t).size)
        assertEquals(NO_VALUE, yearCards(minor, t).first().rows.first().value)
    }

    @Test
    fun `charts are in time order with a spoken summary`() {
        val chart = assertNotNull(monthCharts(petrol, null, t).single().chart)
        assertEquals("Nov 25", chart.labels.first())
        assertEquals(5.94, chart.series.single().values.first())
        assertTrue(chart.summary.startsWith("Benzin: zuletzt "), chart.summary)
        assertEquals(listOf("Nov", "Dez"), monthCharts(petrol, 2025, t).single().chart?.labels)
        assertEquals(2, monthCharts(phev, null, t).size)

        val single = petrol.copy(byEnergy = petrol.byEnergy.mapValues { it.value.copy(segments = it.value.segments.take(1)) })
        assertNull(segmentCharts(single, null, t).single().chart)
    }

    @Test
    fun `cost rates only for vehicles with two energies`() {
        assertNull(rateSection(petrol, null, t))
        val section = assertNotNull(rateSection(phev, null, t))
        assertEquals(listOf("Günstigster Monat", "Teuerster Monat", "2026", "2025"), section.rows.map { it.label })
        assertTrue(assertNotNull(rateSection(phev, 2026, t)).rows.isEmpty())
    }

    @Test
    fun `co2 names the source of the electricity factor`() {
        assertEquals(
            listOf("Strom: eigener Wert des Fahrzeugs, 0,1 kg CO₂/kWh"),
            co2Section(Fixtures.consumption("electric"), t)?.sources,
        )
        assertEquals("Strom: deutscher Strommix, 0,363 kg CO₂/kWh", co2Section(phev, t)?.sources?.last())
        assertNull(co2Section(VehicleConsumption(), t))
    }

    @Test
    fun `charging and fuel prices appear only with useful data`() {
        assertNull(chargeSection(petrol, t))
        val charge = assertNotNull(chargeSection(Fixtures.consumption("electric"), t))
        assertEquals("0,290 €/kWh", charge.rows.value("Zu Hause"))
        assertEquals("43× · 2.100 kWh · Ø 11 kW", charge.rows.first().detail)
        assertNull(charge.typed)
        assertEquals("1,769 €/l", fuelRows(petrol, t).value("Super E5"))
        assertTrue(fuelRows(Fixtures.consumption("electric"), t).isEmpty())
    }

    @Test
    fun `an empty answer does not crash`() {
        val c = VehicleConsumption()
        assertTrue(consumptionIsEmpty(c, null))
        assertNull(primaryTile(c, null, t).value)
        assertTrue(monthCharts(c, null, t).isEmpty() && yearCards(c, t).isEmpty() && fuelRows(c, t).isEmpty())
        assertTrue(costsAreEmpty(VehicleCosts()))
        assertNull(costMonthsChart(VehicleCosts(), names, 2026, t))
        assertNull(yearComparison(VehicleCosts(), names, t))
        assertTrue(categoryRows(VehicleCosts(), names, t).isEmpty())
    }

    @Test
    fun `total costs explain the loss of value or what is missing`() {
        val tco = Fixtures.tco("petrol")
        val card = assertNotNull(tcoCard(tco, names, t))
        assertEquals("7.186,51 €", card.total)
        assertEquals("3.100,00 €", card.explanation.value("Wertverlust"))
        assertNull(card.missing)
        assertEquals("Wertverlust", card.shares.first().name)

        val unknown = tco.copy(purchase = null, valueBasis = null, valueLoss = null, valueLossPerYear = null, complete = false)
        assertEquals("Für den Wertverlust fehlt noch: Kaufpreis und geschätzter Restwert.", tcoCard(unknown, names, t)?.missing)
        assertEquals(NO_VALUE, tcoCard(unknown, names, t)?.explanation?.value("Wertverlust"))
        val sold = unknown.copy(purchase = tco.purchase, status = VehicleStatus.SOLD)
        assertEquals("Für den Wertverlust fehlt noch: Verkaufspreis.", tcoCard(sold, names, t)?.missing)
        assertNull(tcoCard(unknown.copy(running = unknown.running.copy(total = 0.0)), names, t))
    }

    @Test
    fun `costs by month, group and category`() {
        val costs = Fixtures.costs("phev")
        val chart = assertNotNull(costMonthsChart(costs, names, 2025, t))
        assertEquals(12, chart.labels.size)
        assertEquals("Tanken & Laden", chart.series.first().name)
        assertNull(chart.series.first().values.first())
        assertEquals("Tanken & Laden", groupRows(costs, names, t).first().name)

        val rows = categoryRows(costs, names, t)
        assertEquals(1f, rows.first().fraction)
        assertEquals("Tankfuellung", rows.first { it.name == "Laden" }.query)
        assertEquals("Versicherung", rows.first { it.name == "Versicherung" }.query)
        assertEquals(2, yearComparison(costs, names, t)?.years?.size)
    }

    @Test
    fun `figures next to the total costs are not repeated`() {
        val costs = Fixtures.costs("petrol")
        assertFalse(costTiles(costs, null, withSums = false, t).any { it.label == "Pro Monat" })
        assertTrue(costTiles(costs, 2026, withSums = true, t).none { it.label == "Dieser Monat" })
    }

    @Test
    fun `unknown keys are shown generically`() {
        val costs = VehicleCosts(
            categories = listOf(CostShare("custom:123", 5.0, 1), CostShare("Dachbox", 3.0, 2)),
            groups = listOf(CostShare("neu", 8.0, 3, 100.0)),
            months = listOf(MonthCosts("2026-01", total = 8.0, byGroup = mapOf("neu" to 8.0))),
        )
        assertEquals(listOf("Andere Kategorie", "Dachbox"), categoryRows(costs, names, t).map { it.name })
        assertEquals("Andere Kosten", groupRows(costs, names, t).single().name)
        assertEquals(ColorRef.Neutral, costMonthsChart(costs, names, null, t)?.series?.single()?.color)
    }

    @Test
    fun `budget status is text and colour`() {
        val card = budgetCard(Fixtures.budget("petrol"), t)
        assertEquals(listOf(BudgetLevel.OK, BudgetLevel.OVER), card.meters.map { it.level })
        assertEquals("106 %, überschritten", card.meters.last().status)
        assertEquals(1f, card.meters.last().fraction)
        assertEquals("Voraussichtlich 335,69 € über dem Budget", card.forecastText)
        assertEquals("überfällig · 01.12.2026", card.items.first { it.label == "Kfz-Steuer" }.detail)

        val without = budgetCard(Fixtures.budget("phev"), t)
        assertFalse(without.hasBudget)
        assertTrue(without.meters.isEmpty())
        assertEquals("Noch 982,17 € erwartet", without.forecastText)

        val status = Fixtures.budget("phev")
        val group = BudgetGroup("fix", "Fixkosten", 10.0, 20.0, 50, "neu")
        val unknown = budgetCard(status.copy(month = status.month.copy(byGroup = listOf(group))), t).groups.single()
        assertEquals(BudgetLevel.UNKNOWN to "50 %", unknown.level to unknown.status)
    }

    @Test
    fun `empty budget fields are left out`() {
        assertEquals(BudgetInput(220.5, mapOf("fix" to 80.0)), budgetInput("220,5", mapOf("fix" to "80", "wartung" to "")))
        assertEquals(BudgetInput(null, emptyMap()), budgetInput("", mapOf("fix" to "")))
    }
}
