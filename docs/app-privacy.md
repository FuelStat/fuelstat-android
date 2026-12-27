# App privacy

What the Android app sends, as the basis for the "Data safety" answers on Google Play (#16, #49). Check it against
the app before every release: anything the app starts sending must be added here.

The app has **no tracking, no analytics, no ads, no crash reporter and no third-party SDK that sends data**. It does not
use Google Play Services. All requests go to the one Biazu server the user signs in to (`https://biazu.de` or a
self-hosted installation), over HTTPS only. Prices and stations of Tankerkönig and Open Charge Map come through that
server; the app never contacts these services itself.

The privacy policy is the one of the server in use (Profil → Rechtliches → Datenschutz, opened in a Custom Tab).

## Data sent to the server

Everything is linked to the account, used only for the functions of the app, and not used for tracking.

| Play category | Type | What the app sends | Where |
|---|---|---|---|
| Personal info | Email address | Account address; addresses of people invited to a vehicle | Sign-in, registration, `PATCH /auth/users/:id`, `POST /vehicles/:id/invitations` |
| Personal info | Name | Optional user name | `PATCH /auth/users/:id` |
| Personal info | User IDs | Account id in paths, access and refresh token | Signed-in requests |
| Photos and videos | Photos | Profile and vehicle photos the user picks. They are scaled down (1600 px profile, 2000 px vehicle) and written as a new JPEG without EXIF data (no location, no camera data) | `POST /media/upload`, `POST /vehicles/:id/media/upload` |
| Location | Precise location | Current position, only for the search of stations nearby and only after the permission was given. **Check before release:** at the time of writing the manifest asks for no location permission yet | `GET /stations`, `GET /charging-stations` |
| App activity | Other user-generated content | Vehicles, fill-ups, charging, expenses, odometer readings, trips (places as typed text), categories, budgets, notes | The matching endpoints |
| App activity | Other user-generated content | Feedback text | `POST /feedback` |
| App info and performance | Other | App version with every request (`X-Biazu-Client`, `User-Agent` with the Android version); with feedback also the device model | All requests, `page` of `POST /feedback` |
| Device or other IDs | – | None. The list of signed-in devices contains manufacturer, model and app version, which do not identify a device | `device` of the sign-in |

Passwords and two-factor codes are sent for sign-in and for confirming sensitive actions and are never stored or
logged. When an account is deleted, the app checks the password with a sign-in request and ends that session at once.

## Data that stays on the device

- Access and refresh token, encrypted with a key from the Android Keystore.
- A copy of loaded data and entries waiting for transmission, removed when signing out.
- Cached photos, removed when signing out in the app.
- Figures shown in home screen widgets; amounts are hidden while the app lock is on.
- Settings: appearance, app lock, last release notes seen, server address.
- The app lock uses the system prompt. The app learns only whether it succeeded; it never sees fingerprints, faces or
  the PIN.
- The secret for two-factor is shown once during setup. It leaves the app only when the user copies it or opens an
  authenticator app; the clipboard entry is marked as sensitive.

Backup to a Google account is off (`android:allowBackup="false"`).

## Shared by the user

CSV and PDF files go only to the app or place the user chooses. Legal pages and licences open in the browser.

## Deleting data

Profil → Konto → Konto löschen (`DELETE /auth/users/:id`) deletes the account with vehicles, entries and photos on the
server and all local data. Entries recorded for vehicles of other people stay with the owner of the vehicle.
