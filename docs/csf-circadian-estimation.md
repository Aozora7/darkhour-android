# CSF circadian-night estimation

CSF estimates a daily **sleep-timing trajectory**, not a physiological marker of circadian phase. Its primary output is a nightly interval whose centre follows the inferred midpoint of the user's principal sleep episode. This is useful for visualizing free-running or delayed timing in longitudinal wearable data, but it must not be interpreted as DLMO, CBT minimum, or a diagnostic assay.

## Observation model

Each wearable sleep session is reduced to its midpoint. CSF selects at most one observation per `dateOfSleep`: the highest-weight candidate, where weight is sleep score times a duration ramp from 4 to 7 hours. Candidates with weight below `0.05` are discarded, and non-main sleep is reduced to 15% of its remaining weight. This deliberately makes a consolidated, high-quality main episode dominate naps and fragmented bouts.

Midpoints are measured in hours from the first local midnight and are therefore continuous rather than restricted to a clock face. For display and residual calculations, differences are circular modulo 24 hours. A measurement near 01:00 can consequently be matched to a prediction near 25:00 rather than being mistaken for a 24-hour discontinuity.

## Current production estimator

The shipped `csf-v1` path combines a forward, state-space-inspired pass with a backward smoothing pass and local Gaussian output smoothing. Its latent variables are midpoint phase and local tau, with

`midpoint[t + 1] = midpoint[t] + (tau[t] - 24 h)`.

The forward pass uses a weak configurable `tau_prior` (loaded from `circadian-algorithm-parameters.tsv`, tuned default 24.64 h), quality-scaled circular observation fusion, a 6-standard-deviation-style innovation gate, and bounds of 22–27 h. The backward pass and post-filter are intentionally heuristic: they reduce jagged local estimates and compensate for endpoint bias. An endpoint regression over recent unwrapped anchors supplies a more stable forecast trend. Duration is separately Gaussian-smoothed and applied symmetrically about the estimated midpoint to form each displayed night interval.

Records separated by more than 14 days are analysed independently. The output inserts an explicit gap rather than extrapolating across an unsupported period; only the latest segment is forecast. This isolation is important when a device is not worn or a user's schedule changes materially.

## Why it is effective in practice

The practical signal is strong: people usually place their longest, best-scored sleep near their biological night, and successive midpoints encode daily phase drift. The one-anchor-per-day rule and nap penalty prevent a cluster of low-information episodes from overwhelming that signal. Circular arithmetic prevents an artificial midnight discontinuity. Robust gating and segment boundaries prevent individual outliers and long missing periods from becoming inferred drift. Finally, smoothing uses future observations when available, which is appropriate for retrospective actograms.

These choices make CSF a robust descriptive model of habitual sleep timing. Its accuracy will be highest when sleep is consolidated and wearable scoring is reliable; it will be weaker during shift work, severe insomnia, intentional sleep restriction, recurrent split sleep, or systematic wearable misclassification. Confidence is an internal model-quality indicator, not a calibrated probability of circadian phase accuracy.

## Mathematical baseline and registry comparison

`circadian/kalman/UnwrappedKalmanTrend.kt` provides the linear-Gaussian local-linear-trend primitive used by the registered `unwrapped-kalman-v1` and `adaptive-kalman-v1` algorithms under `circadian/adaptive/`:

`x[t] = [midpoint[t], daily drift[t]]`, with `x[t+1] = [[1, 1], [0, 1]] x[t] + process noise` and `y[t] = midpoint[t] + observation noise`.

An observed clock time is first put on the 24-hour branch nearest the prediction, then updated with the standard scalar Kalman equations and a Rauch–Tung–Striebel backward pass. Anchor weight maps inversely to measurement variance; the same innovation gate remains. This gives the covariance and smoother an unambiguous statistical interpretation that the production heuristic deliberately does not claim.

The Kalman paths are registered in `CircadianAlgorithmRegistry` alongside `csf-v1` (which remains the production default) and can be compared interactively in debug builds via `CircadianDeveloperSheet` or offline via `:core:groundTruthScore` and `:core:groundTruthCausal`. Before replacing CSF as the production default, compare candidates against external references (for example serial DLMO or carefully phenotyped actograms), using participant-level held-out validation, error in inferred midpoint and drift, calibrated uncertainty, robustness to missingness, and clinically relevant failure modes. Synthetic tests can establish arithmetic and regression behavior; they cannot establish circadian validity.
