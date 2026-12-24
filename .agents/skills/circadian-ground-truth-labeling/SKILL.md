---
name: circadian-ground-truth-labeling
version: "1.0.0"
description: Label Dark Hour Health Connect sleep JSON exports in /data with disciplined, algorithm-free circadian ground-truth companion files (*.ground-truth.json) using visual actograms and structured daily tables.
---

# Circadian Ground-Truth Labeling (v1.0.0)

Use this skill when inspecting a Dark Hour Health Connect sleep export in `/data/*.json` and creating or refining its companion ground-truth file (`<stem>.ground-truth.json`).

Bump `version` in the frontmatter and heading whenever the labeling rubric, schema expectations, or workflow changes meaningfully so companion files record which revision produced them.

## Non-Negotiable Independence Rule

- **Never run `:core` circadian estimators** (`csf-v1`, `unwrapped-kalman-v1`, `adaptive-kalman-v1`, `:core:exportCircadianPredictions`, `:core:groundTruthScore`, etc.) or inspect algorithm predictions **before** labeling is finished.
- Label solely from raw sleep data rendered by `tools/ground_truth/gt_tool.py` (`info`, `overview`, `chunk`, `validate`) and chronobiological reasoning.
- Only run `:core:exportCircadianPredictions` and `gt_tool.py html --predictions ...` **after** the companion file is saved and validated, to produce a review report for the human.

## Companion File Format

For an export `data/<name>.json`, write `data/<name>.ground-truth.json`:

```json
{
  "format": "one.aozora.darkhour.ground-truth",
  "schemaVersion": 1,
  "sourceFile": "<name>.json",
  "annotationZone": "Europe/Riga",
  "interpolation": "linear",
  "defaultNightDurationHours": 8.0,
  "metadata": {
    "skillVersion": "1.0.0",
    "model": "<human-readable model name>",
    "createdAt": "YYYY-MM-DD"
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
      "note": "Weekday 09:00 wake wall with weekend release to 11:30-13:45"
    }
  ]
}
```

### Coordinate & Schema Conventions

- `annotationZone`: Use the export's `zoneId` (typically local wall-clock IANA zone like `"Europe/Riga"`).
- `metadata`: Provenance block — always populate all three fields when producing or updating a companion file:
  - `skillVersion`: Exact `version` from this skill's frontmatter (currently `"1.0.0"`).
  - `model`: Human-readable name of the model that produced the labels.
  - `createdAt`: ISO date (`"YYYY-MM-DD"`) or ISO-8601 timestamp when the file was produced/updated.
- `midpointHour`: **Unwrapped biological-night midpoint hour** on `date` (`0.0` = local `00:00` of `date`; `+24.0` per full forward free-running revolution; `-24.0` per full backward revolution).
  - Example: a sleep from `2026-07-01 21:00` to `2026-07-02 05:00` has clock midpoint `01:00` on `2026-07-02` (`1.0`, or `25.0`, `49.0`, ... depending on revolution count).
- `controlPoints`: Must have strictly ascending `date` values (at least 2 points). Place points at real slope/regime bends, start/end boundaries, and clean anchor points every ~10–30 days during steady drift — avoid placing jittery day-to-day points that chase single noisy nights.
- `nightDurationHours`: Optional per control point (defaults to `defaultNightDurationHours`, usually `8.0`). Only override when habitual biological-night duration genuinely shifts for weeks.
- `confidence`:
  - `"high"`: Clear consolidated main sleep band and unambiguous trajectory.
  - `"medium"`: Alarm-truncated sleep, mild fragmentation, or minor timing scatter where the band is still clearly trackable.
  - `"low"`: Heavy fragmentation, biphasic split, rapid phase jump, or sparse/noisy nights.
- `regimes`: Optional intervals with `kind` in `free_running | entrained | alarm_truncated | biphasic | transition | ambiguous | gap`.
  - Set `kind: "gap"` and `scorable: false` for multi-day missing-data stretches (omits daily overlay rows cleanly).
  - Set `scorable: false` on genuinely unidentifiable `ambiguous` stretches so algorithm scoring does not penalize estimators for guessing an unobservable phase.

## Chronobiological Labeling Rubric

