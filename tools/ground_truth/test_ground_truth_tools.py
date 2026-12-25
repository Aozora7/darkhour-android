"""Unit tests for the algorithm-free ground-truth inspection and review toolkit."""

from __future__ import annotations

from datetime import date
import json
from pathlib import Path
import sys

import pytest

_DIR = Path(__file__).resolve().parent
if str(_DIR) not in sys.path:
    sys.path.insert(0, str(_DIR))

from companion import expand_overlay, load_companion, save_companion, validate_companion  # noqa: E402
import gt_tool  # noqa: E402
from render_html import render_html_viewer  # noqa: E402
from render_png import format_chunk_table, render_chunk_png, render_overview_png  # noqa: E402
from sleep_export import load_sleep_export, summarize_export  # noqa: E402


def _write_sample_export(path: Path) -> Path:
    payload = {
        "format": "one.aozora.darkhour.health-connect.sleep",
        "schemaVersion": 1,
        "exportedAt": "2026-05-05T12:00:00Z",
        "zoneId": "Europe/Riga",
        "startDate": "2026-05-01",
        "endDate": "2026-05-04",
        "sleep": [
            {
                "startTime": "2026-04-30T21:00:00Z",
                "startZoneOffset": "+03:00",
                "endTime": "2026-05-01T05:00:00Z",
                "endZoneOffset": "+03:00",
                "stages": [
                    {"startTime": "2026-04-30T21:00:00Z", "endTime": "2026-04-30T21:30:00Z", "stage": 1},
                    {"startTime": "2026-04-30T21:30:00Z", "endTime": "2026-04-30T23:30:00Z", "stage": 5},
                    {"startTime": "2026-04-30T23:30:00Z", "endTime": "2026-05-01T03:00:00Z", "stage": 4},
                    {"startTime": "2026-05-01T03:00:00Z", "endTime": "2026-05-01T05:00:00Z", "stage": 6},
                ],
                "metadata": {
                    "id": "fitbit-1",
                    "dataOrigin": {"packageName": "com.fitbit.FitbitMobile"},
                    "lastModifiedTime": "2026-05-01T06:00:00Z",
                    "recordingMethod": 2,
                },
            },
            # Duplicate from darkhour import with generic stage 2 -> should consolidate into fitbit-1
            {
                "startTime": "2026-04-30T21:00:00Z",
                "startZoneOffset": "+03:00",
                "endTime": "2026-05-01T05:00:00Z",
                "endZoneOffset": "+03:00",
                "stages": [
                    {"startTime": "2026-04-30T21:00:00Z", "endTime": "2026-05-01T05:00:00Z", "stage": 2},
                ],
                "metadata": {
                    "id": "darkhour-1",
                    "dataOrigin": {"packageName": "one.aozora.darkhour"},
                    "lastModifiedTime": "2026-05-01T07:00:00Z",
                    "recordingMethod": 0,
                },
            },
            {
                "startTime": "2026-05-01T22:00:00Z",
                "startZoneOffset": "+03:00",
                "endTime": "2026-05-02T06:00:00Z",
                "endZoneOffset": "+03:00",
                "stages": [],
                "metadata": {
                    "id": "fitbit-2",
                    "dataOrigin": {"packageName": "com.fitbit.FitbitMobile"},
                    "lastModifiedTime": "2026-05-02T07:00:00Z",
                    "recordingMethod": 2,
                },
            },
        ],
    }
    path.write_text(json.dumps(payload, indent=2), encoding="utf-8")
    return path


