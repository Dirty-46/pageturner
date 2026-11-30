# PageTurner

PageTurner verwandelt ein Android-Handy (gebaut und gedacht für das **Samsung Galaxy Z Flip 7**)
in eine **Bluetooth-Fernbedienung zum Umblättern** für den E-Reader **PocketBook Verse Pro (PB634)**.

Das Handy meldet sich beim Reader als ganz normale Bluetooth-Tastatur. Ein Druck auf
„Weiter“ schickt z. B. „Pfeil rechts“, und der Reader blättert um.

**Funktionen**

- Zwei große Buttons: **Zurück** (1/3 der Breite) und **Weiter** (2/3), blind bedienbar
- **Lautstärketasten**: Lauter = Weiter, Leiser = Zurück (abschaltbar), auch bei ausgeschaltetem Bildschirm
- Kurzes Vibrieren bei jedem Tastendruck, zweimal kurz, wenn nichts verbunden ist
- Benachrichtigung mit den Knöpfen Zurück / Weiter / Beenden
- Merkt sich den zuletzt verbundenen Reader und verbindet beim App-Start automatisch neu
- Frei wählbar, welche Taste gesendet wird, plus ein **Testmodus** zum Ausprobieren
- Optionen „Bildschirm anlassen“ und „Auf Sperrbildschirm anzeigen“
- Passt sich jeder Bildschirmgröße an, auch dem Außendisplay (Flex Window)

---

## 1. Repository auf GitHub anlegen und pushen

Einmalig, am Mac im Terminal:

1. Auf <https://github.com/new> ein neues Repository anlegen, z. B. `pageturner`
   (Public oder Private, **ohne** README/.gitignore, das Repo bleibt leer).
2. Im Projektordner:

   ```bash
   cd ~/Documents/development/pageturner
   git init -b main
   git add .
   git commit -m "PageTurner: erste Version"
   git remote add origin https://github.com/Dirty-46/pageturner.git
   git push -u origin main
   ```

   (Mit GitHub CLI geht es noch kürzer: `gh repo create pageturner --private --source . --push`.)

Ab jetzt startet jeder Push auf `main` automatisch einen Build. Den Fortschritt siehst du im
Tab **Actions** des Repositorys. Ein Build dauert etwa 3–5 Minuten.

### Optional, aber empfohlen: signierte Release-APK

Ohne weitere Einstellungen baut GitHub eine **Debug-APK**. Die funktioniert genauso, hat aber
einen Haken: Jeder Build wird mit einem anderen, zufälligen Schlüssel signiert. Android lässt
ein Update dann nicht zu, und du musst die alte Version vorher **deinstallieren** (die
Einstellungen gehen dabei verloren).

Mit einem eigenen Schlüssel sind Updates ganz normal möglich. Einmalig am Mac:

```bash
cd ~
keytool -genkeypair -v -keystore pageturner.jks -alias pageturner \
        -keyalg RSA -keysize 2048 -validity 10000
# Passwort ausdenken und merken, die Fragen zu Name/Firma darfst du leer lassen.
base64 -i pageturner.jks | pbcopy   # kopiert den Schlüssel als Text in die Zwischenablage
```

Dann auf GitHub: **Repository → Settings → Secrets and variables → Actions → New repository secret**,
und diese vier Secrets anlegen:

| Name               | Wert                                   |
|--------------------|----------------------------------------|
| `KEYSTORE_BASE64`  | Inhalt der Zwischenablage (Cmd+V)      |
| `KEYSTORE_PASSWORD`| dein Passwort                          |
| `KEY_ALIAS`        | `pageturner`                           |
| `KEY_PASSWORD`     | dasselbe Passwort wie oben             |

Die Datei `pageturner.jks` gut aufheben (z. B. im Passwortmanager), aber **nie** ins Repo legen.
Danach einmal im Tab **Actions → Build APK → Run workflow** neu bauen lassen.

> Wechselst du von der Debug- zur Release-APK, musst du die Debug-Version einmal deinstallieren.

---

## 2. Fertige APK herunterladen

Am einfachsten direkt **auf dem Handy** im Browser:

```
https://github.com/Dirty-46/pageturner/releases/latest/download/PageTurner.apk
```

