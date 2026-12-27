package org.fuelstat.android.ui.transfer

import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.CsvImport
import org.fuelstat.core.CsvTable
import org.fuelstat.core.ImportField
import org.fuelstat.core.ImportPlan
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.Fuel
import org.fuelstat.core.api.Vehicle
import org.fuelstat.core.api.VehiclePart
import org.fuelstat.core.api.categories
import org.fuelstat.core.api.fuels
import org.fuelstat.core.api.importEntries
import org.fuelstat.core.api.partCatalog
import org.fuelstat.core.api.vehicle
import org.fuelstat.core.importTemplate
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Lists of the API that the file is matched against. */
data class ImportBase(
    val vehicle: Vehicle,
    val categories: List<Category> = emptyList(),
    val fuels: List<Fuel> = emptyList(),
    val parts: List<VehiclePart> = emptyList(),
) {
    /** Choices for expenses without a category. */
    val expenseCategories: List<Category> get() = categories.filter { it.form == "expense" && it.available && !it.legacy }
}

data class ImportFile(val name: String, val table: CsvTable)

data class ImportState(
    val base: LoadState<ImportBase> = LoadState(),
    val reading: Boolean = false,
    val file: ImportFile? = null,
    val mapping: Map<ImportField, Int> = emptyMap(),
    val defaultCategory: String = "Sonstiges",
    val plan: ImportPlan? = null,
    val checking: Boolean = false,
    /** Null until the API has checked the rows. */
    val check: ImportCheck? = null,
    val checkError: UiText? = null,
    val skipFaulty: Boolean = false,
    /** Rows sent so far while importing. */
    val sent: Int? = null,
    val outcome: ImportOutcome? = null,
    val message: UiText? = null,
    val messageIsError: Boolean = true,
    val ready: ReadyFile? = null,
) {
    /** Lines with a problem found on the device or by the API. */
    val faultyLines: Set<Int>
        get() = plan?.preview.orEmpty().filter { it.problem != null }.map { it.line }.toSet() + check?.rejected?.keys.orEmpty()
    val sendable: Int get() = plan?.run { rows.fillups.size + rows.entries.size - (check?.rejected?.size ?: 0) } ?: 0
    val duplicates: Int get() = check?.duplicates?.size ?: 0
}

