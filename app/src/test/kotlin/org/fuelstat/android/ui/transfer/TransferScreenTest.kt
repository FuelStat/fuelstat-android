package org.fuelstat.android.ui.transfer

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.fuelstat.android.R
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.core.CsvImport
import org.fuelstat.core.CsvTable
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.FuelType
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.importTemplate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h1500dp-xhdpi")
class TransferScreenTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    private val choices = LoadState(ExportChoices(listOf(2026, 2025), listOf(2026)), loading = false)
    private val base = LoadState(
        ImportBase(Vehicle("v", "Golf", FuelType.PHEV), listOf(Category("Versicherung", "Versicherung", available = true), Category("Wartung", "Wartung", available = true))),
        loading = false,
    )

    @Test
    fun export() = rule.captureScreen("transfer-export", variant, dark, fontScale) {
        ExportContent(
            FileState(choices, message = UiText("Der Export des Fahrtenbuchs ist ab Plus enthalten."), messageIsError = true),
            {}, {}, {}, {}, {}, {}, {},
        )
    }

    @Test
    fun report() = rule.captureScreen("transfer-report", variant, dark, fontScale) {
        ReportContent(FileState(choices, year = 2026, busy = true), false, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun importStart() = rule.captureScreen("transfer-import-start", variant, dark, fontScale) {
        ImportContent(ImportState(base), ImportActions())
    }

    @Test
    fun importPreview() {
        val table = CsvTable.read((importTemplate(FuelType.PHEV) + "gestern;Parken;;;;3,50\r\n").toByteArray())
        val mapping = CsvImport.detectMapping(table.header)
        val state = ImportState(
            base, file = ImportFile("tanken.csv", table), mapping = mapping, defaultCategory = "Wartung",
            plan = CsvImport.plan(table, mapping, base.data!!.categories),
            check = ImportCheck(setOf(2), mapOf(3 to "Der Tachostand ist kleiner als beim Eintrag davor."), mapOf(4 to "invalid_soc")),
        )
        rule.captureScreen("transfer-import-preview", variant, dark, fontScale) { ImportContent(state, ImportActions()) }
        // Two lines are faulty, one is a duplicate, and leaving them out must be a decision
        if (fontScale == 1f) rule.onNode(hasText("4 Einträge importieren") and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun importResult() = rule.captureScreen("transfer-import-result", variant, dark, fontScale) {
        ImportContent(
            ImportState(base, outcome = ImportOutcome(120, 31, 4, 2, stopped = true), message = UiText(R.string.error_network)),
            ImportActions(),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = screenVariants
    }
}