def _write_sample_companion(path: Path, source_name: str) -> Path:
    payload = {
        "format": "one.aozora.darkhour.ground-truth",
        "schemaVersion": 1,
        "sourceFile": source_name,
        "annotationZone": "Europe/Riga",
        "interpolation": "linear",
        "defaultNightDurationHours": 8.0,
        "metadata": {
            "skillVersion": "1.0.0",
            "model": "Test Model",
            "createdAt": "2026-05-05",
        },
        "controlPoints": [
            {"date": "2026-05-01", "midpointHour": 4.0, "confidence": "high", "note": "initial anchor"},
            {"date": "2026-05-05", "midpointHour": 8.0, "nightDurationHours": 9.0, "confidence": "medium"},
        ],
        "regimes": [
            {"startDate": "2026-05-03", "endDate": "2026-05-03", "kind": "gap", "scorable": False},
            {"startDate": "2026-05-04", "endDate": "2026-05-04", "kind": "ambiguous", "scorable": False, "note": "split"},
        ],
    }
    path.write_text(json.dumps(payload, indent=2), encoding="utf-8")
    return path


def test_load_export_deduplicates_and_scores(tmp_path: Path) -> None:
    export_path = _write_sample_export(tmp_path / "sample.json")
    loaded = load_sleep_export(export_path)

    assert loaded.raw_session_count == 3
    assert len(loaded.sessions) == 2
    first = loaded.sessions[0]
    assert first.deep_minutes == 120
    assert first.light_minutes == 210
    assert first.rem_minutes == 120
    assert first.wake_minutes == 30
    assert first.minutes_asleep == 450
    assert first.is_main_sleep is True
    assert first.sleep_score > 0.8

    summary = summarize_export(loaded)
    assert summary["duplicatesConsolidated"] == 1


def test_companion_expansion_and_validation(tmp_path: Path) -> None:
    export_path = _write_sample_export(tmp_path / "sample.json")
    comp_path = _write_sample_companion(tmp_path / "sample.ground-truth.json", "sample.json")

    export = load_sleep_export(export_path)
    companion = load_companion(comp_path)
    overlay = expand_overlay(companion)

    # May 1, 2, (3 skipped gap), 4 (non-scorable), 5 -> 4 overlay days
    assert [d.date.isoformat() for d in overlay] == ["2026-05-01", "2026-05-02", "2026-05-04", "2026-05-05"]
    assert overlay[0].night_start_hour == pytest.approx(0.0)
    assert overlay[0].night_end_hour == pytest.approx(8.0)
    assert overlay[0].confidence == "high"
    assert overlay[2].scorable is False
    assert overlay[3].night_start_hour == pytest.approx(3.5)
    assert overlay[3].night_end_hour == pytest.approx(12.5)

    report = validate_companion(companion, export)
    assert report.ok is True
    assert report.stats["scorableDays"] == 3
    assert report.stats["nonScorableDays"] == 1
    assert report.stats["metadata"] == {
        "skillVersion": "1.0.0",
        "model": "Test Model",
        "createdAt": "2026-05-05",
    }
    assert not any("metadata" in w.lower() for w in report.warnings)

    roundtrip_path = tmp_path / "rt.ground-truth.json"
    save_companion(companion, roundtrip_path)
    loaded_rt = load_companion(roundtrip_path)
    assert expand_overlay(loaded_rt) == overlay
    assert loaded_rt.metadata == companion.metadata


