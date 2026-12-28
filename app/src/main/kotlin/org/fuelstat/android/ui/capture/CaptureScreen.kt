package org.fuelstat.android.ui.capture

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.fuelstat.android.R
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FormScaffold
import org.fuelstat.android.design.LoadingState
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.location.LocationProvider
import org.fuelstat.android.ui.nav.CaptureKind
import org.fuelstat.core.FillupAmounts

/** What the form can trigger; the defaults keep previews and tests short. */
class CaptureActions(
    val edit: (Array<out CaptureField>, (CaptureForm) -> CaptureForm) -> Unit = { _, _ -> },
    val setAmount: (FillupAmounts.Field, String) -> Unit = { _, _ -> },
    val setStation: (String, Double?) -> Unit = { _, _ -> },
    val searchNearby: () -> Unit = {},
    val loadCategories: () -> Unit = {},
    val dismissMessage: () -> Unit = {},
    val reload: () -> Unit = {},
    val save: () -> Unit = {},
) {
    fun edit(vararg fields: CaptureField, change: (CaptureForm) -> CaptureForm) = edit.invoke(fields, change)
}

@Composable
internal fun CaptureScreen(viewModel: CaptureViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    // Refused permission: the search explains that the station can be typed in
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.searchNearby()
    }
    val close = { if (state.dirty && state.done == null) confirmDiscard = true else onClose() }

    LaunchedEffect(state.done) {
        val text = when (state.done) {
            CaptureDone.SAVED -> R.string.capture_saved
            CaptureDone.QUEUED -> R.string.capture_queued
            null -> return@LaunchedEffect
        }
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        onClose()
    }
    BackHandler(enabled = state.dirty && state.done == null) { confirmDiscard = true }

    val actions = remember(viewModel, context) {
        CaptureActions(
            edit = { fields, change -> viewModel.edit(*fields, change = change) },
            setAmount = viewModel::setAmount,
            setStation = viewModel::setStation,
            searchNearby = {
                if (LocationProvider(context).hasPermission()) {
                    viewModel.searchNearby()
                } else {
                    permission.launch(LocationProvider.PERMISSIONS.toTypedArray())
                }
            },
            loadCategories = viewModel::loadCategories,
            dismissMessage = viewModel::dismissMessage,
            reload = viewModel::reloadAfterConflict,
            save = viewModel::save,
        )
    }
    CaptureContent(state, actions, onClose = close, onRetry = viewModel::load)

    state.search?.let { search ->
        StationSheet(
            search = search,
            type = state.stationType,
            onRetry = viewModel::searchNearby,
            onPick = viewModel::setStation,
            onDismiss = viewModel::closeSearch,
        )
    }
    if (state.warnings.isNotEmpty()) {
        ConfirmDialog(
            title = stringResource(R.string.capture_warning_title),
            text = state.warnings.joinToString("\n"),
            confirmLabel = stringResource(R.string.capture_warning_accept),
            onConfirm = viewModel::acceptWarnings,
            onDismiss = viewModel::correctAfterWarning,
            dismissLabel = stringResource(R.string.capture_warning_edit),
        )
    }
    if (confirmDiscard) {
        ConfirmDialog(
            title = stringResource(R.string.capture_discard_title),
            text = stringResource(R.string.capture_discard_text),
            confirmLabel = stringResource(R.string.capture_discard),
            onConfirm = {
                confirmDiscard = false
                onClose()
            },
            onDismiss = { confirmDiscard = false },
            destructive = true,
            dismissLabel = stringResource(R.string.capture_continue),
        )
    }
}

@Composable
internal fun CaptureContent(state: CaptureState, actions: CaptureActions, onClose: () -> Unit, onRetry: () -> Unit) {
    val title = stringResource(
        if (state.editing) R.string.capture_title_edit else R.string.capture_title_new,
        stringResource(state.kind.label),
    )
    if (state.loading || state.loadError != null) {
        DetailScaffold(title, onBack = onClose) { padding ->
            if (state.loadError != null) {
                ErrorState(state.loadError.resolve(), onRetry, Modifier.padding(padding))
            } else {
                LoadingState(Modifier.padding(padding))
            }
        }
        return
    }
    FormScaffold(
        title = title,
        onClose = onClose,
        primaryLabel = stringResource(R.string.capture_save),
        onPrimary = actions.save,
        busy = state.saving,
        message = state.message?.let { message ->
            {
                MessageBanner(
                    if (state.reloaded || state.draft.onlyOdometer && !state.conflict) MessageType.INFO else MessageType.ERROR,
                    message.resolve(),
                    onClose = actions.dismissMessage,
                    actionLabel = if (state.conflict) stringResource(R.string.capture_reload) else null,
                    onAction = actions.reload,
                )
            }
        },
    ) {
        state.vehicle?.let { SecondaryText(it.name) }
        when {
            state.draft.onlyOdometer -> OldFillupFields(state, actions)
            state.kind == CaptureKind.FUEL || state.kind == CaptureKind.CHARGE -> FillupFields(state, actions)
            state.kind == CaptureKind.EXPENSE -> ExpenseFields(state, actions)
            state.kind == CaptureKind.ODOMETER -> OdometerFields(state, actions)
            else -> TripFields(state, actions)
        }
    }
}

/** Scrolls to the first field with an error after an attempt to save. */
@Composable
internal fun Modifier.errorAnchor(state: CaptureState, field: CaptureField): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val first = state.errors.keys.minOrNull() == field
    LaunchedEffect(state.attempt, first) { if (first) requester.bringIntoView() }
    return bringIntoViewRequester(requester)
}