Dieser Link zeigt immer auf den neuesten Build (bei privatem Repo vorher im Browser bei
GitHub anmelden). Alternativ auf GitHub: **Releases → PageTurner Build N → PageTurner.apk**.

Unter **Actions → (Lauf) → Artifacts** liegt die APK zusätzlich als ZIP-Datei.

---

## 3. Installation auf dem Samsung

1. **Auto Blocker vorübergehend ausschalten:**
   Einstellungen → Sicherheit und Datenschutz → **Auto Blocker** → aus.
   (Solange er an ist, blockiert Samsung jede App, die nicht aus dem Store kommt.)
2. Die heruntergeladene `PageTurner.apk` antippen (Benachrichtigung des Browsers oder
   App **Eigene Dateien → Downloads**).
3. **„Unbekannte Apps installieren“ erlauben:** Android fragt, ob der Browser (bzw.
   „Eigene Dateien“) Apps installieren darf → **Einstellungen** → Schalter an → zurück.
4. **Installieren** tippen.
5. **Play-Protect-Warnung** („Unsichere App blockiert“ / „Unbekannter Entwickler“):
   → **Weitere Details** → **Trotzdem installieren**. Fragt Play Protect, ob es die App
   zur Prüfung senden soll, kannst du ablehnen.
6. Danach Auto Blocker wieder **einschalten**.
7. PageTurner öffnen und die Berechtigungen erlauben:
   **Geräte in der Nähe** (Pflicht) und **Benachrichtigungen** (empfohlen).

> Wichtig: Hast du noch die **andere Bluetooth-Tastatur-App** installiert, beende sie
> (Einstellungen → Apps → … → **Stopp erzwingen**). Es kann immer nur eine App als
> Bluetooth-Tastatur angemeldet sein.

---

## 4. Kopplung mit dem PocketBook

PageTurner meldet sich standardmäßig als **Bluetooth-LE-Tastatur** (wie eine gekaufte
Umblätter-Fernbedienung). Als klassische Bluetooth-Tastatur erschien es beim Test nicht unter
*Tastenkonfiguration → Bluetooth-Steuerung* („Keine Bluetooth-Tasten“) – deshalb BLE.

**Vorher (nur einmal, falls schon einmal gekoppelt):** alte Kopplung auf **beiden** Seiten löschen.
- Handy: Einstellungen → Verbindungen → Bluetooth → ⚙ neben dem PocketBook → **Entkoppeln**
- Reader: Einstellungen → Bluetooth → das Handy antippen → **Entfernen/Vergessen**
- Andere Bluetooth-Tastatur-Apps beenden oder deinstallieren.

**Koppeln** – die Kopplung startest du **am Reader**:

1. PageTurner öffnen. Solange kein Reader verbunden ist, ist das Handy automatisch sichtbar
   (im Testmodus-Protokoll steht „Sichtbar als BLE-Tastatur“).
2. Am PocketBook: **Einstellungen → Bluetooth** → Bluetooth an → **nach Geräten suchen**.
3. In der Liste dein Handy auswählen (Name wie unter Handy-Einstellungen → Telefoninfo,
   z. B. „Galaxy Z Flip7“).
4. Auf dem Handy erscheint eine **Kopplungsanfrage** (evtl. als Benachrichtigung) → **Koppeln**.
5. Oben in PageTurner steht jetzt grün **der Name des Readers**.
6. Am Reader: **Einstellungen → Tastenkonfiguration → EPUB, FB2 und andere → Bluetooth-Steuerung**
   → **Taste hinzufügen** → wenn der Reader auf einen Tastendruck wartet, in PageTurner im
   **Testmodus** „Pfeil rechts →“ antippen und „Nächste Seite“ zuweisen. Ebenso „Pfeil links ←“
   für „Vorherige Seite“. Für PDFs dasselbe unter **PDF und DjVu**.

**Später:** PageTurner merkt sich den Reader. Ist er nicht verbunden, macht sich das Handy
automatisch sichtbar, und der Reader verbindet sich normalerweise von selbst neu
(sonst am Reader in der Bluetooth-Liste das Handy antippen).

Falls nötig, gibt es unter ⚙ den Schalter **„Bluetooth LE“**. Ausgeschaltet meldet sich das
Handy als klassische Bluetooth-Tastatur (dann über **Verbinden → Handy sichtbar machen**
koppeln). Nach jedem Umschalten neu koppeln.

