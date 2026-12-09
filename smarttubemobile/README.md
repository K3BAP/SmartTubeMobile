# SmartTube Mobile

Smartphone-Oberfläche für SmartTube, angelehnt an die offizielle YouTube-App für Android
(Bottom-Navigation, Themen-Chips, Feed-Karten, Bottom-Sheets).

Das Modul `:smarttubemobile` enthält **nur UI**. Die gesamte App-Logik (Presenter, Einstellungen,
Player-Engine, YouTube-API) kommt unverändert aus den Upstream-Modulen `:common`,
`MediaServiceCore` und `SharedModules`. Dadurch lassen sich Backend-Updates von
[yuliskov/SmartTube](https://github.com/yuliskov/SmartTube) fast konfliktfrei übernehmen.

## Bauen

Voraussetzungen: JDK 17 (AGP 7.4 / Gradle 7.5 laufen nicht mit neueren JDKs), Android SDK,
Submodule ausgecheckt.

```bash
git submodule update --init --recursive
```

```bash
JAVA_HOME=/pfad/zu/jdk-17 ./gradlew :smarttubemobile:assembleDebug
```

Das APK liegt danach unter `smarttubemobile/build/outputs/apk/debug/`.
Die Debug-Variante hat die App-ID `app.smarttube.mobile.debug` und kann parallel zur
TV-App und zu einer Release-Version installiert werden.

### Release

```bash
JAVA_HOME=/pfad/zu/jdk-17 ./gradlew :smarttubemobile:assembleRelease
```

Ergebnis unter `smarttubemobile/build/outputs/apk/release/`: ein APK pro Architektur
(`…_release_arm64-v8a.apk` für aktuelle Handys, außerdem `armeabi-v7a`, `x86`, `x86_64`, je etwa 27 MB)
und ein universelles `…_release.apk` (etwa 65 MB, enthält alle Architekturen). Die Aufteilung gilt nur für
Release-Builds, Debug bleibt ein universelles APK.

#### Signieren

Signiert wird mit einer `keystore.properties` im Wurzelverzeichnis (dasselbe Format wie bei der TV-App).
Ohne die Datei entstehen unsignierte APKs, die sich nicht installieren lassen. Die Datei steht nicht in
`.gitignore` (Upstream-Datei): `keystore.properties` und den Keystore nie committen, den Keystore am besten
außerhalb des Repositorys ablegen.

```properties
storeFile=/Users/<name>/keys/smarttubemobile.jks
storePassword=<Passwort des Keystores>
keyAlias=smarttubemobile
keyPassword=<Passwort des Schlüssels>
```

Keystore anlegen (einmalig, `keytool` gehört zum JDK):

```bash
keytool -genkeypair -v -keystore ~/keys/smarttubemobile.jks -alias smarttubemobile -keyalg RSA -keysize 4096 -validity 36500
```

Alle Updates müssen mit demselben Schlüssel signiert sein. Geht der Keystore verloren, lässt sich die App
nur noch durch Deinstallieren (Daten weg) und Neuinstallieren aktualisieren: Keystore und Passwörter sichern.

Die CI braucht vier Repository-Secrets (Settings → Secrets and variables → Actions, dieselben Namen wie im
Upstream-CI):

| Secret | Inhalt |
|---|---|
| `SIGNING_KEY` | der Keystore als Base64: `base64 -i ~/keys/smarttubemobile.jks \| pbcopy` (macOS) |
| `KEY_STORE_PASSWORD` | `storePassword` |
| `ALIAS` | `keyAlias` |
| `KEY_PASSWORD` | `keyPassword` |

#### CI

- `.github/workflows/mobile.yml`: baut bei Push auf `master` und bei Pull Requests Debug und Release
  (Artefakte zum Herunterladen, ohne `SIGNING_KEY` heißt das Release-Artefakt `…_unsigned`).
- `.github/workflows/mobile-release.yml`: veröffentlicht ein GitHub-Release, siehe unten.
- Die Upstream-Workflows bleiben unverändert. Im Fork ist „Build Debug APK“ (`CI.yml`, baut die TV-App)
  unter Actions abgeschaltet; `cleanup.yml` läuft in Forks ohnehin nicht.

#### Neue Version veröffentlichen

1. `mobileVersionName` oben in `smarttubemobile/build.gradle` erhöhen (z. B. `0.2.0`). Der `versionCode`
   ergibt sich daraus (`0.2.0` → `2000`), er steigt also automatisch.
2. Committen.
3. Tag setzen und zusammen mit dem Commit pushen; jede Zeile der Tag-Nachricht wird ein Eintrag der
   Änderungsliste:

   ```bash
   git tag -a mobile-v0.2.0 -m "Schnellerer Start" -m "Neu: …"
   git push --atomic origin master mobile-v0.2.0
   ```

   Zusammen gepusht erkennt der CI-Build (`mobile.yml`) den Release-Commit am Tag und überspringt ihn,
   die APKs baut dann nur der Release-Workflow.

   Ohne Nachricht (`git tag mobile-v0.2.0`) nimmt der Workflow die Commits des Moduls seit dem letzten Release.

Der Workflow bricht ab, wenn Tag und `mobileVersionName` nicht passen oder `SIGNING_KEY` fehlt. Sonst baut er
die signierten APKs und legt das Release `mobile-v0.2.0` mit den APKs und dem Update-Manifest
`smarttubemobile.json` an.

#### Updates in der App

`PhoneUpdater` liest beim Start (höchstens alle 12 Stunden) das Manifest des neuesten Releases,
`https://github.com/<repo>/releases/latest/download/smarttubemobile.json`. Ist die Version neuer, zeigt die App
Version und Änderungen; erst „Update installieren“ lädt das APK für die Architektur des Geräts (über den
`AppUpdateChecker` von Upstream) und öffnet die Installation des Systems. In „Über“: Update-Suche von Hand,
automatische Suche an/aus, Link zu den Releases.

- Das Repository steht in `smarttubemobile/build.gradle` (`updateRepo`); die CI setzt das eigene Repository
  ein (`-PupdateRepo`), ein weiterer Fork bekommt also seine eigenen Updates.
- Testen mit eigenem Manifest: `-PupdateManifestUrl=http://10.0.2.2:8765/smarttubemobile.json` (Emulator → Mac).
- Debug-Builds (`app.smarttube.mobile.debug`) haben keinen Update-Kanal, die Releases sind eine andere App.
- Die Update-Prüfung der TV-App bleibt aus (`PhoneDefaults`): Sie würde TV-Updates laden, und zwar jedes Mal
  im Hintergrund.

## Architektur

SmartTube folgt MVP: Presenter (`common/.../app/presenters`) sprechen mit View-Interfaces
(`common/.../app/views`). `ViewManager` ordnet jedem View-Interface eine Activity zu.
Die Phone-App registriert in `MobileApplication` eigene Activities für dieselben Interfaces:

| View-Interface  | Phone-Activity                 | Status      |
|-----------------|--------------------------------|-------------|
| `SplashView`    | `ui/splash/SplashActivity`     | fertig      |
| `BrowseView`    | `ui/browse/BrowseActivity`     | fertig      |
| `AppDialogView` | `ui/dialog/AppDialogActivity`  | fertig      |
| `PlaybackView`  | `ui/playback/PlaybackActivity` | fertig      |
| `SearchView`    | `ui/search/SearchActivity`     | fertig      |
| `ChannelView`   | `ui/channel/ChannelActivity`   | fertig      |
| `ChannelUploadsView` | `ui/channel/ChannelUploadsActivity` | fertig |
| `SignInView`    | `ui/signin/SignInActivity`     | fertig      |
| `WebBrowserView` | `ui/web/WebBrowserActivity`   | fertig (öffnet Links im Custom Tab) |
| `AddDeviceView` | –                              | entfällt (Fernbedienungs-Einstellungen sind ausgeblendet) |

Kommentare und Live-Chat haben keine eigenen View-Interfaces: Kommentare kommen als
`OptionCategory.TYPE_COMMENTS` über den `AppDialogPresenter`, der Chat über
`PlaybackView.setChatReceiver`. `DetailsView` wird vom Kern nicht mehr gestartet.

Wichtige Klassen:

- `ui/base/MobileActivity`: Basis aller Activities. Erbt von `MotherActivity` (wird von
  `:common` vorausgesetzt), schaltet aber den TV-DPI-Hack und den erzwungenen Vollbildmodus ab.
- `ui/browse/BrowseTabs`: verteilt die TV-Sidebar-Sektionen auf die vier Tabs
  (Startseite, Shorts, Abos, Du). Die Sektionen eines Tabs erscheinen als Chips.
- `ui/feed/VideoList`: Portierung der Update-Semantik des TV-Adapters
  (`VideoGroup`-Aktionen APPEND, REPLACE, REMOVE, SYNC, PREPEND …).
- `ui/dialog/AppDialogActivity`: alle Menüs und Einstellungen des Kerns als Bottom-Sheet;
  verschachtelte Kategorien werden als Seiten mit Zurück-Pfeil dargestellt.
- `ui/playback/PlaybackActivity`: Watch-Seite. Nutzt dieselbe Player-Engine wie die TV-App
  (`ExoPlayerController`, `ExoPlayerInitializer`, alle Controller des `PlaybackPresenter`).
  Hochformat: Player oben, darunter Details und Vorschläge (`WatchAdapter`).
  Querformat: Vollbild. Wird bei Rotation nicht neu erzeugt, die Wiedergabe läuft weiter.
- `ui/playback/PlayerControlsView`: Touch-Steuerung (Tippen blendet ein/aus, Doppeltippen links/rechts
  spult, Zeitleiste, Vollbild-Button). Das Zahnrad öffnet den Qualitätsdialog des Kerns.
- Shorts: Ist das Video ein Short, zeigt `PlaybackActivity` den Player bildschirmfüllend mit
  Shorts-Overlay (Kanal, Titel, Like/Dislike/Teilen). Tippen pausiert, Wischen nach oben/unten
  ruft `onNextClicked`/`onPreviousClicked` des Presenters auf.
- `ui/feed/SectionedFeedAdapter`: vertikaler Feed aus mehreren `VideoGroup`s (Regale oder große
  Karten, Kanäle als Kanalzeilen). Basis für Suchergebnisse, Kanalseite und Watch-Seite.
- Regale der Startseite (`ShelvesAdapter`): „Mehr“ neben dem Titel öffnet alle Videos des Regals als
  vertikale Liste mit großen Karten (wie die Suche), als Seite über dem Feed von `BrowseActivity`. Am
  Listenende setzt der `BrowsePresenter` die Gruppe des Regals fort, Zurück schließt die Seite.
- `ui/search/SearchActivity`: Suchfeld in der Toolbar, Vorschläge und Verlauf beim Tippen
  (Lange drücken entfernt einen Verlaufseintrag), Spracheingabe, Suchfilter über das Menü.
- `ui/signin/SignInActivity`: Geräte-Code-Anmeldung wie in der TV-App (Link, Code, QR-Code).
  Erreichbar über den Konto-Button (`AccountSettingsPresenter`) oder den Hinweis in leeren Bereichen.
- `ui/dialog/CommentsAdapter`: Kommentare und Antworten im Bottom-Sheet (Nachladen beim Scrollen,
  Antippen öffnet Antworten, Herz liked). Unter dem Player im Hochformat füllt das Sheet genau den
  Bereich unter dem Video, das Video läuft sichtbar weiter.
- `ui/playback/LiveChatAdapter`: Live-Chat unter dem Player (Hochformat) bzw. als halbtransparente
  Spalte über dem Video (Vollbild). Ein- und Ausschalten über den Chat-Knopf des Kerns (`ChatController`).
- `ui/miniplayer/MiniPlayer`, `MiniPlayerView`: Mini-Player über der Bottom-Navigation bzw. am unteren
  Rand von Suche und Kanalseite (Video, Titel, Pause, Schließen; Antippen öffnet die Watch-Seite).
- `ui/web/WebBrowserActivity`: unsichtbar, öffnet Links der Einstellungen (SponsorBlock-Status,
  Quellcode …) im Custom Tab. Die TV-App würde sie als QR-Code zeigen.
- `TvOnlySettings`: blendet Einstellungen aus, die nur auf dem Fernseher Sinn ergeben (Fernbedienung,
  Leanback-Layout, Auto-Frame-Rate, TV-Box-Fixes …). Abgleich über den lokalisierten Titel, der
  Upstream-Code bleibt unverändert; neue Optionen erscheinen automatisch.
- `PhoneDefaults`: setzt TV-Einstellungen, die auf dem Phone fest sind (Video bei Dialogen nicht
  verkleinern, keine Update-Prüfung der TV-App).
- `PhoneAbout`: eigener „Über“-Dialog (Version, Link zum Upstream-Quellcode) statt der
  TV-Variante mit Update- und Bridge-Installer.

### Watch-Seite, Mini-Player und Tasks

Alle Activities sind `singleTask`. `PlaybackActivity` liegt in einem eigenen Task
(`taskAffinity …player`, nicht in „Zuletzt verwendet“), damit sie hinter Browse, Suche und
Kanalseite weiterleben kann:

- Zurück, Wischen nach unten oder der Pfeil oben links minimieren die Watch-Seite. Die Wiedergabe
  läuft weiter (derselbe Mechanismus wie die Hintergrundwiedergabe der TV-App, `blockEngine`), die
  `MiniPlayerView` hängt ihre eigene Surface an den laufenden ExoPlayer.
- Öffnet man von der Watch-Seite einen Kanal oder die Suche, minimiert sie sich zuerst in den Mini-Player
  dieses Screens (`MobileApplication.startActivity` → `PlaybackActivity.minimizeAndOpen`). Sie bleibt im
  View-Stack: Zurück auf dem Kanal öffnet sie wieder (wie in der YouTube-App).
- Kapitel: Die Kapitel-Vorschläge des `SuggestionsController` liefern auch die Pille unten links in der
  Steuerung (aktuelles Kapitel, auch beim Spulen). Ein Tipp öffnet `ChapterSheet` mit allen Kapiteln
  und Startzeiten, das aktuelle hervorgehoben; ein Tipp springt hin.
- Schließen im Mini-Player beendet die Wiedergabe. Verlässt man die App mit Zurück, endet sie ebenfalls.
- Home pausiert den Mini-Player (Hintergrundmodus „Standard“). Bild-in-Bild und Nur-Ton gelten wie
  bisher für die geöffnete Watch-Seite und starten nur mit Home: Zurück minimiert immer in den
  Mini-Player. Statt der TV-Liste (Home/Zurück/beides) gibt es nur „Deaktiviert“, „Bild-in-Bild“ und
  „Nur Audio“ (`BackgroundPlayback`, ersetzt die Kategorie in den allgemeinen Einstellungen und ist
  per Button oben im Player erreichbar; `PhoneDefaults` setzt die Taste auf Home). Eigene Starts aus dem Player tragen `FLAG_ACTIVITY_NO_USER_ACTION`, damit
  `onUserLeaveHint` nur beim echten Verlassen der App kommt. Ab Android 12 startet Bild-in-Bild per
  Auto-Enter (flüssig mit der Home-Geste).
- Medien-Benachrichtigung (`PlaybackNotification`): Titel, Thumbnail, Zurück/Play-Pause/Weiter, daraus
  auch die Mediensteuerung in den Schnelleinstellungen und auf dem Sperrbildschirm. Sie gehört zu einem
  Vordergrunddienst (`mediaPlayback`), solange der Player lebt, damit Android die Wiedergabe im
  Hintergrund nicht beendet. Aus mit der Player-Option „Wiedergabe-Benachrichtigungen deaktivieren“.
- `AppDialogActivity` ist `singleInstance`, damit Menüs über beiden Tasks erscheinen. Ihr Start ist
  ohne Fensteranimation (`MobileApplication.startActivity`), das Sheet fährt selbst hoch.
- Jeder Wechsel zwischen den Tasks würde vom System wie das Öffnen oder Verlassen einer anderen App
  animiert; eigene Animationen ignoriert Android dafür. Deshalb laufen alle Starts in den Player-Task
  (`MobileApplication`) und aus ihm heraus (`PlaybackActivity.startActivity`) mit
  `FLAG_ACTIVITY_NO_ANIMATION`. Das Player-Theme hat kein Startfenster (`windowDisablePreview`).
- Die Übergänge wie in der YouTube-App spielt die Watch-Seite in ihrem eigenen Fenster
  (`PageTransition`, ab Android 8, aus bei abgeschalteten Systemanimationen): Vor dem Öffnen wird der
  aktuelle Screen per `PixelCopy` aufgenommen, die Watch-Seite zeigt ihn als Fensterhintergrund und
  fährt darüber hoch. Beim Minimieren und Schließen fährt sie über demselben Bild wieder nach unten,
  erst dann wird auf den echten Screen umgeschaltet (sieht gleich aus). Danach fährt der Mini-Player ein.
  Auf Low-RAM-Geräten ist die Aufnahme halb so groß.

### Performance

- `DeviceClass.isLowEnd`: Low-RAM-Geräte (Android Go), bis 3 GB RAM oder älter als Android 8.
- Standardqualität (`PhoneDefaults`, einmalig und nur, solange keine Qualität gewählt wurde): Die TV-App
  nimmt das Beste, was der Decoder kann, oft 4K 60fps. Auf dem Handy höchstens 1080p (VP9 60fps),
  Low-End-Geräte 720p H.264.
- Thumbnails auf Low-End-Geräten in RGB_565 (halber Speicher) und ohne Überblendung.
- Baseline-Profil (`src/main/baseline-prof.txt`, installiert von `androidx.profileinstaller`): Android
  kompiliert UI, Kern, ExoPlayer, Glide usw. vorab, statt sie bei den ersten Starts zu interpretieren.
  Bei per APK installierten Apps passiert das bei der nächsten Hintergrundoptimierung (Gerät im
  Leerlauf und am Laden); sofort mit `adb shell cmd package compile -m speed-profile -f app.smarttube.mobile`.

### Tablets

Ab 600 dp kleinster Breite: Listen werden auf 720 dp Breite zentriert, Kanal-Uploads nutzen mehr
Spalten. Im Querformat zeigt die Watch-Seite Player und Details links, Vorschläge (oder Live-Chat)
rechts; der Vollbild-Knopf schaltet auf reines Vollbild um.

## Upstream-Updates übernehmen

Einmalig:

```bash
git remote add upstream https://github.com/yuliskov/SmartTube.git
```

Bei jedem Update:

```bash
git fetch upstream
```

```bash
git merge upstream/master
```

```bash
git submodule update --init --recursive
```

Danach das Mobile-Modul bauen. Bricht der Build, hat sich meist eine Presenter- oder
View-Schnittstelle in `:common` geändert. Dann die betroffene Phone-Activity anpassen.

### Änderungen an Upstream-Dateien

Damit Merges konfliktarm bleiben, ändert der Fork nur diese Upstream-Dateien:

| Datei | Änderung |
|-------|----------|
| `settings.gradle` | eine Zeile `include ':smarttubemobile'` am Ende |
| `common/.../misc/MotherActivity.java` | `initDpi()` und `applyFullscreenModeIfNeeded()` von `private` auf `protected` |

Alles andere liegt in neuen Dateien (`smarttubemobile/`, `.github/workflows/mobile.yml`).
Neue Änderungen an Upstream-Dateien bitte hier eintragen und so klein wie möglich halten.

## Roadmap

1. ~~Phase 0: Modul, Application, CI~~
2. ~~Phase 1: Browse-Ansicht (Tabs, Chips, Feeds, Shorts-Raster, Einstellungen als Bottom-Sheets)~~
3. ~~Phase 2: Player und Watch-Seite (Querformat-Vollbild, Hochformat mit Details und Empfehlungen)~~
   Noch offen: Vorschaubilder beim Spulen, Videodrehung/-spiegelung, Debug-Info
4. ~~Phase 3: Suche, Kanalseite, Anmeldung, Shorts-Pager~~
5. ~~Phase 4: Mini-Player, Kommentare und Chat, TV-spezifische Einstellungen ausblenden, Tablet-Layouts~~

6. ~~Release: ABI-APKs, Release-Workflow per Tag, Updates aus den GitHub-Releases des Forks~~

Ideen für später: Vorschaubilder beim Spulen, Benachrichtigungen für neue Videos.
