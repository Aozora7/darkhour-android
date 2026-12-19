# Dark Hour Android

## Purpose

Dark Hour is a native Android / Jetpack Compose application for dense inspection
of sleep, circadian timing, and schedule alignment. It targets long or irregular
histories such as non-24-hour sleep-wake disorder, where several months must
remain legible without losing individual sleep detail.

The app is an Android adaptation of the Dark Hour web app at
[25h.aozora.one](https://25h.aozora.one)
([Aozora7/darkhour](https://github.com/Aozora7/darkhour)). Preserve analysis parity where
intentional, while keeping the app optimized for touch, small screens, Health
Connect, and repeated actogram inspection.

Health Connect is the runtime sleep store. Sleep can also enter Health Connect
through imports from Fitbit API JSON, Fitbit Takeout JSON, Google Health API
JSON, Plees Tracker CSV, and Dark Hour's versioned Health Connect JSON format,
and selected records can be exported back to Dark Hour's JSON format.

## Subsystem Guides

Read the applicable subsystem guide before changing a subsystem:

- [docs/agent-guides/core.md](docs/agent-guides/core.md): domain models, circadian
  algorithms, parameter resources, regression expectations, and optional
  ground-truth evaluation.
- [docs/agent-guides/data.md](docs/agent-guides/data.md): Health Connect
  controller/coordinator split, provider/platform behavior, import/export,
  paging/retry, and deduplication.
- [docs/agent-guides/ui.md](docs/agent-guides/ui.md): app shell, navigation,
  theming, feature ownership, async analysis, debug/demo behavior, and previews.
- [docs/agent-guides/actogram.md](docs/agent-guides/actogram.md): actogram
  geometry, rendering, viewport state, hit testing, gestures, details, and
  formatting.

Reference docs under `docs/`
([csf-circadian-estimation.md](docs/csf-circadian-estimation.md),
[kalman-circadian-estimation.md](docs/kalman-circadian-estimation.md),
[circadian-ground-truth-fixtures.md](docs/circadian-ground-truth-fixtures.md))
document the statistical models and evaluation fixtures.

## Module Boundaries & Architecture

- `:core` is pure Kotlin/JVM. Never depend on AndroidX, Compose, Health Connect,
  Android resources, or Android lifecycle types in `:core`.
- `:app` owns Android, Compose, Health Connect access, file import/export,
  persistence, activity-result contracts, and presentation state.
- Convert external Health Connect / file-decoder records at the app boundary.
  Source IDs, package/device metadata, recording methods, deduplication
  identity, and audit fields remain outside `:core` models.
- `SleepRecord` retains both aggregate stage minutes and detailed intervals
  (`stageData`), which are required for actogram rendering and sleep details.
- Heavy `:core` computations (`CircadianAnalyzer.analyze`, `computePeriodogram`)
  run off the main thread on `Dispatchers.Default` (`DarkHourAnalysisState.kt`,
  `StatsScreen.kt`), retaining previous results while recomputing to avoid UI
  flicker.
- `MainActivity` owns activity-result contracts, permission/document launchers,
  and retains `HealthConnectDataController` across configuration changes via a
  host `ViewModel`. Top-level destinations consume app state through
  `CompositionLocal`s (`DarkHourLocals.kt`) and app state holders
  (`DarkHourAppState.kt`). Do not introduce DI, Room, DataStore, or per-screen
  ViewModels during unrelated work.
- User settings (including `ThemeMode`, ISO date/time display, actogram
  day-of-week highlights, and Stats range/scope/year preferences), actogram
  display options, Health Connect range, and schedule entries persist in
  `SharedPreferences` under `data/settings/AppSettingsStore.kt`. Developer
  algorithm selection, parameter overrides, and injected sleeps are
  intentionally in-memory debug state. Keep persisted keys, enum names, and
  serialized formats stable unless a migration is explicitly part of the task.

## Separation Of Concerns

- Prefer small files with one reason to change; preserve existing file
  boundaries instead of rebuilding mixed-responsibility screens or controllers.
- Keep pure calculations as ordinary unit-testable Kotlin functions outside
  composable bodies.
- Keep public composable entry points and test-visible names/tags stable unless
  API changes are part of the task. Keep behavior changes out of pure
  reorganization refactors.

## Current App Surface

Top-level destinations are **Actogram**, **Stats**, **Schedule**, and
**Settings**, hosted in a `HorizontalPager` (bottom bar on phones, navigation
rail on wide screens) whose pager swipes and controls stay synchronized.

- Actogram multi-touch transforms temporarily disable pager swipes.
- Health Connect access gates Actogram; Stats and Settings still render with
  available state and provider/setup guidance.
- Settings owns analysis options, appearance (`ThemeMode`, ISO date/time
  display, customizable actogram day-of-week highlights), Health Connect range
  and history access, sleep import/export and owned-record deletion, and
  feedback/privacy links.
- Schedule manages weekly blocks (with optional active start/end dates and
  single-date or date-range exclusions) and dated time blocks; enabled entries
  render on the actogram without expanding its date span and can be edited from
  actogram details.

## Build Variants And Packages

- Release: `one.aozora.darkhour` (R8 code + resource optimization via AGP 9.3+
  `optimization { enable = true }`; custom keep rules live in
  `app/src/main/keepRules/`). Consider serialization/reflection keep rules when
  changing file formats or models.
- Debug: `one.aozora.darkhour.debug` (real Health Connect + guarded developer
  tools).
- Demo: `one.aozora.darkhour.demo` (deterministic `DemoData`; must not perform
  Health Connect file mutations).
- The Android 9–13 direct file-import fallback is debug-only; never expose it in
  production.
- Release signing is optional locally via git-ignored `keystore.properties`.
  Never commit keys or signing credentials.
- Google Play releases are automated via the `:app:publishPlayRelease` Gradle
  task (`build-logic/`), which validates `CHANGELOG.md` (`:app:validateReleaseNotes`),
  runs unit tests, builds the signed release `.aab` + R8 mapping, and submits
  to the `production` track. GitHub Releases APKs are built and published on
  version tags via `.github/workflows/release.yml`. Each `CHANGELOG.md` release
  section must be at most 500 characters (Google Play "What's new" limit). The
  Play service account JSON (`keys/play-service-account.json` by default, or
  `-PplayServiceAccount=` / `PLAY_SERVICE_ACCOUNT_FILE`) is git-ignored and must
  never be committed.
- `app/build.gradle.kts` and `gradle/libs.versions.toml` are authoritative for
  SDK, toolchain, version, and dependency values. `minSdk = 28` is intentional
  because Android 9–13 Health Connect provider behavior is active product
  surface.

## Verification

Run from the repository root (use `.\gradlew.bat` on Windows PowerShell):

```sh
./gradlew test :app:assembleDebug :app:assembleAndroidTest
```

Connected-device Compose tests (wake device screen first if needed):

```sh
./gradlew :app:connectedDebugAndroidTest
```

Focused actogram gesture diagnostics (`gestureTest` is an isolated JVM `Test`
task and can safely be combined with `test`):

```sh
./gradlew :app:gestureTest
./gradlew :app:connectedGestureAndroidTest
```

Connected tests may fail with `INSTALL_FAILED_USER_RESTRICTED` when a device
blocks APK installation; treat that as device policy unless code evidence shows
otherwise.

Match verification to the change:

- Core algorithms: JVM tests plus relevant evaluation tasks in
  [docs/agent-guides/core.md](docs/agent-guides/core.md).
- Health Connect / import / export: decoder, deduplication, paging, retry,
  range, and capability/platform-state tests.
- UI / state: JVM tests, targeted instrumentation tests, and Compose preview
  rendering where applicable.
- Actogram: the rendering/interaction matrix in
  [docs/agent-guides/actogram.md](docs/agent-guides/actogram.md).
- Build / serialization: assemble affected build types and verify release R8
  builds with configuration cache (`:app:assembleRelease`).

Never commit `build/` outputs, APKs, tuning reports, temporary screenshots,
private health fixtures, signing material, or local SDK settings.
