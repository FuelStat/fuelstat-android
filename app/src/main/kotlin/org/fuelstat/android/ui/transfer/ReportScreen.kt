package org.fuelstat.android.ui.transfer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.PrimaryButton
import org.fuelstat.android.design.SecondaryButton
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.core.api.FuelstatApi
import org.fuelstat.core.api.TimelineItem
import org.fuelstat.core.api.categories
import org.fuelstat.core.api.serviceOverview
import org.fuelstat.core.api.timeline
import org.fuelstat.core.api.totalCostOfOwnership
import org.fuelstat.core.api.vehicle
import org.fuelstat.core.api.vehicleConsumption
import org.fuelstat.core.api.vehicleCosts
import org.fuelstat.core.todayInBerlin

class ReportViewModel(container: AppContainer, vehicleId: String, val totalCostOnly: Boolean) :
    FileViewModel(container, vehicleId) {

    fun create(use: FileUse) = create(use, MIME_PDF) { year ->
        val data = load(container.sessions.api(), year)
        val app = container.application
        withContext(Dispatchers.Default) {
            val document = ReportBuilder(data, todayInBerlin()) { id, args -> app.getString(id, *args) }.build()
            val pdf = ReportPdf(document, app.getString(R.string.app_name)) { page, pages ->
                app.getString(R.string.transfer_pdf_page, page, pages)
            }
            val name = listOfNotNull(
                app.getString(if (totalCostOnly) R.string.transfer_total_cost_title else R.string.transfer_report_title),
                data.vehicle.name, year?.toString(),
            ).joinToString("_") + ".pdf"
            files.write(name) { pdf.write(it) }.name
        }
    }

    private suspend fun load(api: FuelstatApi, year: Int?): ReportData = coroutineScope {
        val vehicle = async { api.vehicle(vehicleId) }
        val categories = async { api.categories() }
        if (totalCostOnly) {
            return@coroutineScope ReportData(vehicle.await(), categories.await(), tco = api.totalCostOfOwnership(vehicleId))
        }
        val costs = async { api.vehicleCosts(vehicleId, year) }
        val consumption = async { api.vehicleConsumption(vehicleId) }
        val service = async { api.serviceOverview(vehicleId) }
        // Total costs cover the whole ownership, there is no such figure for one year
        val tco = async { if (year == null) api.totalCostOfOwnership(vehicleId) else null }
        ReportData(
            vehicle.await(), categories.await(), year, costs.await(), consumption.await(), tco.await(), service.await(),
            entries = allEntries(api, year).asReversed(),
        )
    }

    private suspend fun allEntries(api: FuelstatApi, year: Int?): List<TimelineItem> {
        val all = LinkedHashMap<String, TimelineItem>()
        var number = 1
        while (true) {
            val page = api.timeline(vehicleId, number++, perPage = 100, year = year)
            page.data.associateByTo(all) { it.type + it.id }
            if (!page.pagination.hasMore || page.data.isEmpty()) return all.values.toList()
        }
    }
}

@Composable
fun ReportScreen(viewModel: ReportViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FileUseEffect(state.ready, viewModel::fileHandled, viewModel::fileSaved)
    ReportContent(
        state, viewModel.totalCostOnly, onBack, viewModel::loadChoices, viewModel::setYear, viewModel::cancel,
        viewModel::closeMessage, viewModel::create,
    )
}

@Composable
fun ReportContent(
    state: FileState,
    totalCostOnly: Boolean,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onYear: (Int?) -> Unit,
    onCancel: () -> Unit,
    onCloseMessage: () -> Unit,
    onCreate: (FileUse) -> Unit,
) {
    val title = stringResource(if (totalCostOnly) R.string.transfer_total_cost_title else R.string.transfer_report_title)
    FileScreen(title, state, onBack, onReload) { choices ->
        SecondaryText(stringResource(if (totalCostOnly) R.string.transfer_total_cost_text else R.string.transfer_report_text))
        if (!totalCostOnly) {
            YearField(state, (choices.entryYears + choices.tripYears).distinct().sortedDescending(), onYear)
            if (state.year != null) SecondaryText(stringResource(R.string.transfer_report_total_hint))
        }
        FileStatus(state, stringResource(R.string.transfer_report_busy), onCancel, onCloseMessage)
        PrimaryButton(
            stringResource(R.string.transfer_report_save), { onCreate(FileUse.SAVE) },
            enabled = !state.busy, icon = R.drawable.ic_picture_as_pdf,
        )
        SecondaryButton(
            stringResource(R.string.transfer_share), { onCreate(FileUse.SHARE) },
            enabled = !state.busy, icon = R.drawable.ic_share,
        )
        SecondaryButton(
            stringResource(R.string.transfer_print), { onCreate(FileUse.PRINT) },
            enabled = !state.busy, icon = R.drawable.ic_print,
        )
    }
}
