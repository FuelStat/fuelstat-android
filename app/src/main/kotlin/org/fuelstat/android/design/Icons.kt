package org.fuelstat.android.design

import androidx.annotation.DrawableRes
import org.fuelstat.android.R

/** Material symbol for a Font Awesome name from `GET /categories`; unknown names get the tag symbol. */
@DrawableRes
fun categoryIcon(fontAwesomeName: String?): Int = when (fontAwesomeName?.trim()?.substringAfterLast(' ')) {
    "fa-gas-pump" -> R.drawable.ic_local_gas_station
    "fa-shield-alt" -> R.drawable.ic_shield
    "fa-tools", "fa-screwdriver-wrench" -> R.drawable.ic_handyman
    "fa-square-parking" -> R.drawable.ic_local_parking
    "fa-ellipsis" -> R.drawable.ic_more_horiz
    "fa-money-bill-wave" -> R.drawable.ic_payments
    "fa-calendar-check" -> R.drawable.ic_event_available
    "fa-car-crash" -> R.drawable.ic_car_crash
    "fa-cogs" -> R.drawable.ic_settings
    "fa-wrench" -> R.drawable.ic_build
    "fa-car-side" -> R.drawable.ic_tire_repair
    "fa-receipt", "fa-file-invoice" -> R.drawable.ic_receipt_long
    "fa-paint-roller", "fa-brush", "fa-spray-can" -> R.drawable.ic_format_paint
    "fa-soap" -> R.drawable.ic_local_car_wash
    "fa-road" -> R.drawable.ic_add_road
    "fa-file-contract" -> R.drawable.ic_description
    "fa-route" -> R.drawable.ic_route
    "fa-gauge-high" -> R.drawable.ic_speed
    "fa-star", "fa-heart" -> R.drawable.ic_star
    "fa-car" -> R.drawable.ic_directions_car
    "fa-car-battery" -> R.drawable.ic_battery_charging_full
    "fa-oil-can" -> R.drawable.ic_oil_barrel
    "fa-key" -> R.drawable.ic_key
    "fa-lock" -> R.drawable.ic_lock
    "fa-credit-card" -> R.drawable.ic_credit_card
    "fa-bolt" -> R.drawable.ic_bolt
    "fa-plug" -> R.drawable.ic_ev_station
    "fa-lightbulb" -> R.drawable.ic_lightbulb
    "fa-music" -> R.drawable.ic_album
    "fa-mobile-screen" -> R.drawable.ic_smartphone
    "fa-camera" -> R.drawable.ic_photo_camera
    "fa-suitcase" -> R.drawable.ic_luggage
    "fa-snowflake" -> R.drawable.ic_ac_unit
    "fa-gift" -> R.drawable.ic_redeem
    else -> R.drawable.ic_sell
}
