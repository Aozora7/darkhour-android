# App Data Layer

## Ownership

Keep Health Connect and file-transfer declarations in `one.aozora.darkhour.data`
unless a deliberate package-level redesign is part of the task.

- `HealthConnectDataController.kt`: `StateFlow` ownership, selected-range and
  Stats all-data refresh lifecycle, permission/setup state, and delegation to
  capabilities and file transfer.
- `HealthConnectCapabilities.kt`: SDK/history-feature capability matrix,
  required file-import permission sets, legacy direct-import eligibility, and
  `MAX_HEALTH_CONNECT_EPOCH_MILLI_INSTANT`.
- `HealthConnectFileTransferCoordinator.kt`: coroutine job lifecycle and state
  transitions for sleep file import, export preparation/writing, cancellation,
  and owned-record deletion.
- `HealthConnectControllerState.kt`: pure `HealthConnectUiState` transition
  helpers.
- `HealthConnectModels.kt`: public data-layer state and range models.
- `HealthConnectProvider.kt`: provider availability and install/update/setup
  classification.
- `HealthConnectAppAttribution.kt` & `SleepRecordDisplayMetadata.kt`: source
  package display names and UI-safe record metadata.
- `HealthConnectRangePlanning.kt`: recent-first and chunked history planning.
- `HealthConnectReader.kt`: Health Connect reads and accumulation orchestration.
- `HealthConnectPaging.kt`: page-token safety.
- `HealthConnectReadRetry.kt`: bounded retry for provider rate limits.
- `HealthConnectImport.kt`: range filtering, progress models, accumulation, and
  display/analysis result mapping.
- `HealthConnectSleepImport.kt`: conversion of one `SleepSessionRecord` into an
  auditable imported record and Dark Hour domain data.
- `HealthConnectSleepDeduplication.kt`: canonical source selection, display
  deduplication, overlapping analysis-episode consolidation, and stage merging.
- `SleepFileImportModels.kt`: format-neutral decoded sleep models and decoder
  registry.
- `FitbitSleepFileDecoder.kt`: Fitbit API and Fitbit Takeout JSON.
- `GoogleHealthSleepFileDecoder.kt`: Google Health API JSON.
- `PleesTrackerSleepFileDecoder.kt`: Plees Tracker CSV backups (sleep times,
  ratings, comments, and wakes).
- `HealthConnectSleepFileFormat.kt`: versioned Dark Hour Health Connect JSON,
  export preparation/writing, and decoding.
- `HealthConnectSleepFileImport.kt`: validation, existing-record checks, and
  committing decoded files to Health Connect.
- `SleepFileJson.kt`: low-level streaming JSON helpers.
- `settings/AppSettingsStore.kt`: persisted user/app settings.

Do not fold paging, retry, parsing, deduplication, file-transfer coordination,
capability policy, or single-record conversion back into the controller.

## Provider And Permission Matrix

- Default read range is the last 30 days (`Last 30 days` is always a strict
  rolling range). Custom ranges and `All available` load every record Health
  Connect currently exposes without making `PERMISSION_READ_HEALTH_DATA_HISTORY`
  a prerequisite.
- History permission is an optional completeness upgrade. Check
  `FEATURE_READ_HEALTH_DATA_HISTORY` before offering it, and never launch an
  unsupported permission request.
- Without history permission, explicitly merge the selected all-origin read with
  an app-origin read for the older interval. Android 14+ allows Dark Hour to
  read its own imported records without a historical limit.
- On Android 14+, normal file import and deletion still require
  `FEATURE_READ_HEALTH_DATA_HISTORY` availability (an unavailable feature
  indicates an older module that cannot reliably read app-owned records before
  the permission cutoff). Normal import requires sleep-read before sleep-write,
  without requiring history permission to be granted.
- Android 9–13 use the external Health Connect provider. Surface unavailable,
  install-required, update-required, setup-required, permission-required, and
  connected states distinctly. Never infer that an unavailable provider is
  merely a denied permission.
- On Android 9–13, offer normal file import and deletion when
  `FEATURE_READ_HEALTH_DATA_HISTORY` is available. Import must acquire
  sleep-read, history, and sleep-write permission—in that order—before opening
  the file picker so preflight verification and post-import reads cover records
  before the ordinary read cutoff. Deletion itself requires sleep-write
  permission.
- When the history feature is unavailable, direct file import on Android 9–13
  remains a debug-only fallback that deliberately skips existing-record
  verification. Do not enable that fallback in production.
- File-import deletion is only offered where normal sleep writes are supported.
  Health Connect limits type/range deletion to records owned by this app;
  current app-owned writes are file imports identified for counting and
  idempotency by the Dark Hour client-record prefix. Do not imply that records
  owned by other apps can be deleted.

## Read And Progress Contracts

