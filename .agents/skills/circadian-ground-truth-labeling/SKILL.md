---
name: circadian-ground-truth-labeling
version: "1.2.0"
description: Label Dark Hour Health Connect sleep JSON exports in /data with disciplined, algorithm-free circadian ground-truth companion files (*.ground-truth.json) using visual actograms and structured daily tables.
---

# Circadian Ground-Truth Labeling (v1.2.0)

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
    "skillVersion": "1.2.0",
    "model": "<specific model name and reasoning effort, e.g. Gemini 2.5 Pro (High)>",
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
  - `skillVersion`: Exact `version` from this skill's frontmatter (currently `"1.2.0"`).
  - `model`: **Specific model name and reasoning effort** when supplied by the harness/environment (preferring a human-readable release name like `"Gemini 2.5 Pro (High)"` or `"Claude Opus 4.6 (High)"` when known, or the exact harness-provided model string + effort level if no public release name is given). Never write a vague family-only string like `"Gemini"` or `"Claude"`, and **never guess or fabricate** a model version or reasoning effort: if running inside a subagent where the harness does not expose the active model selection, use the model/effort explicitly passed by the parent prompt, or leave `"unknown"` and note it in your final message so the caller can populate it accurately.
  - `createdAt`: ISO date (`"YYYY-MM-DD"`) or ISO-8601 timestamp when the file was produced/updated.
- `midpointHour`: **Unwrapped biological-night midpoint hour** on `date` (`0.0` = local `00:00` of `date`; `+24.0` per full forward free-running revolution; `-24.0` per full backward revolution).
  - Example: a sleep from `2026-07-01 21:00` to `2026-07-02 05:00` has clock midpoint `01:00` on `2026-07-02` (`1.0`, or `25.0`, `49.0`, ... depending on revolution count).
- `controlPoints`: Must have strictly ascending `date` values (at least 2 points). Place points to track the **smooth underlying biological night (Process C)** while accurately tracking **relative-coordination curvature** across each cycle:
  - **Target spacing (the sweet spot):** **~2–3 control points per 24h revolution (~10–20 days apart)** during free-running drift. Typically anchor once in each cycle's **consolidated morning/early-day band** and once in its **consolidated evening/night band**.
  - **Avoid over-fitting (<10 days):** Do not place points 2–7 days apart to chase noisy individual nights or weekend recovery sleeps.
  - **Avoid under-fitting (>25 days across a curving cycle):** Do not draw a single straight 30–40 day chord across a whole revolution when morning/midday drift is genuinely slower (`+0.4–0.6 h/d`) and evening/night drift is faster (`+1.1–1.4 h/d`) — a single straight chord will cut across the wave and miss 1–2 week consolidated sleep bands by 3–5 hours.
- `nightDurationHours`: Optional per control point (defaults to `defaultNightDurationHours`, usually `8.0`). Only override when habitual biological-night duration genuinely shifts for weeks.
- `confidence`:
  - `"high"`: Clear consolidated main sleep band and unambiguous trajectory.
  - `"medium"`: Alarm-truncated sleep, mild fragmentation, or smoothly bridged daytime work-window crossings where the macro trajectory is clear but local phase has ±1–2h uncertainty.
  - `"low"`: Heavy fragmentation, biphasic split, rapid phase jump, or sparse/noisy nights.
- `regimes`: Optional intervals with `kind` in `free_running | entrained | alarm_truncated | biphasic | transition | ambiguous | gap`.
  - Set `kind: "gap"` and `scorable: false` for multi-day missing-data stretches (omits daily overlay rows cleanly).
  - Tag genuine multi-day biphasic/fragmented crossings (`kind: "biphasic"` or `"ambiguous"`, `scorable: false` when phase is truly unobservable) rather than leaving 90%+ of a noisy history as undifferentiated `high` confidence.

## Chronobiological Labeling Rubric

1. **Smooth biological continuity + relative coordination (neither sawtooth nor rigid chord):**
   - Intrinsic human circadian period ($\tau$) changes gradually across weeks. In non-24 rhythms, **relative coordination** (PRC modulation by solar light and social schedule) naturally slows drift somewhat when biological night sits in solar night/morning (`~+0.4–0.7 h/day`) and speeds it up when biological night sweeps through evening/night (`~+1.0–1.4 h/day`).
   - Capture that broad, gentle curvature with ~2–3 control points per revolution (~10–20 days apart) so the ribbon stays centered on **every sustained consolidated ≥6h sleep band** (within ~1h visually).
   - **No sawtooth staircasing:** Never create alternating `slow plateau (+0.1–0.4 h/d)` → `catch-up sprint (+1.7–2.2 h/d)` → `slow plateau` corners over 3–7 day spans. If you need a `+1.8–2.1 h/d` sprint to reconnect with consolidated sleep, smooth the preceding segment.
   - Any segment exceeding `+1.8 h/day` or `< -0.8 h/day` requires strong multi-day consolidated evidence and an explicit `note`.
