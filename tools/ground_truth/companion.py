"""Companion ground-truth JSON schema, deterministic overlay expansion, and validation.

Matches core/src/test/kotlin/.../GroundTruthFixtures.kt byte-for-byte in schema
and interpolation math so Python inspection tools and Kotlin ground-truth tests
agree on every day.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import date, datetime, timedelta
import json
from pathlib import Path

from sleep_export import LoadedSleepExport, parse_zone

GROUND_TRUTH_FORMAT = "one.aozora.darkhour.ground-truth"
GROUND_TRUTH_SCHEMA_VERSION = 1
GROUND_TRUTH_SUFFIX = ".ground-truth.json"
DEFAULT_NIGHT_DURATION_HOURS = 8.0

VALID_CONFIDENCES = ("high", "medium", "low")
CONFIDENCE_RANK = {"high": 0, "medium": 1, "low": 2}
VALID_REGIME_KINDS = (
    "free_running",
    "entrained",
    "alarm_truncated",
    "biphasic",
    "transition",
    "ambiguous",
    "gap",
)
GENERIC_MODEL_NAMES = frozenset({
    "gemini",
    "claude",
    "gpt",
    "openai",
    "anthropic",
    "google",
    "llm",
    "ai",
    "model",
    "unknown",
})


@dataclass(frozen=True)
class ControlPoint:
    date: date
    midpoint_hour: float
    night_duration_hours: float | None = None
    confidence: str = "high"
    note: str | None = None


@dataclass(frozen=True)
class Regime:
    start_date: date
    end_date: date
    kind: str
    scorable: bool = True
    note: str | None = None

    def contains(self, d: date) -> bool:
        return self.start_date <= d <= self.end_date


@dataclass(frozen=True)
class OverlayDay:
    date: date
    night_start_hour: float
    night_end_hour: float
    confidence: str = "high"
    scorable: bool = True

    @property
    def midpoint_hour(self) -> float:
        return (self.night_start_hour + self.night_end_hour) / 2.0


@dataclass(frozen=True)
class CompanionMetadata:
    skill_version: str | None = None
    model: str | None = None
    created_at: str | None = None


@dataclass(frozen=True)
class CompanionGroundTruth:
    path: Path | None
    source_file: str
    annotation_zone: str
    interpolation: str
    default_night_duration_hours: float
    control_points: tuple[ControlPoint, ...]
    regimes: tuple[Regime, ...]
    metadata: CompanionMetadata | None = None


@dataclass(frozen=True)
class ValidationReport:
    errors: tuple[str, ...]
    warnings: tuple[str, ...]
    stats: dict

    @property
    def ok(self) -> bool:
        return len(self.errors) == 0


def _validate_iso_date_or_datetime(value: str, path: Path) -> str:
    cleaned = value.strip()
    try:
        date.fromisoformat(cleaned)
        return cleaned
    except ValueError:
        pass
    try:
        datetime.fromisoformat(cleaned[:-1] + "+00:00" if cleaned.endswith("Z") else cleaned)
        return cleaned
    except ValueError as exc:
        raise ValueError(
            f"Invalid metadata.createdAt {value!r} in {path} (expected ISO date YYYY-MM-DD or ISO-8601 timestamp)"
        ) from exc


def lower_confidence(a: str, b: str) -> str:
    return a if CONFIDENCE_RANK[a] >= CONFIDENCE_RANK[b] else b


def _signed_circular_diff(actual_hour: float, expected_hour: float) -> float:
    diff = ((actual_hour % 24.0) - (expected_hour % 24.0) + 24.0) % 24.0
    if diff > 12.0:
        diff -= 24.0
    return diff


def load_companion(path: Path) -> CompanionGroundTruth:
    with open(path, "r", encoding="utf-8") as f:
        root = json.load(f)

    fmt = root.get("format")
    if fmt != GROUND_TRUTH_FORMAT:
        raise ValueError(f"Unsupported format in {path}: {fmt!r}")
    ver = root.get("schemaVersion")
    if ver != GROUND_TRUTH_SCHEMA_VERSION:
        raise ValueError(f"Unsupported schemaVersion in {path}: {ver!r}")

    source_file = root.get("sourceFile")
    if not isinstance(source_file, str) or not source_file.strip():
        raise ValueError(f"Missing 'sourceFile' in {path}")
    annotation_zone = root.get("annotationZone")
    if not isinstance(annotation_zone, str) or not annotation_zone.strip():
        raise ValueError(f"Missing 'annotationZone' in {path}")
    parse_zone(annotation_zone)

    interpolation = root.get("interpolation", "linear")
    if interpolation != "linear":
        raise ValueError(f"Unsupported interpolation {interpolation!r} in {path}")
    default_dur = float(root.get("defaultNightDurationHours", DEFAULT_NIGHT_DURATION_HOURS))
    if not (2.0 <= default_dur <= 16.0):
        raise ValueError(f"defaultNightDurationHours out of range [2, 16]: {default_dur}")

    raw_cps = root.get("controlPoints")
    if not isinstance(raw_cps, list) or len(raw_cps) < 2:
        raise ValueError(f"Companion {path} must have at least 2 controlPoints")

    cps: list[ControlPoint] = []
    for idx, item in enumerate(raw_cps):
        if not isinstance(item, dict):
            raise ValueError(f"controlPoints[{idx}] must be an object")
        d = date.fromisoformat(item["date"])
        mid = float(item["midpointHour"])
        dur = item.get("nightDurationHours")
        dur_f = float(dur) if dur is not None else None
        if dur_f is not None and not (2.0 <= dur_f <= 16.0):
            raise ValueError(f"controlPoints[{idx}] nightDurationHours out of range [2, 16]: {dur_f}")
        conf = str(item.get("confidence", "high")).lower()
        if conf not in VALID_CONFIDENCES:
            raise ValueError(f"controlPoints[{idx}] invalid confidence: {conf!r}")
        note = item.get("note")
        cps.append(ControlPoint(d, mid, dur_f, conf, str(note) if note is not None else None))

    for prev, nxt in zip(cps, cps[1:]):
        if nxt.date <= prev.date:
            raise ValueError(f"controlPoints must have strictly ascending dates: {prev.date} -> {nxt.date}")

    regimes: list[Regime] = []
    for idx, item in enumerate(root.get("regimes") or []):
        if not isinstance(item, dict):
            raise ValueError(f"regimes[{idx}] must be an object")
        sd = date.fromisoformat(item["startDate"])
        ed = date.fromisoformat(item["endDate"])
        if ed < sd:
            raise ValueError(f"regimes[{idx}] endDate ({ed}) precedes startDate ({sd})")
        kind = str(item["kind"]).lower()
        if kind not in VALID_REGIME_KINDS:
            raise ValueError(f"regimes[{idx}] invalid kind: {kind!r}")
        scorable = item.get("scorable")
        if scorable is None:
            scorable = kind != "gap"
        if not isinstance(scorable, bool):
            raise ValueError(f"regimes[{idx}] scorable must be boolean")
        if kind == "gap" and scorable:
            raise ValueError(f"regimes[{idx}] gap regime must have scorable=false")
        note = item.get("note")
        regimes.append(Regime(sd, ed, kind, scorable, str(note) if note is not None else None))

    raw_meta = root.get("metadata")
    metadata: CompanionMetadata | None = None
    if raw_meta is not None:
        if not isinstance(raw_meta, dict):
            raise ValueError(f"'metadata' must be an object in {path}")
        sv = raw_meta.get("skillVersion")
        md = raw_meta.get("model")
        ca = raw_meta.get("createdAt")
        metadata = CompanionMetadata(
            skill_version=str(sv).strip() if sv is not None and str(sv).strip() else None,
            model=str(md).strip() if md is not None and str(md).strip() else None,
            created_at=_validate_iso_date_or_datetime(str(ca), path) if ca is not None and str(ca).strip() else None,
        )

    return CompanionGroundTruth(
        path=path,
        source_file=source_file,
        annotation_zone=annotation_zone,
        interpolation=interpolation,
        default_night_duration_hours=default_dur,
        control_points=tuple(cps),
        regimes=tuple(regimes),
        metadata=metadata,
    )


def save_companion(companion: CompanionGroundTruth, out_path: Path) -> None:
    payload: dict = {
        "format": GROUND_TRUTH_FORMAT,
        "schemaVersion": GROUND_TRUTH_SCHEMA_VERSION,
        "sourceFile": companion.source_file,
        "annotationZone": companion.annotation_zone,
        "interpolation": companion.interpolation,
        "defaultNightDurationHours": companion.default_night_duration_hours,
    }
    if companion.metadata is not None:
        meta_dict = {
            k: v
            for k, v in {
                "skillVersion": companion.metadata.skill_version,
                "model": companion.metadata.model,
                "createdAt": companion.metadata.created_at,
            }.items()
            if v is not None
        }
        if meta_dict:
            payload["metadata"] = meta_dict
    payload["controlPoints"] = [
        {
            k: v
            for k, v in {
                "date": cp.date.isoformat(),
                "midpointHour": round(cp.midpoint_hour, 4),
                "nightDurationHours": round(cp.night_duration_hours, 4)
                if cp.night_duration_hours is not None
                else None,
                "confidence": cp.confidence,
                "note": cp.note,
            }.items()
            if v is not None
        }
        for cp in companion.control_points
    ]
    payload["regimes"] = [
        {
            k: v
            for k, v in {
                "startDate": r.start_date.isoformat(),
                "endDate": r.end_date.isoformat(),
                "kind": r.kind,
                "scorable": r.scorable,
                "note": r.note,
            }.items()
            if v is not None
        }
        for r in companion.regimes
    ]
    out_path.parent.mkdir(parents=True, exist_ok=True)
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(payload, f, indent=2, ensure_ascii=False)
        f.write("\n")


def expand_overlay(companion: CompanionGroundTruth) -> list[OverlayDay]:
    """Deterministic expansion matching GroundTruthFixtures.expandOverlay in Kotlin."""
    cps = companion.control_points
    if len(cps) < 2:
        return []
    days: list[OverlayDay] = []
    default_dur = companion.default_night_duration_hours

    for i in range(len(cps) - 1):
        start = cps[i]
        end = cps[i + 1]
        span = (end.date - start.date).days
        start_dur = start.night_duration_hours if start.night_duration_hours is not None else default_dur
        end_dur = end.night_duration_hours if end.night_duration_hours is not None else default_dur
        end_offset = span if i == len(cps) - 2 else span - 1

        for offset in range(0, end_offset + 1):
            d = start.date + timedelta(days=offset)
            active_regimes = [r for r in companion.regimes if r.contains(d)]
            if any(r.kind == "gap" for r in active_regimes):
                continue
            frac = offset / span
            mid = start.midpoint_hour + frac * (end.midpoint_hour - start.midpoint_hour)
            half_dur = (start_dur + frac * (end_dur - start_dur)) / 2.0
            if offset == 0:
                conf = start.confidence
            elif offset == span:
                conf = end.confidence
            else:
                conf = lower_confidence(start.confidence, end.confidence)
            scorable = all(r.scorable for r in active_regimes)
            days.append(OverlayDay(d, mid - half_dur, mid + half_dur, conf, scorable))
    return days


def validate_companion(
    companion: CompanionGroundTruth,
    export: LoadedSleepExport | None = None,
) -> ValidationReport:
    errors: list[str] = []
    warnings: list[str] = []

    if companion.path is not None:
        source_path = (companion.path.parent / companion.source_file).resolve()
        if not source_path.is_file():
            errors.append(f"Paired sourceFile not found: {source_path}")

    meta = companion.metadata
    if meta is None:
        warnings.append("Missing provenance 'metadata' object (expected skillVersion, model, createdAt)")
    else:
        missing_fields = [
            name
            for name, val in (
                ("skillVersion", meta.skill_version),
                ("model", meta.model),
                ("createdAt", meta.created_at),
            )
            if not val
        ]
        if missing_fields:
            warnings.append(f"Incomplete provenance metadata; missing: {', '.join(missing_fields)}")
        if meta.model and meta.model.strip().lower() in GENERIC_MODEL_NAMES:
            warnings.append(
                f"Overly generic metadata.model {meta.model!r}; record specific model version and reasoning effort when known"
            )

    overlay = expand_overlay(companion)
    if not overlay:
        errors.append("Expanded overlay is empty")

    # Drift, spacing, and smoothness sanity checks per segment
    spans: list[int] = []
    drifts: list[float] = []
    segment_is_gap: list[bool] = []
    for a, b in zip(companion.control_points, companion.control_points[1:]):
        span = (b.date - a.date).days
        spans.append(span)
        gap_days = sum(
            1
            for off in range(span + 1)
            if any(r.kind == "gap" and r.contains(a.date + timedelta(days=off)) for r in companion.regimes)
        )
        # Control points normally sit on the observed days immediately bracketing a gap regime
        # (so gap_days == span - 1 for a contiguous interior gap).
        is_gap = (span >= 2 and gap_days >= span - 1) or gap_days >= span
        segment_is_gap.append(is_gap)
        if is_gap:
            drifts.append(0.0)
            continue
        drift = (b.midpoint_hour - a.midpoint_hour) / span
        drifts.append(drift)
        if drift > 2.5 or drift < -1.5:
            has_note = bool(a.note or b.note)
            msg = (
                f"Extreme drift {drift:+.2f} h/day between {a.date} ({a.midpoint_hour:.2f}h) "
                f"and {b.date} ({b.midpoint_hour:.2f}h) over {span}d"
            )
            warnings.append(msg + (" (noted)" if has_note else " (add a note explaining phase jump/split/travel)"))
        elif drift > 1.8 or drift < -0.8:
            warnings.append(
                f"High drift {drift:+.2f} h/day between {a.date} and {b.date} over {span}d "
                f"(valid if backed by consecutive consolidated sleeps in a scalloped sweep; otherwise verify not a masking sprint)"
            )

    # Check sharp short-span slope kinks and sawtooth reversals
    slope_deltas: list[float] = []
    short_kinks = 0
    for i in range(len(drifts) - 1):
        if segment_is_gap[i] or segment_is_gap[i + 1]:
            slope_deltas.append(0.0)
            continue
        delta = drifts[i + 1] - drifts[i]
        slope_deltas.append(delta)
        if abs(delta) >= 1.0 and min(spans[i], spans[i + 1]) < 10:
            short_kinks += 1
            cp = companion.control_points[i + 1]
            warnings.append(
                f"Sharp short-span slope kink at {cp.date}: {drifts[i]:+.2f} -> {drifts[i + 1]:+.2f} h/day "
                f"(Δ={delta:+.2f} over {spans[i]}d/{spans[i + 1]}d)"
            )

    sawtooth_reversals = sum(
        1
        for a_d, b_d in zip(slope_deltas, slope_deltas[1:])
        if a_d * b_d < 0 and abs(a_d) >= 0.4 and abs(b_d) >= 0.4
    )
    non_gap_drifts = [d for d, g in zip(drifts, segment_is_gap) if not g]
    sorted_spans = sorted(spans)
    median_span = sorted_spans[len(sorted_spans) // 2] if sorted_spans else None
    short_segments_leq_7 = sum(1 for s in spans if s <= 7)

    if len(spans) >= 10 and median_span is not None and median_span < 8:
        warnings.append(
            f"Dense control points (median spacing {median_span}d; {short_segments_leq_7}/{len(spans)} segments <=7d) "
            f"— risk of overfitting behavioral jitter instead of circadian phase"
        )
    if len(slope_deltas) >= 8 and sawtooth_reversals / max(1, len(slope_deltas) - 1) >= 0.20:
        warnings.append(
            f"Frequent sawtooth slope reversals ({sawtooth_reversals}/{len(slope_deltas) - 1} alternating kinks >=0.4 h/d) "
            f"— smooth daytime crossings instead of alternating slow/sprint segments"
        )

    # Check overlapping regimes
    sorted_regimes = sorted(companion.regimes, key=lambda r: (r.start_date, r.end_date))
    for r1, r2 in zip(sorted_regimes, sorted_regimes[1:]):
        if r2.start_date <= r1.end_date:
            warnings.append(
                f"Overlapping regimes: {r1.kind} ({r1.start_date}..{r1.end_date}) "
                f"and {r2.kind} ({r2.start_date}..{r2.end_date})"
            )

    # Check coverage against sleep export if supplied
    if export is not None and export.start_date and export.end_date and companion.control_points:
        first_cp = companion.control_points[0].date
        last_cp = companion.control_points[-1].date
        if (first_cp - export.start_date).days > 7:
            warnings.append(
                f"Control points begin on {first_cp}, {(first_cp - export.start_date).days}d after export start {export.start_date}"
            )
        if (export.end_date - last_cp).days > 7:
            warnings.append(
                f"Control points end on {last_cp}, {(export.end_date - last_cp).days}d before export end {export.end_date}"
            )
        if companion.annotation_zone != export.zone_id:
            warnings.append(
                f"annotationZone ({companion.annotation_zone}) differs from export zoneId ({export.zone_id})"
            )

    # Algorithm-free consolidated-sleep fit check (catches under-fitted straight chords;
    # caps at 12h so 14-23h post-all-nighter rebound marathons do not distort circadian fit).
    consolidated_fit: dict | None = None
    if export is not None and overlay:
        overlay_by_date = {d.date: d for d in overlay if d.scorable}
        residuals: list[tuple[date, float]] = []
        for s in export.sessions:
            if not (6.0 <= s.duration_hours <= 12.0) or s.sleep_score < 0.70:
                continue
            mid_local = (s.start + (s.end - s.start) / 2).astimezone(export.tz)
            mid_d = mid_local.date()
            ov_day = overlay_by_date.get(mid_d)
            if ov_day is None:
                continue
            mid_h = mid_local.hour + mid_local.minute / 60.0 + mid_local.second / 3600.0
            residuals.append((mid_d, _signed_circular_diff(ov_day.midpoint_hour, mid_h)))

        if residuals:
            residuals.sort(key=lambda item: item[0])
            signed_vals = [r for _, r in residuals]
            abs_vals = sorted(abs(r) for r in signed_vals)
            signed_mean = sum(signed_vals) / len(signed_vals)
            abs_mean = sum(abs_vals) / len(abs_vals)
            abs_median = abs_vals[len(abs_vals) // 2]
            abs_p90 = abs_vals[min(len(abs_vals) - 1, int(len(abs_vals) * 0.9))]

            # Sustained same-sign bias clusters: >=4 consolidated sleeps (<=5d apart) all >2.25h off to same side
            clusters: list[dict] = []
            cur_cluster: list[tuple[date, float]] = []

            def flush_cluster() -> None:
                if len(cur_cluster) >= 4:
                    mean_r = sum(x[1] for x in cur_cluster) / len(cur_cluster)
                    clusters.append(
                        {
                            "startDate": cur_cluster[0][0].isoformat(),
                            "endDate": cur_cluster[-1][0].isoformat(),
                            "sleeps": len(cur_cluster),
                            "meanSignedErrorHours": round(mean_r, 2),
                        }
                    )

            for d_r, err in residuals:
                if abs(err) > 2.25:
                    if (
                        cur_cluster
                        and (d_r - cur_cluster[-1][0]).days <= 5
                        and (err * cur_cluster[-1][1] > 0)
                    ):
                        cur_cluster.append((d_r, err))
                    else:
                        flush_cluster()
                        cur_cluster = [(d_r, err)]
                else:
                    flush_cluster()
                    cur_cluster = []
            flush_cluster()

            consolidated_fit = {
                "count": len(residuals),
                "signedMeanHours": round(signed_mean, 2),
                "absMeanHours": round(abs_mean, 2),
                "absMedianHours": round(abs_median, 2),
                "p90Hours": round(abs_p90, 2),
                "sustainedBiasClusters": len(clusters),
            }

            if len(residuals) >= 20 and abs(signed_mean) > 0.6:
                warnings.append(
                    f"Systematic overlay bias vs consolidated >=6h sleeps: signed mean {signed_mean:+.2f}h "
                    f"(median |err| {abs_median:.2f}h, p90 {abs_p90:.2f}h) — check for under-fitted chords across curvature"
                )
            elif len(residuals) >= 20 and abs_median > 1.35:
                warnings.append(
                    f"High overlay residual vs consolidated >=6h sleeps: median |err| {abs_median:.2f}h "
                    f"(p90 {abs_p90:.2f}h)"
                )
            for cl in clusters:
                warnings.append(
                    f"Sustained consolidated-sleep miss {cl['startDate']}..{cl['endDate']} "
                    f"({cl['sleeps']} sleeps, mean {cl['meanSignedErrorHours']:+.2f}h) — "
                    f"add an anchor point on the consolidated band"
                )
            if len(spans) >= 10 and median_span is not None and median_span > 22 and (clusters or abs_median > 1.2):
                warnings.append(
                    f"Sparse control points (median spacing {median_span}d) with consolidated-sleep misses — "
                    f"aim for ~2-3 points per 24h revolution (~10-20d apart) to track relative-coordination curvature"
                )

    scorable_days = sum(1 for d in overlay if d.scorable)
    conf_counts = {c: sum(1 for d in overlay if d.confidence == c) for c in VALID_CONFIDENCES}
    revolutions = (
        (companion.control_points[-1].midpoint_hour - companion.control_points[0].midpoint_hour) / 24.0
        if len(companion.control_points) >= 2
        else 0.0
    )

    stats = {
        "metadata": (
            {
                "skillVersion": meta.skill_version,
                "model": meta.model,
                "createdAt": meta.created_at,
            }
            if meta is not None
            else None
        ),
        "controlPoints": len(companion.control_points),
        "regimes": len(companion.regimes),
        "overlayDays": len(overlay),
        "scorableDays": scorable_days,
        "nonScorableDays": len(overlay) - scorable_days,
        "confidenceDays": conf_counts,
        "startDate": companion.control_points[0].date.isoformat() if companion.control_points else None,
        "endDate": companion.control_points[-1].date.isoformat() if companion.control_points else None,
        "netRevolutions": round(revolutions, 2),
        "driftMinHoursPerDay": round(min(non_gap_drifts), 3) if non_gap_drifts else None,
        "driftMaxHoursPerDay": round(max(non_gap_drifts), 3) if non_gap_drifts else None,
        "medianSpanDays": median_span,
        "shortSegmentsLeq7d": short_segments_leq_7,
        "shortSpanSlopeKinksGeq10": short_kinks,
        "sawtoothReversals": sawtooth_reversals,
        "consolidatedSleepFit": consolidated_fit,
    }
    return ValidationReport(tuple(errors), tuple(warnings), stats)
