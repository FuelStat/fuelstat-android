# Fuelstat Android

Native Android application for **Biazu**, the service built from the
open-source project Fuelstat.

Fuelstat is an open-source vehicle companion for any powertrain: fuel-ups and
charging sessions, consumption, expenses and total cost, maintenance and due
dates, a trip logbook and sharing vehicles with other accounts.

## Status

**Early development – test version 0.2.1.** APKs for testers are on the
[releases page](https://github.com/FuelStat/fuelstat-android/releases). The plan is tracked in
[FuelStat/fuelstat#147](https://github.com/FuelStat/fuelstat/issues/147); the feature
list is [#7](https://github.com/FuelStat/fuelstat-android/issues/7), see "Roadmap" below.

### Current state

- Account: sign-in with two-factor code and passkeys, registration, password
  reset, devices, app lock, plan, feedback, delete account, admin area
- Vehicles: all master data, photos, archive, sharing and invitations
- Capture: fill-ups, charging, expenses, odometer, trips, own categories,
  stations nearby; new entries are queued while offline
- Start, entries with search and filters, statistics, costs, budget
- Service parts and due dates, trip logbook, CSV import and export, PDF report
- Reminders on the device, mail settings, home screen widget, shortcuts, tile
- Light and dark theme, German UI

Not yet: push, camera recognition, vehicle comparison, offline editing,
Android Auto, Play Store. Links from mails open
the app on biazu.de since 0.2.1; signing in with a passkey there is not tested yet. Manual test steps are in [`docs/testing/`](docs/testing).

## Tech stack

- Kotlin, Jetpack Compose, Material 3 (dynamic colour off, brand colours)
- minSdk 30 (Android 11), compileSdk 37.2, targetSdk 37
- Gradle Kotlin DSL with a version catalog (`gradle/libs.versions.toml`),
  Android Gradle Plugin 9 (built-in Kotlin)
- Networking: OkHttp + kotlinx.serialization in the plain Kotlin module
  `core` (unit-tested with MockWebServer)
- Storage: DataStore; the session tokens encrypted with an Android Keystore key;
  Room for the offline cache and the queue of entries to be sent
- Architecture: single activity, Navigation Compose with type-safe routes,
  ViewModels, coroutines/Flow; manual dependency injection (`AppContainer`)
- Background work: WorkManager; widgets: Glance; photos: Coil
- Tests: JUnit, MockWebServer, Robolectric and Roborazzi screenshots
- Planned: Android Auto, managed configurations (AppConfig, see
  [FuelStat/fuelstat-ios#47](https://github.com/FuelStat/fuelstat-ios/issues/47))

## Backend

The app uses the Fuelstat REST API – the same API as the web app and the iOS
app. Default server `https://biazu.de/api/v1`; self-hosted servers can be
entered on the sign-in screen.

- Backend and web app: [FuelStat/fuelstat](https://github.com/FuelStat/fuelstat)
- API documentation: [`docs/api.md`](https://github.com/FuelStat/fuelstat/blob/main/docs/api.md)
  and [`docs/openapi.1.0.0.yaml`](https://github.com/FuelStat/fuelstat/blob/main/docs/openapi.1.0.0.yaml)
- iOS app (feature reference and design):
  [FuelStat/fuelstat-ios](https://github.com/FuelStat/fuelstat-ios)

## Roadmap

Planning uses the [milestones](https://github.com/FuelStat/fuelstat-android/milestones)
of this repository, one per app version. The app version is independent of the
web app/API version and of the iOS app; what the app needs from the API is
planned in [FuelStat/fuelstat](https://github.com/FuelStat/fuelstat/milestones),
before the app version that needs it. The full feature list is
[#7](https://github.com/FuelStat/fuelstat-android/issues/7). The milestones
have no dates yet.

| Version | Focus |
|---|---|
| [0.1.0 - MVP](https://github.com/FuelStat/fuelstat-android/milestone/1) | Everyday core: device session, vehicles, fill-ups, entries, start screen with due dates |
| [0.2.0 - Foundation](https://github.com/FuelStat/fuelstat-android/milestone/2) | Sign-in and account complete (registration, 2FA, devices, delete account), imprint and privacy, test checklist |
| [0.3.0 - Capture](https://github.com/FuelStat/fuelstat-android/milestone/3) | Record everything online: charging, expenses, odometer, logbook, editing, search, archive, App Links |
| [0.4.0 - Insights & Reminders](https://github.com/FuelStat/fuelstat-android/milestone/4) | Statistics, costs, total cost of ownership, service history, local reminders, plan, onboarding, sharing |
| [0.5.0 - Native](https://github.com/FuelStat/fuelstat-android/milestone/5) | More than the web: offline, app lock, shortcuts, Gemini/Assistant, large screens, Google Play decisions |
| [0.6.0 - Glance](https://github.com/FuelStat/fuelstat-android/milestone/6) | Widgets, camera recognition, export and report, Android Auto |
| [1.0.0 - Google Play Store](https://github.com/FuelStat/fuelstat-android/milestone/7) | Parity with the web app: CSV import, push, passkeys, comparison, budget, admin; quality review and Play release |
| [Later](https://github.com/FuelStat/fuelstat-android/milestone/8) | Live trips, Wear OS, Play Billing, AppConfig, Android Automotive OS, UI tests, documents, fleet |

Guideline: first a complete, reliable app for everyday use, then what only a
native app can do. Features that need Google Play Services or the Play
developer account wait for the decision in
[#38](https://github.com/FuelStat/fuelstat-android/issues/38).

## Development

Requirements:

- Android Studio (current stable) with the Android SDK (API 37.2)
- JDK 21 (screenshot tests with Robolectric on API 36 need it)
- A Fuelstat account (hosted or self-hosted)

Open the project folder in Android Studio and run the `app` configuration, or
from the command line (debug builds install as `de.biazu.app.debug`,
next to a release build):

```sh
./gradlew assembleDebug
./gradlew test
./gradlew lint
```

### Release signing

`./gradlew assembleRelease` signs the APK if there is a `keystore.properties`
in the project folder; otherwise the APK stays unsigned and cannot be
installed. The file and the key stay on the maintainer's machine, Git ignores
the file:

```properties
storeFile=/absolute/path/outside/the/repository/biazu-release.jks
storePassword=…
keyAlias=biazu
```

Create the key once (`keytool` is part of the JDK) and keep a backup of the
key and its password. Without them, installed apps cannot be updated any more:

```sh
keytool -genkeypair -keystore biazu-release.jks -alias biazu -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Biazu"
```

The result is `app/build/outputs/apk/release/app-release.apk`.

Rules for contributors and AI agents are in [`CLAUDE.md`](CLAUDE.md); the
shared design is in
[FuelStat/fuelstat `docs/design.md`](https://github.com/FuelStat/fuelstat/blob/main/docs/design.md),
the Android specifics in [`docs/design.md`](docs/design.md).

## Security

Please report vulnerabilities privately, see [`SECURITY.md`](SECURITY.md).

## License

[GNU Affero General Public License v3.0](LICENSE), like the rest of Fuelstat.
