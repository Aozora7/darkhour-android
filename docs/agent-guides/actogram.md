# Actogram UI

## Rendering Architecture

The actogram is one Compose `Canvas`/`DrawScope` surface. Do not replace rows,
hours, sleeps, stages, overlays, or schedules with per-cell/per-column
composables.

- `ActogramLayout.kt`: timeline geometry and clipped visual blocks.
- `ActogramDisplayRows.kt`: display ordering, viewport filler rows, labels, and
  legend rows.
- `ActogramViewportMath.kt`: single source of truth for shared geometry defaults
  (`ActogramMetricsDefaults`, `isTauMode`, `sleepBlockHeightPx`,
  `calculateActogramContentHeight`), visible-window, label-width, and scroll
  clamping math.
- `ActogramViewportState.kt`: saveable scroll offset, in-flight pinch
  `activeGestureRowHeightDp`, `isTransforming`, and bounds reconciliation.
- `ActogramGestureTracker.kt`: pinch-zoom and anchor-preserving scroll frame
  math.
- `ActogramCanvas.kt`: public Compose canvas entry point, pointer-input wiring,
  and accessibility summary semantics.
- `ActogramRenderer.kt`: drawing with reused `ActogramDrawPaints`.
- `ActogramHitTest.kt`: selection hit testing.
- `ActogramDisplayOptions.kt`: display options model (`ActogramOrder`,
  `ActogramTimeScale`, `ActogramColorMode`, etc.).
- `ActogramScreen.kt`: destination coordination, top-left header options button,
  and debug developer FAB.
- `ActogramAccessGate.kt`, `ActogramDetailsPanel.kt`,
  `ActogramOptionsSheet.kt`, `CircadianDeveloperSheet.kt`: their named UI
  responsibilities.
- `ActogramTimeFormatting.kt`: all actogram date/time formatting.
- `ActogramPreviews.kt`: Light & Dark Compose previews.

Keep geometry/data models free of presentation labels and input behavior.

## Viewport And Rows

The canvas is viewport-sized. Never make it as tall as the full history; long
histories can exceed Compose constraints at large row heights. Keep full scroll
extent in `ActogramViewportState`, calculate the visible row window from the
pixel offset, and draw only visible rows plus small overscan. Rendering work
must remain proportional to visible rows, not total history.

- `layout.rows` is chronological oldest-to-newest.
- `rowsForDisplay(order, minimumRows)` is the only presentation reordering
  point.
- `ActogramRow` is geometry/data only; labels and legend rows belong in
  `ActogramDisplayRow`.
- Newest-first is the default; oldest-first is optional.
- At small row heights and with empty/sparse histories, generate dated filler
  rows for the viewport rather than leaving an undifferentiated blank area.
- `calculateVisibleRowWindow` must stay synchronized with scroll offset,
  viewport height, axis height, and row height.

### Row Width

- `24 h` rows use local calendar-day boundaries and date labels.
  Calendar rows resolve per-date time-zone/DST offsets from sleep records
  (`resolveCalendarRowOffsets`) and carry active offsets across gap and
  forecast days so DST transitions align accurately.
- Schedule entries do not expand the calendar date span rendered on the
  actogram; the date span comes from sleep records and circadian days (plus
  minimum-row padding).
- Tau/custom rows begin at the first relevant local midnight, then advance by
  the exact duration in absolute time. Do not snap each row back to midnight.
- Non-midnight tau/custom origins include date and time in their labels.
- Custom width is clamped to `22h..28h`; row height to `12dp..60dp`.
- `ActogramLayoutEngine.build()` must avoid per-row scans across full sleep or
  circadian histories. Calendar rows use date-keyed candidates; fixed-duration
  rows use row-index candidates. Final clipping remains in block conversion so
  absolute timestamps and selection identity survive.

## Double Plot

- Double plot makes plotted width equal two row durations.
- The left half is the displayed row; the right half is the next chronological
  row, never a duplicate of the current row.
- The next chronological index depends on display order:
  `NEWEST_FIRST -> index - 1`, `OLDEST_FIRST -> index + 1`.
- Selecting sleep, circadian, or schedule content highlights every visible
  double-plot occurrence with the same source identity. When a selected entry
  crosses the double-plot midnight boundary continuously between the left and
  right halves, its selection highlight merges into a single continuous span
  (`resolveSelectedBlockSpans`).
- Forecast analysis must extend far enough to fill the right half of the newest
  visible double-plot row (`actogramForecastDays` adds 1 day when forecasting is
  enabled and trims the extra tail outside actogram layout).

## Block Semantics

- Clip sleep, stage, circadian, and schedule blocks against each row.
- Keep absolute source identity and timestamps attached to clipped blocks so
  details never depend on row-relative approximations.
- Stage mode renders stages inside the sleep block. Other modes use sleep score
  or the solid sleep color (using `DarkHourTheme.colors` for Light/Dark parity).
- Circadian windows are translucent background bands behind sleep; forecasts use
  the amber treatment.
- Schedule entries are translucent full-row bands drawn before circadian and
  sleep content.
