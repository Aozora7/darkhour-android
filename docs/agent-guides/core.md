# Core Module

## Boundary

`:core` is pure Kotlin/JVM. Keep AndroidX, Compose, Health Connect, Android
resources, and platform lifecycle types out of this module. Algorithms operate
on Dark Hour domain models such as `SleepRecord` and return UI-neutral results.
All calculations must remain deterministic and JVM-testable.

## Domain Models

- `SleepRecord` contains aggregate sleep fields, optional aggregate stages,
  detailed stage intervals (`stageData`), zone offsets, main-sleep
  classification, and the calculated `0..1` quality score used throughout the
  app.
- Preserve absolute instants and offsets. Do not reconstruct source timestamps
  from row-relative or display-local approximations.
- Keep sleep-score behavior in `SleepScore.kt` with focused tests. Changes can
  affect import canonicalization, stats, colors, and details simultaneously.
- `Periodogram.kt` follows the web implementation and its synthetic tests.

## Circadian Algorithm Architecture

`CircadianAlgorithmRegistry` is the central catalog and execution boundary.

- Stable algorithm IDs are persisted and exposed to developer tooling; do not
  rename them casually:
  - `csf-v1` (production default; `circadian/csf/`, retains intentional parity
    with the web implementation)
  - `circular-ssm-v1` (`circadian/circular/`, 2D circular-phase / switching-drift
    HMM forward-backward smoother with robust mixture likelihood and local
    midpoint-date anchoring)
  - `unwrapped-kalman-v1` (`circadian/adaptive/` backed by
    `circadian/kalman/UnwrappedKalmanTrend.kt`, without change detection)
  - `adaptive-kalman-v1` (`circadian/adaptive/`, adding experimental change
    detection)
- Every implementation returns the common `CircadianAnalysis` model and
  identifies its algorithm ID.
- Parameter metadata and typed-config construction belong beside registry
  definitions so generic UI and evaluation tooling remain algorithm-neutral.
- `CircadianAlgorithmRegistry.analyze()` normalizes overlay confidence across
  algorithms (`OverlayConfidenceNormalization.kt`). Preserve native confidence
  for diagnostics and details; use normalized `overlayConfidence` only for
  comparable overlay opacity.
- Shared primitives (`WeightedMidpointAnchors.kt`, `Segments.kt`,
  `DurationSmoothing.kt`, `kalman/UnwrappedKalmanTrend.kt`) must remain free of
  UI or Android knowledge.

The production parameter source is:

`core/src/main/resources/one/aozora/darkhour/core/circadian/circadian-algorithm-parameters.tsv`

Keep parameter keys stable because developer overrides and evaluation tools use
them. Validate bounds, precision, and parsing when changing the resource.

For detailed model math and evaluation methodology, see
[csf-circadian-estimation.md](../csf-circadian-estimation.md),
[kalman-circadian-estimation.md](../kalman-circadian-estimation.md), and
[circadian-ground-truth-fixtures.md](../circadian-ground-truth-fixtures.md).

## CSF Parity Contracts

Synthetic CSF tests and the original web behavior remain the reference for:

- anchor weighting and midpoint selection
- more-than-14-day segment-gap handling
- circular filtering and RTS smoothing
- edge correction, forecast confidence, and segment merging
- tau detection, including tau below 24 hours
- fragmented sleep and nap contamination
- duration smoothing and forecast continuation

Do not treat CSF parity as a reason to force other registered algorithms through
CSF-specific implementation details.

## Kalman And Transition Contracts

- Keep the state-space implementation and recent-slope forecast unwrapped in
  time; wrap only at presentation/model boundaries where required.
- Preserve deterministic handling of sparse anchors, long gaps, alarm-truncated
  sleeps, recent-tail forecasts, and abrupt entrainment transitions.
- Evaluate change-detection tuning for both false transitions and detection
  latency; a better fit on one fixture is not sufficient evidence.
- Algorithm IDs, confidence semantics, and output dates must remain comparable
  so Stats and Actogram can switch algorithms without feature-specific branches.

## Tests And Research Evaluation

Ordinary `test` runs use public synthetic and regression fixtures. Keep those
tests self-contained and suitable for clean clones and CI.

Optional private ground-truth fixtures live locally under `/data/` as pairs of
Dark Hour Health Connect sleep exports (`<name>.json`) and companion annotation
files (`<name>.ground-truth.json`), overridable via `-PgroundTruthDir=<path>`.

They contain private health information and must never be committed. Their
absence is expected and must not make the public suite fail.

Opt-in tasks (use `.\gradlew.bat` on Windows PowerShell):

```sh
./gradlew :core:groundTruthScore
./gradlew :core:groundTruthCausal
./gradlew :core:groundTruthTune
./gradlew :core:exportCircadianPredictions -PexportInput=data/<name>.json
```

- `groundTruthScore` compares registered algorithms against companion overlays.
- `groundTruthCausal` performs blocked causal forecast evaluation and writes
  reports under `core/build/reports/ground-truth-causal`.
- `groundTruthTune` searches parameter values using Gradle properties for
  reproducible experiments.
- `exportCircadianPredictions` exports `:core` estimator predictions to JSON
  for side-by-side HTML review via `tools/ground_truth/gt_tool.py html`.
- `-PtuneUpdateResource=true` deliberately rewrites production defaults in the
  TSV resource. Never enable it incidentally; inspect the resource diff and run
  its validation tests afterward.
- Manual overlays are expert timing annotations, not physiological phase
  markers. Use them for regression comparison, not clinical claims.

For algorithm changes, prefer evidence from synthetic edge cases, regression
tests, causal forecast behavior, and private ground truth when available. Keep
generated reports and private fixtures out of version control.
