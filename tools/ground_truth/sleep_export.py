"""Algorithm-free parser and overlap deduplicator for Dark Hour Health Connect sleep exports.

Mirrors the Android app's stage mapping, sleep-score calculation, and overlap
consolidation so visual inspection, validation, and :core tests all view the
exact same canonical sleep sessions.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import date, datetime, timedelta, timezone, tzinfo
import json
from pathlib import Path
from zoneinfo import ZoneInfo

HEALTH_CONNECT_SLEEP_EXPORT_FORMAT = "one.aozora.darkhour.health-connect.sleep"
HEALTH_CONNECT_SLEEP_EXPORT_SCHEMA_VERSION = 1
DEFAULT_OWNED_PACKAGE_NAME = "one.aozora.darkhour"

STAGE_UNKNOWN = 0
STAGE_AWAKE = 1
STAGE_SLEEPING = 2
STAGE_OUT_OF_BED = 3
STAGE_LIGHT = 4
STAGE_DEEP = 5
STAGE_REM = 6
STAGE_AWAKE_IN_BED = 7

RECORDING_UNKNOWN = 0
RECORDING_ACTIVE = 1
RECORDING_AUTOMATIC = 2
RECORDING_MANUAL = 3


def parse_zone(zone_str: str) -> tzinfo:
    if zone_str in ("Z", "UTC"):
        return timezone.utc
    if zone_str.startswith(("+", "-")) and len(zone_str) == 6 and zone_str[3] == ":":
        sign = 1 if zone_str[0] == "+" else -1
        hours = int(zone_str[1:3])
        minutes = int(zone_str[4:6])
        return timezone(timedelta(hours=sign * hours, minutes=sign * minutes))
    return ZoneInfo(zone_str)


def parse_iso_instant(value: str) -> datetime:
    if value.endswith("Z"):
        value = value[:-1] + "+00:00"
    dt = datetime.fromisoformat(value)
    if dt.tzinfo is None:
        return dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc)


def _map_stage_level(code: int) -> str | None:
    if code in (STAGE_AWAKE, STAGE_OUT_OF_BED, STAGE_AWAKE_IN_BED):
        return "wake"
    if code == STAGE_DEEP:
        return "deep"
    if code == STAGE_REM:
        return "rem"
    if code in (STAGE_LIGHT, STAGE_SLEEPING, STAGE_UNKNOWN):
        return "light"
    return None


@dataclass(frozen=True)
class StageInterval:
    start: datetime
    end: datetime
    level: str  # "wake" | "light" | "deep" | "rem"

    @property
    def seconds(self) -> int:
        return max(0, int(round((self.end - self.start).total_seconds())))


@dataclass(frozen=True)
class SleepSession:
    start: datetime
    end: datetime
    start_offset_str: str | None
    end_offset_str: str | None
    duration_hours: float
    minutes_asleep: int
    minutes_awake: int
    efficiency: int
    is_main_sleep: bool
    sleep_score: float
    stages: tuple[StageInterval, ...]
    deep_minutes: int
    light_minutes: int
    rem_minutes: int
    wake_minutes: int
    source_package: str | None
    source_record_id: str | None
    recording_method: int
    last_modified: datetime
    specific_stage_seconds: int
    usable_stage_seconds: int


@dataclass(frozen=True)
class LoadedSleepExport:
    path: Path
    zone_id: str
    tz: tzinfo
    raw_session_count: int
    sessions: tuple[SleepSession, ...]
    start_date: date | None
    end_date: date | None


def _normalize_between(value: float, low: float, high: float) -> float:
    return max(0.0, min(1.0, (value - low) / (high - low)))


def calculate_sleep_score(
    duration_ms: float,
    minutes_asleep: int,
    minutes_awake: int,
    efficiency: int,
    has_stages: bool,
) -> float:
    """Exact port of core/model/SleepScore.kt."""
    asleep_hours = max(0, minutes_asleep) / 60.0
    duration_adequacy = _normalize_between(asleep_hours, 4.0, 7.0)

    time_in_bed_minutes = max(0.0, duration_ms) / 60_000.0
    continuity_adequacy: float | None = None
    if time_in_bed_minutes > 0.0:
        awake_minutes: float | None = None
        if has_stages:
            awake_minutes = float(max(0, minutes_awake))
        elif minutes_awake > 0:
            awake_minutes = float(minutes_awake)
        elif 1 <= efficiency <= 99:
            awake_minutes = time_in_bed_minutes * (1.0 - efficiency / 100.0)

        if awake_minutes is not None:
            eff = max(0.0, min(1.0, max(0, minutes_asleep) / time_in_bed_minutes))
            eff_adequacy = _normalize_between(eff, 0.65, 0.85)
            wake_adequacy = 1.0 - _normalize_between(awake_minutes, 20.0, 50.0)
            continuity_adequacy = (eff_adequacy + wake_adequacy) / 2.0

    score = duration_adequacy if continuity_adequacy is None else (duration_adequacy + continuity_adequacy) / 2.0
    return round(max(0.0, min(1.0, score)) * 100.0) / 100.0


def _recording_method_rank(method: int) -> int:
    return {
        RECORDING_AUTOMATIC: 3,
        RECORDING_ACTIVE: 2,
        RECORDING_UNKNOWN: 1,
        RECORDING_MANUAL: 0,
    }.get(method, 1)


def _is_owned_variant(package_name: str | None, owned_package_name: str | None) -> bool:
    if not package_name or not owned_package_name:
        return False
    base = owned_package_name.removesuffix(".debug").removesuffix(".demo")
    return package_name in (base, f"{base}.debug", f"{base}.demo")


def _canonical_sort_key(session: SleepSession, owned_package_name: str | None) -> tuple:
    return (
        -session.specific_stage_seconds,
        -session.usable_stage_seconds,
        -round((session.end - session.start).total_seconds() * 1000),
        -_recording_method_rank(session.recording_method),
        1 if _is_owned_variant(session.source_package, owned_package_name) else 0,
        -session.last_modified.timestamp(),
        session.source_package or "",
        session.source_record_id or "",
        session.start.timestamp(),
    )


def _resolve_stages(ranked_members: list[SleepSession], union_start: datetime, union_end: datetime) -> list[StageInterval]:
    level_order = {"wake": 0, "light": 1, "deep": 2, "rem": 3}
    clipped: list[tuple[int, int, datetime, datetime, str]] = []
    boundaries: set[datetime] = {union_start, union_end}

    for rank, member in enumerate(ranked_members):
        for st in member.stages:
            cs = max(st.start, union_start)
            ce = min(st.end, union_end)
            if cs < ce:
                clipped.append((rank, level_order[st.level], cs, ce, st.level))
                boundaries.add(cs)
                boundaries.add(ce)

    if not clipped:
        return []

    sorted_bounds = sorted(boundaries)
    resolved: list[StageInterval] = []
    for seg_start, seg_end in zip(sorted_bounds, sorted_bounds[1:]):
        winner = None
        for entry in clipped:
            if entry[2] <= seg_start and entry[3] >= seg_end:
                if winner is None or (entry[0], entry[1]) < (winner[0], winner[1]):
                    winner = entry
        if winner is None:
            continue
        if int(round((seg_end - seg_start).total_seconds())) <= 0:
            continue
        lvl = winner[4]
        if resolved and resolved[-1].level == lvl and resolved[-1].end == seg_start:
            resolved[-1] = StageInterval(resolved[-1].start, seg_end, lvl)
        else:
            resolved.append(StageInterval(seg_start, seg_end, lvl))
    return resolved


def _consolidate_group(members: list[SleepSession], owned_package_name: str | None) -> SleepSession:
    ranked = sorted(members, key=lambda s: _canonical_sort_key(s, owned_package_name))
    canonical = ranked[0]
    union_start = min(m.start for m in members)
    union_end = max(m.end for m in members)
    start_owner = next(m for m in ranked if m.start == union_start)
    end_owner = next(m for m in ranked if m.end == union_end)
    resolved_stages = _resolve_stages(ranked, union_start, union_end)

    stage_secs = {"wake": 0, "light": 0, "deep": 0, "rem": 0}
    for st in resolved_stages:
        stage_secs[st.level] += st.seconds
    total_seconds = (union_end - union_start).total_seconds()
    total_minutes = max(0, int(total_seconds // 60))
    wake_minutes = stage_secs["wake"] // 60
    asleep_minutes = total_minutes if not resolved_stages else max(0, total_minutes - wake_minutes)
    efficiency = (asleep_minutes * 100 // total_minutes) if total_minutes > 0 else 0
    duration_ms = total_seconds * 1000.0
    score = calculate_sleep_score(
        duration_ms=duration_ms,
        minutes_asleep=asleep_minutes,
        minutes_awake=wake_minutes,
        efficiency=efficiency,
        has_stages=bool(resolved_stages),
    )
    usable = sum(st.seconds for st in resolved_stages)
    return SleepSession(
        start=union_start,
        end=union_end,
        start_offset_str=start_owner.start_offset_str or canonical.start_offset_str,
        end_offset_str=end_owner.end_offset_str or canonical.end_offset_str,
        duration_hours=total_seconds / 3600.0,
        minutes_asleep=asleep_minutes,
        minutes_awake=wake_minutes,
        efficiency=efficiency,
        is_main_sleep=total_seconds >= 4 * 3600,
        sleep_score=score,
        stages=tuple(resolved_stages),
        deep_minutes=stage_secs["deep"] // 60,
        light_minutes=stage_secs["light"] // 60,
        rem_minutes=stage_secs["rem"] // 60,
        wake_minutes=wake_minutes,
        source_package=canonical.source_package,
        source_record_id=None,
        recording_method=canonical.recording_method,
        last_modified=max(m.last_modified for m in members),
        specific_stage_seconds=usable,
        usable_stage_seconds=usable,
    )


def _deduplicate_and_consolidate(
    raw_sessions: list[SleepSession],
    owned_package_name: str | None = DEFAULT_OWNED_PACKAGE_NAME,
) -> list[SleepSession]:
    if not raw_sessions:
        return []

    by_id: dict[str, list[SleepSession]] = {}
    for idx, s in enumerate(raw_sessions):
        key = f"hc:{s.source_record_id}" if s.source_record_id else f"idx:{idx}"
        by_id.setdefault(key, []).append(s)

    deduped = [
        sorted(group, key=lambda s: _canonical_sort_key(s, owned_package_name))[0]
        for group in by_id.values()
    ]
    deduped.sort(key=lambda s: (s.start, s.end, s.source_package or "", s.source_record_id or ""))
    if len(deduped) == 1:
        return deduped

    # Union-find over any positive temporal overlap (mirrors HealthConnectSleepDeduplication.kt)
    parents = list(range(len(deduped)))

    def find(i: int) -> int:
        while parents[i] != i:
            parents[i] = parents[parents[i]]
            i = parents[i]
        return i

    def union(a: int, b: int) -> None:
        ra, rb = find(a), find(b)
        if ra != rb:
            parents[rb] = ra

    active: list[int] = []
    for idx, cur in enumerate(deduped):
        active = [a for a in active if deduped[a].end > cur.start]
        for other_idx in active:
            if min(cur.end, deduped[other_idx].end) > max(cur.start, deduped[other_idx].start):
                union(idx, other_idx)
        active.append(idx)

    components: dict[int, list[SleepSession]] = {}
    for idx, sess in enumerate(deduped):
        components.setdefault(find(idx), []).append(sess)

    consolidated = [
        members[0] if len(members) == 1 else _consolidate_group(members, owned_package_name)
        for members in components.values()
    ]
    consolidated.sort(key=lambda s: (s.start, s.end))
    return consolidated


def load_sleep_export(
    path: Path,
    zone_override: str | None = None,
    owned_package_name: str | None = DEFAULT_OWNED_PACKAGE_NAME,
) -> LoadedSleepExport:
    with open(path, "r", encoding="utf-8") as f:
        root = json.load(f)

    fmt = root.get("format")
    if fmt != HEALTH_CONNECT_SLEEP_EXPORT_FORMAT:
        raise ValueError(f"Unsupported sleep export format in {path}: {fmt!r}")
    ver = root.get("schemaVersion")
    if ver != HEALTH_CONNECT_SLEEP_EXPORT_SCHEMA_VERSION:
        raise ValueError(f"Unsupported schemaVersion in {path}: {ver!r}")

    zone_id = zone_override or root.get("zoneId") or "UTC"
    tz = parse_zone(zone_id)

    raw_sessions: list[SleepSession] = []
    for item in root.get("sleep") or []:
        if not isinstance(item, dict):
            continue
        st_str = item.get("startTime")
        en_str = item.get("endTime")
        if not st_str or not en_str:
            continue
        st = parse_iso_instant(st_str)
        en = parse_iso_instant(en_str)
        if en <= st:
            continue

        stages: list[StageInterval] = []
        specific_secs = 0
        for raw_stg in item.get("stages") or []:
            if not isinstance(raw_stg, dict):
                continue
            code = raw_stg.get("stage")
            level = _map_stage_level(code) if isinstance(code, int) else None
            if level is None:
                continue
            ss = max(parse_iso_instant(raw_stg["startTime"]), st)
            se = min(parse_iso_instant(raw_stg["endTime"]), en)
            if se <= ss:
                continue
            interval = StageInterval(ss, se, level)
            stages.append(interval)
            if code not in (STAGE_UNKNOWN, STAGE_SLEEPING):
                specific_secs += interval.seconds
        stages.sort(key=lambda x: x.start)

        stage_secs = {"wake": 0, "light": 0, "deep": 0, "rem": 0}
        for iv in stages:
            stage_secs[iv.level] += iv.seconds
        total_seconds = (en - st).total_seconds()
        total_minutes = max(0, int(total_seconds // 60))
        wake_minutes = stage_secs["wake"] // 60
        asleep_minutes = total_minutes if not stages else max(0, total_minutes - wake_minutes)
        efficiency = (asleep_minutes * 100 // total_minutes) if total_minutes > 0 else 0
        score = calculate_sleep_score(
            duration_ms=total_seconds * 1000.0,
            minutes_asleep=asleep_minutes,
            minutes_awake=wake_minutes,
            efficiency=efficiency,
            has_stages=bool(stages),
        )

        meta = item.get("metadata") or {}
        origin = (meta.get("dataOrigin") or {}).get("packageName") or None
        record_id = meta.get("id") or None
        rec_method = meta.get("recordingMethod")
        if not isinstance(rec_method, int):
            rec_method = RECORDING_UNKNOWN
        lm_str = meta.get("lastModifiedTime")
        last_mod = parse_iso_instant(lm_str) if lm_str else datetime(1970, 1, 1, tzinfo=timezone.utc)

        raw_sessions.append(
            SleepSession(
                start=st,
                end=en,
                start_offset_str=item.get("startZoneOffset"),
                end_offset_str=item.get("endZoneOffset"),
                duration_hours=total_seconds / 3600.0,
                minutes_asleep=asleep_minutes,
                minutes_awake=wake_minutes,
                efficiency=efficiency,
                is_main_sleep=total_seconds >= 4 * 3600,
                sleep_score=score,
                stages=tuple(stages),
                deep_minutes=stage_secs["deep"] // 60,
                light_minutes=stage_secs["light"] // 60,
                rem_minutes=stage_secs["rem"] // 60,
                wake_minutes=wake_minutes,
                source_package=origin,
                source_record_id=record_id,
                recording_method=rec_method,
                last_modified=last_mod,
                specific_stage_seconds=specific_secs,
                usable_stage_seconds=sum(iv.seconds for iv in stages),
            )
        )

    sessions = tuple(_deduplicate_and_consolidate(raw_sessions, owned_package_name))
    if sessions:
        start_d = min(s.start.astimezone(tz).date() for s in sessions)
        end_d = max(s.end.astimezone(tz).date() for s in sessions)
    else:
        start_d = end_d = None

    return LoadedSleepExport(
        path=path,
        zone_id=zone_id,
        tz=tz,
        raw_session_count=len(raw_sessions),
        sessions=sessions,
        start_date=start_d,
        end_date=end_d,
    )


def index_sessions_by_local_date(export: LoadedSleepExport) -> dict[date, list[SleepSession]]:
    by_date: dict[date, list[SleepSession]] = {}
    for s in export.sessions:
        cur = s.start.astimezone(export.tz).date()
        end_d = s.end.astimezone(export.tz).date()
        while cur <= end_d:
            by_date.setdefault(cur, []).append(s)
            cur += timedelta(days=1)
    return by_date


def day_bounds(d: date, tz: tzinfo) -> tuple[datetime, datetime, float]:
    start = datetime(d.year, d.month, d.day, 0, 0, 0, tzinfo=tz)
    nxt = d + timedelta(days=1)
    end = datetime(nxt.year, nxt.month, nxt.day, 0, 0, 0, tzinfo=tz)
    return start, end, (end - start).total_seconds()


def project_sessions_on_day(
    d: date,
    candidates: list[SleepSession],
    tz: tzinfo,
) -> list[tuple[float, float, SleepSession]]:
    day_start, day_end, day_len_s = day_bounds(d, tz)
    out: list[tuple[float, float, SleepSession]] = []
    for s in candidates:
        if s.end <= day_start or s.start >= day_end:
            continue
        c0 = max(s.start, day_start)
        c1 = min(s.end, day_end)
        h0 = (c0 - day_start).total_seconds() / day_len_s * 24.0
        h1 = (c1 - day_start).total_seconds() / day_len_s * 24.0
        out.append((h0, h1, s))
    return out


def summarize_export(export: LoadedSleepExport) -> dict:
    durations = sorted(s.duration_hours for s in export.sessions)
    start_dates = sorted({s.start.astimezone(export.tz).date() for s in export.sessions})
    gaps = [
        {"from": a.isoformat(), "to": b.isoformat(), "days": (b - a).days}
        for a, b in zip(start_dates, start_dates[1:])
        if (b - a).days >= 3
    ]
    offsets: dict[str, int] = {}
    for s in export.sessions:
        key = f"{s.start_offset_str or 'null'} -> {s.end_offset_str or 'null'}"
        offsets[key] = offsets.get(key, 0) + 1

    return {
        "file": str(export.path),
        "zoneId": export.zone_id,
        "rawSessionCount": export.raw_session_count,
        "consolidatedSessionCount": len(export.sessions),
        "duplicatesConsolidated": export.raw_session_count - len(export.sessions),
        "withStagesCount": sum(1 for s in export.sessions if s.stages),
        "startDate": export.start_date.isoformat() if export.start_date else None,
        "endDate": export.end_date.isoformat() if export.end_date else None,
        "spanDays": ((export.end_date - export.start_date).days + 1) if (export.start_date and export.end_date) else 0,
        "distinctStartDates": len(start_dates),
        "durationHours": {
            "min": round(durations[0], 2) if durations else None,
            "median": round(durations[len(durations) // 2], 2) if durations else None,
            "max": round(durations[-1], 2) if durations else None,
            "shortUnder3h": sum(1 for x in durations if x < 3.0),
            "medium3to5h": sum(1 for x in durations if 3.0 <= x < 5.0),
            "long5hPlus": sum(1 for x in durations if x >= 5.0),
        },
        "offsets": offsets,
        "gaps3DaysPlus": gaps,
    }