1. **Physiological continuity first:** Human circadian phase does not teleport overnight. Typical free-running drift is `0.0` to `+1.5 h/day` (occasionally up to `+2.0 h/day`, or mildly negative `-0.5` to `0.0 h/day`). If a segment exceeds `+2.5` or `-1.5 h/day`, inspect closely for a missed cycle, biphasic split, or behavioral phase shift, and document the reason in `note`.
2. **Distinguish weekday alarm walls from true entrainment:** Check the weekend gutter tinting (`Sat`/`Sun`). A sharp vertical wake-up cutoff on weekdays (e.g., 08:00–09:00) paired with late weekend extensions and afternoon recovery naps indicates `alarm_truncated` sleep, not true phase stability — anchor the biological night more heavily on free weekend sleeps and onset drift.
3. **Separate core biological night from compensatory naps:** Short `<3h` daytime sessions opposite the main diagonal are usually homeostatic recovery naps, not phase jumps.
4. **Use sleep stages as secondary cues (not gospel):**
   - Late biological night (near CBTmin) typically carries higher REM density (`R%`, magenta top sub-band).
   - Homeostatic recovery naps and early-night sleep carry heavier Deep sleep (`D%`, navy bottom sub-band).
   - High Wake % (`W%`, yellow center line, e.g., >30% wake) signals poor/restless sleep that should carry less weight.
5. **Respect genuine ambiguity:** During chaotic biphasic transitions, keep the trajectory smooth across the transition rather than zig-zagging between morning and evening fragments, mark points `confidence: "low"`, and tag truly unidentifiable stretches `kind: "ambiguous", scorable: false`.
6. **DST transitions:** When `annotationZone` observes DST, local wall clock shifts by ±1h twice per year. Expect sleep bars to shift by ~1h on those dates if biological time stayed continuous; keep control points aligned with local wall clock in `annotationZone`.

## Step-by-Step Workflow

Use scratch/temporary output paths under `build/reports/gt-work/` (git-ignored; never commit generated PNGs or HTML reports).

### 1. Inspect Export Summary
```sh
uv run tools/ground_truth/gt_tool.py info data/<export>.json
```
Check date span, timezone, consolidated session count, and any multi-day gaps (`gaps3DaysPlus`).

### 2. Map Macro Regimes & Revolutions
```sh
uv run tools/ground_truth/gt_tool.py overview data/<export>.json --out build/reports/gt-work/overview.png
```
Read `overview.png` visually to count full revolutions across each year and plan chunk boundaries. Decide the starting unwrapped hour (`0..24`) for the first control point so unwrapped hours stay continuous end-to-end.

### 3. Label in Overlapping 90–120 Day Chunks
Advance across the export in ~90-day chunks (up to 120 days for ultra-clean free-running stretches; shrink to 45–60 days for messy stretches) with **14-day overlap** between consecutive chunks:

```sh
uv run tools/ground_truth/gt_tool.py chunk data/<export>.json \
  --start YYYY-MM-DD --days 90 \
  --out-png build/reports/gt-work/chunk_01.png \
  --out-txt build/reports/gt-work/chunk_01.txt
```

For each chunk:
1. Read **both** the rendered PNG (for 2D diagonals, weekday walls, and splits) and the text table (for exact local hours, duration, midpoint, score, and W/R/D%).
2. Append/update control points and regimes in `data/<export>.ground-truth.json`, maintaining exact unwrapped hour continuity across the 14-day overlap from the previous chunk.
3. **Mandatory visual self-verification pass:** Re-render the same chunk with `--gt`:
   ```sh
   uv run tools/ground_truth/gt_tool.py chunk data/<export>.json \
     --start YYYY-MM-DD --days 90 \
     --gt data/<export>.ground-truth.json \
     --out-png build/reports/gt-work/chunk_01_check.png
   ```
   Inspect `chunk_01_check.png`. Fix any visible 0.5–1.5h bias, unnatural kinks, or misaligned transitions before moving to the next chunk.

### 4. Validate & Macro-Check Full History
```sh
uv run tools/ground_truth/gt_tool.py validate data/<export>.ground-truth.json
uv run tools/ground_truth/gt_tool.py overview data/<export>.json \
  --gt data/<export>.ground-truth.json \
  --out build/reports/gt-work/overview_check.png
```
Resolve all validation errors and review every warning (extreme drifts, overlapping regimes, uncovered edges). Inspect `overview_check.png` to verify global seam continuity across all years.

### 5. Generate Human Review Report (After Labeling Is Complete)
Optionally export `:core` algorithm predictions for side-by-side comparison and generate the interactive HTML viewer:
```sh
./gradlew :core:exportCircadianPredictions -PexportInput=data/<export>.json
uv run tools/ground_truth/gt_tool.py html data/<export>.json \
  --gt data/<export>.ground-truth.json \
  --predictions core/build/reports/circadian-predictions/<export>.predictions.json \
  --out build/reports/gt-review/<export>.review.html
```
Share the path to `<export>.review.html` so the user can visually inspect the labels alongside sleep stages and current algorithm overlays.
