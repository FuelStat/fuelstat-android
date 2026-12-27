package org.fuelstat.core

import org.fuelstat.core.api.Category
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.VehiclePart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImportTemplateTest {
    private val categories = listOf(
        Category("Versicherung", "Versicherung", available = true),
        Category("Wartung", "Wartung", available = true, allowsParts = true),
    )
    private val parts = listOf(
        VehiclePart("brake_pads_front", "Bremsbeläge vorn"),
        VehiclePart("brake_discs", "Bremsscheiben"),
    )

    private fun plan(type: FuelType): ImportPlan {
        val table = CsvTable.read(importTemplate(type).toByteArray())
        return CsvImport.plan(table, CsvImport.detectMapping(table.header), categories, parts = parts)
    }

    @Test
    fun `the import reads every line of every template`() {
        FuelType.entries.forEach { type ->
            val plan = plan(type)
            assertEquals(0, plan.problemCount, type.name)
            assertTrue(plan.otherCategories.isEmpty(), type.name)
            assertEquals(2, plan.rows.entries.size, type.name)
            assertEquals(listOf("brake_pads_front", "brake_discs"), plan.rows.entries.last().parts, type.name)
        }
    }

    @Test
    fun `the plug-in hybrid mixes charging and refuelling`() {
        assertEquals(listOf<String?>("kwh", "kwh", "l", "l"), plan(FuelType.PHEV).rows.fillups.map { it.unit })
    }

    @Test
    fun `the electric car has charge fields`() {
        val first = plan(FuelType.ELECTRIC).rows.fillups.first()
        assertEquals("home", first.chargeType)
        assertEquals(25, first.socBeforePct)
        assertEquals(90, first.socAfterPct)
        assertEquals(420, first.chargeMinutes)
    }

    @Test
    fun `a petrol car has no charge fields`() {
        assertTrue("Ladeart" !in importTemplate(FuelType.E10))
    }
}
