# Kalman sleep-timing estimator

## Scope

`unwrapped-kalman-v1` (and the experimental change-detection variant
`adaptive-kalman-v1`) estimate a retrospective trajectory of habitual sleep
timing from wearable sleep sessions. Their main latent variable is the midpoint
of a selected daily sleep episode. The displayed night interval is therefore a
description of inferred sleep timing, not a direct measurement of circadian
phase, DLMO, CBT minimum, melatonin secretion, or sleep propensity. The
relationship between sleep timing and biological night is an assumption to
validate.

The estimator is pure Kotlin/JVM under `core/.../circadian/adaptive/` backed by
the unwrapped filter/RTS smoother primitive in `core/.../circadian/kalman/`.
Android and Health Connect are deliberately outside that boundary.

## Data flow

```text
Health Connect SleepSessionRecord
  -> Android import and source/audit envelope
  -> core SleepRecord
  -> optional app-level nap exclusion
  -> one weighted anchor per local sleep date
  -> unwrapped Kalman filter and RTS backward smoother
  -> daily midpoint, tau, confidence, and night interval
  -> actogram overlay and statistics
```

### Health Connect input and import reduction

The app reads Health Connect `SleepSessionRecord` start and end instants,
optional start/end UTC offsets, optional stage intervals, and source metadata.
Source identity, package, device, deduplication, and audit information remain
in the Android layer and are not supplied to the estimator.

Each session is converted to `SleepRecord`: absolute start/end, duration,
`dateOfSleep` from session start in its recorded local offset, offsets, sleep
and wake minutes, optional stage totals, a derived quality score, and a
main-sleep flag. Main sleep means at least four hours in bed. Stage data are
for rendering and details; individual stage intervals are not algorithm input.
If stages are absent, session duration is used as asleep time.

The quality score is an app-defined 0–1 regression-style score, not a Health
Connect field and not a validated circadian quantity. It uses a duration-shaped
term, deep-plus-REM minutes when available (otherwise an imputed fraction of
asleep time), and wake fraction. Its weights were fitted to historical Fitbit
records with known quality scores. Portability across vendors is consequently
an empirical question.

## Segmentation and anchors

Records separated by more than 14 `dateOfSleep` days form independent
segments. The app draws the intervening dates as a gap and does not infer a
trajectory across them. Only the latest segment is forecast.

Within a segment, there is at most one anchor per local sleep date. For a
candidate with quality `q` and duration `h` hours:

```text
w = q * clamp((h - 4) / 3, 0, 1).
```

Candidates with `w < 0.05` are discarded. If the app has been configured to
include non-main sleep, its remaining weight is multiplied by 0.15. The
largest-weight candidate on each date is retained. Thus the estimator sees one
daily timing observation; split sleep, stage sequences, and other within-day
structure are intentionally discarded.

The anchor observation is session midpoint in continuous hours from the first
analysis midnight:

```text
y_i = (start_i + duration_i / 2 - first local midnight) / 1 hour.
```

This representation is unwrapped: a clock time near 01:00 may be represented
as 25:00 or 49:00 when that is the branch nearest the inferred trajectory.
This avoids an artificial discontinuity at midnight.

## State-space model

The daily state is

```text
x_t = [p_t, d_t]^T,
```

where `p_t` is unwrapped sleep midpoint in hours and `d_t` is midpoint drift
in hours per calendar day. Displayed local period is `tau_t = 24 h + d_t`.
The transition is a local linear trend:

```text
x_(t+1) = [[1, 1], [0, 1]] x_t + epsilon_t.
```

Phase advances by current drift; drift follows a random walk. The tunable
initial drift prior (`drift_prior`) and process phase/drift variances are
loaded from `circadian-algorithm-parameters.tsv` (tuned defaults: `drift_prior`
= `+0.52 h/day`, i.e., `24.52 h` initial local period; `phase_variance` =
`0.50`, `drift_variance` = `0.0001`). Initial phase and drift variances are
4 h² and 1 (h/day)². `adaptive-kalman-v1` builds on the same state-space
analyzer and adds transition detection (`AdaptiveKalmanTransitionDetection.kt`)
that temporarily inflates process variance across abrupt regime shifts.

An anchor observes phase only:

```text
y_t = p_t + eta_t.
R_t = measurement_variance / max(w, 10^-6) h².
```

`w` is the anchor weight above and `measurement_variance` comes from
`circadian-algorithm-parameters.tsv` (tuned default `9.77 h²`), so low-quality
anchors have high measurement variance and weak influence. Before updating, the
midpoint is shifted by an integer multiple of 24 h to the branch nearest the
prediction:

```text
y*_t = y_t + 24 h * round((p_pred - y_t) / 24 h).
```

Innovations greater than six configured standard deviations are rejected.
Accepted observations use the standard scalar Kalman update. The model predicts
through dates without anchors.

