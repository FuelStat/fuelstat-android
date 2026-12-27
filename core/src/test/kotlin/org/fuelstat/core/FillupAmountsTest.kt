package org.fuelstat.core

import org.fuelstat.core.FillupAmounts.Field.AMOUNT
import org.fuelstat.core.FillupAmounts.Field.PRICE_PER_UNIT
import org.fuelstat.core.FillupAmounts.Field.TOTAL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FillupAmountsTest {
    @Test
    fun `two entered values give the third`() {
        val total = FillupAmounts().with(PRICE_PER_UNIT, 1.759).with(AMOUNT, 42.5)
        assertEquals(74.76, total.total)
        assertTrue(total.isCalculated(TOTAL))
        assertEquals(1.759, FillupAmounts().with(AMOUNT, 40.0).with(TOTAL, 70.36).pricePerUnit)
        assertEquals(27.78, FillupAmounts().with(TOTAL, 50.0).with(PRICE_PER_UNIT, 1.8).amount)
    }

    @Test
    fun `entered values are never overwritten`() {
        val all = FillupAmounts().with(PRICE_PER_UNIT, 1.70).with(AMOUNT, 40.0).with(TOTAL, 70.0)
        assertEquals(1.70, all.pricePerUnit)
        assertEquals(FillupAmounts.Mismatch(68.0, 70.0, 1.75), all.mismatch)

        val adjusted = all.adjustPrice()
        assertEquals(1.75, adjusted.pricePerUnit)
        assertNull(adjusted.mismatch)
        assertEquals(2.0, adjusted.with(TOTAL, 80.0).pricePerUnit, "the price is calculated again from now on")
    }

    @Test
    fun `rounding at the pump is no mismatch`() {
        assertNull(FillupAmounts().with(PRICE_PER_UNIT, 1.759).with(AMOUNT, 42.5).with(TOTAL, 74.75).mismatch)
    }

    @Test
    fun `an implausible price is not taken while typing`() {
        val typing = FillupAmounts().with(AMOUNT, 41.0).with(TOTAL, 7.0)
        assertNull(typing.pricePerUnit)
        assertEquals(1.756, typing.with(TOTAL, 72.0).pricePerUnit)
        assertEquals(0.0, FillupAmounts().with(AMOUNT, 41.0, "kwh").with(TOTAL, 0.0, "kwh").pricePerUnit)
    }

    @Test
    fun `clearing removes calculated values but does not refill the cleared field`() {
        val values = FillupAmounts().with(AMOUNT, 40.0).with(PRICE_PER_UNIT, 1.5)
        assertNull(values.with(AMOUNT, null).total)
        assertNull(values.with(TOTAL, 60.0).with(TOTAL, null).total)
        assertNull(FillupAmounts().with(AMOUNT, 0.0).with(TOTAL, 10.0).pricePerUnit)
    }

    @Test
    fun `editing starts with amount and total`() {
        val values = FillupAmounts.of(40.0, 70.36)
        assertEquals(1.759, values.pricePerUnit)
        assertEquals(setOf(AMOUNT, TOTAL), values.entered)
    }
}