**Die Verbindung bleibt bestehen**, wenn der Bildschirm ausgeht oder du das Handy zuklappst.
Ein Hintergrund-Dienst hält sie, erkennbar an der Benachrichtigung „PageTurner“.
Über **Beenden** in der Benachrichtigung wird er gestoppt.

---

## 5. Tastenbelegung anpassen

Welche Taste der Verse Pro zum Blättern nimmt, kann von der Firmware abhängen. So findest du
es heraus:

1. Am Reader ein Buch öffnen.
2. In PageTurner: **⚙ Einstellungen → Testmodus**.
3. Die Tasten nacheinander antippen und beobachten, bei welcher der Reader vor- bzw. zurückblättert.
4. In den **Einstellungen** unter „Taste für Weiter“ und „Taste für Zurück“ die passenden wählen.

Gute Kandidaten sind **Pfeil rechts/links**, **Page Down/Up** und **Lauter/Leiser (Media-Taste)**.
Viele E-Reader behandeln eine Bluetooth-Tastatur wie Lautstärke- oder Seitentasten.

**Am PocketBook selbst** kann man unter *Einstellungen → Persönliche Einstellungen →
Tastenbelegung* (je nach Firmware auch *Einstellungen → Tasten*) festlegen, was die
Tasten des Readers tun. Bei externen Tastaturen greift das nicht immer. Reagiert der
Reader auf keine Taste, lohnt sich dort ein Blick. Dann im Testmodus erneut probieren.

---

## 6. Fehlerbehebung

| Problem | Lösung |
|---|---|
| **„Nicht als Tastatur registriert …“** | Eine andere App belegt die Bluetooth-Tastatur-Funktion. Diese App beenden (Stopp erzwingen), dann in der PageTurner-Benachrichtigung **Beenden** tippen und PageTurner neu öffnen. |
| Reader findet das Handy nicht | In PageTurner **Verbinden → Erneut sichtbar machen** tippen und am Reader neu suchen. Im Testmodus-Protokoll muss „Sichtbar als BLE-Tastatur“ stehen. |
| Reader zeigt „Keine Bluetooth-Tasten“ | Der Reader hat das Handy über klassisches Bluetooth gekoppelt. Unter ⚙ „Bluetooth LE“ einschalten, Kopplung auf beiden Seiten löschen und neu koppeln (Abschnitt 4). |
| Reader verbindet sich nicht / bricht ab | Reader **von anderen Bluetooth-Geräten trennen** (z. B. Kopfhörer). Viele Reader können nur ein Gerät gleichzeitig. |
| Hat früher funktioniert, jetzt nicht mehr | **Entkoppeln und neu koppeln:** Am Handy (Einstellungen → Verbindungen → Bluetooth → ⚙ beim Reader → Entkoppeln) **und** am Reader das jeweils andere Gerät entfernen. Dann ab Schritt 4 neu koppeln. |
| Immer noch nicht | **Beide Geräte neu starten** und Bluetooth aus/an schalten. |
| Verbunden, aber nichts passiert | Im **Testmodus** andere Tasten ausprobieren (siehe Abschnitt 5). Ein Buch muss geöffnet sein. |
| Handy vibriert zweimal | Die Taste wurde nicht gesendet, weil kein Reader verbunden ist. |
| Lautstärke lässt sich nicht mehr ändern | Solange PageTurner läuft und „Lautstärketasten“ aktiv ist, gehören die Tasten der App. In den Einstellungen abschalten oder den Dienst beenden. |
| Lautstärketasten gehen bei Bildschirm aus nicht | Siehe unten. Als Ausweichlösung „Bildschirm anlassen“ aktivieren. |
| Update lässt sich nicht installieren („App nicht installiert“) | Du nutzt Debug-APKs mit wechselnder Signatur. Alte Version deinstallieren oder Signing einrichten (Abschnitt 1). |

### Lautstärketasten bei ausgeschaltetem Bildschirm – wie das funktioniert

