package org.fuelstat.android.ui.transfer

import org.fuelstat.core.ImportBatch
import org.fuelstat.core.ImportPlan
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.ImportResult

/** What the API says about the rows before anything is saved. All keys are lines of the file. */
data class ImportCheck(
    val duplicates: Set<Int> = emptySet(),
    val warnings: Map<Int, String> = emptyMap(),
    /** Line and error code of rows the API does not take. */
    val rejected: Map<Int, String> = emptyMap(),
)

/** Sums over all requests of an import. [stopped] is set when it did not run to the end. */
data class ImportOutcome(
    val fillups: Int = 0,
    val entries: Int = 0,
    val duplicates: Int = 0,
    val faulty: Int = 0,
    val stopped: Boolean = false,
)

/** Lines the API names in `400 invalid_rows`; empty for every other error. */
internal fun ApiException.Http.rejectedLines(batch: ImportBatch): Map<Int, String> =
    if (code != "invalid_rows") emptyMap()
    else body?.rows.orEmpty().mapNotNull { row -> batch.line(row.type, row.index)?.let { it to row.error } }.toMap()

/**
 * Trial run of the whole file. One wrong row fails its request and the API names at most 50 of them, so such rows are
 * taken out and the rest is sent again. Other errors are thrown.
 */
internal suspend fun checkImport(plan: ImportPlan, send: suspend (ImportBatch) -> ImportResult): ImportCheck {
    val duplicates = mutableSetOf<Int>()
    val warnings = mutableMapOf<Int, String>()
    val rejected = mutableMapOf<Int, String>()
    var failures = 0
    for (batch in plan.batches()) {
        var rest = batch
        while (rest.fillups.isNotEmpty() || rest.entries.isNotEmpty()) {
            try {
                val result = send(rest)
                result.duplicates.mapNotNullTo(duplicates) { rest.line(it.type, it.index) }
                result.warnings.forEach { warning -> rest.line(warning.type, warning.index)?.let { warnings[it] = warning.message } }
                break
            } catch (e: ApiException.Http) {
                val lines = e.rejectedLines(rest)
                if (lines.isEmpty() || ++failures > MAX_FAILURES) throw e
                rejected += lines
                rest = rest.without(lines.keys)
            }
        }
    }
    return ImportCheck(duplicates, warnings, rejected)
}

/** Some checks of the API name one row per request; a file that is wrong throughout must not send thousands of them. */
private const val MAX_FAILURES = 10

internal fun ImportBatch.without(lines: Set<Int>): ImportBatch {
    val keptFillups = fillups.zip(fillupLines).filter { it.second !in lines }
    val keptEntries = entries.zip(entryLines).filter { it.second !in lines }
    return ImportBatch(
        keptFillups.map { it.first }, keptEntries.map { it.first }, keptFillups.map { it.second }, keptEntries.map { it.second },
    )
}