- Complete-history reads load a recent window first, then older 180-day chunks.
  Limited `All available` reads load recent data first, then merge the older
  platform-filtered and Dark Hour-owned passes.
- Maintain separate refresh jobs for the selected app range and Stats' all-data
  request; do not let a Stats request replace the Actogram range.
- Publish partial progress without presenting it as complete history.
- Keep `totalHistoryDays` unknown unless the history read is complete and the
  permission supports determining the oldest record.
- Health Connect bounds must be representable as epoch milliseconds; use
  `MAX_HEALTH_CONNECT_EPOCH_MILLI_INSTANT` rather than `Instant.MAX`.
- Retry only recognizable rate-limit failures using the bounded exponential
  policy in `HealthConnectReadRetry.kt`.
- Reject repeated page tokens instead of looping forever.

## Conversion And Stage Mapping

External records are converted before analysis. Preserve source record ID,
source package/device metadata, recording method, last-modified time, and
client-record audit fields in `ImportedSleepRecord`, not `SleepRecord`.

Health Connect stages map at import time:

- awake, in-bed, and out-of-bed -> Wake
- deep -> Deep
- REM -> REM
- light, sleeping, and unknown -> Light

If stage intervals are absent, asleep minutes fall back to session duration and
details must report that stage data is unavailable. Stage intervals must be
clipped, normalized, and non-overlapping before entering the domain model.

The four-hour main-sleep threshold applies to the resolved sleep episode, not
blindly to each provider copy.

## Deduplication And Analysis Semantics

`HealthConnectUiState.records` and `analysisRecords` intentionally have
different meanings; preserve both:

- Exact source identity uses Health Connect source record ID, falling back to a
  stable generated log ID.
- Exact duplicates select a deterministic canonical record, preferring better
  specific/usable stage coverage, duration, automatic recording, modification
  time, and stable audit tie-breakers.
- Sessions overlapping at least 80% of the shorter session collapse to one
  display record.
- Any overlapping sessions form one consolidated analysis episode. The episode
  spans the union, resolves stage conflicts deterministically, recalculates the
  score, and determines `isMainSleep` for its display members.
- Display records retain a provider-quality canonical session; analysis records
  prevent duplicated providers or split sessions from overweighting algorithms.

Do not replace this with `distinctBy`, use display records for analysis, or
discard audit metadata before canonicalization.

## File Import And Export

- Decoder detection is content-based and must resolve to exactly one supported
  format.
- Supported inputs: Fitbit API / Takeout JSON, Google Health API JSON, Plees
  Tracker CSV, and versioned Dark Hour Health Connect JSON.
- Dark Hour's web export has two shapes and both must stay importable. Raw
  Google Health API data points are identified by a `name`/`dataPointName`
  resource name plus a nested `sleep.interval` (`dataPoints:list` carries
  `dataSource`; `dataPoints:reconcile` carries none). Parsed records
  (`durationMs` plus `stageData`) are identified by the Fitbit decoder.
- Google Health timestamps resolve as absolute instants when they carry a zone.
  Zone-less wall-clock strings must resolve against the paired protobuf
  `*UtcOffset` duration on the interval and on each stage, never guessed from
  the device zone. Parsed-record exports carry `startTimeOffsetMinutes` and
  `endTimeOffsetMinutes` (preferred over timestamp-derived offsets since
  timestamps are UTC); older exports without them must keep decoding as before.
- Preserve distinct start and end zone offsets across DST transitions, falling
  back to the recorded start offset when only one is present.
- Malformed records can be skipped while valid records in the same file commit;
  preserve bounded, actionable issue summaries.
- Formats without explicit offsets (such as offset-less Fitbit timestamps or
  Plees Tracker CSV timestamps where applicable) use the device fallback zone
  and report fallback usage in the import result.
- Imports use stable client record IDs/versions so re-imports are idempotent.
- On supported platforms, compare with existing Health Connect records before
  committing and report already-present records separately from failures.
- Exports let the user choose a date range and source packages, preserving
  source metadata needed for audit and round-tripping. Treat the exported JSON
  schema as versioned external data; add compatibility handling or an explicit
  schema-version decision before changing it.
- If export writing fails, clean up the partially created document when safe.

## Verification

Cover the applicable cases:

- empty, one-record, paged, and long-history reads
- default, custom, and entire-history permission paths
- provider absent, install, update, setup, denial, and connected states
- rate-limit retry exhaustion and repeated page tokens
- each supported file format (including Plees Tracker CSV) and malformed inputs
- timezone fallback and DST boundaries, including both Dark Hour web export
  shapes with and without recorded offsets
- re-import/idempotency and existing-record detection
- exact duplicates, mostly overlapping display duplicates, and partially
  overlapping analysis episodes
- conflicting/missing stage data and source-quality canonical selection
- export filtering, schema round-trip, cancellation, and write failure
- Android 9–13 history-capable production behavior versus the debug fallback
