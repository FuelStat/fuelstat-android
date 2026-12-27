package org.fuelstat.android.ui.transfer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.fuelstat.android.R
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.CategoryGroup
import org.fuelstat.core.api.ConsumptionYear
import org.fuelstat.core.api.CostPerKm
import org.fuelstat.core.api.CostShare
import org.fuelstat.core.api.CostSum
import org.fuelstat.core.api.DatedPrice
import org.fuelstat.core.api.DueStatus
import org.fuelstat.core.api.EnergyConsumption
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.NextChange
import org.fuelstat.core.api.PartChange
import org.fuelstat.core.api.PartLifetime
import org.fuelstat.core.api.RunningCosts
import org.fuelstat.core.api.ServiceOverview
import org.fuelstat.core.api.ServicePart
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.TotalCostOfOwnership
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehicleConsumption
import org.fuelstat.core.api.VehicleCosts
import org.fuelstat.core.api.YearCosts
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Draws into bitmaps: Robolectric has no working [android.graphics.pdf.PdfDocument], so the file itself needs a device. */
@RunWith(RobolectricTestRunner::class)
class ReportPdfTest {
    private val context = RuntimeEnvironment.getApplication()

    private val categories = CategoryCatalog(
        listOf(CategoryGroup("kraftstoff", "Tanken & Laden"), CategoryGroup("fix", "Fixkosten")),
        listOf(Category("Versicherung", "Versicherung")),
    )
    private val shares = listOf(CostShare("Tankfuellung:l", 1627.66, 25, 22.6), CostShare("Versicherung", 984.6, 2, 13.7))
    private val tco = TotalCostOfOwnership(
        from = "2025-10-28", to = "2026-12-27", ownershipMonths = 14.0, distanceKm = 15012.0,
        purchase = DatedPrice("2025-10-28", 15900.0), residualValue = 12800.0, valueLoss = 3100.0, valueLossPerYear = 2657.92,
        running = RunningCosts(4086.51, groups = listOf(CostShare("kraftstoff", 1627.66, 25, 39.8), CostShare("fix", 984.6, 2, 27.0))),
        total = 7186.51, complete = true, perMonth = 513.32, perKm = 0.4787,
        shares = listOf(CostShare("wertverlust", 3100.0, share = 43.1)), categories = shares,
    )
    private val vehicle = Vehicle("v", "Golf", FuelType.E5, "VW", "Golf 1.5 TSI", 2019, licensePlate = "AA-MK 219")

    private fun data(entries: Int, year: Int? = null) = ReportData(
        vehicle, categories, year,
        costs = VehicleCosts(
            total = CostSum(total = 4086.51), distanceKm = 15012.0, perMonth = 272.4, costPerKm = CostPerKm(0.11, 0.2722),
            categories = shares.map { it.copy(share = null) }, groups = tco.running.groups,
            byYear = listOf(YearCosts(2026, 2785.46, 35), YearCosts(2025, 1301.05, 8)),
        ),
        consumption = VehicleConsumption(
            energies = listOf("petrol"),
            byEnergy = mapOf(
                "petrol" to EnergyConsumption(
                    name = "Benzin", unit = "l", avg = 6.54,
                    years = listOf(ConsumptionYear(2026, 21, 780.4, 1356.31, consumption = 6.5, co2Kg = 1850.0), ConsumptionYear(2025, 4, 160.0, 271.35)),
                ),
            ),
        ),
        tco = tco.takeIf { year == null },
        service = ServiceOverview(
            parts = listOf(
                ServicePart(
                    "oil", "Motoröl & Filter", changes = 1, lifetime = PartLifetime(28400, 23.5),
                    next = NextChange("2028-05-11", 85320, status = DueStatus.OK, source = "lifetime"),
                    history = listOf(PartChange("a", "Wartung", "2026-05-11", 55320, 96.5, "Autohaus Bauer")),
                ),
            ),
        ),
        entries = List(entries) {
            when (it % 4) {
                0 -> TimelineItem("trip", EntryKind.TRIP, "$it", "2026-03-02T08:00:00Z", odometerKm = 51000 + it, distanceKm = 68.0, startPlace = "Aalen", endPlace = "Ulm")
                1 -> TimelineItem("entry", EntryKind.EXPENSE, "$it", "2026-03-02T10:00:00Z", category = "Versicherung", cost = 498.4, place = "HUK-COBURG", description = "Haftpflicht und Teilkasko mit einer längeren Beschreibung für den Umbruch")
                else -> TimelineItem("fillup", EntryKind.FUEL, "$it", "2026-03-02T17:00:00Z", odometerKm = 51000 + it, amount = 40.74, unit = "l", cost = 71.22, consumption = 6.66, place = "Aral Aalen")
            }
        },
    )

    private fun build(data: ReportData) =
        ReportBuilder(data, LocalDate.of(2026, 12, 27)) { id, args -> context.getString(id, *args) }.build()

    private fun pdf(document: ReportDocument) =
        ReportPdf(document, "Biazu") { page, pages -> context.getString(R.string.transfer_pdf_page, page, pages) }

    /** Draws the pages into images and returns their number. */
    private fun render(document: ReportDocument, name: String): Int {
        val bitmaps = mutableListOf<Bitmap>()
        val pages = object : ReportPages {
            override fun start(number: Int): Canvas {
                val bitmap = Bitmap.createBitmap(ReportPdf.PAGE_WIDTH * 2, ReportPdf.PAGE_HEIGHT * 2, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                bitmaps += bitmap
                return Canvas(bitmap).apply { scale(2f, 2f) }
            }

            override fun finish() = Unit
        }
        val count = pdf(document).draw(pages, 3)
        bitmaps.take(3).forEachIndexed { index, bitmap ->
            val file = File("build/outputs/roborazzi/report-$name-${index + 1}.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return count
    }

    private fun ReportDocument.headings() = blocks.filterIsInstance<ReportBlock.Heading>().map { it.text }

    @Test
    fun `the full report fills several pages`() = assertEquals(3, render(build(data(60)), "full"))

    @Test
    fun `the report on total costs fits on one page`() {
        val document = build(ReportData(vehicle, categories, tco = tco))
        assertEquals(1, render(document, "total"))
        assertEquals("Gesamtkosten: Golf", document.title)
    }

    @Test
    fun `a report for one year shows only this year and no total costs`() {
        val document = build(data(4, year = 2025))
        assertTrue("Gesamtkosten" !in document.headings())
        // The change of 2026 is not part of it
        assertTrue("Service-Historie" !in document.headings())
        val years = document.blocks.filterIsInstance<ReportBlock.Table>().first { it.columns.first().title == "Jahr" }
        assertEquals(listOf("2025"), years.rows.map { it.first() })
    }

    @Test
    fun `an estimated change is marked`() {
        val table = build(data(0)).blocks.filterIsInstance<ReportBlock.Table>().first { it.columns.first().title == "Bauteil" }
        assertEquals("ca. 11.05.2028 oder 85.320 km", table.rows.single().last())
    }
}
