# Circadian Ground-Truth Fixtures

`GroundTruthFixtures` can optionally load manually annotated sleep-timing
fixtures from:

`core/src/test/resources/circadian/ground_truth/`

These fixtures typically contain private health information and must never be
committed. They are excluded from normal `test` resources in
`core/build.gradle.kts`. If you place local fixtures in this directory, exclude
`core/src/test/resources/circadian/ground_truth/` locally (for example in
`.git/info/exclude`).

## Directory Schema

A manifest file plus three tab-separated files per dataset:

- `datasets.tsv`: header `id\tannotationZone`, mapping each dataset ID to the
  IANA time zone ID in which its manual overlay was authored (for example
  `UTC` or a regional zone). This annotation zone is intentionally distinct from
  any unknown source-device time zone: raw sleep timestamps retain their exact
  instant, while `GroundTruthFixtures` supplies the annotation zone's
  historical offset so the local-date phase origin matches the clock used when
  drawing the overlay rather than UTC.
- `<id>.sleep.tsv`: one session per row with 10 tab-separated columns:
  `dateOfSleep`, `startTime`, `endTime`, `durationMs`, `durationHours`,
  `efficiency`, `minutesAsleep`, `minutesAwake`, `isMainSleep`, and
  `sleepScore` (empty when absent). Provider log IDs, stage summaries, and
  stage intervals are intentionally excluded because circadian estimators
  consume session-level timing only.
- `<id>.overlay.tsv`: manually drawn daily night intervals with 3 tab-separated
  columns: `date`, `nightStartHour`, and `nightEndHour`. Endpoints remain
  unwrapped hours, matching the web project's scorer.
- `<id>.control-points.tsv`: manually placed unwrapped midpoint control points
  with 2 tab-separated columns: `date` and `midpointHour`, retained for audit
  and alternate interpolation experiments.

## Evaluation Harness

- `GroundTruthFixtures` loads available datasets into `SleepRecord` values,
  assigning fixture-local log IDs and annotation-zone historical offsets.
- `scoreAgainstGroundTruth` ports the core metrics from the original web
  project's scorer: circular phase error (mean, median, p90), signed bias,
  day-to-day drift agreement, aggregate and rolling tau difference, divergence
  streaks, first/last 7-day edge error, drift-boundary penalty, phase/tau
  consistency, and regime-transition scoring.
- `GroundTruthAlgorithm` adapts each registered estimator (`csf-v1`,
  `unwrapped-kalman-v1`, and `adaptive-kalman-v1`) to return
  `GroundTruthPredictionDay` values without coupling evaluation to app UI
  models.

Run the opt-in Gradle tasks to compare or tune registered algorithms against
local fixtures:

- `:core:groundTruthScore`
- `:core:groundTruthCausal`
- `:core:groundTruthTune`

## Scope And CI Behavior

The manual overlay is an expert visual annotation of habitual sleep timing, not
a physiological phase marker. It is suited to regression comparisons between
estimators; it is not a substitute for DLMO/CBT-min validation or a universal
acceptance threshold.

Private ground-truth resources are excluded from normal `test` runs in
`core/build.gradle.kts`, and the runners handle a missing `datasets.tsv`
cleanly, so clean clones and CI run the public synthetic and unit suite without
requiring private fixtures.
