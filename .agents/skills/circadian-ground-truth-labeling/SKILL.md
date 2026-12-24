---
name: circadian-ground-truth-labeling
version: "1.3.0"
description: Label Dark Hour Health Connect sleep JSON exports in /data with disciplined, algorithm-free circadian ground-truth companion files (*.ground-truth.json) using visual actograms and structured daily tables.
---

# Circadian Ground-Truth Labeling (v1.3.0)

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
    "skillVersion": "1.3.0",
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

- `annotationZone`: Use the export's `zoneId` (e.g., `"Europe/Riga"`, or `"UTC"` for neutral local-clock exports whose real-world time zone is unknown).
- `metadata`: Provenance block — always populate all three fields when producing or updating a companion file:
  - `skillVersion`: Exact `version` from this skill's frontmatter (currently `"1.3.0"`).
  - `model`: **Specific model name and reasoning effort** when supplied by the harness/environment (preferring a human-readable release name like `"Gemini 2.5 Pro (High)"` or `"Claude Opus 4.6 (High)"` when known, or the exact harness-provided model string + effort level if no public release name is given). Never write a vague family-only string like `"Gemini"` or `"Claude"`, and **never guess or fabricate** a model version or reasoning effort: if running inside a subagent where the harness does not expose the active model selection, use the model/effort explicitly passed by the parent prompt, or leave `"unknown"` and note it in your final message so the caller can populate it accurately.
  - `createdAt`: ISO date (`"YYYY-MM-DD"`) or ISO-8601 timestamp when the file was produced/updated.
- `midpointHour`: **Unwrapped biological-night midpoint hour** on `date` (`0.0` = local `00:00` of `date`; `+24.0` per full forward free-running revolution; `-24.0` per full backward revolution).
  - Example: a sleep from `2026-07-01 21:00` to `2026-07-02 05:00` has clock midpoint `01:00` on `2026-07-02` (`1.0`, or `25.0`, `49.0`, ... depending on revolution count).
- `defaultNightDurationHours`: Match the individual's habitual consolidated sleep length (check `gt_tool.py info` median duration — e.g., `8.0` for typical sleepers, `8.5` or `9.0` for consistent long sleepers). Override per control point with `nightDurationHours` only when habitual biological-night duration genuinely shifts for weeks.
- `controlPoints`: Must have strictly ascending `date` values (at least 2 points). Place points to track the **smooth underlying biological night (Process C)** across whichever rhythm regime is active:
  - **Steady free-running N24:** **~2–3 control points per 24h revolution (~10–20 days apart)**, anchoring on each cycle's consolidated morning/early-day band and consolidated evening/night band so relative-coordination curvature is tracked without chord under-fitting (>25d straight chords) or sawtooth over-fitting (<10d noise chasing).
  - **Sustained entrained / DSPD stretches (months at `drift ≈ 0.0 h/day`):** Control points may be **30–90 days apart** during genuinely stable vertical bands; only add interior points where habitual phase actually shifts (e.g., gradual seasonal drift, phase-advance pullback, or entry/exit of a regime transition).
  - **Abrupt N24 ↔ DSPD boundaries & consolidated scalloped sweeps:** Closer spacing (`5–9 days`) IS justified at a sharp, empirically clear regime corner (such as exiting a 3-week DSPD band into a 6-day consolidated evening sweep), provided consecutive consolidated sleeps directly establish the corner.
- `confidence`:
  - `"high"`: Clear consolidated main sleep band and unambiguous trajectory.
  - `"medium"`: Alarm-truncated sleep, mild fragmentation, or smoothly bridged daytime work-window crossings where the macro trajectory is clear but local phase has ±1–2h uncertainty.
  - `"low"`: Heavy fragmentation, biphasic split, rapid phase jump, or sparse/noisy nights.
- `regimes`: Optional intervals with `kind` in `free_running | entrained | alarm_truncated | biphasic | transition | ambiguous | gap`.
  - Set `kind: "gap"` and `scorable: false` for multi-day missing-data stretches (omits daily overlay rows cleanly).
  - Tag genuine multi-day biphasic/fragmented crossings or chaotic all-nighter resets (`kind: "biphasic"` or `"ambiguous"`, `scorable: false` when phase or revolution count is truly unobservable) rather than inventing false precision or leaving messy stretches as `high` confidence.

## Chronobiological Labeling Rubric

