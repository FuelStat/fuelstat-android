package org.fuelstat.core

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FormatTest {
    @Test
    fun `numbers are German`() {
        assertEquals("84.312 km", formatKm(84312))
        assertEquals("12,5 km", formatKm(12.5, digits = 1))
        assertEquals("1.234,50 €", formatEuro(1234.5))
        assertEquals("0,00 €", formatEuro(-0.001))
        assertEquals("-12,30 €", formatEuro(-12.3))
        assertEquals("1,01 €", formatEuro(1.005))
        assertEquals("1,689 €/l", formatUnitPrice(1.689, "l"))
        assertEquals("40,39 l", formatAmount(40.39, "l"))
        assertEquals("17 kWh", formatAmount(17.0, "kwh"))
        assertEquals("6,4 l/100 km", formatConsumption(6.42, "l"))
        assertEquals("40 %", formatPercent(39.8))
        assertEquals("–", formatEuro(null))
        assertEquals("–", formatKm(null as Int?))
    }

    @Test
    fun `typed numbers`() {
        assertEquals(1234.56, parseDecimal("1.234,56"))
        assertEquals(42.5, parseDecimal("42,5"))
        assertEquals(42.5, parseDecimal("42.5"))
        assertEquals(15900.0, parseDecimal("15.900"))
        assertEquals(0.299, parseDecimal("0.299"))
        assertEquals(1.759, parseDecimal("1.759", dotIsDecimal = true))
        assertEquals(1234567.0, parseDecimal("1.234.567"))
        assertEquals(41.2, parseDecimal(" 41,2 l"))
        assertEquals(75.31, parseDecimal("75,31 €"))
        listOf("", null, "-", ",", "abc", "1,2,3", "1.2.3", "1,234.56", "12a").forEach { assertNull(parseDecimal(it), "$it") }
        assertEquals(84312, parseKm("84.312 km"))
        assertEquals(84312, parseKm("84312,7"))
        assertNull(parseKm("-5"))
    }

    @Test
    fun `input text can be read back`() {
        listOf(1234.5, 0.299, 15900.0, 1.759, 42.0).forEach { assertEquals(it, parseDecimal(formatInput(it))) }
        assertEquals("", formatInput(null))
    }

    @Test
    fun `dates are in Berlin time`() {
        assertEquals("11.11.2026", formatDate("2026-11-11"))
        assertEquals("01.01.2027", formatDate("2026-12-31T23:30:00.000Z"))
        assertEquals("01.07.2026, 10:15", formatDateTime("2026-07-01T08:15:00.000Z"))
        assertEquals("–", formatDate("kaputt"))
        assertEquals("–", formatDateTime(null))
        assertEquals(LocalDate.of(2026, 7, 1), parseApiDate("2026-06-30T22:00:00Z"))
        assertEquals("2026-01-05T07:30:00Z", toApiTimestamp(LocalDateTime.of(2026, 1, 5, 8, 30)))
        assertEquals("März 2026", formatMonth("2026-03"))
        assertEquals("–", formatMonth("2026-13"))
    }
}
