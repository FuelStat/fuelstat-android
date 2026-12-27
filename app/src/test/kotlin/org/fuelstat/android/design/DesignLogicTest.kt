package org.fuelstat.android.design

import androidx.compose.ui.graphics.Color
import org.fuelstat.android.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class DesignLogicTest {
    @Test
    fun `number input accepts comma, point and pasted thousands`() {
        assertEquals("12,", sanitizeNumberInput("12.", 2))
        assertEquals("12,34", sanitizeNumberInput("12,345", 2))
        assertEquals("1234,5", sanitizeNumberInput("1.234,5 km", 2))
        assertEquals("12500", sanitizeNumberInput("12.500", 0))
        assertEquals("12", sanitizeNumberInput("12,5", 0))
        assertEquals("1,2", sanitizeNumberInput("1,2,", 1))
        assertEquals(1.689, parseGermanNumber("1,689"))
        assertNull(parseGermanNumber(" "))
        assertNull(parseGermanNumber(","))
    }

    @Test
    fun `colours are parsed leniently`() {
        assertEquals(Color(0xFF0D6EFD), parseColor("#0d6efd"))
        assertEquals(Color(0xFFFFFFFF), parseColor("fff"))
        assertNull(parseColor("blue"))
        assertNull(parseColor(null))
    }

    @Test
    fun `unknown API values fall back`() {
        assertEquals(DueStatus.UNKNOWN, DueStatus.fromApi("neu"))
        assertEquals(R.drawable.ic_sell, categoryIcon("fa-unknown"))
        assertNotEquals(R.drawable.ic_sell, categoryIcon("fa-gas-pump"))
    }

    @Test
    fun `axis has round steps and covers all values`() {
        assertEquals(AxisScale(0.0, 400.0, 100.0), AxisScale.of(0.0, 380.0))
        assertEquals(listOf(0.0, 1.0), AxisScale.of(0.0, 0.0).run { listOf(min, max) })
        val narrow = AxisScale.of(6.1, 6.1)
        assert(narrow.min <= 6.1 && narrow.max >= 6.1)
    }
}
