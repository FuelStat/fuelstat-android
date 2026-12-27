package org.fuelstat.android.ui.capture

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.fuelstat.android.R
import org.fuelstat.core.api.ApiErrorBody
import org.fuelstat.core.api.Category
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class CategoriesViewModelTest {
    private val calls = mutableListOf<String>()
    private var failure: Exception? = null
    private val own = Category("custom:1", "Garage", custom = true, selectable = true, available = true, id = "1")

    private val gateway = object : CategoriesGateway {
        override suspend fun load() = categoryCatalog.copy(categories = categoryCatalog.categories + own)
        override suspend fun create(name: String, icon: String, color: String, group: String) = call("create $name")
        override suspend fun update(id: String, name: String, icon: String, color: String, group: String) = call("update $id $name")
        override suspend fun delete(id: String, moveTo: String?) = call("delete $id $moveTo")
        private fun call(text: String) {
            failure?.let { failure = null; throw it }
            calls += text
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `name is required and a taken name shows at the field`() {
        val model = CategoriesViewModel(gateway, SavedStateHandle())
        model.startNew()
        model.save()
        assertEquals(R.string.categories_error_name, model.state.value.nameError?.id)
        model.edit { it.copy(name = " Garage ") }
        assertNull(model.state.value.nameError)
        failure = httpError(409, "name_taken")
        model.save()
        assertEquals(R.string.categories_error_taken, model.state.value.nameError?.id)
        model.save()
        assertEquals(listOf("create Garage"), calls)
        assertNull(model.state.value.editor)
    }

    @Test
    fun `used category needs a target before it is deleted`() {
        val model = CategoriesViewModel(gateway, SavedStateHandle())
        model.startEdit(own)
        model.askDelete(own)
        failure = httpError(409, "category_in_use", ApiErrorBody("category_in_use", entries = 3))
        model.delete()
        assertEquals(3, model.state.value.deletion?.entries)
        model.delete()
        assertNotNull(model.state.value.deletion?.error)
        model.chooseTarget("Steuer")
        model.delete()
        assertEquals(listOf("delete 1 Steuer"), calls)
        assertNull(model.state.value.deletion)
        assertNull(model.state.value.editor)
    }
}