2. **Distinguish mild morning alarm walls from full daytime work-window masking:**
   - **Mild morning alarm truncation:** Weekday sleeps end sharply at a vertical wall (e.g., `08:00–09:00`) while sleep onset drifts slowly and consolidated morning sleeps stay clearly centered around `04:00–10:00` (`alarm_truncated`). Anchor smoothly through the true band (accounting for the truncated right edge using weekend extensions), rather than letting a 35-day chord fly 4 hours to the right into empty afternoon space.
   - **Full daytime work-window crossing (`09:00–18:00`):** When biological night sweeps across daytime work hours, weekdays split into pre-work morning sleep (`04:00–09:00`) and post-work evening sleep (`18:00–23:00`), while weekend recovery sleeps may start early (`05:00–16:00`) due to sleep debt.
   - **Rule for daytime crossings:** Bridge smoothly from the last consolidated pre-crossing morning band to the first consolidated post-crossing evening/night band without a sharp `+2.0 h/day` catch-up kink. Record a `regime` (`biphasic` or `alarm_truncated`, or `ambiguous` with `scorable: false` if chaotic) and use `medium`/`low` confidence where local phase is masked.
   - Only label a genuine multi-week hold/entrainment (`drift ≈ 0..0.3 h/d`) when the consolidated band genuinely stays held across ≥ 2–3 weeks without requiring an unphysical catch-up sprint afterward.
3. **Separate core biological night from compensatory naps:** Short `<3h` daytime sessions opposite the main diagonal are usually homeostatic recovery naps, not phase jumps.
4. **Use sleep stages as secondary cues (not gospel):**
   - Late biological night (near CBTmin) typically carries higher REM density (`R%`, magenta top sub-band).
   - Homeostatic recovery naps and early-night sleep carry heavier Deep sleep (`D%`, navy bottom sub-band).
   - High Wake % (`W%`, yellow center line, e.g., >30% wake) signals poor/restless sleep that should carry less weight.
5. **Preserve correct branching across high-uncertainty periods:** When sleep temporarily stalls or splits against a weekday wall, verify from the macro overview and the consolidated sleep *after* the split whether the rhythm continued forward (free-running) or genuinely reversed/entrained. Never let local noise flip the revolution count.
6. **DST transitions:** When `annotationZone` observes DST, local wall clock shifts by ±1h twice per year. Expect sleep bars to shift by ~1h on those dates if biological time stayed continuous; keep control points aligned with local wall clock in `annotationZone` without introducing spurious steep kinks around DST dates.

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
Read `overview.png` visually to count full revolutions across each year, identify genuine multi-week entrainments vs. continuous non-24 diagonals, and establish starting unwrapped hour anchors for chunk seams.

### 3. Label in Overlapping 90–120 Day Chunks
Advance across the export in ~90–120 day chunks (shrink to 60 days only for genuinely complex stretches) with **14-day overlap** between consecutive chunks:

```sh
uv run tools/ground_truth/gt_tool.py chunk data/<export>.json \
  --start YYYY-MM-DD --days 90 \
  --out-png build/reports/gt-work/chunk_01.png \
  --out-txt build/reports/gt-work/chunk_01.txt
```

For each chunk:
1. Read **both** the rendered PNG (for 2D diagonals, relative-coordination curvature, weekday walls, and splits) and the text table (for exact local hours, duration, midpoint, score, and W/R/D%).
2. Anchor control points primarily on **consolidated, unmasked sleep stretches** (~10–20 days apart, ~2–3 per revolution), capturing real gentle curvature without chasing single-night scatter.
3. **Mandatory visual self-verification pass:** Re-render the same chunk with `--gt`:
   ```sh
   uv run tools/ground_truth/gt_tool.py chunk data/<export>.json \
     --start YYYY-MM-DD --days 90 \
     --gt data/<export>.ground-truth.json \
     --out-png build/reports/gt-work/chunk_01_check.png
   ```
   Inspect `chunk_01_check.png`. Specifically check for BOTH failure modes:
   - **Under-fitting:** Any multi-day stretch of consolidated ≥6h blue sleep bars sitting >2h off-center from the orange ribbon (e.g., straight chord flying into empty space across relative-coordination curvature).
   - **Over-fitting:** Sawtooth bends (vertical stall → sharp `+1.9 h/day` sprint) or tightly spaced (<10d) points chasing weekend recovery noise.

### 4. Validate & Macro-Check Full History
```sh
uv run tools/ground_truth/gt_tool.py validate data/<export>.ground-truth.json
uv run tools/ground_truth/gt_tool.py overview data/<export>.json \
  --gt data/<export>.ground-truth.json \
  --out build/reports/gt-work/overview_check.png
```
Resolve all validation errors and **audit BOTH sides of `validate` output**:
- **Smoothness:** `medianSpanDays` (ideally ~10–20d), `shortSpanSlopeKinksGeq10`, `sawtoothReversals`, and high-drift sprints (`> 1.8 h/day`).
- **Consolidated-sleep fit:** `consolidatedSleepFit` (`|signedMeanHours| <= 0.5h`, `absMedianHours <= 1.2h`, and **zero sustained bias clusters** where ≥4 consolidated sleeps all sit >2.25h off to one side).
- **Provenance:** specific `metadata.model` with reasoning effort when known.

Refine any flagged stretches visually until `validate` is clean and `overview_check.png` tracks every consolidated sleep band across all years.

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