1. **Distinguish rhythm regimes instead of assuming constant forward N24:**
   Real long-term sleep histories often **alternate** between distinct regimes:
   - **Continuous N24 free-running (`+0.3` to `+1.5 h/day`):** Capture gentle relative-coordination curvature (slower in solar night/morning `~+0.4–0.7 h/d`, faster across evening/night `~+1.0–1.4 h/d`) with ~2–3 points per revolution (~10–20d apart).
   - **Entrained / DSPD (`-0.2` to `+0.2 h/day` for weeks or months):** Vertical sleep band (often `02:00–12:00` or `04:00–14:00`). Do **not** force artificial forward drift or fake revolutions during entrained stretches.
   - **Modest phase advances (negative drift, `-0.2` to `-0.8 h/day`):** During DSPD or partial entrainment, sleep can genuinely move earlier by several hours over 1–3 weeks without wrapping a full 24h cycle. Label the true negative drift rather than forcing a `+20h` forward revolution.
   - **Scalloped / extreme relative-coordination sweeps (common in alternating N24/DSPD):** A genuine multi-week slow DSPD band (`+0.1–0.3 h/d` of consolidated unmasked 8–10h sleeps) can break out into a **rapid, consolidated, unmasked 5–8 day evening/night sweep (`+1.8–2.5 h/day`)** before re-entering DSPD. Distinguish this sharply from behavioral masking sawtooths:
     - **Valid scalloped sweep:** Both the slow band *and* the fast evening sweep are formed by **consecutive consolidated unmasked sleeps** (no weekday alarm wall forcing split sleep). Place clean regime-boundary points at the breakout and re-entry and document in `note`.
     - **Invalid behavioral sawtooth:** Repeated 3–6 day `slow → +2.0 h/d sprint → slow` corners caused by pinning vertically to weekend recovery sleeps during a weekday work-window split. Smooth across those crossings instead!
2. **Distinguish mild morning alarm walls from full daytime work-window masking:**
   - **Mild morning alarm truncation:** Weekday sleeps end sharply at a vertical wall (e.g., `08:00–09:00`) while sleep onset drifts slowly and consolidated morning sleeps stay clearly centered around `04:00–10:00` (`alarm_truncated`). Anchor smoothly through the true band (accounting for the truncated right edge using weekend extensions), rather than letting a 35-day chord fly 4 hours into empty afternoon space.
   - **Full daytime work-window crossing (`09:00–18:00`):** When biological night sweeps across daytime work hours, weekdays split into pre-work morning sleep (`04:00–09:00`) and post-work evening sleep (`18:00–23:00`), while weekend recovery sleeps may start early (`05:00–16:00`) due to sleep debt. Bridge smoothly from the last consolidated pre-crossing morning band to the first consolidated post-crossing evening/night band, record a `regime`, and use `medium`/`low` confidence where local phase is masked.
3. **Handle all-nighters, marathon rebound sleeps (>14h), and chaotic resets carefully:**
   - A single skipped night (30–40h wake) followed by a **14–23h rebound marathon sleep** reflects extreme homeostatic exhaustion (Process S), NOT an instantaneous 8-hour circadian phase jump. If sleep returns to the prior band 1–2 days later, ignore the single-day marathon outlier rather than bending the curve to hit it.
   - If repeated all-nighters or chronotherapy attempts trigger a chaotic 1–2 week stretch where forward revolution (+1 rev) vs. phase-advance pullback (0 rev) is genuinely ambiguous, inspect the consolidated band before and after to choose the cleaner trajectory AND mark the chaotic interval `kind: "ambiguous", scorable: false` with `confidence: "low"` so algorithm scoring isn't distorted by unobservable phase.
4. **Handle multi-day missing-data gaps cleanly:**
   - For gaps of **≥ 4 consecutive missing days**, add a `regime` with `kind: "gap", scorable: false` covering the missing dates (strictly between the last observed day before the gap and the first observed day after it), and anchor control points at the observed days bracketing the gap.
   - Choose the unwrapped revolution count across a long gap (e.g., 10–15 days) using the pre-gap and post-gap rhythm state (near `0h` shift if entrained DSPD on both sides; extrapolated forward drift if actively free-running N24 on both sides) and document the assumption in `note`.
5. **Separate core biological night from compensatory naps:** Short `<3h` daytime sessions opposite the main band are usually homeostatic recovery naps, not phase jumps.
6. **Use sleep stages as secondary cues (not gospel):**
   - Late biological night (near CBTmin) typically carries higher REM density (`R%`, magenta top sub-band).
   - Homeostatic recovery naps and early-night sleep carry heavier Deep sleep (`D%`, navy bottom sub-band).
   - High Wake % (`W%`, yellow center line, e.g., >30% wake) signals poor/restless sleep that should carry less weight.
   - Note that older Fitbit classic sessions may report generic `asleep`/`light` stages without REM/Deep breakdown; rely on session timing and continuity when detailed stages are absent.
7. **Preserve correct branching across high-uncertainty periods:** Verify from the macro overview and the consolidated sleep *after* a split or gap whether the rhythm completed a forward revolution, stayed entrained, or pulled back. Never let local noise flip the revolution count silently.
8. **DST & neutral-UTC exports:**
   - When `annotationZone` is a regional IANA zone (e.g., `"Europe/Riga"`), local wall clock shifts by ±1h on DST dates; keep control points aligned with local wall clock without introducing artificial kinks.
   - When `annotationZone` is `"UTC"` for converted local-time exports with an unknown real-world timezone, the export carries no offset changes, but the donor's sleep data may still exhibit unmarked ±1h shifts on their local DST dates — treat those smoothly as gentle wall-clock alignment rather than sudden phase kinks.

