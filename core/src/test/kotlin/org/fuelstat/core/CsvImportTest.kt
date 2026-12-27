package org.fuelstat.core

import org.fuelstat.core.api.Category
import org.fuelstat.core.api.Fuel
import org.fuelstat.core.api.ImportFillup
import org.fuelstat.core.api.VehiclePart
import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Cases of the web app's CsvImportTest.php and the iOS app's CSVImportTests.swift. */
class CsvImportTest {
    private val categories = listOf(
        Category("Versicherung", "Versicherung", available = true),
        Category("Werkstatt", "Werkstatt", available = true, allowsParts = true),
        Category("TUV", "TÜV", available = true),
        Category("Sonstiges", "Sonstiges", available = true),
        Category("Parken", "Parken", available = false),
        Category("custom:1", "Fähre", available = true),
        Category("Fahrt", "Fahrt", form = "trip"),
        Category("Glasbruch", "Glasbruch", available = true, legacy = true),
    )

    private fun table(text: String) = CsvTable.read(text.toByteArray())

    private fun plan(text: String, fuels: List<Fuel> = emptyList(), parts: List<VehiclePart> = emptyList()): ImportPlan {
        val table = table(text)
        return CsvImport.plan(table, CsvImport.detectMapping(table.header), categories, fuels, parts)
    }

    @Test
    fun `values of a cell`() {
        assertEquals(1234.56, CsvImport.number("1.234,56"))
        assertEquals(1234.56, CsvImport.number("1,234.56"))
        assertEquals(75.31, CsvImport.number("75.31 €"))
        assertNull(CsvImport.number("-"))
        assertNull(CsvImport.number("1.2.3"))
        assertEquals(39945, CsvImport.integer("39.945"))
        assertEquals(39945, CsvImport.integer("39945,5"))
        assertEquals("2025-12-31", CsvImport.date("31.12.2025"))
        assertEquals("1970-02-01", CsvImport.date("1.2.70"))
        assertEquals("2025-12-31", CsvImport.date("2025-12-31 14:30"))
        assertEquals("2025-12-31", CsvImport.date("31/12/2025"))
        assertNull(CsvImport.date("31.02.2025"))
        assertNull(CsvImport.date("morgen"))
        assertEquals("home", CsvImport.chargeType("Wallbox"))
        assertEquals("ac_public", CsvImport.chargeType("AC öffentlich"))
        assertEquals("dc", CsvImport.chargeType("AC/DC"))
        assertNull(CsvImport.chargeType("irgendwas"))
        assertEquals("lueckedavor", CsvImport.normalize("Lücke davor"))
        assertEquals("menge", CsvImport.normalize(" Menge (kWh) "))
    }

    @Test
    fun `reads line breaks, quotes, delimiters and encodings`() {
        val rows = listOf(listOf("1", "2"), listOf("3", "4"))
        listOf("a;b\r\n1;2\r\n3;4\r\n", "a;b\n1;2\n\n;\n3;4", "a;b\r1;2\r3;4\r").forEach { assertEquals(rows, table(it).rows) }
        assertEquals(listOf("x;y", "sagte \"hi\"", "zwei\r\nZeilen"), table("a;b;c\n\"x;y\";\"sagte \"\"hi\"\"\";\"zwei\r\nZeilen\"").rows[0])
        assertEquals(',', table("a,b,c\n1,2,3").delimiter)
        assertEquals('\t', table("a\tb\n1\t2").delimiter)
        assertEquals(';', table("a;b,c\n1;2,3").delimiter)
        val text = "Datum;Beschreibung\n01.01.2026;Bremsbeläge"
        assertEquals("Bremsbeläge", CsvTable.read(text.toByteArray(Charset.forName("windows-1252"))).rows[0][1])
        assertEquals("Datum", table("\uFEFF$text").header[0])
        assertTrue(table("").header.isEmpty())
    }

