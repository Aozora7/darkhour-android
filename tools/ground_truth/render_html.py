"""Self-contained interactive HTML5 Canvas actogram viewer for inspecting ground truth and algorithm overlays.

Zero external CDN dependencies. Handles multi-year (1,500+ day) histories smoothly
via virtualized viewport rendering. Read-only inspection by design.
"""

from __future__ import annotations

from datetime import date, timedelta
import html
import json
import math
from pathlib import Path

from companion import CompanionGroundTruth, expand_overlay
from sleep_export import (
    LoadedSleepExport,
    day_bounds,
    index_sessions_by_local_date,
    parse_zone,
    project_sessions_on_day,
)


def compute_periodogram(
    export: LoadedSleepExport,
    min_period: float = 23.0,
    max_period: float = 26.0,
    step: float = 0.01,
) -> dict | None:
    """Port of `:core` `Periodogram.kt` so HTML review reports display an exact periodogram."""
    sorted_sessions = sorted(export.sessions, key=lambda s: s.start)
    if not sorted_sessions:
        return None
    first_tz = parse_zone(sorted_sessions[0].start_offset_str)
    first_date = sorted_sessions[0].start.astimezone(first_tz).date()

    times: list[float] = []
    weights: list[float] = []
    day_numbers: list[int] = []
    for s in sorted_sessions:
        if not s.is_main_sleep or s.duration_hours < 4.0:
            continue
        tz = parse_zone(s.start_offset_str)
        start_local = s.start.astimezone(tz)
        sleep_date = start_local.date()
        midnight = start_local.replace(hour=0, minute=0, second=0, microsecond=0)
        mid_utc = s.start + (s.end - s.start) / 2
        mid_hour = (mid_utc - midnight).total_seconds() / 3600.0
        day_num = (sleep_date - first_date).days
        weight = (s.sleep_score or 0.0) * min(1.0, s.duration_hours / 7.0)
        day_numbers.append(day_num)
        times.append(day_num * 24.0 + mid_hour)
        weights.append(weight)

    if len(times) < 3:
        return None

    first_day = day_numbers[0]
    last_day = day_numbers[-1]
    span_days = last_day - first_day
    window_days = 120
    window_step = 30
    min_anchors = 8

    windows: list[tuple[list[int], float]] = []
    if span_days <= window_days * 1.5:
        idxs = list(range(len(times)))
        windows.append((idxs, sum(weights)))
    else:
        center = first_day + window_days // 2
        while center <= last_day - window_days // 2 + window_step:
            idxs = [i for i, d in enumerate(day_numbers) if abs(d - center) <= window_days // 2]
            if len(idxs) >= min_anchors:
                windows.append((idxs, sum(weights[i] for i in idxs)))
            center += window_step

    if not windows or any(total_w <= 0.0 for _, total_w in windows):
        return None

    eff_sizes = []
    for idxs, total_w in windows:
        sq_w = sum(weights[i] * weights[i] for i in idxs)
        eff_sizes.append((total_w * total_w / sq_w) if sq_w > 0.0 else 0.0)
    eff_sizes.sort()
    median_eff = eff_sizes[len(eff_sizes) // 2]
    if median_eff <= 0.0:
        return None

    trial_count = int(round((max_period - min_period) / step)) + 1
    periods = [min_period + i * step for i in range(trial_count)]
    two_pi = 2.0 * math.pi
    inv_win_count = 1.0 / len(windows)

    raw_power: list[float] = []
    for period in periods:
        inv_p = two_pi / period
        p_sum = 0.0
        for idxs, total_w in windows:
            sc = 0.0
            ss = 0.0
            for i in idxs:
                theta = (times[i] % period) * inv_p
                w = weights[i]
                sc += w * math.cos(theta)
                ss += w * math.sin(theta)
            c = sc / total_w
            s_val = ss / total_w
            p_sum += c * c + s_val * s_val
        raw_power.append(p_sum * inv_win_count)

    # Gaussian smooth (sigma = 3.0 steps)
    sigma = 3.0
    radius = int(math.ceil(sigma * 3.0))
    kernel = [math.exp(-0.5 * (j / sigma) ** 2) for j in range(-radius, radius + 1)]
    n_pts = len(raw_power)
    smoothed: list[float] = []
    for i in range(n_pts):
        acc = 0.0
        w_acc = 0.0
        for k_idx, j in enumerate(range(-radius, radius + 1)):
            idx = i + j
            if 0 <= idx < n_pts:
                kw = kernel[k_idx]
                acc += kw * raw_power[idx]
                w_acc += kw
        smoothed.append(acc / w_acc)

    peak_idx = max(range(n_pts), key=lambda i: smoothed[i])
    peak_period = periods[peak_idx]
    peak_power = smoothed[peak_idx]
    idx_24 = min(range(n_pts), key=lambda i: abs(periods[i] - 24.0))
    power_24h = smoothed[idx_24]
    sig_threshold = -math.log(0.01) / median_eff

    sig_periods = [periods[i] for i in range(n_pts) if smoothed[i] > sig_threshold]
    if sig_periods:
        display_min = min(sig_periods) - 0.25
        display_max = max(sig_periods) + 0.25
    else:
        display_min = peak_period - 1.0
        display_max = peak_period + 1.0
    display_min = min(display_min, 23.75)
    display_max = max(display_max, 24.25)
    if display_max - display_min < 2.0:
        center_p = (display_min + display_max) / 2.0
        display_min = center_p - 1.0
        display_max = center_p + 1.0
    display_min = max(min_period, display_min)
    display_max = min(max_period, display_max)

    return {
        "points": [[round(periods[i], 3), round(smoothed[i], 5)] for i in range(n_pts)],
        "peakPeriod": round(peak_period, 3),
        "peakPower": round(peak_power, 5),
        "significanceThreshold": round(sig_threshold, 5),
        "power24h": round(power_24h, 5),
        "displayMin": round(display_min, 2),
        "displayMax": round(display_max, 2),
        "anchorCount": len(times),
    }


def _load_predictions_files(prediction_paths: list[Path]) -> list[dict]:
    algorithms: list[dict] = []
    for pred_path in prediction_paths:
        with open(pred_path, "r", encoding="utf-8") as f:
            raw = json.load(f)
        for alg in raw.get("algorithms") or []:
            algorithms.append(
                {
                    "id": alg["id"],
                    "source": pred_path.name,
                    "globalTau": round(float(alg.get("globalTau", 24.0)), 4),
                    "globalDailyDrift": round(float(alg.get("globalDailyDrift", 0.0)), 4),
                    "days": {
                        d["date"]: {
                            "s": round(float(d["nightStartHour"]), 3),
                            "e": round(float(d["nightEndHour"]), 3),
                            "tau": round(float(d.get("localTau", 24.0)), 3),
                            "drift": round(float(d.get("localDrift", 0.0)), 3),
                            "conf": round(float(d.get("overlayConfidence", d.get("confidenceScore", 0.7))), 3),
                            "fc": bool(d.get("isForecast", False)),
                            "gap": bool(d.get("isGap", False)),
                        }
                        for d in (alg.get("days") or [])
                    },
                }
            )
    return algorithms


def build_viewer_payload(
    export: LoadedSleepExport,
    companion: CompanionGroundTruth | None = None,
    prediction_paths: list[Path] | None = None,
) -> dict:
    algorithms = _load_predictions_files(prediction_paths or [])
    by_date = index_sessions_by_local_date(export)

    overlay_days = expand_overlay(companion) if companion is not None else []
    overlay_map = {d.date: d for d in overlay_days}
    cp_map = {cp.date: cp for cp in (companion.control_points if companion else ())}

    all_dates: list[date] = []
    if export.start_date and export.end_date:
        all_dates.extend([export.start_date, export.end_date])
    if overlay_days:
        all_dates.extend([overlay_days[0].date, overlay_days[-1].date])
    for alg in algorithms:
        if alg["days"]:
            keys = sorted(alg["days"].keys())
            all_dates.extend([date.fromisoformat(keys[0]), date.fromisoformat(keys[-1])])

    if not all_dates:
        raise ValueError("No dates available to render in HTML viewer")

    first_d = min(all_dates)
    last_d = max(all_dates)
    total_days = (last_d - first_d).days + 1

    rows: list[dict] = []
    for i in range(total_days):
        d = first_d + timedelta(days=i)
        day_start, day_end, day_len_s = day_bounds(d, export.tz)
        projected = project_sessions_on_day(d, by_date.get(d, []), export.tz)
        sleeps_payload = []
        for h0, h1, s in projected:
            stage_blocks = []
            for stg in s.stages:
                if stg.end <= day_start or stg.start >= day_end:
                    continue
                sh0 = (max(stg.start, day_start) - day_start).total_seconds() / day_len_s * 24.0
                sh1 = (min(stg.end, day_end) - day_start).total_seconds() / day_len_s * 24.0
                stage_blocks.append([round(sh0, 3), round(sh1, 3), stg.level[0]])
            sleeps_payload.append(
                {
                    "h0": round(h0, 3),
                    "h1": round(h1, 3),
                    "dur": round(s.duration_hours, 2),
                    "sc": round(s.sleep_score, 2),
                    "main": s.is_main_sleep,
                    "st": s.start.astimezone(export.tz).strftime("%Y-%m-%d %H:%M"),
                    "en": s.end.astimezone(export.tz).strftime("%Y-%m-%d %H:%M"),
                    "w": s.wake_minutes,
                    "l": s.light_minutes,
                    "d": s.deep_minutes,
                    "r": s.rem_minutes,
                    "stg": stage_blocks,
                }
            )

        ov = overlay_map.get(d)
        cp = cp_map.get(d)
        active_regimes = (
            [
                {"kind": r.kind, "scorable": r.scorable, "note": r.note}
                for r in companion.regimes
                if r.contains(d)
            ]
            if companion is not None
            else []
        )

        rows.append(
            {
                "d": d.isoformat(),
                "dow": d.weekday(),  # 0=Mon..6=Sun
                "sl": sleeps_payload,
                "gt": (
                    {
                        "s": round(ov.night_start_hour, 3),
                        "e": round(ov.night_end_hour, 3),
                        "m": round(ov.midpoint_hour, 3),
                        "c": ov.confidence,
                        "sc": ov.scorable,
                    }
                    if ov is not None
                    else None
                ),
                "cp": (
                    {
                        "m": round(cp.midpoint_hour, 3),
                        "c": cp.confidence,
                        "note": cp.note,
                    }
                    if cp is not None
                    else None
                ),
                "rg": active_regimes,
            }
        )

    return {
        "meta": {
            "sourceFile": export.path.name,
            "zoneId": export.zone_id,
            "rawSessions": export.raw_session_count,
            "sessions": len(export.sessions),
            "companionFile": companion.path.name if (companion and companion.path) else None,
            "annotationZone": companion.annotation_zone if companion else None,
            "skillVersion": companion.metadata.skill_version if (companion and companion.metadata) else None,
            "model": companion.metadata.model if (companion and companion.metadata) else None,
            "createdAt": companion.metadata.created_at if (companion and companion.metadata) else None,
            "controlPoints": len(companion.control_points) if companion else 0,
            "regimes": len(companion.regimes) if companion else 0,
            "startDate": first_d.isoformat(),
            "endDate": last_d.isoformat(),
            "totalDays": total_days,
        },
        "rows": rows,
        "algorithms": algorithms,
        "periodogram": compute_periodogram(export),
    }


def render_html_viewer(
    export: LoadedSleepExport,
    out_path: Path,
    companion: CompanionGroundTruth | None = None,
    prediction_paths: list[Path] | None = None,
) -> Path:
    payload = build_viewer_payload(export, companion, prediction_paths)
    title = html.escape(f"Dark Hour Actogram Inspector — {export.path.name}")
    # Prevent accidental </script> termination inside JSON
    json_blob = json.dumps(payload, separators=(",", ":"), ensure_ascii=False).replace("</", "<\\/")

    document = _HTML_TEMPLATE.replace("__TITLE__", title).replace("__PAYLOAD_JSON__", json_blob)
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(document, encoding="utf-8")
    return out_path


_HTML_TEMPLATE = r"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>__TITLE__</title>
<style>
  :root {
    --bg: #0f1218;
    --panel: #161b24;
    --panel-border: #273041;
    --text: #e6ecf7;
    --muted: #9aa7bd;
    --accent: #68b0ff;
    --gt: #ff7a52;
    --warn: #ffbe4d;
  }
  * { box-sizing: border-box; }
  html, body {
    margin: 0;
    padding: 0;
    height: 100%;
    background: var(--bg);
    color: var(--text);
    font-family: ui-sans-serif, system-ui, -apple-system, Segoe UI, Roboto, sans-serif;
    font-size: 13px;
    overflow: hidden;
  }
  .app {
    display: flex;
    flex-direction: column;
    height: 100vh;
  }
  .toolbar {
    display: flex;
    flex-wrap: wrap;
    gap: 10px 14px;
    align-items: center;
    padding: 8px 14px;
    background: var(--panel);
    border-bottom: 1px solid var(--panel-border);
    flex: 0 0 auto;
  }
  .toolbar h1 {
    font-size: 14px;
    margin: 0;
    font-weight: 600;
    color: var(--text);
  }
  .group {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding-left: 10px;
    border-left: 1px solid var(--panel-border);
  }
  .group:first-of-type { border-left: none; padding-left: 0; }
  label { display: inline-flex; align-items: center; gap: 4px; color: var(--muted); cursor: pointer; user-select: none; }
  select, input[type="date"], button {
    background: #1f2633;
    color: var(--text);
    border: 1px solid #334055;
    border-radius: 5px;
    padding: 3px 7px;
    font-size: 12px;
  }
  button { cursor: pointer; }
  button:hover { background: #293345; }
  .pill {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    padding: 2px 7px;
    border-radius: 999px;
    background: #1d2432;
    border: 1px solid #2d384d;
    font-size: 11px;
    color: var(--text);
  }
  .swatch { width: 9px; height: 9px; border-radius: 50%; display: inline-block; }
  .metrics-bar {
    display: flex;
    flex-wrap: wrap;
    gap: 12px;
    padding: 5px 14px;
    background: #121720;
    border-bottom: 1px solid var(--panel-border);
    font-size: 12px;
    color: var(--muted);
    flex: 0 0 auto;
  }
  .metrics-bar strong { color: var(--text); font-weight: 600; }
  .workspace {
    display: flex;
    flex: 1 1 auto;
    min-height: 0;
  }
  .charts-dock {
    display: flex;
    gap: 10px;
    height: 224px;
    flex: 0 0 224px;
    padding: 8px 12px;
    background: #121720;
    border-top: 1px solid var(--panel-border);
  }
  .charts-dock.hidden { display: none; }
  .chart-panel {
    background: #0f131b;
    border: 1px solid var(--panel-border);
    border-radius: 7px;
    display: flex;
    flex-direction: column;
    min-width: 0;
    overflow: hidden;
  }
  .chart-panel.tau-panel { flex: 2.2 1 0; }
  .chart-panel.pgram-panel { flex: 1 1 0; }
  .chart-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 8px;
    padding: 5px 10px;
    border-bottom: 1px solid #1f2736;
    font-size: 11px;
    color: var(--muted);
    white-space: nowrap;
    overflow: hidden;
  }
  .chart-header strong {
    color: var(--text);
    font-size: 12px;
    font-weight: 600;
  }
  .chart-canvas-wrap {
    flex: 1 1 auto;
    position: relative;
    min-height: 0;
  }
  .chart-canvas-wrap canvas {
    display: block;
    width: 100%;
    height: 100%;
  }
  .canvas-shell {
    flex: 1 1 auto;
    position: relative;
    overflow: hidden;
    display: flex;
    flex-direction: column;
  }
  .axis-header {
    height: 30px;
    flex: 0 0 30px;
    background: #131822;
    border-bottom: 1px solid var(--panel-border);
  }
  .scroll-host {
    flex: 1 1 auto;
    overflow-y: auto;
    overflow-x: hidden;
    position: relative;
  }
  .scroll-spacer {
    width: 100%;
    position: relative;
  }
  canvas#actogram {
    position: sticky;
    top: 0;
    left: 0;
    display: block;
    width: 100%;
  }
  .inspector {
    width: 330px;
    flex: 0 0 330px;
    background: var(--panel);
    border-left: 1px solid var(--panel-border);
    padding: 12px;
    overflow-y: auto;
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .card {
    background: #11151e;
    border: 1px solid var(--panel-border);
    border-radius: 7px;
    padding: 10px;
  }
  .card h2 {
    margin: 0 0 6px 0;
    font-size: 12px;
    text-transform: uppercase;
    letter-spacing: 0.05em;
    color: var(--muted);
  }
  .kv { display: flex; justify-content: space-between; gap: 8px; margin: 3px 0; }
  .kv span:first-child { color: var(--muted); }
  .note {
    margin-top: 6px;
    padding: 6px 8px;
    border-left: 2px solid var(--gt);
    background: #1a202d;
    color: #dbe4f5;
    font-size: 12px;
    white-space: pre-wrap;
  }
  .session-item {
    padding: 5px 0;
    border-top: 1px solid #202838;
  }
  .session-item:first-child { border-top: none; padding-top: 0; }
  .badge {
    display: inline-block;
    padding: 1px 6px;
    border-radius: 4px;
    font-size: 11px;
    font-weight: 600;
    margin-right: 4px;
  }
  .b-high { background: #173a2b; color: #6ef2a8; }
  .b-medium { background: #3f3414; color: #ffd76a; }
  .b-low { background: #411a2c; color: #ff80a8; }
  .b-nonsc { background: #331e44; color: #d6a4ff; }
  .legend-row { display: flex; flex-wrap: wrap; gap: 8px; font-size: 11px; color: var(--muted); }
</style>
</head>
<body>
<div class="app">
  <div class="toolbar">
    <h1 id="titleText">Dark Hour Inspector</h1>
    <div class="group">
      <label>Row px <input id="rowHeight" type="range" min="2" max="24" value="8" /></label>
      <span id="rowHeightVal" style="min-width:28px;color:var(--muted)">8px</span>
      <select id="plotMode">
        <option value="double" selected>Double (48h)</option>
        <option value="single">Single (24h)</option>
      </select>
      <select id="orderMode">
        <option value="oldest" selected>Oldest first</option>
        <option value="newest">Newest first</option>
      </select>
      <select id="colorMode">
        <option value="duration" selected>Sleep: Duration</option>
        <option value="stages">Sleep: Stages</option>
        <option value="score">Sleep: Score</option>
      </select>
    </div>
    <div class="group" id="gtControls">
      <label><input id="showGt" type="checkbox" checked /> Ground Truth</label>
      <label><input id="showCps" type="checkbox" checked /> Control Points</label>
      <label><input id="showRegimes" type="checkbox" checked /> Regimes</label>
    </div>
    <div class="group" id="algControls"></div>
    <div class="group">
      <label><input id="showCharts" type="checkbox" checked /> Charts</label>
      <input id="jumpDate" type="date" />
      <button id="jumpBtn">Go</button>
      <button id="prevStreakBtn" style="display:none">Prev &gt;2h err</button>
      <button id="nextStreakBtn" style="display:none">Next &gt;2h err</button>
    </div>
  </div>
  <div class="metrics-bar" id="metricsBar"></div>
  <div class="workspace">
    <div class="canvas-shell">
      <canvas id="axisHeader" class="axis-header"></canvas>
      <div class="scroll-host" id="scrollHost">
        <div class="scroll-spacer" id="scrollSpacer">
          <canvas id="actogram"></canvas>
        </div>
      </div>
    </div>
    <aside class="inspector" id="inspector">
      <div class="card">
        <h2>Dataset</h2>
        <div id="datasetSummary"></div>
      </div>
      <div class="card">
        <h2>Selected / Hovered Day</h2>
        <div id="dayDetails" style="color:var(--muted)">Hover or click a row on the actogram to inspect sessions, ground truth, and algorithm predictions.</div>
      </div>
      <div class="card">
        <h2>Legend</h2>
        <div class="legend-row">
          <span><span class="swatch" style="background:#55a5ff"></span> Sleep &ge;5h</span>
          <span><span class="swatch" style="background:#41cdaf"></span> Sleep 3-5h</span>
          <span><span class="swatch" style="background:#e19b41"></span> Nap &lt;3h</span>
          <span><span class="swatch" style="background:#e16ed2"></span> REM</span>
          <span><span class="swatch" style="background:#2d5fd0"></span> Deep</span>
          <span><span class="swatch" style="background:#f2d769"></span> Wake</span>
          <span><span class="swatch" style="background:#ff7a52"></span> Ground Truth</span>
          <span><span class="swatch" style="background:#c378eb"></span> Non-scorable</span>
        </div>
      </div>
    </aside>
  </div>
  <div class="charts-dock" id="chartsDock">
    <div class="chart-panel tau-panel">
      <div class="chart-header">
        <strong>Tau Over Time</strong>
        <span id="tauReadout">Click to jump to date on actogram</span>
      </div>
      <div class="chart-canvas-wrap">
        <canvas id="tauChart"></canvas>
      </div>
    </div>
    <div class="chart-panel pgram-panel">
      <div class="chart-header">
        <strong>Periodogram</strong>
        <span id="pgramReadout"></span>
      </div>
      <div class="chart-canvas-wrap">
        <canvas id="periodogramChart"></canvas>
      </div>
    </div>
  </div>
</div>

<script id="payload" type="application/json">__PAYLOAD_JSON__</script>
<script>
(() => {
  const DATA = JSON.parse(document.getElementById("payload").textContent);
  const ALG_PALETTE = ["#38e8ff", "#a7ff4d", "#ff66d9", "#ffd166", "#ff8fab"];
  const GUTTER = 104;
  const DOW_NAMES = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

  const rows = DATA.rows;
  const rowByDate = new Map(rows.map((r, i) => [r.d, i]));
  const algEnabled = new Map(DATA.algorithms.map((a, idx) => [a.id, DATA.algorithms.length <= 2 || idx === 0]));
  const algColor = new Map(DATA.algorithms.map((a, idx) => [a.id, ALG_PALETTE[idx % ALG_PALETTE.length]]));

  let rowHeight = 8;
  let doublePlot = true;
  let newestFirst = false;
  let colorMode = "duration";
  let showGt = true;
  let showCps = true;
  let showRegimes = true;
  let showCharts = true;
  let highlightDiff = true;
  let pinnedDate = null;
  let hoveredDate = null;
  let tauHoverIdx = null;
  let pgramHoverPeriod = null;
  let streakIndex = -1;

  const axisCanvas = document.getElementById("axisHeader");
  const actCanvas = document.getElementById("actogram");
  const tauCanvas = document.getElementById("tauChart");
  const pgramCanvas = document.getElementById("periodogramChart");
  const chartsDock = document.getElementById("chartsDock");
  const tauReadout = document.getElementById("tauReadout");
  const pgramReadout = document.getElementById("pgramReadout");
  const scrollHost = document.getElementById("scrollHost");
  const scrollSpacer = document.getElementById("scrollSpacer");
  const rowHeightInput = document.getElementById("rowHeight");
  const rowHeightVal = document.getElementById("rowHeightVal");
  const jumpDateInput = document.getElementById("jumpDate");
  const metricsBar = document.getElementById("metricsBar");

  // Precompute ground-truth daily tau series (24 + daily unwrapped midpoint step)
  const gtTauSeries = new Array(rows.length).fill(null);
  for (let i = 1; i < rows.length; i++) {
    const prev = rows[i - 1].gt;
    const cur = rows[i].gt;
    if (prev && cur && prev.sc && cur.sc) {
      gtTauSeries[i] = 24.0 + (cur.m - prev.m);
    }
  }

  document.getElementById("titleText").textContent = DATA.meta.sourceFile;
  jumpDateInput.min = DATA.meta.startDate;
  jumpDateInput.max = DATA.meta.endDate;
  jumpDateInput.value = DATA.meta.startDate;

  if (!DATA.meta.companionFile) {
    document.getElementById("gtControls").style.display = "none";
  }

  // Dataset card
  const datasetRows = [
    ["Span", `${DATA.meta.startDate} → ${DATA.meta.endDate} (${DATA.meta.totalDays}d)`],
    ["Zone", DATA.meta.zoneId],
    ["Sessions", `${DATA.meta.sessions} (from ${DATA.meta.rawSessions} raw)`],
    ["Companion", DATA.meta.companionFile || "(none)"],
    ["Control points", `${DATA.meta.controlPoints} (${DATA.meta.regimes} regimes)`],
  ];
  if (DATA.meta.skillVersion) datasetRows.push(["Skill version", DATA.meta.skillVersion]);
  if (DATA.meta.model) datasetRows.push(["Labeled by", DATA.meta.model]);
  if (DATA.meta.createdAt) datasetRows.push(["Produced", DATA.meta.createdAt]);
  document.getElementById("datasetSummary").innerHTML = datasetRows
    .map(([k, v]) => `<div class="kv"><span>${k}</span><span>${v}</span></div>`).join("");

  // Algorithm toggles
  const algControls = document.getElementById("algControls");
  if (DATA.algorithms.length === 0) {
    algControls.style.display = "none";
  } else {
    DATA.algorithms.forEach((alg) => {
      const lbl = document.createElement("label");
      lbl.className = "pill";
      const cb = document.createElement("input");
      cb.type = "checkbox";
      cb.checked = algEnabled.get(alg.id);
      cb.addEventListener("change", () => {
        algEnabled.set(alg.id, cb.checked);
        updateMetricsBar();
        draw();
        drawTauChart();
      });
      const sw = document.createElement("span");
      sw.className = "swatch";
      sw.style.background = algColor.get(alg.id);
      lbl.append(cb, sw, document.createTextNode(alg.id));
      algControls.appendChild(lbl);
    });
    if (DATA.meta.companionFile) {
      const diffLbl = document.createElement("label");
      const diffCb = document.createElement("input");
      diffCb.type = "checkbox";
      diffCb.checked = highlightDiff;
      diffCb.addEventListener("change", () => {
        highlightDiff = diffCb.checked;
        draw();
      });
      diffLbl.append(diffCb, document.createTextNode("Highlight >2h err"));
      algControls.appendChild(diffLbl);
    }
  }

  function normHour(h) { return ((h % 24) + 24) % 24; }
  function signedCircErr(actual, expected) {
    let diff = normHour(actual) - normHour(expected);
    if (diff > 12) diff -= 24;
    if (diff <= -12) diff += 24;
    return diff;
  }
  function fmtHour(h) {
    const n = normHour(h);
    const hh = Math.floor(n);
    const mm = Math.round((n - hh) * 60) % 60;
    return `${String(hh).padStart(2, "0")}:${String(mm).padStart(2, "0")}`;
  }

  function computeStreaks(alg) {
    const streaks = [];
    let cur = null;
    for (const r of rows) {
      if (!r.gt || !r.gt.sc) { if (cur) { if (cur.len >= 3) streaks.push(cur); cur = null; } continue; }
      const p = alg.days[r.d];
      if (!p || p.fc || p.gap) { if (cur) { if (cur.len >= 3) streaks.push(cur); cur = null; } continue; }
      const err = Math.abs(signedCircErr((p.s + p.e) / 2, r.gt.m));
      if (err > 2.0) {
        if (!cur) cur = { start: r.d, end: r.d, len: 1, peak: err };
        else { cur.end = r.d; cur.len += 1; cur.peak = Math.max(cur.peak, err); }
      } else if (cur) {
        if (cur.len >= 3) streaks.push(cur);
        cur = null;
      }
    }
    if (cur && cur.len >= 3) streaks.push(cur);
    return streaks;
  }

  let activeStreaks = [];
  function updateMetricsBar() {
    const parts = [];
    const activeAlgs = DATA.algorithms.filter((a) => algEnabled.get(a.id));
    activeStreaks = [];
    if (!DATA.meta.companionFile) {
      parts.push(`<span>Showing <strong>${DATA.meta.totalDays}</strong> days (${DATA.meta.sessions} consolidated sleep sessions)</span>`);
      activeAlgs.forEach((a) => {
        parts.push(`<span><span class="swatch" style="background:${algColor.get(a.id)}"></span> <strong>${a.id}</strong> τ=${a.globalTau.toFixed(2)}h (${a.globalDailyDrift >= 0 ? "+" : ""}${(a.globalDailyDrift * 60).toFixed(1)}m/d)</span>`);
      });
    } else if (activeAlgs.length === 0) {
      const scorable = rows.filter((r) => r.gt && r.gt.sc).length;
      const nonSc = rows.filter((r) => r.gt && !r.gt.sc).length;
      parts.push(`<span>Ground Truth: <strong>${scorable}</strong> scorable days, <strong>${nonSc}</strong> non-scorable, <strong>${DATA.meta.controlPoints}</strong> control points</span>`);
    } else {
      activeAlgs.forEach((a, idx) => {
        const errs = [];
        for (const r of rows) {
          if (!r.gt || !r.gt.sc) continue;
          const p = a.days[r.d];
          if (!p || p.fc || p.gap) continue;
          errs.push(Math.abs(signedCircErr((p.s + p.e) / 2, r.gt.m)));
        }
        const streaks = computeStreaks(a);
        if (idx === 0) activeStreaks = streaks;
        if (errs.length > 0) {
          errs.sort((x, y) => x - y);
          const mean = errs.reduce((s, x) => s + x, 0) / errs.length;
          const med = errs[Math.floor(errs.length * 0.5)];
          const p90 = errs[Math.min(errs.length - 1, Math.floor(errs.length * 0.9))];
          parts.push(
            `<span><span class="swatch" style="background:${algColor.get(a.id)}"></span> ` +
            `<strong>${a.id}</strong> n=${errs.length} MAE=<strong>${mean.toFixed(2)}h</strong> ` +
            `med=${med.toFixed(2)}h p90=${p90.toFixed(2)}h streaks(>2h)=<strong>${streaks.length}</strong></span>`
          );
        }
      });
    }
    metricsBar.innerHTML = parts.join(" &nbsp;|&nbsp; ");
    const showNav = activeStreaks.length > 0;
    document.getElementById("prevStreakBtn").style.display = showNav ? "" : "none";
    document.getElementById("nextStreakBtn").style.display = showNav ? "" : "none";
    streakIndex = -1;
  }

  function displayIndexToChron(dispIdx) {
    return newestFirst ? rows.length - 1 - dispIdx : dispIdx;
  }
  function chronToDisplayIndex(chronIdx) {
    return newestFirst ? rows.length - 1 - chronIdx : chronIdx;
  }

  function resize() {
    const dpr = window.devicePixelRatio || 1;
    const w = scrollHost.clientWidth;
    const h = scrollHost.clientHeight;
    scrollSpacer.style.height = `${rows.length * rowHeight}px`;

    axisCanvas.width = Math.max(1, Math.floor(w * dpr));
    axisCanvas.height = Math.floor(30 * dpr);
    axisCanvas.style.width = `${w}px`;
    axisCanvas.style.height = "30px";

    actCanvas.width = Math.max(1, Math.floor(w * dpr));
    actCanvas.height = Math.max(1, Math.floor(h * dpr));
    actCanvas.style.width = `${w}px`;
    actCanvas.style.height = `${h}px`;

    if (showCharts) {
      const tw = tauCanvas.parentElement.clientWidth;
      const th = tauCanvas.parentElement.clientHeight;
      tauCanvas.width = Math.max(1, Math.floor(tw * dpr));
      tauCanvas.height = Math.max(1, Math.floor(th * dpr));

      const pw = pgramCanvas.parentElement.clientWidth;
      const ph = pgramCanvas.parentElement.clientHeight;
      pgramCanvas.width = Math.max(1, Math.floor(pw * dpr));
      pgramCanvas.height = Math.max(1, Math.floor(ph * dpr));
    }

    drawAxis();
    draw();
    if (showCharts) {
      drawTauChart();
      drawPeriodogram();
    }
  }

  function drawAxis() {
    const dpr = window.devicePixelRatio || 1;
    const ctx = axisCanvas.getContext("2d");
    const w = axisCanvas.width / dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.fillStyle = "#131822";
    ctx.fillRect(0, 0, w, 30);

    const plotW = Math.max(100, w - GUTTER - 14);
    const totalH = doublePlot ? 48 : 24;
    const step = plotW < 520 ? 4 : 2;
    ctx.font = "11px ui-monospace, SFMono-Regular, Menlo, monospace";
    ctx.fillStyle = "#9aa7bd";
    ctx.textAlign = "center";
    ctx.fillText("Date", GUTTER / 2, 19);
    for (let hr = 0; hr <= totalH; hr += step) {
      const x = GUTTER + (hr / totalH) * plotW;
      ctx.fillStyle = hr === 24 ? "#dce6f8" : "#9aa7bd";
      ctx.fillText(String(hr % 24).padStart(2, "0"), x, 19);
    }
  }

  function sleepBarColor(s) {
    if (colorMode === "score") {
      const t = Math.max(0, Math.min(1, s.sc));
      const r = Math.round(220 - 150 * t);
      const g = Math.round(90 + 135 * t);
      const b = Math.round(90 + 145 * t);
      return `rgb(${r},${g},${b})`;
    }
    if (s.dur >= 5) return "#55a5ff";
    if (s.dur >= 3) return "#41cdaf";
    return "#e19b41";
  }

  function stageColor(ch) {
    if (ch === "r") return "#e16ed2";
    if (ch === "d") return "#2d5fd0";
    if (ch === "w") return "#f2d769";
    return "#6ea8fe";
  }

  function drawNightOverlay(ctx, getTiming, rowIdx, yy, plotW, totalH, bandFill, midFill, halfCount) {
    for (let half = 0; half < halfCount; half++) {
      const curIdx = rowIdx + half;
      for (let delta = -1; delta <= 1; delta++) {
        const refIdx = curIdx + delta;
        if (refIdx < 0 || refIdx >= rows.length) continue;
        const t = getTiming(rows[refIdx]);
        if (!t) continue;
        const mid = normHour((t.s + t.e) / 2);
        const halfDur = (t.e - t.s) / 2;
        const c0 = Math.max(0, mid - halfDur + delta * 24);
        const c1 = Math.min(24, mid + halfDur + delta * 24);
        if (c1 > c0 && bandFill) {
          const x0 = GUTTER + ((half * 24 + c0) / totalH) * plotW;
          const x1 = GUTTER + ((half * 24 + c1) / totalH) * plotW;
          ctx.fillStyle = bandFill(t);
          ctx.fillRect(x0, yy, Math.max(1, x1 - x0), rowHeight);
        }
        const mc = mid + delta * 24;
        if (mc >= 0 && mc <= 24 && midFill) {
          const mx = GUTTER + ((half * 24 + mc) / totalH) * plotW;
          ctx.fillStyle = midFill(t);
          ctx.fillRect(mx - 1, yy, 2.2, rowHeight);
        }
      }
    }
  }

  function draw() {
    const dpr = window.devicePixelRatio || 1;
    const ctx = actCanvas.getContext("2d");
    const w = actCanvas.width / dpr;
    const h = actCanvas.height / dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    ctx.fillStyle = "#0f1218";
    ctx.fillRect(0, 0, w, h);

    const plotW = Math.max(100, w - GUTTER - 14);
    const totalH = doublePlot ? 48 : 24;
    const halfCount = doublePlot ? 2 : 1;
    const scrollTop = scrollHost.scrollTop;

    const firstVis = Math.max(0, Math.floor(scrollTop / rowHeight) - 1);
    const lastVis = Math.min(rows.length - 1, Math.ceil((scrollTop + h) / rowHeight) + 1);

    // Vertical gridlines
    for (let hr = 0; hr <= totalH; hr += 2) {
      const x = GUTTER + (hr / totalH) * plotW;
      ctx.fillStyle = hr === 24 ? "#5a6885" : (hr % 6 === 0 ? "#2c3445" : "#1a202c");
      ctx.fillRect(x, 0, hr === 24 ? 1.5 : 1, h);
    }

    const activeAlgs = DATA.algorithms.filter((a) => algEnabled.get(a.id));
    ctx.font = `${Math.min(11, Math.max(9, rowHeight + 1))}px ui-monospace, SFMono-Regular, Menlo, monospace`;
    ctx.textBaseline = "middle";

    const labelEvery = rowHeight >= 11 ? 1 : (rowHeight >= 6 ? 7 : 30);

    for (let disp = firstVis; disp <= lastVis; disp++) {
      const idx = displayIndexToChron(disp);
      const r = rows[idx];
      const yy = disp * rowHeight - scrollTop;

      // Weekend gutter highlight
      if (r.dow >= 5) {
        ctx.fillStyle = "#1a2130";
        ctx.fillRect(0, yy, GUTTER - 2, rowHeight);
      }

      // Regime strip on left edge of gutter
      if (showRegimes && r.rg.length > 0) {
        const reg = r.rg[0];
        ctx.fillStyle = reg.kind === "gap" ? "#555" : (!reg.scorable ? "#a864e8" : (reg.kind === "alarm_truncated" ? "#f0a542" : "#3a86ff"));
        ctx.fillRect(0, yy, 3, rowHeight);
      }

      // Highlight >2h divergence vs first active algorithm
      if (highlightDiff && r.gt && r.gt.sc && activeAlgs.length > 0) {
        const p = activeAlgs[0].days[r.d];
        if (p && !p.fc && !p.gap) {
          const err = Math.abs(signedCircErr((p.s + p.e) / 2, r.gt.m));
          if (err > 2.0) {
            ctx.fillStyle = "rgba(255, 70, 95, 0.16)";
            ctx.fillRect(GUTTER, yy, plotW, rowHeight);
          }
        }
      }

      // Hover / pinned highlight
      if (r.d === pinnedDate || r.d === hoveredDate) {
        ctx.fillStyle = r.d === pinnedDate ? "rgba(104,176,255,0.22)" : "rgba(255,255,255,0.08)";
        ctx.fillRect(0, yy, w, rowHeight);
      }

      // Date labels + month/week hairlines
      const isMonthStart = r.d.endsWith("-01");
      if (isMonthStart) {
        ctx.fillStyle = "#333e54";
        ctx.fillRect(GUTTER, yy, plotW, 1);
      }
      if (isMonthStart || (labelEvery === 1) || (labelEvery === 7 && r.dow === 0)) {
        ctx.fillStyle = isMonthStart ? "#d7e2f7" : "#8f9db7";
        ctx.textAlign = "left";
        ctx.fillText(`${r.d} ${DOW_NAMES[r.dow][0]}`, 6, yy + rowHeight / 2);
      }

      // Ground truth overlay band + midpoint
      if (showGt) {
        drawNightOverlay(
          ctx,
          (row) => row.gt,
          idx,
          yy,
          plotW,
          totalH,
          (t) => (t.sc ? "rgba(255, 118, 82, 0.24)" : "rgba(195, 120, 235, 0.22)"),
          (t) => (t.sc ? "rgba(255, 165, 75, 0.9)" : "rgba(210, 140, 245, 0.85)"),
          halfCount,
        );
      }

      // Algorithm overlays (midpoints + translucent bands)
      for (const alg of activeAlgs) {
        const baseCol = algColor.get(alg.id);
        drawNightOverlay(
          ctx,
          (row) => {
            const p = alg.days[row.d];
            return p && !p.gap ? p : null;
          },
          idx,
          yy,
          plotW,
          totalH,
          (t) => {
            ctx.globalAlpha = t.fc ? 0.08 : 0.14;
            return baseCol;
          },
          (t) => {
            ctx.globalAlpha = t.fc ? 0.5 : 0.95;
            return baseCol;
          },
          halfCount,
        );
        ctx.globalAlpha = 1.0;
      }

      // Sleep bars
      const pad = rowHeight >= 8 ? 1.5 : 0.4;
      const barH = Math.max(1.2, rowHeight - pad * 2);
      for (let half = 0; half < halfCount; half++) {
        const curIdx = idx + half;
        if (curIdx < 0 || curIdx >= rows.length) continue;
        for (const s of rows[curIdx].sl) {
          const x0 = GUTTER + ((half * 24 + s.h0) / totalH) * plotW;
          const x1 = GUTTER + ((half * 24 + s.h1) / totalH) * plotW;
          if (colorMode === "stages" && s.stg.length > 0) {
            for (const stg of s.stg) {
              const sx0 = GUTTER + ((half * 24 + stg[0]) / totalH) * plotW;
              const sx1 = GUTTER + ((half * 24 + stg[1]) / totalH) * plotW;
              ctx.fillStyle = stageColor(stg[2]);
              ctx.fillRect(sx0, yy + pad, Math.max(1, sx1 - sx0), barH);
            }
          } else {
            ctx.fillStyle = sleepBarColor(s);
            ctx.fillRect(x0, yy + pad, Math.max(1, x1 - x0), barH);
          }
        }
      }

      // Control point dots
      if (showGt && showCps) {
        for (let half = 0; half < halfCount; half++) {
          const curIdx = idx + half;
          if (curIdx < 0 || curIdx >= rows.length) continue;
          const cp = rows[curIdx].cp;
          if (!cp) continue;
          const cx = GUTTER + ((half * 24 + normHour(cp.m)) / totalH) * plotW;
          const cy = yy + rowHeight / 2;
          const rad = Math.max(2.5, Math.min(4.5, rowHeight * 0.45));
          ctx.beginPath();
          ctx.arc(cx, cy, rad, 0, Math.PI * 2);
          ctx.fillStyle = cp.c === "high" ? "#50f591" : (cp.c === "medium" ? "#ffe150" : "#ff5f91");
          ctx.fill();
          ctx.lineWidth = 1;
          ctx.strokeStyle = "#000";
          ctx.stroke();
        }
      }
    }
  }

  function renderDayDetails(dateStr) {
    const idx = rowByDate.get(dateStr);
    const box = document.getElementById("dayDetails");
    if (idx === undefined) return;
    const r = rows[idx];
    let htmlStr = `<div class="kv"><span>Date</span><strong>${r.d} (${DOW_NAMES[r.dow]})</strong></div>`;

    if (r.gt) {
      const confBadge = `<span class="badge b-${r.gt.c}">${r.gt.c}</span>`;
      const scBadge = r.gt.sc ? "" : `<span class="badge b-nonsc">non-scorable</span>`;
      htmlStr += `<div class="kv"><span>Ground Truth</span><span>${fmtHour(r.gt.s)}–${fmtHour(r.gt.e)} (mid ${fmtHour(r.gt.m)})</span></div>`;
      htmlStr += `<div class="kv"><span>Unwrapped / Conf</span><span>${r.gt.m.toFixed(2)}h &nbsp;${confBadge}${scBadge}</span></div>`;
    }
    if (r.cp) {
      htmlStr += `<div class="kv"><span>Control Point</span><strong>${r.cp.m.toFixed(2)}h (${r.cp.c})</strong></div>`;
      if (r.cp.note) htmlStr += `<div class="note">${r.cp.note}</div>`;
    }
    if (r.rg.length > 0) {
      r.rg.forEach((rg) => {
        htmlStr += `<div class="kv"><span>Regime</span><span>${rg.kind}${rg.scorable ? "" : " (non-scorable)"}</span></div>`;
        if (rg.note) htmlStr += `<div class="note">${rg.note}</div>`;
      });
    }

    const activeAlgs = DATA.algorithms.filter((a) => algEnabled.get(a.id));
    if (activeAlgs.length > 0) {
      htmlStr += `<div style="margin-top:8px;border-top:1px solid #232c3d;padding-top:6px">`;
      activeAlgs.forEach((a) => {
        const p = a.days[r.d];
        if (!p || p.gap) {
          htmlStr += `<div class="kv"><span>${a.id}</span><span>(gap/none)</span></div>`;
        } else {
          const mid = (p.s + p.e) / 2;
          const errTxt = r.gt ? ` | err ${(signedCircErr(mid, r.gt.m) >= 0 ? "+" : "") + signedCircErr(mid, r.gt.m).toFixed(2)}h` : "";
          htmlStr += `<div class="kv"><span><span class="swatch" style="background:${algColor.get(a.id)}"></span> ${a.id}</span><span>${fmtHour(mid)} (τ=${p.tau.toFixed(2)}h)${errTxt}</span></div>`;
        }
      });
      htmlStr += `</div>`;
    }

    htmlStr += `<div style="margin-top:8px;border-top:1px solid #232c3d;padding-top:6px">`;
    if (r.sl.length === 0) {
      htmlStr += `<div style="color:var(--muted)">No sleep sessions clipped to this date.</div>`;
    } else {
      r.sl.forEach((s) => {
        htmlStr += `<div class="session-item">` +
          `<div><strong>${s.st} → ${s.en}</strong></div>` +
          `<div style="color:var(--muted)">${s.dur.toFixed(2)}h · score ${Math.round(s.sc * 100)} · D${s.d}m L${s.l}m R${s.r}m W${s.w}m</div>` +
          `</div>`;
      });
    }
    htmlStr += `</div>`;
    box.innerHTML = htmlStr;
  }

  function jumpToDate(dateStr) {
    const idx = rowByDate.get(dateStr);
    if (idx === undefined) return;
    const disp = chronToDisplayIndex(idx);
    scrollHost.scrollTop = Math.max(0, disp * rowHeight - scrollHost.clientHeight * 0.35);
    pinnedDate = dateStr;
    renderDayDetails(dateStr);
    draw();
    if (showCharts) drawTauChart();
  }

  const TAU_PAD = { left: 46, right: 14, top: 10, bottom: 22 };
  function drawTauChart() {
    if (!showCharts) return;
    const dpr = window.devicePixelRatio || 1;
    const w = tauCanvas.width / dpr;
    const h = tauCanvas.height / dpr;
    if (w < 40 || h < 30) return;
    const ctx = tauCanvas.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.fillStyle = "#0f131b";
    ctx.fillRect(0, 0, w, h);

    const plotL = TAU_PAD.left;
    const plotR = w - TAU_PAD.right;
    const plotT = TAU_PAD.top;
    const plotB = h - TAU_PAD.bottom;
    const plotW = Math.max(1, plotR - plotL);
    const plotH = Math.max(1, plotB - plotT);

    const activeAlgs = DATA.algorithms.filter((a) => algEnabled.get(a.id));
    let minTau = 23.6;
    let maxTau = 25.4;
    for (const alg of activeAlgs) {
      for (const r of rows) {
        const p = alg.days[r.d];
        if (p && !p.gap && Number.isFinite(p.tau)) {
          if (p.tau < minTau) minTau = p.tau;
          if (p.tau > maxTau) maxTau = p.tau;
        }
      }
    }
    if (showGt && DATA.meta.companionFile) {
      for (let i = 0; i < gtTauSeries.length; i++) {
        const v = gtTauSeries[i];
        if (v !== null && Number.isFinite(v)) {
          if (v < minTau) minTau = v;
          if (v > maxTau) maxTau = v;
        }
      }
    }
    minTau = Math.max(21.5, Math.floor((minTau - 0.15) * 2) / 2);
    maxTau = Math.min(27.5, Math.ceil((maxTau + 0.15) * 2) / 2);
    if (maxTau - minTau < 1.0) { minTau -= 0.5; maxTau += 0.5; }

    const xOf = (idx) => plotL + (rows.length > 1 ? (idx / (rows.length - 1)) * plotW : plotW / 2);
    const yOf = (tau) => plotB - ((tau - minTau) / (maxTau - minTau)) * plotH;

    // Horizontal gridlines & Y ticks
    ctx.font = "10px ui-monospace, SFMono-Regular, Menlo, monospace";
    ctx.textBaseline = "middle";
    const yStep = (maxTau - minTau) > 3.5 ? 1.0 : 0.5;
    for (let t = Math.ceil(minTau / yStep) * yStep; t <= maxTau + 1e-6; t += yStep) {
      const y = yOf(t);
      const is24 = Math.abs(t - 24.0) < 1e-4;
      ctx.strokeStyle = is24 ? "#526380" : "#1c2433";
      ctx.lineWidth = is24 ? 1.2 : 1;
      ctx.beginPath();
      ctx.moveTo(plotL, y);
      ctx.lineTo(plotR, y);
      ctx.stroke();
      ctx.fillStyle = is24 ? "#dce6f8" : "#8896b0";
      ctx.textAlign = "right";
      ctx.fillText(`${t.toFixed(1)}h`, plotL - 5, y);
    }

    // X ticks (years or months depending on span)
    ctx.textAlign = "center";
    ctx.textBaseline = "top";
    const spanDays = rows.length;
    const minPxBetweenLabels = 56;
    let lastLabelX = -1e9;
    for (let i = 0; i < rows.length; i++) {
      const dStr = rows[i].d;
      const isYear = dStr.endsWith("-01-01");
      const isMonth = dStr.endsWith("-01");
      if (spanDays > 500 && !isYear && !(spanDays < 900 && (dStr.endsWith("-07-01")))) continue;
      if (spanDays <= 500 && !isMonth) continue;
      const x = xOf(i);
      if (x - lastLabelX < minPxBetweenLabels) continue;
      lastLabelX = x;
      ctx.strokeStyle = isYear ? "#2c384d" : "#1a2230";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(x, plotT);
      ctx.lineTo(x, plotB);
      ctx.stroke();
      ctx.fillStyle = isYear ? "#c6d3ea" : "#8896b0";
      ctx.fillText(spanDays > 500 ? dStr.slice(0, 7) : dStr.slice(0, 7), x, plotB + 5);
    }

    // Ground truth tau line (dashed orange)
    if (showGt && DATA.meta.companionFile) {
      ctx.save();
      ctx.strokeStyle = "rgba(255, 122, 82, 0.85)";
      ctx.lineWidth = 1.4;
      ctx.setLineDash([4, 3]);
      ctx.beginPath();
      let started = false;
      for (let i = 0; i < rows.length; i++) {
        const v = gtTauSeries[i];
        if (v === null || !Number.isFinite(v)) { started = false; continue; }
        const x = xOf(i);
        const y = yOf(Math.max(minTau, Math.min(maxTau, v)));
        if (!started) { ctx.moveTo(x, y); started = true; } else { ctx.lineTo(x, y); }
      }
      ctx.stroke();
      ctx.restore();
    }

    // Algorithm single continuous lines (solid for observed, dashed for forecast)
    for (const alg of activeAlgs) {
      const color = algColor.get(alg.id);
      for (const forecastPass of [false, true]) {
        ctx.save();
        ctx.strokeStyle = color;
        ctx.lineWidth = forecastPass ? 1.3 : 1.8;
        ctx.globalAlpha = forecastPass ? 0.65 : 0.95;
        if (forecastPass) ctx.setLineDash([3, 3]);
        ctx.beginPath();
        let started = false;
        for (let i = 0; i < rows.length; i++) {
          const p = alg.days[rows[i].d];
          if (!p || p.gap || Boolean(p.fc) !== forecastPass || !Number.isFinite(p.tau)) {
            started = false;
            continue;
          }
          const x = xOf(i);
          const y = yOf(Math.max(minTau, Math.min(maxTau, p.tau)));
          if (!started) { ctx.moveTo(x, y); started = true; } else { ctx.lineTo(x, y); }
        }
        ctx.stroke();
        ctx.restore();
      }
    }

    // Synchronized cursor from tau hover, actogram hover, or pinned date
    const activeIdx = tauHoverIdx !== null
      ? tauHoverIdx
      : (hoveredDate ? rowByDate.get(hoveredDate) : (pinnedDate ? rowByDate.get(pinnedDate) : undefined));
    if (activeIdx !== undefined && activeIdx >= 0 && activeIdx < rows.length) {
      const cx = xOf(activeIdx);
      ctx.strokeStyle = "rgba(220, 232, 255, 0.55)";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(cx, plotT);
      ctx.lineTo(cx, plotB);
      ctx.stroke();

      const dStr = rows[activeIdx].d;
      const items = [dStr];
      if (showGt && gtTauSeries[activeIdx] !== null) {
        items.push(`GT ${gtTauSeries[activeIdx].toFixed(2)}h`);
      }
      for (const alg of activeAlgs) {
        const p = alg.days[dStr];
        if (p && !p.gap) {
          const driftMin = (p.tau - 24.0) * 60;
          items.push(`${alg.id} ${p.tau.toFixed(2)}h (${driftMin >= 0 ? "+" : ""}${driftMin.toFixed(0)}m/d)`);
        }
      }
      tauReadout.textContent = items.join(" · ");
    } else {
      tauReadout.textContent = "Click to jump to date on actogram";
    }
  }

  const PGRAM_PAD = { left: 40, right: 12, top: 10, bottom: 22 };
  function drawPeriodogram() {
    if (!showCharts) return;
    const dpr = window.devicePixelRatio || 1;
    const w = pgramCanvas.width / dpr;
    const h = pgramCanvas.height / dpr;
    if (w < 40 || h < 30) return;
    const ctx = pgramCanvas.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.fillStyle = "#0f131b";
    ctx.fillRect(0, 0, w, h);

    const pg = DATA.periodogram;
    if (!pg || !pg.points || pg.points.length < 2) {
      ctx.fillStyle = "#8896b0";
      ctx.font = "11px ui-sans-serif, system-ui, sans-serif";
      ctx.textAlign = "center";
      ctx.textBaseline = "middle";
      ctx.fillText("Not enough data for periodogram", w / 2, h / 2);
      pgramReadout.textContent = "";
      return;
    }

    const plotL = PGRAM_PAD.left;
    const plotR = w - PGRAM_PAD.right;
    const plotT = PGRAM_PAD.top;
    const plotB = h - PGRAM_PAD.bottom;
    const plotW = Math.max(1, plotR - plotL);
    const plotH = Math.max(1, plotB - plotT);

    const minP = pg.displayMin;
    const maxP = pg.displayMax;
    const pts = pg.points.filter((pt) => pt[0] >= minP - 1e-6 && pt[0] <= maxP + 1e-6);
    if (pts.length < 2) return;

    const maxY = Math.max(pg.peakPower, pg.significanceThreshold, 0.05) * 1.12;
    const xOf = (p) => plotL + ((p - minP) / Math.max(1e-6, maxP - minP)) * plotW;
    const yOf = (v) => plotB - (Math.max(0, v) / maxY) * plotH;

    // Y gridlines
    ctx.font = "10px ui-monospace, SFMono-Regular, Menlo, monospace";
    ctx.textBaseline = "middle";
    for (let i = 0; i <= 3; i++) {
      const val = (maxY * i) / 3;
      const y = yOf(val);
      ctx.strokeStyle = "#1c2433";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(plotL, y);
      ctx.lineTo(plotR, y);
      ctx.stroke();
      ctx.fillStyle = "#8896b0";
      ctx.textAlign = "right";
      ctx.fillText(val.toFixed(2), plotL - 5, y);
    }

    // X ticks (every 0.5h)
    ctx.textAlign = "center";
    ctx.textBaseline = "top";
    for (let p = Math.ceil(minP * 2) / 2; p <= maxP + 1e-6; p += 0.5) {
      const x = xOf(p);
      const is24 = Math.abs(p - 24.0) < 1e-4;
      ctx.strokeStyle = is24 ? "#526380" : "#1c2433";
      ctx.lineWidth = is24 ? 1.2 : 1;
      ctx.beginPath();
      ctx.moveTo(x, plotT);
      ctx.lineTo(x, plotB);
      ctx.stroke();
      ctx.fillStyle = is24 ? "#dce6f8" : "#8896b0";
      ctx.fillText(`${p.toFixed(1)}h`, x, plotB + 5);
    }

    // Significance threshold line (p < 0.01)
    if (pg.significanceThreshold <= maxY) {
      const sy = yOf(pg.significanceThreshold);
      ctx.save();
      ctx.strokeStyle = "#e57373";
      ctx.lineWidth = 1.1;
      ctx.setLineDash([4, 3]);
      ctx.beginPath();
      ctx.moveTo(plotL, sy);
      ctx.lineTo(plotR, sy);
      ctx.stroke();
      ctx.restore();
    }

    // Area + curve
    ctx.beginPath();
    ctx.moveTo(xOf(pts[0][0]), plotB);
    for (const pt of pts) ctx.lineTo(xOf(pt[0]), yOf(pt[1]));
    ctx.lineTo(xOf(pts[pts.length - 1][0]), plotB);
    ctx.closePath();
    ctx.fillStyle = "rgba(56, 232, 255, 0.14)";
    ctx.fill();

    ctx.beginPath();
    pts.forEach((pt, idx) => {
      const x = xOf(pt[0]);
      const y = yOf(pt[1]);
      if (idx === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    });
    ctx.strokeStyle = "#38e8ff";
    ctx.lineWidth = 1.8;
    ctx.stroke();

    // Peak marker
    const px = xOf(pg.peakPeriod);
    const py = yOf(pg.peakPower);
    ctx.beginPath();
    ctx.arc(px, py, 3.5, 0, Math.PI * 2);
    ctx.fillStyle = "#ffffff";
    ctx.fill();
    ctx.strokeStyle = "#38e8ff";
    ctx.lineWidth = 1.5;
    ctx.stroke();

    // Hover crosshair
    if (pgramHoverPeriod !== null) {
      const nearest = pts.reduce((best, pt) =>
        Math.abs(pt[0] - pgramHoverPeriod) < Math.abs(best[0] - pgramHoverPeriod) ? pt : best
      );
      const hx = xOf(nearest[0]);
      const hy = yOf(nearest[1]);
      ctx.strokeStyle = "rgba(220, 232, 255, 0.45)";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(hx, plotT);
      ctx.lineTo(hx, plotB);
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(hx, hy, 3, 0, Math.PI * 2);
      ctx.fillStyle = "#ffd166";
      ctx.fill();
      pgramReadout.textContent = `${nearest[0].toFixed(2)}h · power ${nearest[1].toFixed(3)} (peak ${pg.peakPeriod.toFixed(2)}h)`;
    } else {
      const sigTxt = pg.peakPower > pg.significanceThreshold ? "p<0.01" : "n.s.";
      pgramReadout.textContent = `Peak ${pg.peakPeriod.toFixed(2)}h (${sigTxt}) · 24h=${pg.power24h.toFixed(2)}`;
    }
  }

  // Event bindings
  rowHeightInput.addEventListener("input", () => {
    const anchorRow = Math.floor(scrollHost.scrollTop / rowHeight);
    rowHeight = parseInt(rowHeightInput.value, 10);
    rowHeightVal.textContent = `${rowHeight}px`;
    scrollSpacer.style.height = `${rows.length * rowHeight}px`;
    scrollHost.scrollTop = anchorRow * rowHeight;
    draw();
  });
  document.getElementById("plotMode").addEventListener("change", (e) => { doublePlot = e.target.value === "double"; drawAxis(); draw(); });
  document.getElementById("orderMode").addEventListener("change", (e) => { newestFirst = e.target.value === "newest"; draw(); });
  document.getElementById("colorMode").addEventListener("change", (e) => { colorMode = e.target.value; draw(); });
  document.getElementById("showGt").addEventListener("change", (e) => { showGt = e.target.checked; draw(); drawTauChart(); });
  document.getElementById("showCps").addEventListener("change", (e) => { showCps = e.target.checked; draw(); });
  document.getElementById("showRegimes").addEventListener("change", (e) => { showRegimes = e.target.checked; draw(); });
  document.getElementById("showCharts").addEventListener("change", (e) => {
    showCharts = e.target.checked;
    chartsDock.classList.toggle("hidden", !showCharts);
    resize();
  });
  document.getElementById("jumpBtn").addEventListener("click", () => jumpToDate(jumpDateInput.value));
  document.getElementById("nextStreakBtn").addEventListener("click", () => {
    if (!activeStreaks.length) return;
    streakIndex = (streakIndex + 1) % activeStreaks.length;
    jumpToDate(activeStreaks[streakIndex].start);
  });
  document.getElementById("prevStreakBtn").addEventListener("click", () => {
    if (!activeStreaks.length) return;
    streakIndex = (streakIndex - 1 + activeStreaks.length) % activeStreaks.length;
    jumpToDate(activeStreaks[streakIndex].start);
  });

  scrollHost.addEventListener("scroll", () => requestAnimationFrame(draw));
  actCanvas.addEventListener("mousemove", (e) => {
    const rect = actCanvas.getBoundingClientRect();
    const disp = Math.floor((scrollHost.scrollTop + (e.clientY - rect.top)) / rowHeight);
    if (disp >= 0 && disp < rows.length) {
      const d = rows[displayIndexToChron(disp)].d;
      if (d !== hoveredDate) {
        hoveredDate = d;
        if (!pinnedDate) renderDayDetails(d);
        draw();
        if (showCharts) drawTauChart();
      }
    }
  });
  actCanvas.addEventListener("mouseleave", () => { hoveredDate = null; draw(); if (showCharts) drawTauChart(); });
  actCanvas.addEventListener("click", (e) => {
    const rect = actCanvas.getBoundingClientRect();
    const disp = Math.floor((scrollHost.scrollTop + (e.clientY - rect.top)) / rowHeight);
    if (disp >= 0 && disp < rows.length) {
      const d = rows[displayIndexToChron(disp)].d;
      pinnedDate = pinnedDate === d ? null : d;
      renderDayDetails(d);
      draw();
      if (showCharts) drawTauChart();
    }
  });

  function tauIdxFromEvent(e) {
    const rect = tauCanvas.getBoundingClientRect();
    const x = e.clientX - rect.left;
    const plotW = Math.max(1, rect.width - TAU_PAD.left - TAU_PAD.right);
    const frac = Math.max(0, Math.min(1, (x - TAU_PAD.left) / plotW));
    return Math.round(frac * Math.max(0, rows.length - 1));
  }
  tauCanvas.addEventListener("mousemove", (e) => {
    const idx = tauIdxFromEvent(e);
    if (idx !== tauHoverIdx) {
      tauHoverIdx = idx;
      drawTauChart();
    }
  });
  tauCanvas.addEventListener("mouseleave", () => { tauHoverIdx = null; drawTauChart(); });
  tauCanvas.addEventListener("click", (e) => {
    const idx = tauIdxFromEvent(e);
    if (idx >= 0 && idx < rows.length) jumpToDate(rows[idx].d);
  });

  pgramCanvas.addEventListener("mousemove", (e) => {
    const pg = DATA.periodogram;
    if (!pg) return;
    const rect = pgramCanvas.getBoundingClientRect();
    const plotW = Math.max(1, rect.width - PGRAM_PAD.left - PGRAM_PAD.right);
    const frac = Math.max(0, Math.min(1, (e.clientX - rect.left - PGRAM_PAD.left) / plotW));
    pgramHoverPeriod = pg.displayMin + frac * (pg.displayMax - pg.displayMin);
    drawPeriodogram();
  });
  pgramCanvas.addEventListener("mouseleave", () => { pgramHoverPeriod = null; drawPeriodogram(); });

  window.addEventListener("resize", resize);
  updateMetricsBar();
  resize();
})();
</script>
</body>
</html>
"""
