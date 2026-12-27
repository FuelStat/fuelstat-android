package org.fuelstat.android.ui.transfer

import kotlinx.coroutines.test.runTest
import org.fuelstat.core.CsvImport
import org.fuelstat.core.CsvTable
import org.fuelstat.core.ImportPlan
import org.fuelstat.core.api.ApiErrorBody
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.ImportResult
import org.fuelstat.core.api.ImportRowError
import org.fuelstat.core.api.ImportRowRef
import org.fuelstat.core.api.ImportRowWarning
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ImportTest {
    private val plan = plan("01.01.2026;10;20;1000", "02.01.2026;11;21;1100", "kein Datum;1;1;1", "03.01.2026;12;22;900")

    private fun plan(vararg rows: String): ImportPlan {
        val table = CsvTable.read(("Datum;Menge;Kosten;Tachostand\n" + rows.joinToString("\n")).toByteArray())
        return CsvImport.plan(table, CsvImport.detectMapping(table.header), emptyList())
    }

    private fun invalid(vararg rows: ImportRowError) =
        ApiException.Http(400, "invalid_rows", ApiErrorBody("invalid_rows", rows = rows.toList()))

    @Test
    fun `answers are assigned to the lines of the file, also after rejected rows were taken out`() = runTest {
        var calls = 0
        val check = checkImport(plan) { batch ->
            calls++
            if (calls == 1) throw invalid(ImportRowError("fillup", 0, "invalid_soc"))
            assertEquals(2, batch.fillups.size)
            ImportResult(
                duplicates = listOf(ImportRowRef("fillup", 0)),
                warnings = listOf(ImportRowWarning("fillup", 1, "lower", "Tachostand ist kleiner")),
            )
        }
        assertEquals(ImportCheck(setOf(3), mapOf(5 to "Tachostand ist kleiner"), mapOf(2 to "invalid_soc")), check)
    }

    @Test
    fun `other errors stop the check`() = runTest {
        assertFailsWith<ApiException.Http> { checkImport(plan) { throw ApiException.Http(403, "owner_only", null) } }
    }

    @Test
    fun `a file that is wrong throughout does not send a request per row`() = runTest {
        var calls = 0
        val many = plan(*Array(200) { "01.01.2026;10;20;${1000 + it}" })
        assertFailsWith<ApiException.Http> {
            checkImport(many) {
                calls++
                throw invalid(ImportRowError("fillup", 0, "charge_fields_kwh_only"))
            }
        }
        assertEquals(11, calls)
    }

    @Test
    fun `file names from the server stay in the folder`() {
        assertEquals("passwd", TransferFiles.safeName("../../etc/passwd"))
        assertEquals("Müllers Golf_2026.csv", TransferFiles.safeName("Müllers Golf_2026.csv"))
        assertEquals("a_b.csv", TransferFiles.safeName("a:b.csv"))
        assertEquals("export", TransferFiles.safeName(".."))
    }
}
