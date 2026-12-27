package org.fuelstat.core

import kotlin.math.abs
import kotlin.math.max

/**
 * Amount × price per unit = total. When exactly two values were entered, the third is calculated.
 *
 * Same rules as `js/mengen-rechner.js` of the web app: entered values are never overwritten. If all three were entered
 * and do not match, [mismatch] says so and [adjustPrice] fixes it. Immutable, so it fits into a UI state.
 */
public data class FillupAmounts(
    val amount: Double? = null,
    val pricePerUnit: Double? = null,
    val total: Double? = null,
    /** Values the user entered or took over, e.g. the price of the chosen station. */
    val entered: Set<Field> = emptySet(),
) {
    public enum class Field(internal val digits: Int) { AMOUNT(2), PRICE_PER_UNIT(3), TOTAL(2) }

    /** The product of amount and price does not match the entered total; saved is [actualPrice]. */
    public data class Mismatch(val calculatedTotal: Double, val total: Double, val actualPrice: Double)

    public fun value(field: Field): Double? = when (field) {
        Field.AMOUNT -> amount
        Field.PRICE_PER_UNIT -> pricePerUnit
        Field.TOTAL -> total
    }

    public fun isCalculated(field: Field): Boolean = value(field) != null && field !in entered

    /** Input in a field; null = the field was emptied. [unit] (`l`, `kwh`, `kg`) limits what counts as a plausible price. */
    public fun with(field: Field, value: Double?, unit: String = "l"): FillupAmounts {
        val now = if (value == null) entered - field else entered + field
        // An emptied field is not refilled at once: the next digit would otherwise be appended to the old value
        return put(field, value).copy(entered = now).calculate(unit, justCleared = field.takeIf { value == null })
    }

    /** After a change of the unit (plug-in hybrid): checks again which price is plausible. */
    public fun withUnit(unit: String): FillupAmounts = calculate(unit, justCleared = null)

    public val mismatch: Mismatch?
        get() {
            if (entered.size < 3 || amount == null || pricePerUnit == null || total == null || amount <= 0) return null
            val product = amount * pricePerUnit
            if (abs(product - total) <= max(0.02, total * 0.005)) return null
            return Mismatch(roundTo(product, 2), total, roundTo(total / amount, Field.PRICE_PER_UNIT.digits))
        }

    /** Replaces the entered price by total ÷ amount. */
    public fun adjustPrice(): FillupAmounts {
        val price = mismatch?.actualPrice ?: return this
        return copy(pricePerUnit = price, entered = entered - Field.PRICE_PER_UNIT)
    }

    private fun calculate(unit: String, justCleared: Field?): FillupAmounts {
        if (entered.size == 3) return this
        if (entered.size < 2) {
            return Field.entries.filter { it !in entered }.fold(this) { state, field -> state.put(field, null) }
        }
        val target = Field.entries.first { it !in entered }
        if (target == justCleared) return this
        val result = when (target) {
            Field.TOTAL -> if (amount != null && pricePerUnit != null) amount * pricePerUnit else null
            Field.PRICE_PER_UNIT ->
                if (total != null && amount != null && amount > 0) (total / amount).takeIf { isPlausiblePrice(it, unit) } else null
            Field.AMOUNT -> if (total != null && pricePerUnit != null && pricePerUnit > 0) total / pricePerUnit else null
        }
        return put(target, result?.let { roundTo(it, target.digits) })
    }

    private fun put(field: Field, value: Double?): FillupAmounts = when (field) {
        Field.AMOUNT -> copy(amount = value)
        Field.PRICE_PER_UNIT -> copy(pricePerUnit = value)
        Field.TOTAL -> copy(total = value)
    }

    public companion object {
        /** State for editing an entry: amount and total were entered, the price follows from them. */
        public fun of(amount: Double?, total: Double?, unit: String = "l"): FillupAmounts =
            FillupAmounts().with(Field.AMOUNT, amount, unit).with(Field.TOTAL, total, unit)

        /** Prevents 0.175 €/l while "72.10" is still being typed. Electricity may be free. */
        internal fun isPlausiblePrice(price: Double, unit: String): Boolean = when (unit) {
            "kwh" -> price in 0.0..2.0
            "l", "kg" -> price in 0.3..5.0
            else -> price in 0.0..10.0
        }
    }
}
