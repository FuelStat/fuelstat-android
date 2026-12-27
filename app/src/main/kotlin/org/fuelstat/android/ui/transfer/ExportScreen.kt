package org.fuelstat.android.ui.transfer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.DropdownField
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.core.api.exportEntries
import org.fuelstat.core.api.exportTrips

/** The API builds both files, so web and apps deliver the same format. */
class ExportViewModel(container: AppContainer, vehicleId: String) : FileViewModel(container, vehicleId) {
    fun exportEntries(use: FileUse) = create(use, MIME_CSV) { year ->
        val csv = container.sessions.api().exportEntries(vehicleId, year)
        files.write(csv.fileName ?: "export.csv") { it.write(csv.bytes) }.name
    }

    fun exportTrips(use: FileUse) = create(use, MIME_CSV) { year ->
        val csv = container.sessions.api().exportTrips(vehicleId, year)
        files.write(csv.fileName ?: "fahrten.csv") { it.write(csv.bytes) }.name
    }
}

@Composable
fun ExportScreen(viewModel: ExportViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FileUseEffect(state.ready, viewModel::fileHandled, viewModel::fileSaved)
    ExportContent(
        state, onBack, viewModel::loadChoices, viewModel::setYear, viewModel::cancel, viewModel::closeMessage,
        viewModel::exportEntries, viewModel::exportTrips,
    )
}

@Composable
fun ExportContent(
    state: FileState,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onYear: (Int?) -> Unit,
    onCancel: () -> Unit,
    onCloseMessage: () -> Unit,
    onExportEntries: (FileUse) -> Unit,
    onExportTrips: (FileUse) -> Unit,
) {
    FileScreen(stringResource(R.string.transfer_export_title), state, onBack, onReload) { choices ->
        YearField(state, (choices.entryYears + choices.tripYears).distinct().sortedDescending(), onYear)
        FileStatus(state, stringResource(R.string.transfer_exporting), onCancel, onCloseMessage)
        ExportCard(
            stringResource(R.string.transfer_entries), stringResource(R.string.transfer_entries_text),
            enabled = !state.busy, onExportEntries,
        )
        ExportCard(
            stringResource(R.string.transfer_trips), stringResource(R.string.transfer_trips_text),
            enabled = !state.busy, onExportTrips,
        )
    }
}

@Composable
private fun ExportCard(title: String, text: String, enabled: Boolean, onExport: (FileUse) -> Unit) {
    CardContainer {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        SecondaryText(text)
        SecondaryButton(
            stringResource(R.string.transfer_save), { onExport(FileUse.SAVE) },
            enabled = enabled, icon = R.drawable.ic_download,
        )
        SecondaryButton(
            stringResource(R.string.transfer_share), { onExport(FileUse.SHARE) },
            enabled = enabled, icon = R.drawable.ic_share,
        )
    }
}

/** Frame of export and report: loading, error and pull-to-refresh around the choices. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileScreen(
    title: String,
    state: FileState,
    onBack: () -> Unit,
    onReload: () -> Unit,
    content: @Composable ColumnScope.(ExportChoices) -> Unit,
) {
    val choices = state.choices.data
    val error = state.choices.error
    DetailScaffold(title, onBack) { padding ->
        PullToRefreshBox(
            isRefreshing = state.choices.loading && choices != null,
            onRefresh = onReload,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                choices != null -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.screen),
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                ) { content(choices) }
                error != null -> ErrorState(error.resolve(), onReload)
                else -> SkeletonList(Modifier.padding(Spacing.screen), rows = 3)
            }
        }
    }
}

@Composable
internal fun YearField(state: FileState, years: List<Int>, onYear: (Int?) -> Unit) {
    // 0 stands for all years: the field treats null as "nothing chosen"
    val all = stringResource(R.string.transfer_all_years)
    DropdownField(
        stringResource(R.string.transfer_period), listOf(0) + years, state.year ?: 0,
        { onYear(it.takeIf { year -> year != 0 }) }, { if (it == 0) all else it.toString() }, enabled = !state.busy,
    )
}

@Composable
internal fun FileStatus(state: FileState, busyText: String, onCancel: () -> Unit, onCloseMessage: () -> Unit) {
    if (state.busy) {
        CardContainer {
            Text(busyText)
            LinearProgressIndicator(Modifier.fillMaxWidth())
            SecondaryButton(stringResource(R.string.transfer_cancel), onCancel)
        }
    }
    state.message?.let {
        MessageBanner(if (state.messageIsError) MessageType.ERROR else MessageType.SUCCESS, it.resolve(), onClose = onCloseMessage)
    }
}