- Hit-test priority is sleep, circadian, then schedule. Sleep uses only bar
  height (`sleepBlockHeightPx`); circadian and schedule use row-spanning
  background areas and must be gated on `options.showCircadianOverlay` and
  `options.showSchedule` respectively.
- Disabled schedules do not render.
- Weekly entries repeat by `DayOfWeek` within any optional active
  `startDate`/`endDate` bounds and outside any single-date or date-range
  `exclusions` (`ScheduleEntry.appliesOn`); dated entries occur only on their
  date. Cross-midnight entries clip into both rows.
- `ActogramCanvas` tracks live local time/zone (`rememberActogramCurrentTime`,
  updating on minute ticks, time/timezone broadcasts, and lifecycle resume,
  with injectable `currentTime`/`currentZone` for deterministic tests and
  previews). `ActogramRenderer` draws an elapsed-day row tint up to the current
  time (skipping circadian night and forecast overlay spans via
  `resolveElapsedBackgroundSpans`) and a current-time playhead needle
  (`drawCurrentTimePlayhead`) over sleep blocks.
- `ActogramRenderer` tints the date gutter per row using
  `dayHighlights: DayOfWeekHighlightSettings` (`WEEKENDS`, `NONE`, or `CUSTOM`
  per-day colors configured in Appearance settings), rather than highlighting
  today's date label.

## Controls, Labels, Axis, Scroll, And Gestures

- The actogram options button lives in the top-left `30.dp` axis-header corner
  (`reservedLeftAxisWidth = 40.dp`, `bottomClearance = 0.dp`) so it never
  obscures sleep rows in either sort order. Keep the debug-only circadian
  developer button compact (`SmallFloatingActionButton`).
- Measure the date gutter from the widest visible label at the active text size,
  respecting `reservedLeftAxisWidth`. Drawing and hit testing must use the same
  width. Hidden date labels retain a small fixed gutter inset.
- The hour axis uses clock labels for 24-hour rows and elapsed labels such as
  `+6` for tau/custom rows.
- Pinch changes row height; vertical drag changes the clamped pixel scroll
  offset.
- Pass `visibleRealRowCount + legendRowCount` (not viewport-padded
  `displayedRows.size`) into `ActogramGestureTracker` so short histories clamp
  accurately during pinch.
- Hit testing adds the current scroll offset before converting pointer Y to a
  row index.
- During pinch, `ActogramViewportState` drives live `activeGestureRowHeightDp`
  and absolute anchored scroll updates inside `ActogramCanvas`, while
  `onRowHeightChange` is deferred until pinch release to avoid per-frame
  root-state recompositions. `DarkHourAppState` persists options after a short
  debounce.
- Keep pointer-input keys stable (avoid keying tap detection on `selection`)
  and allocate `ActogramGestureTracker` lazily only when a multi-touch transform
  begins.
- Call `onTransformingChange(true)` during pinch and restore `false` afterward
  so pager suppression lasts only for the gesture.

## Details And Formatting

Tapping a rendered entity opens `ActogramDetailsPanel`:

- Sleep: exact start/end datetimes, duration, score out of 100, source/device
  metadata when present, and Deep/Light/REM/Wake minute tiles when stage data
  exists (reporting unavailability when absent).
- Circadian: formatted date, observed/forecast status, window times, native
  confidence details, and established observed/forecast colors.
- Schedule: occurrence time, weekly/dated recurrence (including active date
  bounds and exclusions via `dateConstraintsLabel` when configured), enabled
  state, and an edit action navigating to Schedule.

All dates and clock times go through `ActogramTimeFormatting.kt`:

- Default formatting is localized and follows Android's system 12/24-hour
  preference.
- `ISO date and time` uses ISO dates and forces 24-hour time.
- Do not show seconds or time-zone suffixes.
- Relative tau-axis labels are elapsed offsets and remain unchanged.

## Verification Matrix

For actogram changes, verify the relevant combinations:

- empty, one-record, sparse, default 30-day, and long histories
- default and minimum row height
- localized and ISO dates; system 12-hour and 24-hour time
- 24-hour, tau, and custom row widths
- newest-first and oldest-first
- single and double plot
- sleep, circadian, and schedule selection on both halves (including hidden
  circadian overlay / hidden schedule non-hit-testing)
- schedules crossing midnight, weekly active start/end bounds, and
  single-date/range exclusions
- DST/time-zone offset alignment across calendar, gap, and forecast rows
- double-plot selection spanning the midnight boundary (merged single span)
- current-time playhead needle, elapsed-day tint skipping circadian overlays,
  and day-of-week highlight modes (`Weekends`, `None`, `Custom`)
- missing stages and overlapping-provider display records
- pinch anchoring, drag clamping, pager suppression, deferred row-height commit,
  and option debounce
- narrow and wide layouts, Light and Dark themes

Use `:app:gestureTest` for JVM frame diagnostics and
`:app:connectedGestureAndroidTest` for connected gesture diagnostics when the
change touches pointer behavior or scroll anchoring.
