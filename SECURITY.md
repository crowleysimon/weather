# Security policy

## Supported versions

Fixes are applied to the `main` branch. There are no maintained release branches.

## Reporting a vulnerability

Please report security issues privately through GitHub's
[security advisories](../../security/advisories/new) for this repository rather than
opening a public issue. Include the app version, device and Android version, and steps
to reproduce.

## Scope

Weather has no accounts, no analytics, and no tracking (`android:allowBackup="false"`,
`android:usesCleartextTraffic="false"` in `app/src/main/AndroidManifest.xml`).
`app/src/main/AndroidManifest.xml` declares `android.permission.INTERNET` only (and
requests no runtime dangerous device permissions such as location, storage, or
notifications).

Areas worth scrutinising include:

- **Outbound HTTPS endpoints (`OpenMeteoClient`, `RainViewerClient`, `TileFetcher`,
  `HttpDefaults`)**: `usesCleartextTraffic="false"` disables cleartext HTTP; requests go
  only to Open-Meteo (`https://api.open-meteo.com/v1/forecast` and
  `https://geocoding-api.open-meteo.com/v1/search`), RainViewer
  (`https://api.rainviewer.com/public/weather-maps.json` and RainViewer's returned tile
  host), and OpenStreetMap (`https://tile.openstreetmap.org/`), using an identifying
  `User-Agent` header (`HttpDefaults.USER_AGENT`).
- **Tile disk cache (`TileFetcher`)**: radar and basemap PNGs are stored in
  app-private cache files keyed by SHA-256 URL digest, capped at 24 MiB
  (`DEFAULT_CAP_BYTES`) with atomic `.part` renames and oldest-first trimming.
- **Status provider (`WeatherStatusProvider`)**: exported read-only `ContentProvider` at
  `content://com.crowleysimon.weather.status/summary` exposing only the active
  location's formatted summary text, temperature label, next-rain label, and update
  timestamp locally on the device (`insert`, `update`, and `delete` throw
  `UnsupportedOperationException`).
- **Optional release crash reporting (`sentry-android-gradle`)**: release builds only
  (skipped when `FLAG_DEBUGGABLE` is set), crash/ANR/app-start timing only
  (`isEnableAutoSessionTracking = false`, bytecode tracing instrumentation and auto
  installations disabled). `sentry.dsn` and mapping upload credentials (`sentry.org`,
  `sentry.authToken`) are read from gitignored `local.properties` or Gradle properties
  and never committed; an empty `sentry.dsn` leaves Sentry disabled.
