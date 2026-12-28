# App UI Layer

## App Shell And State

- `MainActivity.kt` owns Android activity-result contracts, Health Connect
  permission launchers, provider setup routing, document pickers/creation,
  edge-to-edge `SystemBarStyle` theme sync, build-variant wiring, and
  `HealthConnectHostViewModel` (retains `HealthConnectDataController` across
  configuration changes).
- `DarkHourApp.kt` is the composable app shell.
- `DarkHourAppState.kt` coordinates user state, debounced display-option
  persistence, and top-level derived state.
- `DarkHourAnalysisState.kt` runs `CircadianAnalyzer.analyze(...)` and
  `computePeriodogram(...)` off the main thread on `Dispatchers.Default`,
  retaining previous results while recomputing to avoid UI flicker.
- `DarkHourActogramState.kt` derives the actogram layout from records, analysis,
  and schedules.
- `DarkHourLocals.kt` defines `compositionLocalOf` providers consumed by
  top-level destinations.
- `DarkHourDestination.kt` defines top-level destinations;
  `DarkHourNavigation.kt` owns destination/page synchronization;
  `DarkHourNavigationControls.kt` owns bottom-bar and rail presentation.
- Keep destination composables on the `CompositionLocal` pattern unless a
  deliberate architecture migration is the task.
- Pager state and selected destination must stay synchronized in both
  directions; actogram transforms suppress pager swipes only while active.

## Theme, Icons, And Previews

- `ui/theme/Theme.kt` and `ui/theme/Color.kt` provide Light and Dark Material 3
  color schemes plus `DarkHourTheme.colors` (`DarkHourColors` semantic palette
  for sleep stages, scores, circadian windows, charts, actogram current-time
  playhead/elapsed tint, and day-of-week highlights, with softened Light Mode
  sleep tones). DayNight XML launch themes live in `res/values/` and
  `res/values-night/`.
- `ThemeMode` (`SYSTEM`, `LIGHT`, `DARK`) is persisted in `AppSettingsStore` and
  configured in Settings.
- `ui/theme/DarkHourIcons.kt` holds app-specific vector icons alongside
  `material-icons-core`; do not re-add `material-icons-extended`.
- `ui/theme/LightDarkPreviews.kt` defines `@LightDarkPreviews`; checked-in
  previews live in `ActogramPreviews.kt`, `StatsPreviews.kt`,
  `SchedulePreviews.kt`, and `DayHighlightSheet.kt`. Keep previews independent
  of `:core` classpath resources so LayoutLib renders them reliably.

## Feature Ownership

Feature screens coordinate state, branching, and layout. Reusable widgets go in
component files; pure calculations and presentation models go in helper files.

### Stats

- `StatsScreen.kt` reads locals, owns selected scope state, pins the header and
  date-range control (`PeriodogramRangeControl`) above the scrollable content,
  requests all-data/history through callbacks, runs its smoothed circadian
  analysis (`statsOverrides`) and ranged periodogram off the main thread on
  `Dispatchers.Default` (retaining previous results while recomputing), and
  lays out wide/narrow branches.
- `StatsCalculations.kt` and `StatsInsightCalculations.kt` own scope models,
  summary text, aggregate metrics, ranged circadian summary, month
  bounds/filtering, yearly tau-series, stage-split duration breakdowns, 24-hour
  sleep profile, bedtime duration, and stage/episode/pattern summaries.
- `StatsComponents.kt` owns reusable headers (`HeaderText`,
  `StatsSectionHeader`), toggles, metric rows/cards, `SleepStagesCard`,
  `SleepEpisodesCard`, yearly tau wrapper, and signed display helpers.
- `StatsChartStyle.kt` owns shared `StatsChartPalette`,
  `StatsChartDrawResources`, chart legend item builders, summary metric card
  assembly (`buildStatsSummaryMetrics`), and stage/episode duration formatters
  used by both on-screen Compose charts and offscreen PNG export.
- `PeriodogramChart.kt`, `TauYearChart.kt`, `SleepDurationCharts.kt`,
  `StatsInsightCharts.kt`, and `PeriodogramRangeControl.kt` retain focused
  chart/control rendering with hoisted `StatsChartDrawResources` (avoid
  per-frame allocations inside `Canvas`).
- Run circadian calculations through the selected registry algorithm; do not add
  algorithm-specific UI branches to Stats.

### Image Export (`ui/export`)

- `ImageExportModels.kt`: export request, destination, result, and filename
  helpers.
- `ImageExportContent.kt`: range filtering, circadian/actogram/stats snapshot
  assembly reusing `ActogramLayout.scheduleLegendItems()` and
  `buildStatsSummaryMetrics(...)`.
- `ImageExportLayout.kt`: header, actogram, and multi-column stats geometry
  plus band row-visibility math.
