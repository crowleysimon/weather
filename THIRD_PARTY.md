# Third-party software

This project depends on and bundles the following open-source software. Licences are as
declared in each library's published metadata. Full licence texts ship under
`app/src/main/assets/licenses/` (viewable in **Settings → Open-source licences** and
verified against [`gradle/libs.versions.toml`](gradle/libs.versions.toml) and bundled
icons by `LicenceNotesTest`).

## Apache License 2.0

- `family-ui` — shared keypad-first Compose components, theme, icons, and contracts
  (<https://github.com/crowleysimon/family-ui>)
- AndroidX: `core-ktx`, `activity-compose`, `lifecycle-runtime-ktx`,
  `lifecycle-runtime-compose`, `lifecycle-viewmodel-compose`, Compose UI / Graphics /
  Material 3 (via `compose-bom`, plus debug/test tooling `ui-tooling`,
  `ui-tooling-preview`, `ui-test-manifest`, `ui-test-junit4`), Room (`room-runtime`,
  `room-ktx`, `room-compiler`, `room-testing`), DataStore (`datastore-preferences`),
  WorkManager (`work-runtime-ktx`, `work-testing`), `androidx.hilt`
  (`hilt-lifecycle-viewmodel-compose`, `hilt-work`, `hilt-compiler`),
  `profileinstaller`, `benchmark-macro-junit4`, and AndroidX Test
  (`androidx.test:core`, `androidx.test.ext:junit`)
- Dagger / Hilt (<https://github.com/google/dagger>) — `hilt-android`, `hilt-compiler`,
  and `hilt-android-testing`
- Error Prone annotations (`com.google.errorprone:error_prone_annotations`)
  (<https://github.com/google/error-prone>)
- OkHttp (<https://github.com/square/okhttp>) (`okhttp`) and MockWebServer (`mockwebserver`,
  `mockwebserver3`, test only)
- Kotlin: `kotlinx-serialization-json` and `kotlinx-coroutines-test` (test only)
  (<https://github.com/Kotlin>)

## MIT License

- Sentry Android SDK (`io.sentry:sentry-android`) — optional release-build crash, ANR,
  and app-start reporting; ships native crash-handler libraries (`libsentry.so`,
  `libsentry-android.so`) (<https://github.com/getsentry/sentry-java>)
- Robolectric (<https://github.com/robolectric/robolectric>) — test only

## Eclipse Public License 1.0

- JUnit 4 (<https://github.com/junit-team/junit4>) — test only

## Bundled assets & data attribution

- **Meteocons** (`app/src/main/res/drawable/ic_weather_*.xml`) — MIT License. Flat
  weather icons by Bas Milius (<https://github.com/basmilius/meteocons>,
  `static v3.0.0-next.10`), converted to Android vector drawables.
- **Weather & map data (fetched at runtime, not bundled):** forecasts and place search
  from [Open-Meteo](https://open-meteo.com), radar tiles from
  [RainViewer](https://www.rainviewer.com/api.html) (including Bureau of Meteorology
  radar data), and basemap tiles © [OpenStreetMap](https://www.openstreetmap.org/copyright)
  contributors.
