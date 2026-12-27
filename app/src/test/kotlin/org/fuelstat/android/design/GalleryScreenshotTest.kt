package org.fuelstat.android.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.fuelstat.android.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime

/** Renders all components in light, dark and with font scale 2.0 to build/outputs/roborazzi. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "de-w400dp-h2600dp-xhdpi")
class GalleryScreenshotTest(private val variant: String, private val dark: Boolean, private val fontScale: Float) {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun rows() = capture("rows") { RowsPage() }

    @Test
    fun forms() = capture("forms") { FormsPage() }

    @Test
    fun charts() = capture("charts") { ChartsPage() }

    @Test
    fun formScaffold() = capture("scaffold", scaffold = true) {
        FormScaffold("Tankfüllung", {}, "Speichern", {}, message = {
            MessageBanner(MessageType.ERROR, "Prüfe bitte den Kilometerstand.", onClose = {})
        }) { NumberField("Kilometerstand", "125430", {}, unit = "km") }
    }

    private fun capture(name: String, scaffold: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                FuelstatTheme(dark) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                        Column(
                            Modifier
                                .testTag("page")
                                .width(400.dp)
                                .background(MaterialTheme.colorScheme.background)
                                .padding(if (scaffold) 0.dp else Spacing.m),
                            verticalArrangement = Arrangement.spacedBy(Spacing.s),
                            content = content,
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("page").captureRoboImage("build/outputs/roborazzi/gallery-$name-$variant.png")
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun variants() = listOf(
            arrayOf<Any>("light", false, 1f),
            arrayOf<Any>("dark", true, 1f),
            arrayOf<Any>("font200", false, 2f),
        )
    }
}

private val vehicles = listOf(
    VehicleOption("1", "Golf Variant", "M-AB 1234 · 125.430 km", "Diesel"),
    VehicleOption("2", "ID.3", "M-CD 56E", "Elektro"),
)

@Composable
private fun ColumnScope.RowsPage() {
    val colors = FuelstatTheme.colors
    VehicleSwitcher(vehicles, "1", {})
    VehicleHero("Golf Variant", colors.energyDiesel, plate = "M-AB 1234", odometer = "125.430 km", energyLabel = "Diesel")
    VehicleHero("ID.3", colors.energyElectric, plate = "M-CD 56E", odometer = "12.300 km", energyLabel = "Elektro") {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFBBD7EE), Color(0xFF7F9A6A)))))
    }
    StatTileGrid(
        listOf(
            StatTileData("Verbrauch", "6,4", "l/100 km", trend = "0,2 weniger als im Vormonat"),
            StatTileData("Kosten im Monat", "1.184,20", "€"),
            StatTileData("Kosten je km", null),
        ),
    )
    SectionHeader("Letzte Einträge", actionLabel = "Alle anzeigen", onAction = {})
    CardContainer {
        EntryRow(R.drawable.ic_local_gas_station, colors.energyDiesel, "Tankfüllung", subtitle = "24.12.2026 · 125.430 km", amount = "78,40 €", amountSupporting = "46,2 l")
        RowDivider()
        EntryRow(R.drawable.ic_handyman, parseColor("#fd7e14")!!, "TÜV", subtitle = "nächster Termin", badge = { StatusBadge("bald", "in 12 Tagen") })
        StatusBadge("ok", "in 4 Monaten")
        StatusBadge("ueberfaellig", "seit 5 Tagen überfällig")
        StatusBadge("neu", "Datum fehlt")
    }
    SettingsGroup(title = "Konto") {
        NavigationRow("Sicherheit", {}, icon = R.drawable.ic_lock, supporting = "Passwort, Passkeys, 2FA")
        SwitchRow("Erinnerungen per Mail", true, {}, icon = R.drawable.ic_notifications)
        SwitchRow("Neuigkeiten", false, {})
        NavigationRow("Konto löschen", {}, icon = R.drawable.ic_delete, destructive = true)
    }
    MessageBanner(MessageType.SUCCESS, "Gespeichert.", onClose = {})
    MessageBanner(MessageType.WARNING, "Dieser Kilometerstand ist niedriger als der letzte Eintrag. Prüfe ihn bitte.", onClose = {})
    OfflineNote("24.12., 18:05 Uhr")
    SkeletonList(rows = 2, delayMillis = 0)
    VehicleSwitcherList(vehicles, "2", {}, {})
}

@Composable
private fun ColumnScope.FormsPage() {
    val colors = FuelstatTheme.colors
    FilterChipRow(listOf("Alle", "Tanken", "Laden", "Ausgaben", "Fahrten"), "Alle", {}, { it })
    ChoiceChips(listOf("Tanken", "Laden", "Ausgabe"), "Tanken", {}, { it }, icon = { R.drawable.ic_bolt }, iconTint = { colors.energyElectric })
    MultiChoiceChips(listOf("Sommer", "Winter"), setOf("Winter"), {}, { it })
    NumberField("Kilometerstand", "125430", {}, unit = "km")
    NumberField("Menge", "", {}, unit = "l", decimals = 2, error = "Gib eine Menge ein.")
    LabeledTextField("Notiz", "Autobahn", {}, hint = "Freiwillig", singleLine = false)
    PasswordField("Passwort", "geheim123", {})
    DateTimeField(LocalDateTime.of(2026, 12, 24, 18, 5), {})
    DateField("Gültig bis", null, {})
    DropdownField("Kategorie", listOf("Versicherung", "Steuer"), "Steuer", {}, { it })
    CodeField("Code aus der App", "1234", {})
    PrimaryButton("Speichern", {})
    PrimaryButton("Speichern", {}, busy = true)
    SecondaryButton("Beleg hinzufügen", {}, icon = R.drawable.ic_photo_camera)
    DestructiveButton("Eintrag löschen", {})
    ExpandableSection("Weitere Angaben", supporting = "Tankstelle, Notiz", initiallyExpanded = true) { SecondaryText("Inhalt") }
}

@Composable
private fun ColumnScope.ChartsPage() {
    val colors = FuelstatTheme.colors
    val months = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez")
    val euro: (Double) -> String = { "%,.0f €".format(java.util.Locale.GERMANY, it) }
    CardContainer {
        BarChart(
            months,
            listOf(
                ChartSeries("Tanken", colors.energyDiesel, listOf(120.0, 90.0, 140.0, 80.0, null, 160.0, 210.0, 130.0, 99.0, 120.0, 88.0, 140.0)),
                ChartSeries("Ausgaben", colors.purposeExpense, listOf(null, 400.0, 20.0, null, null, 60.0, null, 230.0, null, null, 45.0, null)),
            ),
            "Kosten je Monat, höchster Wert Februar mit 490 Euro.",
            euro,
        )
    }
    CardContainer {
        LineChart(
            months,
            listOf(
                ChartSeries("Verbrauch", colors.tripBusiness, listOf(6.4, 6.6, 6.1, 5.9, null, 5.8, 5.7, 6.0, 6.2, 6.3, 6.5, 6.8)),
                ChartSeries("Bordcomputer", colors.energyGas, listOf(6.1, 6.2, 5.9, 5.7, 5.6, 5.6, 5.5, 5.8, 6.0, 6.1, 6.2, 6.4)),
                ChartSeries("Herstellerangabe", colors.energyPetrol, List(12) { 5.4 }),
            ),
            "Verbrauch zwischen 5,7 und 6,8 Liter.",
            { "%.1f l".format(java.util.Locale.GERMANY, it) },
        )
    }
    CardContainer {
        ShareBar(
            listOf(
                ChartShare("Tanken", 1240.0, colors.energyDiesel, "1.240 € (62 %)"),
                ChartShare("Versicherung", 480.0, Color(0xFF6F42C1), "480 € (24 %)"),
                ChartShare("Werkstatt", 280.0, Color(0xFFFD7E14), "280 € (14 %)"),
            ),
            "Tanken hat mit 62 Prozent den größten Anteil.",
        )
    }
    Box(Modifier.width(368.dp).padding(top = Spacing.m)) { Column { SectionHeader("Leer") } }
}
