package org.fuelstat.core

import org.fuelstat.core.api.Category
import org.fuelstat.core.api.Fuel
import org.fuelstat.core.api.ImportEntry
import org.fuelstat.core.api.ImportFillup
import org.fuelstat.core.api.VehiclePart
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.util.Locale

// Port of the web app's includes/csv_import.php and the iOS app's CSVImport.swift, so a file behaves the same everywhere.
// Duplicates, plausibility and the final validation stay with the API (importEntries with dryRun).

/** A CSV file as header and rows of text. */
public data class CsvTable(val header: List<String>, val rows: List<List<String>>, val delimiter: Char = ';') {
    public companion object {
        /** Decodes UTF-8 (with or without BOM) or else Windows-1252 and detects `;`, `,` or tab from the first line. */
        public fun read(bytes: ByteArray): CsvTable {
            val text = decode(bytes).removePrefix("\uFEFF")
            val firstLine = text.takeWhile { it != '\n' && it != '\r' }
            // The first of the most frequent wins, so a tie goes to the semicolon
            val delimiter = listOf(';', ',', '\t').maxBy { candidate -> firstLine.count { it == candidate } }
            val records = parse(text, delimiter)
            return CsvTable(records.firstOrNull().orEmpty().map { it.trim() }, records.drop(1), delimiter)
        }

        private fun decode(bytes: ByteArray): String = try {
            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }

        private fun parse(text: String, delimiter: Char): List<List<String>> {
            val records = mutableListOf<List<String>>()
            var row = mutableListOf<String>()
            val field = StringBuilder()
            var quoted = false

            fun endField() {
                row += field.toString()
                field.clear()
            }

            fun endRow() {
                endField()
                if (row.any { it.isNotBlank() }) records += row
                row = mutableListOf()
            }

            var i = 0
            while (i < text.length) {
                val c = text[i]
                when {
                    quoted && c == '"' && text.getOrNull(i + 1) == '"' -> {
                        field.append('"')
                        i++
                    }
                    quoted && c == '"' -> quoted = false
                    quoted -> field.append(c)
                    c == '"' && field.isEmpty() -> quoted = true
                    c == delimiter -> endField()
                    c == '\n' || c == '\r' -> {
                        if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                        endRow()
                    }
                    else -> field.append(c)
                }
                i++
            }
            if (field.isNotEmpty() || row.isNotEmpty()) endRow()
            return records
        }
    }
}

/** What a CSV column can be assigned to. The names are header texts that are recognised, see [CsvImport.normalize]. */
public enum class ImportField(internal vararg val names: String) {
    DATE("datum", "date", "tankdatum", "ladedatum", "tag"),
    KIND("art", "typ", "type", "kategorie", "category", "eintragstyp"),
    ODOMETER("tachostand", "kilometerstand", "kmstand", "odometer", "tacho", "km", "odometerkm"),
    AMOUNT(
        "menge", "liter", "litre", "liters", "amount", "quantity", "tankmenge", "kwh", "getankt", "geladen", "energie",
        "lademenge",
    ),
    COST(
        "kosten", "gesamtpreis", "betrag", "preisgesamt", "gesamtkosten", "total", "cost", "costs", "summe", "preis",
    ),
    UNIT("einheit", "unit", "mengeneinheit", "energieart"),
    FUEL("sorte", "kraftstoffsorte", "kraftstoff", "fuel", "fueltype", "spritsorte"),
    PRICE_PER_UNIT(
        "preisproeinheit", "preisproliter", "literpreis", "preisl", "priceperliter", "priceperunit", "einzelpreis",
        "preisprokwh", "kwhpreis", "strompreis", "preiskwh",
    ),
    FULL(
        "vollgetankt", "vollgeladen", "voll", "full", "volltank", "isfull", "vollgetanktbzwgeladen", "vollgetanktgeladen",
    ),
    GAP_BEFORE("lueckedavor", "luecke", "skipprevious", "vorherigeignorieren", "vorherigetankfuellungignorieren"),
    CHARGE_TYPE("ladeart", "chargetype", "ladetyp", "ladeort"),
    SOC_BEFORE("ladestandvorher", "socvorher", "socbefore", "akkuvorher", "batterievorher"),
    SOC_AFTER("ladestandnachher", "socnachher", "socafter", "akkunachher", "batterienachher"),
    CHARGE_MINUTES("ladedauer", "chargeminutes", "dauer", "ladezeit"),
    PLACE(
        "ort", "tankstelle", "ladestation", "ladesaeule", "station", "ortanbieter", "anbieter", "vendor", "location",
        "standort",
    ),
    NOTE("beschreibung", "notiz", "bemerkung", "note", "notes", "description", "kommentar", "comment"),
    PARTS("bauteile", "bauteil", "parts"),
}

