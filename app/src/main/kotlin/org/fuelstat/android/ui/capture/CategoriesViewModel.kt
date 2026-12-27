package org.fuelstat.android.ui.capture

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.fuelstat.android.AppContainer
import org.fuelstat.android.R
import org.fuelstat.android.design.categoryIcon
import org.fuelstat.android.ui.ApiResult
import org.fuelstat.android.ui.LoadState
import org.fuelstat.android.ui.UiText
import org.fuelstat.android.ui.apiCode
import org.fuelstat.android.ui.apiResult
import org.fuelstat.core.api.ApiException
import org.fuelstat.core.api.Category
import org.fuelstat.core.api.CategoryCatalog
import org.fuelstat.core.api.CategoryGroup
import org.fuelstat.core.api.categories
import org.fuelstat.core.api.createCategory
import org.fuelstat.core.api.deleteCategory
import org.fuelstat.core.api.updateCategory

interface CategoriesGateway {
    suspend fun load(): CategoryCatalog
    suspend fun create(name: String, icon: String, color: String, group: String)
    suspend fun update(id: String, name: String, icon: String, color: String, group: String)
    suspend fun delete(id: String, moveTo: String?)
}

class AppCategoriesGateway(private val container: AppContainer) : CategoriesGateway {
    private val api get() = container.sessions.api()

    override suspend fun load() = api.categories()

    override suspend fun create(name: String, icon: String, color: String, group: String) {
        api.createCategory(name, icon, color, group)
        container.changes.notifyChanged()
    }

    override suspend fun update(id: String, name: String, icon: String, color: String, group: String) {
        api.updateCategory(id, name, icon, color, group)
        container.changes.notifyChanged()
    }

    override suspend fun delete(id: String, moveTo: String?) {
        api.deleteCategory(id, moveTo)
        container.changes.notifyChanged()
    }
}

/** Input of the form; [id] is null for a new category. */
@Serializable
data class CategoryEditor(
    val id: String? = null,
    val name: String = "",
    val icon: String = "",
    val color: String = "",
    val group: String = "",
)

data class CategoryDeletion(
    val category: Category,
    /** Number of entries that need another category; null until the API says so. */
    val entries: Int? = null,
    val moveTo: String? = null,
    val busy: Boolean = false,
    val error: UiText? = null,
)

data class CategoriesState(
    val load: LoadState<CategoryCatalog> = LoadState(),
    val editor: CategoryEditor? = null,
    val saving: Boolean = false,
    val nameError: UiText? = null,
    val message: UiText? = null,
    val deletion: CategoryDeletion? = null,
)

/** Groups an own category may belong to; the API refuses fuel, which only has fill-ups. */
internal fun CategoryCatalog.ownGroups(): List<CategoryGroup> = groups.filter { it.key != "kraftstoff" }

/** Icons that look different in this app: several names of the API share a symbol. */
internal fun CategoryCatalog.iconChoices(current: String?): List<String> =
    (listOfNotNull(current?.takeIf { it in custom.icons }) + custom.icons).distinctBy(::categoryIcon)
        .sortedBy(custom.icons::indexOf)

/** Expense categories where the entries of [deleted] can go. */
internal fun CategoryCatalog.moveTargets(deleted: Category): List<Category> =
    categories.filter { it.form == "expense" && it.selectable && it.available && it.key != deleted.key }

