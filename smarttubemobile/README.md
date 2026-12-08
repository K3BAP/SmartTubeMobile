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

Die CI baut das Modul über `.github/workflows/mobile.yml` (eigene Datei, `CI.yml` von
Upstream bleibt unverändert).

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
| `AddDeviceView`, `WebBrowserView`, `ChatView`, `CommentsView` | – | offen |

Nicht registrierte Views zeigen einen Hinweis „noch nicht verfügbar“, statt abzustürzen.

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
- `ui/search/SearchActivity`: Suchfeld in der Toolbar, Vorschläge und Verlauf beim Tippen
  (Lange drücken entfernt einen Verlaufseintrag), Spracheingabe, Suchfilter über das Menü.
- `ui/signin/SignInActivity`: Geräte-Code-Anmeldung wie in der TV-App (Link, Code, QR-Code).
  Erreichbar über den Konto-Button (`AccountSettingsPresenter`) oder den Hinweis in leeren Bereichen.

Hintergrundwiedergabe richtet sich nach der Player-Einstellung „Hintergrundmodus“:
Bild-in-Bild oder nur Ton beim Druck auf Home.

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
   Noch offen: Vorschaubilder beim Spulen, Videodrehung/-spiegelung, Debug-Info, Live-Chat
4. ~~Phase 3: Suche, Kanalseite, Anmeldung, Shorts-Pager~~
5. Phase 4: Mini-Player, Kommentare und Chat, TV-spezifische Einstellungen ausblenden, Tablet-Layouts