## Step-by-Step Workflow

Use scratch/temporary output paths under `build/reports/gt-work/` (git-ignored; never commit generated PNGs or HTML reports).

### 1. Inspect Export Summary
```sh
uv run tools/ground_truth/gt_tool.py info data/<export>.json
```
Check date span, timezone (`zoneId`), consolidated session count, median sleep duration (to choose `defaultNightDurationHours`), and multi-day gaps (`gaps3DaysPlus`).

### 2. Map Macro Regimes & Revolutions
```sh
uv run tools/ground_truth/gt_tool.py overview data/<export>.json --out build/reports/gt-work/overview.png
```
Read `overview.png` visually to map every major regime across the full history (continuous N24 vs. scalloped N24 vs. multi-month entrained DSPD vs. multi-day gaps), count revolutions across each N24 stretch, and establish starting unwrapped hour anchors for chunk seams.

### 3. Label in Overlapping 90–120 Day Chunks
Advance across the export in ~90–120 day chunks (shrink to 60 days for dense transitions or chaotic stretches) with **14-day overlap** between consecutive chunks:

```sh
uv run tools/ground_truth/gt_tool.py chunk data/<export>.json \
  --start YYYY-MM-DD --days 90 \
  --out-png build/reports/gt-work/chunk_01.png \
  --out-txt build/reports/gt-work/chunk_01.txt
```

For each chunk:
1. Read **both** the rendered PNG (for 2D diagonals, DSPD walls, scalloped sweeps, all-nighter marathons, and splits) and the text table (for exact local hours, duration, midpoint, score, and W/R/D%).
2. Anchor control points on **consolidated, unmasked sleep stretches** (matching regime cadence: ~10–20d in N24, 30–90d in steady DSPD, clean corners at genuine abrupt regime boundaries or scalloped sweeps, and bracketing multi-day gaps).
3. **Mandatory visual self-verification pass:** Re-render the same chunk with `--gt`:
   ```sh
   uv run tools/ground_truth/gt_tool.py chunk data/<export>.json \
     --start YYYY-MM-DD --days 90 \
     --gt data/<export>.ground-truth.json \
     --out-png build/reports/gt-work/chunk_01_check.png
   ```
   Inspect `chunk_01_check.png`. Specifically check for:
   - **Under-fitting:** Any multi-day stretch of consolidated 6–12h blue sleep bars sitting >2h off-center from the orange ribbon (e.g., straight chord flying into empty space across relative-coordination curvature).
   - **Over-fitting:** Behavioral masking sawtooths (chasing weekend debt-recovery sleeps or single-day >14h marathon rebounds).
   - **Wrong branching:** Fake +24h revolutions during entrained DSPD pullbacks, or missed revolutions across scalloped evening sweeps / multi-day gaps.

### 4. Validate & Macro-Check Full History
```sh
uv run tools/ground_truth/gt_tool.py validate data/<export>.ground-truth.json
uv run tools/ground_truth/gt_tool.py overview data/<export>.json \
  --gt data/<export>.ground-truth.json \
  --out build/reports/gt-work/overview_check.png
```
Resolve all validation errors and **audit BOTH sides of `validate` output**:
- **Smoothness:** `medianSpanDays`, `shortSpanSlopeKinksGeq10`, `sawtoothReversals`, and high-drift sprints (`> 1.8 h/day` — acceptable only when documented and backed by consecutive consolidated sleeps in a genuine scalloped sweep).
- **Consolidated-sleep fit (`6–12h` sleeps):** `consolidatedSleepFit` (`|signedMeanHours| <= 0.5h`, `absMedianHours <= 1.2h`, and **zero sustained bias clusters** where ≥4 consolidated sleeps all sit >2.25h off to one side).
- **Provenance:** specific `metadata.model` with reasoning effort when known (never fabricated).

Refine any flagged stretches visually until `validate` is clean (or every remaining warning is an explicitly verified, documented scalloped sweep) and `overview_check.png` tracks every consolidated sleep band across all years.

### 5. Generate Human Review Report (After Labeling Is Complete)
Optionally export `:core` algorithm predictions for side-by-side comparison and generate the interactive HTML viewer:
```sh
./gradlew :core:exportCircadianPredictions "-PexportInput=data/<export>.json"
uv run tools/ground_truth/gt_tool.py html data/<export>.json \
  --gt data/<export>.ground-truth.json \
  --predictions core/build/reports/circadian-predictions/<export>.predictions.json \
  --out build/reports/gt-review/<export>.review.html
```
Share the path to `<export>.review.html` so the user can visually inspect the labels alongside sleep stages and current algorithm overlays.