def test_renderers_and_cli_smoke(tmp_path: Path) -> None:
    export_path = _write_sample_export(tmp_path / "sample.json")
    comp_path = _write_sample_companion(tmp_path / "sample.ground-truth.json", "sample.json")
    pred_path = tmp_path / "sample.predictions.json"
    pred_path.write_text(
        json.dumps(
            {
                "format": "one.aozora.darkhour.circadian-predictions",
                "schemaVersion": 1,
                "algorithms": [
                    {
                        "id": "csf-v1",
                        "globalTau": 24.8,
                        "globalDailyDrift": 0.8,
                        "days": [
                            {
                                "date": "2026-05-01",
                                "nightStartHour": 0.2,
                                "nightEndHour": 8.2,
                                "localTau": 24.8,
                                "localDrift": 0.8,
                                "overlayConfidence": 0.85,
                                "isForecast": False,
                                "isGap": False,
                            }
                        ],
                    }
                ],
            }
        ),
        encoding="utf-8",
    )

    export = load_sleep_export(export_path)
    companion = load_companion(comp_path)

    ov_png = render_overview_png(export, tmp_path / "overview.png", companion=companion)
    chunk_png = render_chunk_png(export, date(2026, 5, 1), 5, tmp_path / "chunk.png", companion=companion)
    table_txt = format_chunk_table(export, date(2026, 5, 1), 5)
    html_out = render_html_viewer(export, tmp_path / "review.html", companion=companion, prediction_paths=[pred_path])

    assert ov_png.stat().st_size > 500
    assert chunk_png.stat().st_size > 500
    assert "2026-05-01" in table_txt
    html_text = html_out.read_text(encoding="utf-8")
    assert "csf-v1" in html_text
    assert "initial anchor" in html_text
    assert "Test Model" in html_text
    assert "1.0.0" in html_text
    assert "id=\"tauChart\"" in html_text
    assert "id=\"periodogramChart\"" in html_text
    assert "\"periodogram\":" in html_text
    assert "</script>" in html_text
    assert 'data-module="app.js"' in html_text
    assert "__TITLE__" not in html_text
    assert "<!--__STYLES__-->" not in html_text
    assert "<!--__PAYLOAD__-->" not in html_text
    assert "<!--__SCRIPTS__-->" not in html_text

    # CLI validation exit code 0
    assert gt_tool.main(["validate", str(comp_path)]) == 0
    assert gt_tool.main(["info", str(export_path)]) == 0


def test_compute_periodogram_recovers_free_running_peak_and_renders_in_html(tmp_path: Path) -> None:
    from datetime import datetime, timedelta, timezone
    from render_html import compute_periodogram

    base = datetime(2026, 1, 1, 2, 0, tzinfo=timezone.utc)
    sleeps = []
    for day in range(30):
        start = base + timedelta(hours=day * 24.8)
        end = start + timedelta(hours=8)
        sleeps.append(
            {
                "startTime": start.isoformat().replace("+00:00", "Z"),
                "endTime": end.isoformat().replace("+00:00", "Z"),
                "startZoneOffset": "Z",
                "endZoneOffset": "Z",
                "stages": [],
                "metadata": {"id": f"n24-{day}", "dataOrigin": {"packageName": "one.aozora.darkhour"}},
            }
        )
    export_path = tmp_path / "n24.json"
    export_path.write_text(
        json.dumps(
            {
                "format": "one.aozora.darkhour.health-connect.sleep",
                "schemaVersion": 1,
                "zoneId": "UTC",
                "sleep": sleeps,
            }
        ),
        encoding="utf-8",
    )

    export = load_sleep_export(export_path)
    pg = compute_periodogram(export)
    assert pg is not None
    assert abs(pg["peakPeriod"] - 24.8) < 0.08
    assert pg["peakPower"] > pg["significanceThreshold"]

    html_out = render_html_viewer(export, tmp_path / "n24.html")
    html_text = html_out.read_text(encoding="utf-8")
    assert "\"periodogram\":{" in html_text
    assert "\"peakPeriod\":" in html_text


def test_validator_flags_generic_model_and_sawtooth_kinks(tmp_path: Path) -> None:
    export_path = _write_sample_export(tmp_path / "sample.json")
    comp_path = tmp_path / "sample.ground-truth.json"
    comp_path.write_text(
        json.dumps(
            {
                "format": "one.aozora.darkhour.ground-truth",
                "schemaVersion": 1,
                "sourceFile": "sample.json",
                "annotationZone": "Europe/Riga",
                "interpolation": "linear",
                "defaultNightDurationHours": 8.0,
                "metadata": {
                    "skillVersion": "1.1.0",
                    "model": "Gemini",
                    "createdAt": "2026-05-05",
                },
                "controlPoints": [
                    {"date": "2026-05-01", "midpointHour": 4.0, "confidence": "high"},
                    {"date": "2026-05-06", "midpointHour": 5.0, "confidence": "high"},  # +0.2 h/d
                    {"date": "2026-05-11", "midpointHour": 15.0, "confidence": "high"},  # +2.0 h/d
                    {"date": "2026-05-16", "midpointHour": 16.5, "confidence": "high"},  # +0.3 h/d
                ],
                "regimes": [],
            }
        ),
        encoding="utf-8",
    )

    report = validate_companion(load_companion(comp_path), load_sleep_export(export_path))
    assert report.ok is True
    assert any("generic metadata.model" in w.lower() for w in report.warnings)
    assert any("high drift" in w.lower() for w in report.warnings)
    assert any("sharp short-span slope kink" in w.lower() for w in report.warnings)
    assert report.stats["shortSpanSlopeKinksGeq10"] == 2
    assert report.stats["sawtoothReversals"] == 1