/** Why a row cannot be imported. */
public enum class ImportProblem { DATE_INVALID, AMOUNT_MISSING, COST_INVALID }

/** One file row for the preview. */
public data class ImportPreviewRow(
    /** Line in the file, the header is line 1. */
    val line: Int,
    /** `YYYY-MM-DD` */
    val date: String?,
    val isFillup: Boolean,
    /** Name of the category; for an unknown one `Sonstiges`, its own name is then in [originalCategory]. */
    val category: String?,
    val originalCategory: String?,
    val odometerKm: Int?,
    val amount: Double?,
    val unit: String?,
    val cost: Double?,
    val place: String?,
    val problem: ImportProblem?,
)

/** Rows of one import request; [fillupLines] and [entryLines] lead from an index in the API's answer to the file line. */
public data class ImportBatch(
    val fillups: List<ImportFillup> = emptyList(),
    val entries: List<ImportEntry> = emptyList(),
    val fillupLines: List<Int> = emptyList(),
    val entryLines: List<Int> = emptyList(),
) {
    /** File line of an index in the API's answer; [type] is `fillup` or `entry`. */
    public fun line(type: String, index: Int): Int? = (if (type == "fillup") fillupLines else entryLines).getOrNull(index)
}

/** All importable rows of a file, plus the preview of every row. */
public data class ImportPlan(
    val rows: ImportBatch,
    val preview: List<ImportPreviewRow>,
    /** Unknown or locked categories that go to `Sonstiges`, with the number of rows. */
    val otherCategories: Map<String, Int>,
) {
    val isEmpty: Boolean get() = rows.fillups.isEmpty() && rows.entries.isEmpty()
    val problemCount: Int get() = preview.count { it.problem != null }

    /** Requests for the API, which takes 1000 rows and saves each request as one transaction; the web app sends 500. */
    public fun batches(excludedLines: Set<Int> = emptySet()): List<ImportBatch> {
        val fillups = rows.fillups.zip(rows.fillupLines).filter { it.second !in excludedLines }
        val entries = rows.entries.zip(rows.entryLines).filter { it.second !in excludedLines }
        return fillups.chunked(CsvImport.CHUNK_SIZE) { c -> ImportBatch(c.map { it.first }, fillupLines = c.map { it.second }) } +
            entries.chunked(CsvImport.CHUNK_SIZE) { c ->
                ImportBatch(entries = c.map { it.first }, entryLines = c.map { it.second })
            }
    }
}

public object CsvImport {
    /** Same limits as the web app. */
    public const val MAX_FILE_BYTES: Int = 5 * 1024 * 1024
    public const val MAX_ROWS: Int = 10_000
    internal const val CHUNK_SIZE: Int = 500
    private const val OTHER: String = "Sonstiges"

    /** Guesses the column of each field from the header names. */
    public fun detectMapping(header: List<String>): Map<ImportField, Int> {
        val mapping = mutableMapOf<ImportField, Int>()
        header.forEachIndexed { index, name ->
            val normalized = normalize(name)
            ImportField.entries.firstOrNull { it !in mapping && normalized in it.names }?.let { mapping[it] = index }
        }
        return mapping
    }

    /** Lower case, without brackets, umlauts spelled out, only letters and digits. */
    internal fun normalize(text: String?): String =
        Normalizer.normalize(text.orEmpty(), Normalizer.Form.NFC).lowercase(Locale.ROOT)
            .replace(Regex("\\(.*?\\)"), "")
            .replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss")
            .filter { it in 'a'..'z' || it in '0'..'9' }

    /** From `1.234,56`, `1,234.56`, `41,2 l` or `75.31 €`: the last separator is the decimal one. */
    internal fun number(text: String?): Double? {
        val kept = text.orEmpty().filter { it in '0'..'9' || it == ',' || it == '.' || it == '-' }
        val comma = kept.lastIndexOf(',')
        val dot = kept.lastIndexOf('.')
        return when {
            comma < 0 -> kept
            dot > comma -> kept.replace(",", "")
            else -> kept.replace(".", "").replace(',', '.')
        }.toDoubleOrNull()
    }

    /** Whole number: thousands separators and units are ignored, one or two decimals are cut off. */
    internal fun integer(text: String?): Int? =
        text.orEmpty().trim().replace(Regex("[.,][0-9]{1,2}$"), "").filter { it in '0'..'9' }.toIntOrNull()