class CategoriesViewModel(
    private val gateway: CategoriesGateway,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val mutable = MutableStateFlow(
        CategoriesState(editor = saved.get<String>(KEY_EDITOR)?.let { runCatching { Json.decodeFromString<CategoryEditor>(it) }.getOrNull() }),
    )
    val state: StateFlow<CategoriesState> = mutable.asStateFlow()

    init {
        reload()
    }

    fun reload() {
        mutable.update { it.copy(load = it.load.copy(loading = true, error = null)) }
        viewModelScope.launch {
            val result = apiResult { gateway.load() }
            mutable.update {
                it.copy(
                    load = when (result) {
                        is ApiResult.Ok -> LoadState(result.value, loading = false)
                        is ApiResult.Failed -> it.load.copy(loading = false, error = result.text)
                    },
                )
            }
        }
    }

    private fun setEditor(editor: CategoryEditor?) {
        saved[KEY_EDITOR] = editor?.let { Json.encodeToString(CategoryEditor.serializer(), it) }
        mutable.update { it.copy(editor = editor) }
    }

    fun startNew() {
        val catalog = mutable.value.load.data ?: return
        mutable.update { it.copy(nameError = null, message = null) }
        setEditor(
            CategoryEditor(
                icon = catalog.custom.icons.firstOrNull().orEmpty(),
                color = catalog.custom.colors.firstOrNull().orEmpty(),
                group = catalog.ownGroups().let { groups -> groups.firstOrNull { it.key == "sonstiges" } ?: groups.firstOrNull() }
                    ?.key.orEmpty(),
            ),
        )
    }

    fun startEdit(category: Category) {
        mutable.update { it.copy(nameError = null, message = null) }
        setEditor(CategoryEditor(category.id, category.name, category.icon.orEmpty(), category.color.orEmpty(), category.group.orEmpty()))
    }

    fun edit(change: (CategoryEditor) -> CategoryEditor) {
        val before = mutable.value.editor ?: return
        val after = change(before)
        setEditor(after)
        if (after.name != before.name) mutable.update { it.copy(nameError = null) }
    }

    fun closeEditor() = setEditor(null)

    fun dismissMessage() = mutable.update { it.copy(message = null) }

    fun save() {
        val state = mutable.value
        val editor = state.editor ?: return
        if (state.saving) return
        val name = editor.name.trim()
        if (name.isEmpty()) {
            mutable.update { it.copy(nameError = UiText(R.string.categories_error_name)) }
            return
        }
        mutable.update { it.copy(saving = true, message = null, nameError = null) }
        viewModelScope.launch {
            val result = apiResult {
                if (editor.id == null) {
                    gateway.create(name, editor.icon, editor.color, editor.group)
                } else {
                    gateway.update(editor.id, name, editor.icon, editor.color, editor.group)
                }
            }
            when (result) {
                is ApiResult.Ok -> {
                    setEditor(null)
                    reload()
                }
                is ApiResult.Failed -> {
                    val nameError = nameError(result.cause)
                    mutable.update { it.copy(nameError = nameError, message = if (nameError == null) errorText(result) else null) }
                }
            }
            mutable.update { it.copy(saving = false) }
        }
    }

    private fun nameError(cause: Exception): UiText? {
        val body = (cause as? ApiException.Http)?.body
        return when (cause.apiCode) {
            "missing_name", "invalid_name" -> UiText(R.string.categories_error_name)
            "name_too_long" -> body?.max?.let { UiText(R.string.capture_error_too_long, listOf(it)) } ?: UiText(R.string.categories_error_name)
            "name_taken" -> UiText(R.string.categories_error_taken)
            else -> null
        }
    }

    private fun errorText(failure: ApiResult.Failed): UiText {
        val body = (failure.cause as? ApiException.Http)?.body
        if (failure.cause.apiCode != "category_limit_reached" || !body?.message.isNullOrBlank()) return failure.text
        return body?.limit?.let { UiText(R.string.categories_error_limit, listOf(it)) } ?: failure.text
    }

    fun askDelete(category: Category) = mutable.update { it.copy(deletion = CategoryDeletion(category)) }

    fun chooseTarget(key: String) = mutable.update { it.copy(deletion = it.deletion?.copy(moveTo = key, error = null)) }

    fun cancelDelete() = mutable.update { it.copy(deletion = null) }

    fun delete() {
        val deletion = mutable.value.deletion ?: return
        val id = deletion.category.id ?: return
        if (deletion.busy) return
        if (deletion.entries != null && deletion.moveTo == null) {
            mutable.update { it.copy(deletion = deletion.copy(error = UiText(R.string.capture_error_category))) }
            return
        }
        mutable.update { it.copy(deletion = deletion.copy(busy = true, error = null)) }
        viewModelScope.launch {
            when (val result = apiResult { gateway.delete(id, deletion.moveTo) }) {
                is ApiResult.Ok -> {
                    mutable.update { it.copy(deletion = null) }
                    setEditor(null)
                    reload()
                }
                is ApiResult.Failed -> mutable.update {
                    val next = if (result.cause.apiCode == "category_in_use") {
                        deletion.copy(entries = (result.cause as? ApiException.Http)?.body?.entries ?: 0)
                    } else {
                        deletion.copy(error = result.text)
                    }
                    it.copy(deletion = next)
                }
            }
        }
    }

    private companion object {
        const val KEY_EDITOR = "category_editor"
    }
}
