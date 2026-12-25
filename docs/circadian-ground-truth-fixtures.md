# Circadian Ground-Truth Fixtures

`GroundTruthFixtures` loads optional private sleep-timing ground-truth datasets
from `/data` (overridable via `-PgroundTruthDir=<path>`).

Each dataset consists of a Dark Hour Health Connect sleep export JSON paired
with a companion ground-truth JSON file:

- `data/<name>.json` — versioned Health Connect export (`format =
  "one.aozora.darkhour.health-connect.sleep"`, `schemaVersion = 1`)
- `data/<name>.ground-truth.json` — companion ground-truth annotations (`format
  = "one.aozora.darkhour.ground-truth"`, `schemaVersion = 1`)

These files contain private health information and must never be committed
(`/data/` is excluded locally via `.git/info/exclude`). Their absence is
expected in clean clones and CI, and normal `:core:test` runs never require
private data.

## Companion File Schema

```json
{
  "format": "one.aozora.darkhour.ground-truth",
  "schemaVersion": 1,
  "sourceFile": "darkhour-health-connect-sleep-2026-12-24.json",
  "annotationZone": "Europe/Riga",
  "interpolation": "linear",
  "defaultNightDurationHours": 8.0,
  "metadata": {
    "skillVersion": "1.0.0",
    "model": "Gemini 2.5 Pro",
    "createdAt": "2026-12-24"
  },
  "controlPoints": [
    {
      "date": "2026-07-01",
      "midpointHour": 25.0,
      "nightDurationHours": 8.0,
      "confidence": "high",
      "note": "Consolidated night sleep ~21:00-05:00"
    }
  ],
  "regimes": [
    {
      "startDate": "2026-07-14",
      "endDate": "2026-08-05",
      "kind": "alarm_truncated",
      "scorable": true,
      "note": "Weekday 09:00 wake wall with weekend release"
    }
  ]
}
```

- `sourceFile`: relative filename of the paired Health Connect JSON export.
- `annotationZone`: IANA time zone ID (or fixed offset) defining the clock
  coordinate frame in which `midpointHour` values were authored.
- `interpolation`: currently `"linear"` — piecewise-linear interpolation
  between consecutive control points, matching regime-transition slope scoring.
- `defaultNightDurationHours`: default biological-night width (hours, `2..16`,
  default `8.0`) when a control point omits `nightDurationHours`.
- `metadata`: provenance block recording `skillVersion` (from
  `.agents/skills/circadian-ground-truth-labeling/SKILL.md`), `model` (specific
  model name/version and reasoning effort when known, e.g. `"Gemini 2.5 Pro
  (High)"`), and `createdAt` (ISO date `YYYY-MM-DD` or ISO-8601 timestamp when
  the file was produced). Displayed in the HTML inspector and checked by
  `gt_tool.py validate` alongside smoothness diagnostics (control-point spacing,
  high-drift sprints, short-span slope kinks, and sawtooth reversals) and
  algorithm-free consolidated-sleep fit diagnostics (signed bias, median/p90
  residual vs normal 6–12h sleeps, and sustained multi-day misses).
- `controlPoints`: strictly ascending dates with unwrapped `midpointHour`,
  optional `nightDurationHours`, `confidence` (`high` | `medium` | `low`), and
  optional `note`.
- `regimes`: optional dated spans with `kind` (`free_running`, `entrained`,
  `alarm_truncated`, `biphasic`, `transition`, `ambiguous`, `gap`), `scorable`
  boolean, and optional `note`.
  - `gap` regimes must have `scorable: false` and omit daily overlay rows.
  - Non-gap regimes with `scorable: false` remain visible in visual review
    tools while being excluded from `:core` error, tau-divergence, transition,
    and causal forecast metrics.

## Inspection, Labeling & Review Tooling

The Python toolkit under `tools/ground_truth/` (run via `uv`) is deliberately
**algorithm-free** during inspection and labeling so ground truth is never
influenced by current `:core` estimators:

```sh
# Export stats (span, consolidated duplicates, offsets, gaps)
uv run tools/ground_truth/gt_tool.py info data/<name>.json

# Multi-year double-plotted overview PNG
uv run tools/ground_truth/gt_tool.py overview data/<name>.json \
  --out build/reports/gt-work/overview.png

# Detailed 90-day double-plotted PNG + compact daily session table
uv run tools/ground_truth/gt_tool.py chunk data/<name>.json \
  --start 2026-07-01 --days 90 \
  --out-png build/reports/gt-work/q3.png \
  --out-txt build/reports/gt-work/q3.txt

# Validate companion JSON schema, coverage, and chronobiological drift bounds
uv run tools/ground_truth/gt_tool.py validate data/<name>.ground-truth.json
```

For human review after labeling, generate predictions and interactive HTML
reports for every export in `data/` in one command:

```sh
uv run tools/ground_truth/render_reviews.py
```

Or run a single file manually:

```sh
./gradlew :core:exportCircadianPredictions -PexportInput=data/<name>.json

uv run tools/ground_truth/gt_tool.py html data/<name>.json \
  --gt data/<name>.ground-truth.json \
  --predictions core/build/reports/circadian-predictions/<name>.predictions.json \
  --out build/reports/gt-review/<name>.review.html
```

Static tall PNG strips are also available via `gt_tool.py strip-png`.

For agent-assisted labeling workflow and chronobiological criteria, see the
project skill `.agents/skills/circadian-ground-truth-labeling/SKILL.md`.

## Evaluation Harness

- `HealthConnectExportLoader` loads Dark Hour Health Connect JSON exports in
  pure JVM tests, mirroring `:app`'s stage mapping, sleep-score calculation,
  and overlap consolidation/deduplication.
- `GroundTruthFixtures` discovers `*.ground-truth.json` files in `/data` (or
  `-PgroundTruthDir=`), pairs each with its `sourceFile`, and deterministically
  expands daily `GroundTruthOverlayDay` intervals.
- `scoreAgainstGroundTruth`, `scoreTauDivergence`, `scoreRegimeTransitions`,
  and `scoreCausalForecastWindow` score registered estimators (`csf-v1`,
  `circular-ssm-v1`) on scorable overlay days.

Run the opt-in Gradle tasks to compare or tune registered algorithms against
local `/data` companions:

- `:core:groundTruthScore`
- `:core:groundTruthCausal`
- `:core:groundTruthTune`
- `:core:exportCircadianPredictions`

## Scope And CI Behavior

Ground-truth overlays are expert visual/chronobiological annotations of
habitual sleep timing, not physiological DLMO/CBT-min phase markers. Use them
for regression comparisons across estimators alongside synthetic and causal
tests, not clinical claims.

Normal `./gradlew test` runs use only public synthetic and unit tests and pass
without any files in `/data`.