Normale Apps bekommen bei ausgeschaltetem Bildschirm **keine** Tastendrücke. PageTurner nutzt
deshalb denselben Mechanismus wie z. B. Chromecast-Apps: Der Dienst meldet eine
**MediaSession mit „externer Wiedergabe“** an. Android schickt die Lautstärketasten dann an
diese Session (um angeblich die Lautstärke des externen Geräts zu ändern), und PageTurner
macht daraus Weiter/Zurück.

Das funktioniert auf aktuellen Android-Versionen in der Regel, ist aber **kein offiziell
garantiertes Verhalten**. Samsung oder ein künftiges Update könnten es einschränken.
Nebenwirkungen: Samsung zeigt eventuell eine Medien-Karte „PageTurner“ in der
Benachrichtigungsleiste bzw. auf dem Außendisplay, und während PageTurner läuft, kannst du
die Medienlautstärke nicht mit den Tasten ändern (Schalter in den Einstellungen).

Sollte es auf deinem Handy nicht klappen: Die einzige andere Möglichkeit wäre ein
„Bedienungshilfen-Dienst“ (Accessibility Service), der alle Tasten mitlesen darf. Das ist hier
bewusst nicht eingebaut, weil Android und Play Protect solchen Apps zu Recht misstrauen.
Ausweichlösung: **„Bildschirm anlassen“** oder das Außendisplay verwenden (siehe unten).

---

## 7. PageTurner auf dem Außendisplay (Flex Window) nutzen

Das Layout passt sich automatisch an. Auf dem kleinen Display werden Abstände und Schrift
kleiner, die zwei Buttons füllen den Platz. Samsung erlaubt auf dem Außendisplay aber
nicht von Haus aus beliebige Apps. Dafür gibt es zwei Wege:

### Weg A: Samsung Labs (falls PageTurner dort auftaucht)

Einstellungen → **Erweiterte Funktionen → Labs → „Apps auf dem Frontdisplay zulassen“**.
Dort stehen nur von Samsung ausgewählte Apps. Eigene Apps wie PageTurner fehlen dort meistens.
Dann Weg B.

### Weg B: Good Lock → MultiStar (funktioniert mit jeder App)

1. **Good Lock** aus dem **Galaxy Store** installieren und öffnen.
2. Im Bereich **„Life up“** das Modul **MultiStar** installieren.
3. MultiStar öffnen → **„I ♡ Galaxy Foldable“** → **„Launcher Widget“** aktivieren
   (bei manchen Versionen heißt es „Frontdisplay-Launcher“).
4. Jetzt gibt es auf dem Außendisplay ein neues **Widget mit App-Liste**:
   Außendisplay → nach links/rechts wischen bis „+ Widget hinzufügen“ → **MultiStar / Launcher**.
5. Im Launcher-Widget auf dem Außendisplay **PageTurner** antippen. Die App läuft jetzt im
   zugeklappten Zustand.

Tipps:
- In den PageTurner-Einstellungen „**Auf Sperrbildschirm anzeigen**“ anlassen, dann musst
  du das Handy für das Außendisplay nicht entsperren.
- „**Bildschirm anlassen**“ verhindert, dass das Außendisplay beim Lesen ausgeht.
- Menünamen können je nach One-UI- und Good-Lock-Version leicht abweichen.

---

## Für Neugierige: Wie ist die App aufgebaut?

```
app/src/main/java/app/pageturner/
├── PageTurnerApp.kt      App-Start, lädt die Einstellungen
├── AppSettings.kt        Einstellungen (gespeichert in SharedPreferences)
├── KeyAction.kt          Liste aller sendbaren Tasten mit ihren HID-Codes
├── HidDescriptor.kt      Beschreibung "ich bin eine Tastatur" für den Reader
├── HidKeyboard.kt        Bluetooth-HID: registrieren, verbinden, Tasten senden
├── PageTurnerService.kt  Hintergrund-Dienst, Benachrichtigung, Lautstärketasten
├── Remote.kt             Weiter/Zurück + Vibration (eine Stelle für alles)
├── Haptics.kt            Vibration
├── MainActivity.kt       Berechtigungen, Navigation, Lautstärketasten bei offener App
└── ui/                   Oberflächen (Jetpack Compose)
```

Technik: Kotlin, Jetpack Compose, `BluetoothHidDevice` (HID Device Profile), minSdk 28,
targetSdk 35. Lokal bauen (benötigt Android SDK): `./gradlew assembleDebug`.