After the forward pass, a Rauch–Tung–Striebel backward smoother uses later
observations to refine earlier phase and drift. The historical overlay is thus
a retrospective smoother, not a real-time estimator. A prospective evaluation
must assess the forward filter separately.

Following RTS smoothing, `runAdaptiveSmoother` (`AdaptiveKalmanStateSpace.kt`)
assimilates a trailing recent-trend observation (`AdaptiveKalmanRecentSlope.kt`):
a recency-weighted 30-day line fit estimates recent drift, and a robust 14-day
fit estimates endpoint phase. The terminal drift observation updates the
endpoint and forecast trajectory, while the endpoint phase correction is blended
smoothly over the trailing correction window to avoid a step artifact at the
data boundary.

For display, `AdaptiveKalmanAnalyzer.kt` reduces midpoint modulo 24 h and
reports `localTau = 24.0 + state.drift` without clamping to 22–27 h (unlike
CSF). The reported `globalTau` is the mean `localTau` across observed, non-gap
days.

## Night-window duration

Phase and window duration are separate. The interval is centred on inferred
midpoint; duration is estimated from selected anchor records with a Gaussian
calendar-day kernel. With the current default `sigma = 30` days:

```text
duration_t = sum_i exp(-0.5 * ((i - t) / sigma)^2) * duration_i
             / sum_i exp(-0.5 * ((i - t) / sigma)^2).
```

Only anchors within three sigma contribute. When none are in support, such as
after a long gap or for a distant forecast, the segment mean duration is used.
The displayed interval is `midpoint_t ± duration_t / 2`.

The debug control `Duration smoothing` ranges from 3 to 60 days. Smaller sigma
follows local duration changes; larger sigma resists a short period of poor or
restricted sleep while following sustained changes. Duration smoothing does
not alter the phase-state filter.

## Confidence and opacity

Observed raw confidence is `1 / (1 + phase variance)`. Forecast confidence
starts at 0.5 and decays exponentially by 0.1 per forecast day, with a floor
of 0.1. These values are internal diagnostics, not calibrated probabilities,
credible-interval coverage, or probabilities of biological night.

For actogram opacity only, each analysis run rescales confidence so mean
observed raw confidence maps to 0.60. This preserves relative high/low days
within a run while avoiding systematic opacity differences caused only by
different confidence scales. The details panel retains raw confidence.

## Assumptions and limitations

- Selected sleep midpoint is an adequate proxy for a relevant circadian timing
  variable in the target population.
- A local linear trend with Gaussian process and measurement errors adequately
  describes the midpoint trajectory.
- The derived quality score expresses observation reliability across Health
  Connect sources.
- One selected record per date does not discard critical nap, split-sleep,
  shift-work, or voluntary scheduling information.
- Time offsets, travel, daylight-saving changes, and source timestamp
  conventions do not create false drift.
- The 14-day segmentation rule is appropriate for the intended population.

The covariance has a conventional statistical interpretation only if these
assumptions hold. Anchor selection, innovation gating, segmentation, period
bounds, and duration fallback are engineering choices rather than a complete
generative chronobiological model.

## Validation and replacement work

Validation should compare inferred unwrapped midpoint and daily drift with
external references: serial DLMO where possible, carefully collected sleep
logs, actigraphy, light exposure, work schedules, and potentially CBT or
melatonin measures. Use participant-level held-out evaluation and report phase
error, tau/drift error, missing-data robustness, midnight/travel failures,
nap and split-sleep failures, and uncertainty calibration. Evaluate the
forward filter and retrospective smoother separately.

A replacement can preserve the existing boundary—`SleepRecord` values in,
daily circadian windows out—while using another observation model. Examples
include a hierarchical model with participant-specific priors, a latent phase
model driven by light and behavior, separate main-sleep and nap emissions, or
a model that distinguishes biological phase from voluntary sleep scheduling.
Such work needs additional inputs or explicit assumptions because the current
estimator receives only sleep-session timing and derived session quality.

## Code map

- `app/.../data/HealthConnectSleepImport.kt`: Health Connect conversion
- `core/.../model/SleepRecord.kt`, `SleepScore.kt`: core record and quality
- `core/.../circadian/WeightedMidpointAnchors.kt`: daily anchor selection
- `core/.../circadian/kalman/UnwrappedKalmanTrend.kt`: filter and RTS smoother primitive
- `core/.../circadian/adaptive/AdaptiveKalmanAnalyzer.kt`,
  `AdaptiveKalmanStateSpace.kt`, `AdaptiveKalmanRecentSlope.kt`,
  `AdaptiveKalmanTransitionDetection.kt`: daily output construction, recent-slope
  forecast, and optional change detection
- `core/.../circadian/DurationSmoothing.kt`: displayed duration smoothing
- `core/.../circadian/OverlayConfidenceNormalization.kt`: cross-algorithm opacity normalization
- `core/.../resources/.../circadian-algorithm-parameters.tsv`: tunable defaults and bounds