class ImportViewModel(
    private val container: AppContainer,
    private val vehicleId: String,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ImportState())
    val state: StateFlow<ImportState> = mutableState.asStateFlow()
    private val files = TransferFiles(container.application)
    private var planJob: Job? = null
    private var importJob: Job? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            mutableState.update { it.copy(base = it.base.copy(loading = true, error = null)) }
            val result = apiResult { loadBase() }
            mutableState.update {
                it.copy(
                    base = when (result) {
                        is ApiResult.Ok -> LoadState(result.value, loading = false)
                        is ApiResult.Failed -> it.base.copy(loading = false, error = result.text)
                    },
                )
            }
            if (result !is ApiResult.Ok) return@launch
            // After the app was stopped in the background: open the same file with the same columns again
            val uri = saved.get<String>(KEY_URI)
            if (mutableState.value.file == null && uri != null) read(Uri.parse(uri), restored = true) else updatePlan()
        }
    }

    private suspend fun loadBase(): ImportBase = coroutineScope {
        val api = container.sessions.api()
        val vehicle = async { api.vehicle(vehicleId) }
        val categories = async { api.categories() }
        val fuels = async { api.fuels() }
        val parts = async { api.partCatalog(vehicleId) }
        ImportBase(vehicle.await(), categories.await().categories, fuels.await().fuels, parts.await().parts)
    }

    fun open(uri: Uri) {
        saved[KEY_URI] = uri.toString()
        viewModelScope.launch { read(uri, restored = false) }
    }

    private suspend fun read(uri: Uri, restored: Boolean) {
        mutableState.update { it.copy(reading = true, message = null, outcome = null) }
        val file = try {
            readFile(uri)
        } catch (e: FileProblem) {
            // A file that is gone after a restart is no error of the user: simply start over
            closeFile()
            if (!restored) mutableState.update { it.copy(message = UiText(e.text), messageIsError = true) }
            return
        } finally {
            mutableState.update { it.copy(reading = false) }
        }
        val mapping = saved.get<IntArray>(KEY_MAPPING)?.takeIf { restored }?.toMapping()
            ?: CsvImport.detectMapping(file.table.header)
        mutableState.update {
            it.copy(
                file = file, mapping = mapping, skipFaulty = false,
                defaultCategory = saved.get<String>(KEY_CATEGORY)?.takeIf { restored } ?: it.defaultCategory,
            )
        }
        updatePlan()
    }

    private class FileProblem(val text: Int) : Exception()

    private suspend fun readFile(uri: Uri): ImportFile {
        val resolver = container.application.contentResolver
        val (name, bytes) = withContext(Dispatchers.IO) {
            try {
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
                // One byte more than allowed is enough to notice a file that is too large
                val bytes = resolver.openInputStream(uri)?.use { it.readAtMost(CsvImport.MAX_FILE_BYTES + 1) }
                name.orEmpty() to (bytes ?: throw FileProblem(R.string.transfer_import_file_unreadable))
            } catch (_: IOException) {
                throw FileProblem(R.string.transfer_import_file_unreadable)
            } catch (_: SecurityException) {
                throw FileProblem(R.string.transfer_import_file_unreadable)
            }
        }
        if (bytes.size > CsvImport.MAX_FILE_BYTES) throw FileProblem(R.string.transfer_import_file_too_large)
        val table = withContext(Dispatchers.Default) { CsvTable.read(bytes) }
        if (table.header.isEmpty() || table.rows.isEmpty()) throw FileProblem(R.string.transfer_import_file_empty)
        if (table.rows.size > CsvImport.MAX_ROWS) throw FileProblem(R.string.transfer_import_file_too_long)
        return ImportFile(name, table)
    }

    fun closeFile() {
        planJob?.cancel()
        saved.remove<String>(KEY_URI)
        saved.remove<IntArray>(KEY_MAPPING)
        mutableState.update { ImportState(base = it.base) }
    }

    fun map(field: ImportField, column: Int?) {
        mutableState.update { it.copy(mapping = if (column == null) it.mapping - field else it.mapping + (field to column)) }
        updatePlan()
    }

    fun setDefaultCategory(key: String) {
        mutableState.update { it.copy(defaultCategory = key) }
        updatePlan()
    }

    fun setSkipFaulty(skip: Boolean) = mutableState.update { it.copy(skipFaulty = skip) }

    /** Converts the rows again and lets the API check them, shortly after the last change. */
    fun updatePlan() {
        planJob?.cancel()
        val current = mutableState.value
        val base = current.base.data ?: return
        val file = current.file ?: return
        saved[KEY_MAPPING] = current.mapping.toArray()
        saved[KEY_CATEGORY] = current.defaultCategory
        mutableState.update { it.copy(check = null, checkError = null, checking = true) }
        planJob = viewModelScope.launch {
            val plan = withContext(Dispatchers.Default) {
                CsvImport.plan(file.table, current.mapping, base.categories, base.fuels, base.parts, current.defaultCategory)
            }
            mutableState.update { it.copy(plan = plan) }
            if (plan.isEmpty) {
                mutableState.update { it.copy(checking = false) }
                return@launch
            }
            delay(CHECK_DELAY)
            val result = apiResult {
                val api = container.sessions.api()
                checkImport(plan) { api.importEntries(vehicleId, it.fillups, it.entries, dryRun = true) }
            }
            mutableState.update {
                when (result) {
                    is ApiResult.Ok -> it.copy(checking = false, check = result.value)
                    is ApiResult.Failed -> it.copy(checking = false, checkError = result.text)
                }
            }
        }
    }

    fun import() {
        val current = mutableState.value
        val plan = current.plan ?: return
        if (current.sent != null) return
        planJob?.cancel()
        val batches = plan.batches(current.check?.rejected?.keys.orEmpty())
        mutableState.update { it.copy(sent = 0, outcome = null, message = null, checking = false) }
        importJob = viewModelScope.launch {
            var outcome = ImportOutcome(faulty = current.faultyLines.size)
            var error: UiText? = null
            try {
                val api = container.sessions.api()
                for (batch in batches) {
                    val result = api.importEntries(vehicleId, batch.fillups, batch.entries)
                    outcome = outcome.copy(
                        fillups = outcome.fillups + result.imported.fillups,
                        entries = outcome.entries + result.imported.entries,
                        duplicates = outcome.duplicates + result.skipped.total,
                    )
                    mutableState.update { it.copy(sent = (it.sent ?: 0) + batch.fillups.size + batch.entries.size) }
                }
            } catch (e: ApiException) {
                error = (apiResult { throw e } as ApiResult.Failed).text
                outcome = outcome.copy(stopped = true)
            } catch (e: CancellationException) {
                outcome = outcome.copy(stopped = true)
                throw e
            } finally {
                val final = outcome
                mutableState.update { it.copy(sent = null, outcome = final, message = error, messageIsError = true) }
                // Also after an interruption: finished requests are saved
                if (final.fillups + final.entries > 0) container.changes.notifyChanged()
            }
        }
    }

    fun cancelImport() {
        importJob?.cancel()
    }

    fun template(use: FileUse) {
        val vehicle = mutableState.value.base.data?.vehicle ?: return
        viewModelScope.launch {
            val bytes = importTemplate(vehicle.fuelType).toByteArray()
            val result = apiResult { files.write("import_vorlage.csv") { it.write(bytes) }.name }
            mutableState.update {
                when (result) {
                    is ApiResult.Ok -> it.copy(ready = ReadyFile(result.value, MIME_CSV, use))
                    is ApiResult.Failed -> it.copy(message = result.text, messageIsError = true)
                }
            }
        }
    }

    fun fileHandled() = mutableState.update { it.copy(ready = null) }

    fun fileSaved(ok: Boolean) = mutableState.update {
        it.copy(message = UiText(if (ok) R.string.transfer_saved else R.string.transfer_save_failed), messageIsError = !ok)
    }

    fun closeMessage() = mutableState.update { it.copy(message = null) }

    private companion object {
        const val KEY_URI = "uri"
        const val KEY_MAPPING = "mapping"
        const val KEY_CATEGORY = "category"
        const val CHECK_DELAY = 600L

        /** Column per field in the order of [ImportField], -1 for none. */
        fun Map<ImportField, Int>.toArray(): IntArray = IntArray(ImportField.entries.size) { this[ImportField.entries[it]] ?: -1 }

        fun IntArray.toMapping(): Map<ImportField, Int> =
            ImportField.entries.mapNotNull { field -> getOrNull(field.ordinal)?.takeIf { it >= 0 }?.let { field to it } }.toMap()
    }
}

private fun InputStream.readAtMost(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (count < 0) break
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}
