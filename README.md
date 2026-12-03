<div align="center">

# Weather

Local-first forecasts and rain radar for compact Android keypad phones.

[![CI](https://github.com/crowleysimon/weather/actions/workflows/ci.yml/badge.svg)](https://github.com/crowleysimon/weather/actions/workflows/ci.yml)
![Android 14+](https://img.shields.io/badge/Android-14%2B-3DDC84?logo=android&logoColor=white)
![Kotlin · Jetpack Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
[![License: Apache 2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

</div>

<p align="center"><img src="docs/screenshots/home-light.png" width="240" alt="Weather current forecast in light theme" />&nbsp;&nbsp;<img src="docs/screenshots/home-dark.png" width="240" alt="Weather current forecast in dark theme" /></p>

Weather brings readable, local-first forecasts and a guided RainViewer/OSM radar loop to compact Android keypad phones (such as the Doov R77 Pro and Qin F25) with no GPS tracking or heavy widgets. Step straight from current conditions into Today's hours, the 7-day forecast, or Radar with `1`–`9`, switch saved places with `#`, and refresh anytime with Call. Touch still works whenever you want it, while every screen is 100% usable with the physical keypad alone.

## Highlights

- **Home** — current conditions for the active location (day/night Meteocons icon, temperature, condition, feels-like, humidity, wind, next likely rain hour, rain chance today and next 3 days, and data freshness), with adaptive Material 3 accent palettes keyed to the current weather family.
- **Today & Week** — hourly conditions for the rest of the location's local day and a 7-day forecast with precipitation millimetres and probabilities.
- **Radar** — OpenStreetMap basemap with RainViewer past radar overlay centred on the active location (`-3`…`+2` zoom ladder around RainViewer's z7 free-tier cap, looping recent frames within a 90-request budget).
- **Locations** — up to 9 saved places searched via Open-Meteo geocoding (`countryCode=AU`), switchable globally via `#` or **Locations**.
- **Glanceable status & background refresh** — periodic WorkManager forecast updates and a read-only `ContentProvider` (`content://com.crowleysimon.weather.status/summary`) for [Launcher](https://github.com/crowleysimon/launcher)'s status strip.
- **Settings** — refresh interval (1 / 3 / 6 / 12 h), hint-bar style and theme (following shared Panel preferences unless overridden locally, with **Follow family** reset), clear tile cache, About, and bundled Open-source licences.

## Keypad controls

| Context | Key | Action |
|---|---|---|
| Global (non-IME) | `Call` | Refresh forecasts for saved locations (dialer never opens) |
| Global (except Radar) | `#` | Cycle active saved location |
| Home | `*` | Open Locations |
| Locations | `*` | Open location actions (Set as active, Delete with confirm) |
| Radar | `OK` / `Left`·`Right` / `Up`·`Down` | Play·pause loop / step frames / zoom in·out |
| Settings & menus | `D-pad` / `1`–`9` / `◀▶` / `OK` | Move (wraps) / jump to row / adjust setting / activate |

Lists wrap at both ends. Hardware shortcuts are suppressed while text fields own the IME, and the first `Back` dismisses the IME before popping the screen.

## Privacy & permissions

- **No accounts, no analytics, and no tracking.** Forecasts, saved places, settings, and cached map tiles stay in app-private storage with `android:allowBackup="false"` in `app/src/main/AndroidManifest.xml`.
- **Permissions & network policy.** `app/src/main/AndroidManifest.xml` declares `android.permission.INTERNET` with `android:usesCleartextTraffic="false"` and requests no runtime device permissions (no GPS/location permission, no storage, and no notifications).
- **Outbound network requests.** Outbound HTTPS requests go only to:
  - [Open-Meteo](https://open-meteo.com) (`api.open-meteo.com` and `geocoding-api.open-meteo.com`) for forecasts (sending saved location coordinates and timezone) and Australian place search (sending the typed query);
  - [RainViewer](https://www.rainviewer.com/api.html) (`api.rainviewer.com` and its returned tile host) for past radar frame metadata and PNG tiles;
  - [OpenStreetMap](https://www.openstreetmap.org/copyright) (`tile.openstreetmap.org`) for radar basemap PNG tiles;
  - optional release crash reporting when configured.
- **Local sibling status provider.** `WeatherStatusProvider` is an exported read-only `ContentProvider` exposing only the active location's formatted weather summary locally to Launcher.
- **Optional release crash reporting.** Release builds support optional Sentry crash, ANR, and app-start reporting configured via gitignored `local.properties` (`sentry.dsn`), disabled by default when left empty (and skipped in debug builds; auto-session tracking and bytecode tracing instrumentation are disabled).

## Building from source

Requires JDK 21 and Android SDK (`minSdk` 34, `compileSdk` 37.1, `targetSdk` 37).

Clone [`crowleysimon/family-ui`](https://github.com/crowleysimon/family-ui) next to this repository (`../family-ui`), or pass `-PfamilyUiDir=/path/to/family-ui` / set `FAMILY_UI_DIR`:

```sh
git clone https://github.com/crowleysimon/family-ui.git
git clone https://github.com/crowleysimon/weather.git
cd weather
```

Create a gitignored `local.properties` with `sdk.dir=/path/to/Android/Sdk` if `ANDROID_HOME` is not set. To enable release APK signing, copy `keystore.properties.example` to `keystore.properties` (gitignored) and point it at your keystore; without `keystore.properties`, release builds fall back to unsigned release output.

Run Android Lint and Robolectric unit tests as **separate** Gradle invocations (co-running K2 FIR lint analysis with test sources can intermittently crash):

```sh
./gradlew :app:lintDebug --console=plain
./gradlew :app:testDebugUnitTest --console=plain
./gradlew :app:assembleDebug --console=plain
./gradlew :benchmark:assemble --console=plain
```

Baseline and startup profiles are stored under `app/src/main/generated/baselineProfiles/` and exercised via `:benchmark`.

## Project layout

```text
app/src/main/java/com/crowleysimon/weather/
├── WeatherApplication.kt   Application entry point, WorkManager config, status publisher, release Sentry init
├── MainActivity.kt         Single activity, edge-to-edge setup, global key dispatch
├── data/                   Room entities/DAOs/database, repositories, RadarRules, WmoCodes, WeatherFamilies
├── di/                     Hilt modules (App, Bindings, Database, Network, Settings)
├── network/                OpenMeteoClient, RainViewerClient, TileFetcher disk LRU cache, HttpDefaults
├── settings/               DataStore settings store and shared FamilyPreferences bridge
├── status/                 WeatherStatusProvider, publisher, formatter, and snapshot store
├── ui/                     WeatherRoot, Navigator/AppController, theme/accents, formatters, and screens
└── work/                   WorkManager refresh worker, scheduler, and ForecastRefresher
benchmark/                  Macrobenchmark and baseline profile generator
```

## Part of the keypad suite

Built for compact Android keypad phones (such as the Doov R77 Pro and Qin F25) — touch still works when you want it, but every screen is designed to be 100% usable with the physical keypad alone. All twelve apps share [`family-ui`](https://github.com/crowleysimon/family-ui):

- [Browser](https://github.com/crowleysimon/browser) — WebView browser with host ad-blocking & reader mode
- [Clock](https://github.com/crowleysimon/clock) — Alarms, timers, and stopwatch
- [Contacts](https://github.com/crowleysimon/contacts) — System address book with T9 search
- [Files](https://github.com/crowleysimon/files) — Local file manager and document picker
- [Gallery](https://github.com/crowleysimon/gallery) — Local photo and video gallery
- [Games](https://github.com/crowleysimon/games) — Offline keypad games shelf (Sudoku, 2048)
- [Launcher](https://github.com/crowleysimon/launcher) — 9-slot home screen launcher
- [Notes](https://github.com/crowleysimon/notes) — Voice-first local notes and checklists
- [Panel](https://github.com/crowleysimon/panel) — Notification & quick-settings panel
- [Podcasts](https://github.com/crowleysimon/podcasts) — Offline-capable podcast player
- [RSS](https://github.com/crowleysimon/rss) — Local RSS/Atom feed reader
- [Weather](https://github.com/crowleysimon/weather) — Local-first forecasts and radar

## License

Licensed under the [Apache License 2.0](LICENSE).

- [CONTRIBUTING.md](CONTRIBUTING.md)
- [SECURITY.md](SECURITY.md)
- [THIRD_PARTY.md](THIRD_PARTY.md)
