# Circular state-space circadian-night estimation (`circular-ssm-v1`)

## Overview

`circular-ssm-v1` is a pure Kotlin/JVM 2D circular-phase / switching-drift
hidden Markov filter-smoother under `core/.../circadian/circular/`. Like `csf-v1`
and the Kalman estimators, it estimates a descriptive daily sleep-timing
trajectory (`CircadianDay` intervals) from wearable sleep records rather than a
physiological phase marker such as DLMO or CBT minimum.

It was designed specifically to address four failure modes observed in greedy
single-branch circular filters (`csf-v1`, `unwrapped-kalman-v1`) across long
free-running, alternating DSPD/N24, and scalloped relative-coordination
histories:

1. **Irreversible 24-hour branch slips:** Single-hypothesis unwrapping
   (`resolveAmbiguity`) commits greedily to the nearest 24h branch on each step.
   When a sleeper transitions from slow DSPD (`~0.1 h/day`) into a rapid
   scalloped breakout (`+1.8–2.5 h/day`), a sluggish single-branch filter lags
   past 12 hours, wraps backward, and drops an entire revolution. Maintaining
   the full joint posterior `P(phase_t, drift_t | y_{1:T})` over the circle
   keeps all branches simultaneously alive until subsequent sleeps resolve them.
2. **DST fixed-offset and pre-midnight start-date bias:** Anchors are indexed
   on each sleep session's own **local midpoint calendar date** using each
   record's own UTC offset, eliminating both the `+1.0 h` winter DST bias from
   anchoring to a single initial offset and the `-1 day` row shift for sleeps
   starting before midnight whose midpoints fall after midnight.
3. **Outliers and split/biphasic sleep:** Each day assimilates all valid
   anchors (`weight >= 0.05`) through a bounded Gaussian-plus-uniform circular
   mixture likelihood (`outlier_prob`), preventing single 5–10 h outliers or
   secondary naps from derailing phase or velocity without hard gating cliffs.
4. **Regime switches and multi-horizon forecasts:** Drift dynamics combine
   small daily local diffusion (`drift_diffusion`) with a small probability of
   switching regimes (`regime_jump`) across entrained (`~0 h/day`), free-running
   N24 (`~0.3–1.2 h/day`), fast scalloped sweeps (`~1.2–2.6 h/day`), and
   phase-advance (`< 0 h/day`) states.

## State space and inference

- **Phase grid:** `M = 48` circular bins (`0.5 h` spacing over `[0, 24)`). Daily
  output phase is the continuous circular mean `atan2(S, C)` of the smoothed
  posterior marginal, avoiding bin quantization; circular resultant length
  `R_t = sqrt(C^2 + S^2)` provides the native concentration confidence.
- **Drift grid:** `K = 22` values spanning `-1.6` to `+2.6 h/day` in `0.2 h/day`
  steps.
- **Transition complexity:** Both drift evolution (tridiagonal local diffusion +
  rank-1 regime switch) and circular phase evolution (precomputed sub-bin
  Gaussian shift-and-blur kernels) run in `O(M * K)` per day, allowing exact
  forward-backward smoothing across multi-year histories in tens of
  milliseconds on JVM/Android.
- **Causal edge and forecast (`t > T`):** At the newest-data boundary `t = T`,
  the smoothed posterior equals the exact causal filtered posterior `alpha_T`
  with no post-filter endpoint shrinkage. Forecasts start smoothly from
  `(phase_T, drift_T)` and exponentially relax non-entrained or transient
  high-speed drifts toward a blend (`forecast_history_blend`) of the sustainable
  edge drift and the participant's trailing 90-day causal median drift, while
  locking flat when posterior entrainment probability (`|d| <= 0.25 h/day`) is
  high.

## Parameters (`circadian-algorithm-parameters.tsv`)

| Key | Default | Range | Role |
|---|---|---|---|
| `obs_sigma` | `2.25 h` | `0.80..4.00` | Inlier observation spread at unit anchor weight |
| `phase_sigma` | `0.55 h/d` | `0.15..1.20` | Daily circular phase process spread |
| `drift_diffusion` | `0.004` | `0.0005..0.150` | Daily probability of stepping to an adjacent drift bin |
| `regime_jump` | `0.0040` | `0.0005..0.0500` | Daily probability of jumping to the regime drift prior |
| `outlier_prob` | `0.10` | `0.01..0.25` | Uniform circular outlier mixture floor |
| `forecast_history_blend` | `0.72` | `0.00..1.00` | Long-horizon blend toward trailing 90-day median drift when non-entrained |
| `duration_smoothing_sigma` | `30 d` | `3..60` | Shared Gaussian calendar-day duration smoothing |

## Code map

- `core/.../circadian/circular/CircularSsmModels.kt`: config, state, and `CircularSsmAnalysis`
- `core/.../circadian/circular/CircularSsmAnchors.kt`: local-offset midpoint-date multi-sleep anchor extraction
- `core/.../circadian/circular/CircularSsmInference.kt`: 2D circular HMM forward-backward smoother and causal forecast
- `core/.../circadian/circular/CircularSsmAnalyzer.kt`: segmentation, gap handling, duration smoothing, and `CircadianDay` output
