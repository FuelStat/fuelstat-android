# Manuelle Tests: Anmeldung, Konto anlegen, Einstieg

1. **Anmelden:** falsches Passwort zeigt den Fehler, richtiges öffnet Start. Mit Zwei-Faktor erscheinen sechs Felder; die sechste Ziffer schickt den Code ab, Einfügen aus der Zwischenablage geht.
2. **Server:** „Anderen Server verwenden“, eigene Adresse eintragen. „Registrieren“ verschwindet, wenn der Server keine Registrierung erlaubt.
3. **Registrieren mit Mailserver:** ohne Zustimmung kommt ein Hinweis am Häkchen. Danach „Fast geschafft“ mit der Adresse; „Zur Anmeldung“ füllt sie aus. Anmelden vor dem Bestätigen zeigt „Gerade registriert? …“.
4. **Bestätigen:** Link aus der Mail öffnet die App (auf biazu.de direkt mit der signierten APK ab 0.2.1, sonst über den Knopf der Webseite). Falsches Passwort steht am Feld, das richtige legt das Konto an.
5. **Passwort vergessen:** gleiche Antwort für bekannte und unbekannte Adressen. Link öffnen, neues Passwort setzen, danach neu anmelden. Einen benutzten Link noch einmal öffnen.
6. **Fremdes Konto:** als A angemeldet einen Reset- oder Bestätigungslink von B öffnen. A bleibt angemeldet, der Text nennt beide Konten.
7. **Fremder Server:** `adb shell am start -a android.intent.action.VIEW -d "fuelstat://reset-password?token=x\&server=https%3A%2F%2Fexample.org"` zeigt nur den Hinweis und kein Passwortfeld.
8. **Nutzungsbedingungen:** `TERMS_VERSION` auf dem Testserver ändern, App neu starten. Zustimmen führt in die App, „Abmelden“ zur Anmeldung.
9. **App-Version:** mit `minimum` über der App-Version sperrt die App, mit `recommended` erscheint ein Hinweis, der sich schließen lässt.
10. **Einstieg:** neues Konto ohne Fahrzeug, Fahrzeug anlegen, ersten Eintrag erfassen. „Später“ geht in jedem Schritt; Drehen behält die Eingaben. Mit TalkBack und größter Schrift wiederholen.
11. **Passkey (Android 14 oder neuer):** Knopf nur, wenn der Server Passkeys anbietet. Abbrechen zeigt keinen Fehler.
