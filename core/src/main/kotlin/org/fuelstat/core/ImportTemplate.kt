package org.fuelstat.core

import org.fuelstat.core.api.FuelType

/**
 * Example file for the CSV import that matches the drive type: the columns of the export plus the charge fields for
 * vehicles that charge. [CsvImport] reads every line of it. Lines end with CRLF and the file starts with a BOM, so
 * that Excel opens it directly.
 */
public fun importTemplate(fuelType: FuelType): String {
    val charges = fuelType == FuelType.ELECTRIC || fuelType == FuelType.PHEV
    val hybrid = fuelType == FuelType.PHEV
    val unit = when (fuelType) {
        FuelType.ELECTRIC -> "kWh"
        FuelType.CNG, FuelType.HYDROGEN -> "kg"
        else -> "l"
    }
    val full = if (fuelType == FuelType.ELECTRIC) "Vollgeladen" else if (hybrid) "Voll" else "Vollgetankt"

    // Date, category, odometer, amount, unit, costs, full, place, note, parts, charge type, before, after, minutes
    val rows = buildList {
        if (charges) {
            add(listOf("05.01.2026", "Laden", "38302", "14,80", "kWh", "4,14", "ja", "Wallbox", "", "", "Zu Hause", "25", "90", "420"))
            add(listOf("20.01.2026", "Laden", "38700", "18,00", "kWh", "10,62", "nein", "Schnellladestation", "", "", "DC", "15", "80", "32"))
        }
        if (fuelType != FuelType.ELECTRIC) {
            add(listOf("06.01.2026", "Tanken", "38337", "41,20", unit, "72,10", "ja", "Tankstelle Musterstadt", "", ""))
            add(listOf("21.01.2026", "Tanken", "38790", "15,00", unit, "27,90", "nein", "Tankstelle Beispielheim", "", ""))
        }
        add(listOf("02.01.2026", "Versicherung", "", "", "", "420,00", "", "Muster Versicherung", "Jahresbeitrag", ""))
        add(listOf("15.03.2026", "Wartung", "39100", "", "", "189,00", "", "Werkstatt Muster", "Bremsen vorn", "Bremsbeläge vorn|Bremsscheiben"))
    }
    val header = listOf(
        "Datum", "Kategorie", "Tachostand (km)", if (hybrid) "Menge" else "Menge ($unit)", "Einheit", "Kosten (EUR)", full,
        "Ort/Anbieter", "Beschreibung", "Bauteile", "Ladeart", "Ladestand vorher (%)", "Ladestand nachher (%)",
        "Ladedauer (min)",
    )
    // Only plug-in hybrids mix units, only vehicles that charge have charge fields
    val columns = header.indices.filter { (hybrid || header[it] != "Einheit") && (charges || it < 10) }
    return "\uFEFF" + (listOf(header) + rows).joinToString("") { row ->
        columns.joinToString(";") { row.getOrElse(it) { "" } } + "\r\n"
    }
}