    /** `YYYY-MM-DD` from 31.12.2025, 31.12.25, 31/12/2025 or 2025-12-31, with or without a time. */
    internal fun date(text: String?): String? {
        val value = text.orEmpty().trim()
        val iso = Regex("^([0-9]{4})-([0-9]{1,2})-([0-9]{1,2})").find(value)?.destructured
        val german = Regex("^([0-9]{1,2})[./]([0-9]{1,2})[./]([0-9]{2,4})").find(value)?.destructured
        val (y, m, d) = when {
            iso != null -> iso.toList()
            german != null -> german.toList().reversed()
            else -> return null
        }.map { it.toInt() }
        val year = if (y >= 100) y else if (y > 69) 1900 + y else 2000 + y
        return try {
            LocalDate.of(year, m, d).toString()
        } catch (_: DateTimeException) {
            null
        }
    }

    internal fun yesNo(text: String?, default: Boolean): Boolean {
        val value = text.orEmpty().trim().lowercase(Locale.ROOT)
        return if (value.isEmpty()) default else value !in NO_WORDS
    }

    internal fun unit(text: String?): String? = when (normalize(text)) {
        "l", "liter", "litre", "liters", "ltr" -> "l"
        "kwh", "kilowattstunden" -> "kwh"
        "kg", "kilogramm" -> "kg"
        else -> null
    }

    internal fun chargeType(text: String?): String? {
        val value = normalize(text)
        fun has(vararg words: String) = words.any { it in value }
        return when {
            value.isEmpty() -> null
            value == "home" -> "home"
            value == "acpublic" -> "ac_public"
            has("dc", "schnell", "hpc", "fast") -> "dc"
            has("hause", "wallbox", "privat", "daheim") -> "home"
            has("ac", "oeffentlich", "public", "saeule") -> "ac_public"
            else -> null
        }
    }

    /** Key from a key, a name or a short form like `E10`. Whether the vehicle uses the fuel is the API's call. */
    internal fun fuel(text: String?, catalog: List<Fuel>): String? {
        val value = normalize(text)
        if (value.isEmpty()) return null
        return FUEL_WORDS[value] ?: catalog.firstOrNull { value == normalize(it.key) || value == normalize(it.name) }?.key
    }

    /** Parts by name or key, separated by `|` or comma; unknown ones are left out. */
    internal fun parts(text: String?, catalog: List<VehiclePart>): List<String> =
        text.orEmpty().split('|', ',').mapNotNull { name ->
            catalog.firstOrNull { it.key == name.trim() || it.name.equals(name.trim(), ignoreCase = true) }?.key
        }.distinct()

    internal data class Kind(val isFillup: Boolean, val category: String?, val unit: String?)

    /** Without a kind, a row with an amount is a fill-up. For plug-in hybrids the kind also gives the unit. */
    internal fun kind(text: String?, amount: Double?, defaultCategory: String): Kind {
        val value = normalize(text)
        return when {
            value in CHARGE_WORDS -> Kind(true, null, "kwh")
            value in FILLUP_WORDS -> Kind(true, null, "l")
            value.isEmpty() && amount != null && amount > 0 -> Kind(true, null, null)
            value.isEmpty() -> Kind(false, defaultCategory, null)
            else -> Kind(false, CATEGORY_WORDS[value] ?: text.orEmpty().trim(), null)
        }
    }