- `ImageExportHeaderRenderer.kt`: export header, actogram legend wrapping,
  shared `ImageExportTextPaints`, and width-fitting text helper.
- `ImageExportStatsRenderer.kt`: offscreen stats chrome (metric/stage/episode
  cards, chart slot frames) and chart dispatch delegating to `ui/stats` draw
  routines via `StatsChartPalette` and `StatsChartDrawResources`.
- `ImageExportRenderer.kt`: bounded horizontal-band PNG rendering pipeline and
  high-level stream/share-file export entry points (`exportImageToStream`,
  `exportImageToShareFile`).
- `StreamingPngEncoder.kt` & `ImageExportShare.kt`: scanline RGB PNG encoding
  and cached `FileProvider` sharing.

### Schedule

- `ScheduleScreen.kt` coordinates schedule state and add/edit sheets.
- `ScheduleList.kt` owns list presentation.
- `ScheduleEntrySheet.kt` owns entry editing using Compose Material 3
  `TimePicker`.
- `ScheduleDatePickers.kt` owns Material 3 single-date
  (`ScheduleDatePickerDialog`) and date-range
  (`ScheduleExclusionRangePickerDialog`) picker dialogs used by
  `ScheduleEntrySheet.kt`.
- `ScheduleFormatting.kt` owns schedule display formatting (honoring
  `useIsoDateTime` and system 12/24-hour preferences).
- `ScheduleModels.kt` owns weekly/dated models (`ScheduleEntry`,
  `ScheduleDateRange`), optional active `startDate`/`endDate` bounds and
  single-date or date-range `exclusions` for repeating weekly entries,
  exclusion normalization, and occurrence matching (`appliesOn`).
- Keep persisted schedule serialization compatible unless a migration is part of
  the task.

### Settings

- `SettingsScreen.kt` coordinates settings and section layout.
- `SettingsSections.kt` owns Analysis (circadian model selector between Classic
  `csf-v1` and Experimental `circular-ssm-v1`, nap inclusion, forecast days),
  Appearance (`ThemeMode`, ISO date/time display, and actogram day-of-week
  highlights), Data (Health Connect range and history access), Feedback, and
  Privacy sections.
- `DayHighlightSheet.kt` owns the customizable per-day-of-week color picker
  sheet and preview strip for `DayOfWeekHighlightMode.CUSTOM`.
- `SettingsImportExportSection.kt` owns sleep file import, export, image export
  triggers, and owned-record deletion UI; `ImageExportDialog.kt` owns the PNG
  export options dialog; `ExportDateRangeControls.kt` shares the date-range
  fields, presets, and date picker across both export dialogs.
- `SettingsComponents.kt` owns reusable controls (full-row `48.dp` toggleable
  switch rows, sliders, segmented controls).
- `SettingsHelpers.kt` owns pure selection and display helpers.
- `AppSettings.kt` holds presentation/settings models including `ThemeMode`,
  `PeriodogramRangeSelection`, and `DayOfWeekHighlightSettings`; persistence
  remains in `data/settings/AppSettingsStore.kt`.
- Permission and document launchers are callbacks from `MainActivity`, not
  operations initiated directly by reusable settings composables.

## Debug And Demo Behavior

- `CircadianDebugDiagnostics.kt` must not emit diagnostics in non-debug builds.
- Demo builds use `DemoData` in place of Health Connect records and disable
  import, deletion, export mutation, and refresh side effects.
- Debug-only behavior must not become a production recovery path accidentally.

## UI Direction

- Dark Hour is a dense analytical tool. Avoid marketing-page composition,
  decorative nested cards, and spacing that displaces charts or history.
- Use Material 3, tabular numerals (`tnum`) for aligned metrics/times, and
  `DarkHourTheme.colors` semantic roles in both Light and Dark themes.
- Preserve chart space and legibility on small screens and wide layouts,
  including edge-to-edge system bar insets.
- Layouts must remain correct for empty, one-record, sparse, typical 30-day, and
  long histories.
- Keep business calculations out of composable bodies when a deterministic
  helper can express them.

## Verification

Cover both narrow and wide layouts, Light and Dark themes where relevant, and
the applicable cross-feature states:

- Health Connect unavailable / install / update / setup / permission / connected
- empty, refreshing, partial import, error, and populated data
- selected range versus Stats all-data loading
- demo versus debug behavior
- file operation idle / progress / success / partial / error states
- localized versus ISO formatting and system 12/24-hour preference
- day-of-week highlight modes (`Weekends`, `None`, `Custom`)
- weekly schedule active date bounds and single-date/range exclusions

Use stable test tags for permission, import/export, navigation, and destructive
confirmation actions rather than coupling tests to decorative text.