    @Test
    fun `recognises the export`() {
        val plan = plan(
            "Datum;Kategorie;Tachostand (km);Menge (l);Kosten (EUR);Vollgetankt;Verbrauch (l/100km);Ort/Anbieter;Beschreibung;Bauteile\r\n" +
                "05.01.2026;Tankfüllung;38.337;33,50;61,20;ja;7,94;SB Tankstelle;;\r\n" +
                "02.01.2026;Versicherung;;;420,00;;;HUK;Jahresbeitrag;Motoröl\r\n" +
                "20.02.2026;Werkstatt;40.200;;189,00;;;ATU;;Motoröl | brake_fluid | Unbekannt\r\n" +
                "kaputt;Tankfüllung;1;1;1;;;;;\r\n",
            parts = listOf(VehiclePart("oil", "Motoröl"), VehiclePart("brake_fluid", "Bremsflüssigkeit")),
        )
        assertEquals(
            ImportFillup("2026-01-05T12:00:00.000Z", 38337, 33.5, 61.2, "SB Tankstelle", unit = "l"),
            plan.rows.fillups.single(),
        )
        assertEquals(listOf(null, listOf("oil", "brake_fluid")), plan.rows.entries.map { it.parts })
        assertEquals(ImportProblem.DATE_INVALID, plan.preview[3].problem)
        assertEquals(1, plan.problemCount)
        assertEquals(4, plan.rows.line("entry", 1))
    }

    @Test
    fun `charging, units and fuels`() {
        val plan = plan(
            "Datum;Kategorie;Menge;Einheit;Kosten (EUR);Voll;Ladeart;Ladestand vorher (%);Ladestand nachher (%);Sorte\n" +
                "05.01.2026;Laden;14,80;;4,14;nein;Zu Hause;25;90;\n" +
                "05.01.2026;Tanken;41,20;l;72,10;ja;Zu Hause;20;80;E10\n" +
                "06.01.2026;;9,6;kWh;2,69;;;;;Strom\n",
        )
        assertEquals(listOf("kwh", "l", "kwh"), plan.rows.fillups.map { it.unit })
        assertEquals(listOf("home", null, null), plan.rows.fillups.map { it.chargeType })
        assertEquals(listOf(90, null, null), plan.rows.fillups.map { it.socAfterPct })
        assertEquals(listOf(null, "super_e10", "electricity"), plan.rows.fillups.map { it.fuel })
        assertEquals(listOf(false, true, true), plan.rows.fillups.map { it.isFull })
        assertEquals(70.0, plan("date,odometer,liters,price per liter\n2025-03-01,1000,40,1.75\n").rows.fillups[0].totalCostEur)
    }

    @Test
    fun `unknown and locked categories become Sonstiges and keep their name`() {
        val plan = plan(
            "Datum;Kategorie;Kosten (EUR);Beschreibung\n01.02.2026;TÜV;120;HU\n02.02.2026;fähre;30;\n" +
                "03.02.2026;Parken;3;Bahnhof\n04.02.2026;Glasbruch;200;\n06.02.2026;Fahrt;0;A\n07.02.2026;Sonstiges;5;\n",
        )
        assertEquals(listOf("TUV", "custom:1", "Sonstiges", "Sonstiges", "Fahrt", "Sonstiges"), plan.rows.entries.map { it.category })
        assertEquals("Parken – Bahnhof", plan.rows.entries[2].description)
        assertNull(plan.rows.entries[5].description)
        assertEquals(mapOf("Parken" to 1, "Glasbruch" to 1), plan.otherCategories)
    }

    @Test
    fun `rows with problems and batches`() {
        val plan = plan(
            "Datum;Kategorie;Menge;Kosten (EUR)\nmorgen;Tanken;10;5\n01.01.2026;Tanken;;5\n01.01.2026;Versicherung;;\n01.01.2026;Versicherung;;-5\n",
        )
        assertTrue(plan.isEmpty)
        assertEquals(
            listOf(ImportProblem.DATE_INVALID, ImportProblem.AMOUNT_MISSING, ImportProblem.COST_INVALID, ImportProblem.COST_INVALID),
            plan.preview.map { it.problem },
        )
        val big = plan("Datum;Kategorie;Menge;Kosten (EUR)\n" + "01.01.2026;Tanken;10;5\n".repeat(1201) + "01.01.2026;Versicherung;;5\n")
        assertEquals(listOf(500, 500, 201, 0), big.batches().map { it.fillups.size })
        assertEquals(listOf(500, 500, 200, 0), big.batches(excludedLines = setOf(2)).map { it.fillups.size })
        assertEquals(502, big.batches()[1].fillupLines.first())
    }
}
