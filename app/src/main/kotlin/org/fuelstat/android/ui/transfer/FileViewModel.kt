package org.fuelstat.android.ui.transfer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.EntryKind
import org.fuelstat.core.api.timeline
import org.fuelstat.core.api.trips

/** Years to choose from; empty means there is nothing of this kind. */
data class ExportChoices(val entryYears: List<Int> = emptyList(), val tripYears: List<Int> = emptyList())

data class FileState(
    val choices: LoadState<ExportChoices> = LoadState(),
    val year: Int? = null,
    /** A file is being created. */
    val busy: Boolean = false,
    val message: UiText? = null,
    val messageIsError: Boolean = false,
    val ready: ReadyFile? = null,
)

/** Shared part of export and report: choose a year, create one file at a time, cancel, hand it over. */
abstract class FileViewModel(protected val container: AppContainer, protected val vehicleId: String) : ViewModel() {
    private val mutableState = MutableStateFlow(FileState())
    val state: StateFlow<FileState> = mutableState.asStateFlow()
    protected val files = TransferFiles(container.application)
    private var job: Job? = null

    init {
        loadChoices()
    }

    fun loadChoices() {
        viewModelScope.launch {
            mutableState.update { it.copy(choices = it.choices.copy(loading = true, error = null)) }
            val result = apiResult {
                val api = container.sessions.api()
                val timeline = api.timeline(vehicleId, perPage = 1, kinds = EntryKind.entries.toSet() - EntryKind.TRIP)
                ExportChoices(timeline.years, api.trips(vehicleId, perPage = 1).years)
            }
            mutableState.update {
                it.copy(
                    choices = when (result) {
                        is ApiResult.Ok -> LoadState(result.value, loading = false)
                        is ApiResult.Failed -> it.choices.copy(loading = false, error = result.text)
                    },
                )
            }
        }
    }

    fun setYear(year: Int?) = mutableState.update { it.copy(year = year) }

    /** [make] writes the file and returns its name. */
    protected fun create(use: FileUse, mimeType: String, make: suspend (year: Int?) -> String) {
        if (mutableState.value.busy) return
        mutableState.update { it.copy(busy = true, message = null) }
        job = viewModelScope.launch {
            val result = apiResult { make(mutableState.value.year) }
            mutableState.update {
                when (result) {
                    is ApiResult.Ok -> it.copy(busy = false, ready = ReadyFile(result.value, mimeType, use))
                    is ApiResult.Failed -> it.copy(busy = false, message = result.text, messageIsError = true)
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        mutableState.update { it.copy(busy = false) }
    }

    fun fileHandled() = mutableState.update { it.copy(ready = null) }

    fun fileSaved(ok: Boolean) = mutableState.update {
        it.copy(message = UiText(if (ok) R.string.transfer_saved else R.string.transfer_save_failed), messageIsError = !ok)
    }

    fun closeMessage() = mutableState.update { it.copy(message = null) }
}