def test_validator_flags_sustained_consolidated_sleep_miss(tmp_path: Path) -> None:
    sleeps = []
    for day_offset in range(6):
        # Consolidated 8h sleeps centered at 04:00 local (+03:00 -> 01:00Z midpoint)
        st_day = f"2026-05-{day_offset + 1:02d}"
        en_day = f"2026-05-{day_offset + 2:02d}"
        sleeps.append(
            {
                "startTime": f"{st_day}T21:00:00Z",
                "startZoneOffset": "+03:00",
                "endTime": f"{en_day}T05:00:00Z",
                "endZoneOffset": "+03:00",
                "stages": [],
                "metadata": {
                    "id": f"s-{day_offset}",
                    "dataOrigin": {"packageName": "com.fitbit.FitbitMobile"},
                    "lastModifiedTime": f"{en_day}T06:00:00Z",
                    "recordingMethod": 2,
                },
            }
        )
    export_path = tmp_path / "steady.json"
    export_path.write_text(
        json.dumps(
            {
                "format": "one.aozora.darkhour.health-connect.sleep",
                "schemaVersion": 1,
                "exportedAt": "2026-05-10T00:00:00Z",
                "zoneId": "Europe/Riga",
                "startDate": "2026-05-01",
                "endDate": "2026-05-08",
                "sleep": sleeps,
            }
        ),
        encoding="utf-8",
    )
    comp_path = tmp_path / "steady.ground-truth.json"
    # Overlay placed 4 hours too late (08:00 instead of 04:00)
    comp_path.write_text(
        json.dumps(
            {
                "format": "one.aozora.darkhour.ground-truth",
                "schemaVersion": 1,
                "sourceFile": "steady.json",
                "annotationZone": "Europe/Riga",
                "interpolation": "linear",
                "defaultNightDurationHours": 8.0,
                "metadata": {
                    "skillVersion": "1.2.0",
                    "model": "Test Model (High)",
                    "createdAt": "2026-05-10",
                },
                "controlPoints": [
                    {"date": "2026-05-01", "midpointHour": 8.0, "confidence": "high"},
                    {"date": "2026-05-08", "midpointHour": 8.0, "confidence": "high"},
                ],
                "regimes": [],
            }
        ),
        encoding="utf-8",
    )

    report = validate_companion(load_companion(comp_path), load_sleep_export(export_path))
    assert report.ok is True
    assert report.stats["consolidatedSleepFit"]["sustainedBiasClusters"] == 1
    assert report.stats["consolidatedSleepFit"]["signedMeanHours"] == pytest.approx(4.0)
    assert any("sustained consolidated-sleep miss" in w.lower() for w in report.warnings)


