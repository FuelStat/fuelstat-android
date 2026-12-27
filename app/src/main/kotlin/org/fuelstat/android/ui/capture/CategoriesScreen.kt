package org.fuelstat.android.ui.capture

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.fuelstat.android.R
import org.fuelstat.android.design.CardContainer
import org.fuelstat.android.design.ChoiceChips
import org.fuelstat.android.design.ConfirmDialog
import org.fuelstat.android.design.DestructiveButton
import org.fuelstat.android.design.DetailScaffold
import org.fuelstat.android.design.DropdownField
import org.fuelstat.android.design.EntryRow
import org.fuelstat.android.design.ErrorState
import org.fuelstat.android.design.FormScaffold
import org.fuelstat.android.design.LabeledTextField
import org.fuelstat.android.design.MessageBanner
import org.fuelstat.android.design.MessageType
import org.fuelstat.android.design.RowDivider
import org.fuelstat.android.design.SecondaryText
import org.fuelstat.android.design.SectionHeader
import org.fuelstat.android.design.SkeletonList
import org.fuelstat.android.design.Spacing
import org.fuelstat.android.design.categoryIcon
import org.fuelstat.android.design.parseColor
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.CategoryCatalog

@Composable
internal fun CategoriesScreen(viewModel: CategoriesViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val catalog = state.load.data
    val editor = state.editor
    if (editor != null && catalog != null) {
        BackHandler { viewModel.closeEditor() }
        CategoryForm(
            catalog = catalog,
            editor = editor,
            state = state,
            onEdit = viewModel::edit,
            onSave = viewModel::save,
            onClose = viewModel::closeEditor,
            onDismissMessage = viewModel::dismissMessage,
            onDelete = { catalog.categories.firstOrNull { it.id != null && it.id == editor.id }?.let(viewModel::askDelete) },
        )
    } else {
        CategoriesContent(state, onBack, viewModel::reload, viewModel::startNew, viewModel::startEdit)
    }
    val deletion = state.deletion
    if (deletion != null && catalog != null) {
        DeleteDialog(deletion, catalog, viewModel::chooseTarget, viewModel::delete, viewModel::cancelDelete)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CategoriesContent(
    state: CategoriesState,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onNew: () -> Unit,
    onEdit: (Category) -> Unit,
) {
    val catalog = state.load.data
    DetailScaffold(
        title = stringResource(R.string.categories_title),
        onBack = onBack,
        floatingActionButton = {
            if (catalog?.custom?.canCreate == true) {
                FloatingActionButton(onNew, containerColor = MaterialTheme.colorScheme.primary) {
                    Icon(painterResource(R.drawable.ic_add), stringResource(R.string.categories_new))
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.load.loading && catalog != null,
            onRefresh = onReload,
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            when {
                catalog != null -> CategoryList(catalog, state, onReload, onEdit)
                state.load.error != null -> ErrorState(state.load.error.resolve(), onReload)
                else -> SkeletonList(Modifier.padding(Spacing.m))
            }
        }
    }
}

@Composable
private fun CategoryList(catalog: CategoryCatalog, state: CategoriesState, onReload: () -> Unit, onEdit: (Category) -> Unit) {
    val groups = catalog.groups.map { group -> group to catalog.categories.filter { it.group == group.key && it.form == "expense" } }
        .filter { it.second.isNotEmpty() }
    LazyColumn(
        // Space for the button, so that it never covers the last row
        contentPadding = PaddingValues(start = Spacing.m, end = Spacing.m, top = Spacing.xs, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        state.load.error?.let { error ->
            item { MessageBanner(MessageType.ERROR, error.resolve(), actionLabel = stringResource(R.string.retry), onAction = onReload) }
        }
        item {
            val max = catalog.custom.max ?: 0
            SecondaryText(
                if (max > 0) stringResource(R.string.categories_used, catalog.custom.used, max) else stringResource(R.string.categories_plus),
            )
        }
        items(groups, key = { it.first.key }) { (group, categories) ->
            Column {
                SectionHeader(group.name)
                CardContainer {
                    categories.forEachIndexed { index, category ->
                        if (index > 0) RowDivider()
                        CategoryRow(category, onEdit)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryRow(category: Category, onEdit: (Category) -> Unit) {
    val editable = category.custom && category.id != null && category.selectable
    EntryRow(
        icon = categoryIcon(category.icon),
        color = parseColor(category.color) ?: MaterialTheme.colorScheme.primary,
        title = category.name,
        subtitle = if (editable) stringResource(R.string.categories_own) else null,
        badge = if (category.available || category.legacy || !category.selectable) null else {
            { PlusHint() }
        },
        onClick = if (editable) { { onEdit(category) } } else null,
    )
}

/** Names for TalkBack: entries of the array look like "fa-tag|Etikett". */
@Composable
private fun spokenNames(array: Int): Map<String, String> =
    stringArrayResource(array).associate { it.substringBefore('|') to it.substringAfter('|') }

@Composable
internal fun CategoryForm(
    catalog: CategoryCatalog,
    editor: CategoryEditor,
    state: CategoriesState,
    onEdit: ((CategoryEditor) -> CategoryEditor) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
    onDismissMessage: () -> Unit,
    onDelete: () -> Unit,
) {
    FormScaffold(
        title = stringResource(if (editor.id == null) R.string.categories_new else R.string.categories_edit),
        onClose = onClose,
        primaryLabel = stringResource(R.string.capture_save),
        onPrimary = onSave,
        busy = state.saving,
        message = state.message?.let { { MessageBanner(MessageType.ERROR, it.resolve(), onClose = onDismissMessage) } },
    ) {
        LabeledTextField(
            label = stringResource(R.string.categories_name),
            value = editor.name,
            onChange = { text -> onEdit { it.copy(name = text) } },
            error = state.nameError?.resolve(),
            hint = stringResource(R.string.categories_name_hint, catalog.custom.nameMaxLength),
        )
        GroupLabel(stringResource(R.string.categories_group))
        val groups = catalog.ownGroups()
        ChoiceChips(
            options = groups,
            selected = groups.firstOrNull { it.key == editor.group },
            onSelect = { group -> onEdit { it.copy(group = group.key) } },
            label = { it.name },
        )
        val color = parseColor(editor.color) ?: MaterialTheme.colorScheme.primary
        GroupLabel(stringResource(R.string.categories_icon))
        val iconNames = spokenNames(R.array.categories_icon_names)
        FlowRow {
            catalog.iconChoices(editor.icon).forEach { icon ->
                Choice(icon == editor.icon, iconNames[icon] ?: icon, { onEdit { it.copy(icon = icon) } }) {
                    Box(Modifier.size(40.dp).background(color.copy(alpha = 0.15f), CircleShape), Alignment.Center) {
                        Icon(painterResource(categoryIcon(icon)), null)
                    }
                }
            }
        }
        GroupLabel(stringResource(R.string.categories_color))
        val colorNames = spokenNames(R.array.categories_color_names)
        FlowRow {
            catalog.custom.colors.forEach { value ->
                val swatch = parseColor(value) ?: return@forEach
                val selected = value == editor.color
                Choice(selected, colorNames[value] ?: value, { onEdit { it.copy(color = value) } }) {
                    Box(Modifier.size(40.dp).background(swatch, CircleShape), Alignment.Center) {
                        if (selected) {
                            Icon(
                                painterResource(R.drawable.ic_check),
                                null,
                                tint = if (swatch.luminance() > 0.4f) Color.Black else Color.White,
                            )
                        }
                    }
                }
            }
        }
        if (editor.id != null) DestructiveButton(stringResource(R.string.categories_delete), onDelete)
    }
}

/** Round choice of 56 dp with a ring when selected, read by TalkBack with [name]. */
@Composable
private fun Choice(selected: Boolean, name: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val ring = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name }
            .border(2.dp, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun DeleteDialog(
    deletion: CategoryDeletion,
    catalog: CategoryCatalog,
    onTarget: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val entries = deletion.entries
    val name = deletion.category.name
    ConfirmDialog(
        title = stringResource(R.string.categories_delete_title, name),
        text = if (entries == null) {
            stringResource(R.string.categories_delete_text)
        } else {
            pluralStringResource(R.plurals.categories_delete_move, entries, entries)
        },
        confirmLabel = stringResource(if (entries == null) R.string.categories_delete_confirm else R.string.categories_move_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
    ) {
        if (entries != null) {
            val targets = catalog.moveTargets(deletion.category)
            DropdownField(
                label = stringResource(R.string.categories_move_to),
                options = targets,
                selected = targets.firstOrNull { it.key == deletion.moveTo },
                onSelect = { onTarget(it.key) },
                optionLabel = { it.name },
            )
        }
        deletion.error?.let { MessageBanner(MessageType.ERROR, it.resolve()) }
    }
}