    /**
     * Converts all rows with the given column assignment.
     *
     * @param defaultCategory key for expenses without a category
     * @param parts part catalog of the vehicle for the column `Bauteile`
     */
    public fun plan(
        table: CsvTable,
        mapping: Map<ImportField, Int>,
        categories: List<Category>,
        fuels: List<Fuel> = emptyList(),
        parts: List<VehiclePart> = emptyList(),
        defaultCategory: String = OTHER,
    ): ImportPlan {
        val known = categories.filter { it.form != "fillup" && !it.legacy }
        val fillups = mutableListOf<Pair<ImportFillup, Int>>()
        val entries = mutableListOf<Pair<ImportEntry, Int>>()
        val others = linkedMapOf<String, Int>()

        val preview = table.rows.mapIndexed { index, row ->
            val line = index + 2
            fun cell(field: ImportField): String? = mapping[field]?.let(row::getOrNull)?.trim()?.takeIf { it.isNotEmpty() }

            val date = date(cell(ImportField.DATE))
            val amount = number(cell(ImportField.AMOUNT))
            val price = number(cell(ImportField.PRICE_PER_UNIT))
            val cost = number(cell(ImportField.COST))
                ?: if (amount != null && price != null) roundTo(amount * price, 2) else null
            val odometer = integer(cell(ImportField.ODOMETER))
            val kind = kind(cell(ImportField.KIND), amount, defaultCategory)
            // The unit column wins over the kind; the API only takes it for plug-in hybrids
            val unit = if (kind.isFillup) unit(cell(ImportField.UNIT)) ?: kind.unit else null
            val place = cell(ImportField.PLACE)
            val note = cell(ImportField.NOTE)
            val category = kind.category?.let { name ->
                (known.firstOrNull { it.key == name } ?: known.firstOrNull { it.name.equals(name, ignoreCase = true) })
                    ?.takeIf { it.available || it.form == "trip" || it.form == "odometer" }
            }
            val unknownCategory = kind.category?.takeIf { category == null && it != OTHER }
            val problem = when {
                date == null -> ImportProblem.DATE_INVALID
                kind.isFillup && (amount == null || amount < 0) -> ImportProblem.AMOUNT_MISSING
                cost == null || cost < 0 -> ImportProblem.COST_INVALID
                else -> null
            }

            if (problem == null && cost != null) {
                // Noon like the web app: duplicates are found by day, another time could move a row to the next day
                val at = "${date}T12:00:00.000Z"
                if (kind.isFillup && amount != null) {
                    val charges = unit == null || unit == "kwh"
                    fillups += ImportFillup(
                        filledAt = at,
                        odometerKm = odometer,
                        amount = amount,
                        totalCostEur = cost,
                        station = place,
                        isFull = yesNo(cell(ImportField.FULL), default = true),
                        skipPrevious = yesNo(cell(ImportField.GAP_BEFORE), default = false),
                        unit = unit,
                        fuel = fuel(cell(ImportField.FUEL), fuels),
                        chargeType = if (charges) chargeType(cell(ImportField.CHARGE_TYPE)) else null,
                        socBeforePct = if (charges) integer(cell(ImportField.SOC_BEFORE)) else null,
                        socAfterPct = if (charges) integer(cell(ImportField.SOC_AFTER)) else null,
                        chargeMinutes = if (charges) integer(cell(ImportField.CHARGE_MINUTES)) else null,
                    ) to line
                } else {
                    if (unknownCategory != null) others[unknownCategory] = (others[unknownCategory] ?: 0) + 1
                    entries += ImportEntry(
                        occurredAt = at,
                        category = category?.key ?: OTHER,
                        amountEur = cost,
                        odometerKm = odometer,
                        vendor = place,
                        // The unknown name must not get lost
                        description = listOfNotNull(unknownCategory, note).joinToString(" – ").takeIf { it.isNotEmpty() },
                        parts = parts(cell(ImportField.PARTS), parts)
                            .takeIf { it.isNotEmpty() && category?.allowsParts == true },
                    ) to line
                }
            }
            ImportPreviewRow(
                line = line,
                date = date,
                isFillup = kind.isFillup,
                category = if (kind.isFillup) null else category?.name ?: OTHER,
                originalCategory = unknownCategory,
                odometerKm = odometer,
                amount = if (kind.isFillup) amount else null,
                unit = unit,
                cost = cost,
                place = place,
                problem = problem,
            )
        }
        val batch = ImportBatch(
            fillups.map { it.first }, entries.map { it.first }, fillups.map { it.second }, entries.map { it.second },
        )
        return ImportPlan(batch, preview, others)
    }

    private val NO_WORDS = setOf("nein", "no", "n", "0", "false", "falsch", "teil", "teilweise", "partial")
    private val FILLUP_WORDS = setOf(
        "tankfuellung", "tanken", "tankstopp", "fuel", "refuel", "refueling", "fillup", "kraftstoff", "getankt",
    )
    private val CHARGE_WORDS = setOf("laden", "ladevorgang", "ladung", "aufladen", "geladen", "charge", "charging")
    private val FUEL_WORDS = mapOf(
        "e5" to "super_e5", "e10" to "super_e10", "superplus" to "super_plus", "super98" to "super_plus",
        "autogas" to "lpg", "erdgas" to "cng", "strom" to "electricity", "h2" to "hydrogen",
    )
    private val CATEGORY_WORDS = mapOf(
        "versicherung" to "Versicherung", "werkstatt" to "Werkstatt", "inspektion" to "Inspektion",
        "steuer" to "Steuer", "kfzsteuer" to "Steuer", "reparatur" to "Reparatur", "reifen" to "Reifen",
        "tuev" to "TUV", "tuv" to "TUV", "hu" to "TUV", "wartung" to "Wartung", "kundendienst" to "Wartung",
        "dekor" to "Dekor", "zubehoer" to "Dekor", "fahrt" to "Fahrt", "kilometerstand" to "Kilometerstand",
        "parken" to "Parken", "parkgebuehr" to "Parken", "maut" to "Maut", "vignette" to "Maut",
        "pflege" to "Pflege", "waesche" to "Pflege", "autowaesche" to "Pflege", "waschen" to "Pflege",
        "leasing" to "Leasing", "finanzierung" to "Leasing", "kredit" to "Leasing",
        "sonstiges" to OTHER, "sonstige" to OTHER, "other" to OTHER,
    )
}