def test_validator_excludes_marathon_rebounds_and_skips_bracketed_gap_drift(tmp_path: Path) -> None:
    export_path = tmp_path / "gap_and_marathon.json"
    export_path.write_text(
        json.dumps(
            {
                "format": "one.aozora.darkhour.health-connect.sleep",
                "schemaVersion": 1,
                "exportedAt": "2026-05-20T00:00:00Z",
                "zoneId": "UTC",
                "startDate": "2026-05-01",
                "endDate": "2026-05-15",
                "sleep": [
                    {
                        "startTime": "2026-05-01T00:00:00Z",
                        "startZoneOffset": "Z",
                        "endTime": "2026-05-01T08:00:00Z",
                        "endZoneOffset": "Z",
                        "stages": [],
                        "metadata": {"id": "s1", "dataOrigin": {"packageName": "com.fitbit.FitbitMobile"}},
                    },
                    # 18-hour marathon rebound sleep off-phase -> must not enter consolidatedSleepFit
                    {
                        "startTime": "2026-05-02T10:00:00Z",
                        "startZoneOffset": "Z",
                        "endTime": "2026-05-03T04:00:00Z",
                        "endZoneOffset": "Z",
                        "stages": [],
                        "metadata": {"id": "s-marathon", "dataOrigin": {"packageName": "com.fitbit.FitbitMobile"}},
                    },
                    {
                        "startTime": "2026-05-15T00:00:00Z",
                        "startZoneOffset": "Z",
                        "endTime": "2026-05-15T08:00:00Z",
                        "endZoneOffset": "Z",
                        "stages": [],
                        "metadata": {"id": "s2", "dataOrigin": {"packageName": "com.fitbit.FitbitMobile"}},
                    },
                ],
            }
        ),
        encoding="utf-8",
    )
    comp_path = tmp_path / "gap_and_marathon.ground-truth.json"
    comp_path.write_text(
        json.dumps(
            {
                "format": "one.aozora.darkhour.ground-truth",
                "schemaVersion": 1,
                "sourceFile": "gap_and_marathon.json",
                "annotationZone": "UTC",
                "interpolation": "linear",
                "defaultNightDurationHours": 8.0,
                "metadata": {
                    "skillVersion": "1.3.0",
                    "model": "Test Model (High)",
                    "createdAt": "2026-05-20",
                },
                "controlPoints": [
                    {"date": "2026-05-01", "midpointHour": 4.0, "confidence": "high"},
                    {"date": "2026-05-03", "midpointHour": 4.0, "confidence": "high"},
                    # Large jump across a bracketed 11-day gap (+48h -> clock 04:00) should not emit drift/kink warning
                    {"date": "2026-05-15", "midpointHour": 52.0, "confidence": "high"},
                ],
                "regimes": [
                    {"startDate": "2026-05-04", "endDate": "2026-05-14", "kind": "gap", "scorable": False},
                ],
            }
        ),
        encoding="utf-8",
    )

    report = validate_companion(load_companion(comp_path), load_sleep_export(export_path))
    assert report.ok is True
    assert report.stats["consolidatedSleepFit"]["count"] == 2  # marathon excluded
    assert report.stats["consolidatedSleepFit"]["absMeanHours"] == pytest.approx(0.0)
    assert not any("drift" in w.lower() or "kink" in w.lower() for w in report.warnings)


def test_render_reviews_discovers_exports_and_renders_html(tmp_path: Path) -> None:
    import render_reviews

    data_dir = tmp_path / "data"
    out_dir = tmp_path / "out"
    data_dir.mkdir()
    out_dir.mkdir()

    _write_sample_export(data_dir / "alpha.json")
    _write_sample_companion(data_dir / "alpha.ground-truth.json", "alpha.json")
    _write_sample_export(data_dir / "beta.json")
    (out_dir / "alpha.predictions.json").write_text(
        json.dumps(
            {
                "format": "one.aozora.darkhour.circadian-predictions",
                "schemaVersion": 1,
                "algorithms": [{"id": "csf-v1", "globalTau": 24.5, "globalDailyDrift": 0.5, "days": []}],
            }
        ),
        encoding="utf-8",
    )

    found = render_reviews.discover_sleep_exports(data_dir)
    assert [p.name for p in found] == ["alpha.json", "beta.json"]
    assert [p.name for p in render_reviews.discover_sleep_exports(data_dir, ["beta"])] == ["beta.json"]

    rendered = render_reviews.render_all_reviews(
        data_dir=data_dir,
        out_dir=out_dir,
        skip_predictions=True,
    )
    assert [p.name for p in rendered] == ["alpha.review.html", "beta.review.html"]
    alpha_html = (out_dir / "alpha.review.html").read_text(encoding="utf-8")
    assert "csf-v1" in alpha_html
    assert "initial anchor" in alpha_html

