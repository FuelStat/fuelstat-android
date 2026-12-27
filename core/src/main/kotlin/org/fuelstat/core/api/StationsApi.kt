package org.fuelstat.core.api

import kotlinx.serialization.Serializable

/** Stations nearby with the source that must be shown (CC BY 4.0). */
@Serializable
public data class StationList<T>(
    val stations: List<T> = emptyList(),
    val source: String? = null,
    val license: String? = null,
    val sourceUrl: String? = null,
)

@Serializable
public data class FuelStation(
    val id: String,
    val name: String,
    val brand: String? = null,
    val street: String? = null,
    val houseNumber: String? = null,
    val postCode: String? = null,
    val place: String? = null,
    val lat: LenientDouble = null,
    val lng: LenientDouble = null,
    val distanceKm: LenientDouble = null,
    val isOpen: Boolean? = null,
    /** By `e5`, `e10`, `diesel`; null if the station does not sell it. */
    val prices: Map<String, LenientDouble> = emptyMap(),
)

@Serializable
public data class ChargingStation(
    val id: String,
    val name: String,
    val operator: String? = null,
    val street: String? = null,
    val postCode: String? = null,
    val place: String? = null,
    val lat: LenientDouble = null,
    val lng: LenientDouble = null,
    val distanceKm: LenientDouble = null,
    val points: LenientInt = null,
    val maxKw: LenientDouble = null,
    val connectors: List<String> = emptyList(),
    /** Free text of the operator. */
    val usageCost: String? = null,
    val isOperational: Boolean? = null,
)

/**
 * `GET /stations`, sorted by distance.
 *
 * @param radiusKm 1 to 25
 * @param type `e5`, `e10`, `diesel` or null for all, see [Fuel.tankerkoenig]
 */
public suspend fun FuelstatApi.fuelStations(
    lat: Double,
    lng: Double,
    radiusKm: Int = 5,
    type: String? = null,
): StationList<FuelStation> = get(
    "stations",
    StationList.serializer(FuelStation.serializer()),
    mapOf("lat" to coordinate(lat), "lng" to coordinate(lng), "radius" to radiusKm, "type" to type),
)

/** `GET /charging-stations`, sorted by distance, at most 30. */
public suspend fun FuelstatApi.chargingStations(
    lat: Double,
    lng: Double,
    radiusKm: Int = 15,
): StationList<ChargingStation> = get(
    "charging-stations",
    StationList.serializer(ChargingStation.serializer()),
    mapOf("lat" to coordinate(lat), "lng" to coordinate(lng), "radius" to radiusKm),
)

/** Plain decimals (the API rejects `1.0E-4`); four digits are about 10 m, more precision is nobody's business. */
private fun coordinate(value: Double): String =
    java.math.BigDecimal(value).setScale(4, java.math.RoundingMode.HALF_UP).toPlainString()
