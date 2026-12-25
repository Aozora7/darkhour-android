"""Self-contained interactive HTML5 Canvas actogram viewer for inspecting ground truth and algorithm overlays.

Zero external CDN dependencies. Handles multi-year (1,500+ day) histories smoothly
via virtualized viewport rendering. Read-only inspection by design.

HTML, CSS, and JS assets live under `tools/ground_truth/html_viewer/` and are inlined
into the generated standalone HTML document.
"""

from __future__ import annotations

from datetime import date, timedelta
import html
import json
from pathlib import Path

from companion import CompanionGroundTruth, expand_overlay
from periodogram import compute_periodogram
from sleep_export import (
    LoadedSleepExport,
    day_bounds,
    index_sessions_by_local_date,
    project_sessions_on_day,
)

__all__ = ["build_viewer_payload", "compute_periodogram", "render_html_viewer"]

_ASSETS_DIR = Path(__file__).resolve().parent / "html_viewer"
_SCRIPT_FILES = (
    "utils.js",
    "actogram.js",
    "charts.js",
    "inspector.js",
    "app.js",
)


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


def _inline_scripts() -> str:
    blocks = []
    for name in _SCRIPT_FILES:
        src = (_ASSETS_DIR / name).read_text(encoding="utf-8").replace("</script", "<\\/script")
        blocks.append(f'<script data-module="{name}">\n{src}</script>')
    return "\n".join(blocks)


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

    template = (_ASSETS_DIR / "viewer.html").read_text(encoding="utf-8")
    styles = (_ASSETS_DIR / "viewer.css").read_text(encoding="utf-8")
    style_block = f"<style>\n{styles}</style>"
    payload_block = f'<script id="payload" type="application/json">{json_blob}</script>'
    scripts = _inline_scripts()

    document = (
        template.replace("__TITLE__", title)
        .replace("<!--__STYLES__-->", style_block)
        .replace("<!--__PAYLOAD__-->", payload_block)
        .replace("<!--__SCRIPTS__-->", scripts)
    )
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(document, encoding="utf-8")
    return out_path
