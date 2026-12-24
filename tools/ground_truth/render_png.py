"""Algorithm-free PNG actogram and text-table renderers for visual inspection and self-verification."""

from __future__ import annotations

from datetime import date, datetime, timedelta
from pathlib import Path

from PIL import Image, ImageDraw

from companion import CompanionGroundTruth, OverlayDay, expand_overlay
from sleep_export import (
    LoadedSleepExport,
    SleepSession,
    day_bounds,
    index_sessions_by_local_date,
    project_sessions_on_day,
)

BG_COLOR = (16, 18, 24, 255)
WEEKEND_GUTTER_COLOR = (28, 33, 46, 255)
GRID_2H_COLOR = (34, 38, 48, 255)
GRID_6H_COLOR = (60, 68, 86, 255)
GRID_MIDNIGHT_COLOR = (120, 130, 160, 255)
WEEK_LINE_COLOR = (55, 62, 78, 255)
TEXT_PRIMARY = (225, 232, 245, 255)
TEXT_MUTED = (145, 155, 175, 255)
TEXT_DIM = (102, 112, 132, 255)

SLEEP_LONG_COLOR = (85, 165, 255, 235)
SLEEP_MED_COLOR = (65, 205, 175, 225)
SLEEP_SHORT_COLOR = (225, 155, 65, 215)

STAGE_REM_COLOR = (225, 110, 210, 255)
STAGE_DEEP_COLOR = (35, 75, 175, 255)
STAGE_WAKE_COLOR = (242, 215, 105, 255)

GT_BAND_SCORABLE = (255, 110, 80, 68)
GT_BAND_NON_SCORABLE = (195, 120, 235, 58)
GT_MIDPOINT_SCORABLE = (255, 165, 75, 230)
GT_MIDPOINT_NON_SCORABLE = (210, 140, 245, 210)
CP_COLORS = {
    "high": (80, 245, 145, 255),
    "medium": (255, 225, 80, 255),
    "low": (255, 95, 145, 255),
}


def _session_color(session: SleepSession) -> tuple[int, int, int, int]:
    if session.duration_hours >= 5.0:
        return SLEEP_LONG_COLOR
    if session.duration_hours >= 3.0:
        return SLEEP_MED_COLOR
    return SLEEP_SHORT_COLOR


def _overlay_by_date(companion: CompanionGroundTruth | None) -> dict[date, OverlayDay]:
    if companion is None:
        return {}
    return {day.date: day for day in expand_overlay(companion)}


def _draw_overlay_for_row(
    od: ImageDraw.ImageDraw,
    row_date: date,
    yy: int,
    row_h: int,
    gutter: int,
    plot_w: int,
    overlay_map: dict[date, OverlayDay],
    double_plot: bool = True,
) -> None:
    if not overlay_map:
        return
    total_hours = 48.0 if double_plot else 24.0
    halves = [(0, row_date), (1, row_date + timedelta(days=1))] if double_plot else [(0, row_date)]
    for half, cur_d in halves:
        for delta_day in (-1, 0, 1):
            ref = overlay_map.get(cur_d + timedelta(days=delta_day))
            if ref is None:
                continue
            mid_clock = ref.midpoint_hour % 24.0
            half_dur = (ref.night_end_hour - ref.night_start_hour) / 2.0
            ns = mid_clock - half_dur + delta_day * 24.0
            ne = mid_clock + half_dur + delta_day * 24.0
            c0 = max(0.0, ns)
            c1 = min(24.0, ne)
            if c1 > c0:
                px0 = gutter + int((half * 24.0 + c0) / total_hours * plot_w)
                px1 = max(px0 + 1, gutter + int((half * 24.0 + c1) / total_hours * plot_w))
                band_col = GT_BAND_SCORABLE if ref.scorable else GT_BAND_NON_SCORABLE
                od.rectangle([px0, yy, px1, yy + row_h - 1], fill=band_col)
            mc = mid_clock + delta_day * 24.0
            if 0.0 <= mc <= 24.0:
                mx = gutter + int((half * 24.0 + mc) / total_hours * plot_w)
                mid_col = GT_MIDPOINT_SCORABLE if ref.scorable else GT_MIDPOINT_NON_SCORABLE
                od.rectangle([mx - 1, yy, mx + 1, yy + row_h - 1], fill=mid_col)


def render_overview_png(
    export: LoadedSleepExport,
    out_path: Path,
    companion: CompanionGroundTruth | None = None,
) -> Path:
    """Render side-by-side double-plotted yearly strips across the entire export span."""
    if not export.start_date or not export.end_date:
        raise ValueError("Sleep export contains no sessions")

    years = list(range(export.start_date.year, export.end_date.year + 1))
    by_date = index_sessions_by_local_date(export)
    overlay_map = _overlay_by_date(companion)

    col_w = 240  # 48h -> 5px/hr
    gutter_w = 56
    panel_w = gutter_w + col_w + 16
    row_h = 2
    header_h = 40
    max_days = 366
    img_w = panel_w * len(years) + 20
    img_h = header_h + max_days * row_h + 24

    im = Image.new("RGBA", (img_w, img_h), BG_COLOR)
    overlay_img = Image.new("RGBA", (img_w, img_h), (0, 0, 0, 0))
    dr = ImageDraw.Draw(im)
    od = ImageDraw.Draw(overlay_img)

    for yi, yr in enumerate(years):
        x0 = 10 + yi * panel_w
        dr.text((x0 + gutter_w + 92, 6), str(yr), fill=TEXT_PRIMARY)
        for hr in (0, 12, 24, 36, 48):
            tx = x0 + gutter_w + int(hr / 48.0 * col_w)
            line_col = GRID_MIDNIGHT_COLOR if hr == 24 else GRID_6H_COLOR
            dr.line([(tx, header_h), (tx, header_h + max_days * row_h)], fill=line_col, width=1)
            dr.text((tx - 6, 22), f"{hr % 24:02d}", fill=TEXT_MUTED)

        d = date(yr, 1, 1)
        end_y = date(yr, 12, 31)
        row_i = 0
        while d <= end_y:
            yy = header_h + row_i * row_h
            if d.day == 1:
                dr.line([(x0 + gutter_w, yy), (x0 + gutter_w + col_w, yy)], fill=WEEK_LINE_COLOR, width=1)
                dr.text((x0 + 4, yy - 2), d.strftime("%b %d"), fill=TEXT_MUTED)

            _draw_overlay_for_row(od, d, yy, row_h, x0 + gutter_w, col_w, overlay_map, double_plot=True)

            for half, cur_d in ((0, d), (1, d + timedelta(days=1))):
                for h0, h1, s in project_sessions_on_day(cur_d, by_date.get(cur_d, []), export.tz):
                    px0 = x0 + gutter_w + int((half * 24.0 + h0) / 48.0 * col_w)
                    px1 = max(px0 + 1, x0 + gutter_w + int((half * 24.0 + h1) / 48.0 * col_w))
                    dr.rectangle([px0, yy, px1, yy + row_h - 1], fill=_session_color(s))
            d += timedelta(days=1)
            row_i += 1

    out_path.parent.mkdir(parents=True, exist_ok=True)
    Image.alpha_composite(im, overlay_img).convert("RGB").save(out_path)
    return out_path


def render_chunk_png(
    export: LoadedSleepExport,
    start_date: date,
    num_days: int,
    out_path: Path,
    companion: CompanionGroundTruth | None = None,
    row_height: int = 10,
    show_stages: bool = True,
) -> Path:
    """Render a detailed double-plotted actogram PNG for visual labeling or overlay verification."""
    if num_days < 1:
        raise ValueError("num_days must be >= 1")

    by_date = index_sessions_by_local_date(export)
    overlay_map = _overlay_by_date(companion)

    plot_w = 960  # 48h -> 20px/hr
    gutter = 104
    top_h = 46
    w = gutter + plot_w + 32
    h = top_h + num_days * row_height + 28

    im = Image.new("RGBA", (w, h), BG_COLOR)
    overlay_img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    dr = ImageDraw.Draw(im)
    od = ImageDraw.Draw(overlay_img)

    end_date = start_date + timedelta(days=num_days - 1)
    title = f"Double-plotted actogram: {start_date.isoformat()} to {end_date.isoformat()} ({export.zone_id})"
    if companion is not None:
        title += " + Ground Truth Overlay"
    dr.text((gutter, 8), title, fill=TEXT_PRIMARY)

    for hr in range(0, 49, 2):
        tx = gutter + int(hr / 48.0 * plot_w)
        col = GRID_MIDNIGHT_COLOR if hr == 24 else (GRID_6H_COLOR if hr % 6 == 0 else GRID_2H_COLOR)
        dr.line([(tx, top_h), (tx, top_h + num_days * row_height)], fill=col, width=1)
        dr.text((tx - 6, 26), f"{hr % 24:02d}", fill=TEXT_MUTED)

    for i in range(num_days):
        d = start_date + timedelta(days=i)
        yy = top_h + i * row_height
        if d.weekday() >= 5:
            dr.rectangle([0, yy, gutter - 2, yy + row_height - 1], fill=WEEKEND_GUTTER_COLOR)

        if i % 7 == 0 or d.day == 1:
            dr.line([(gutter, yy), (gutter + plot_w, yy)], fill=WEEK_LINE_COLOR, width=1)
            dr.text((6, yy), f"{d.isoformat()} {d.strftime('%a')}", fill=TEXT_PRIMARY)
        elif row_height >= 9 and i % 2 == 0:
            dr.text((14, yy), f"{d.strftime('%m-%d')} {d.strftime('%a')[0]}", fill=TEXT_DIM)

        _draw_overlay_for_row(od, d, yy, row_height, gutter, plot_w, overlay_map, double_plot=True)

        pad = 2 if row_height >= 9 else 1
        for half, cur_d in ((0, d), (1, d + timedelta(days=1))):
            cands = by_date.get(cur_d, [])
            day_start, day_end, day_len_s = day_bounds(cur_d, export.tz)
            for h0, h1, s in project_sessions_on_day(cur_d, cands, export.tz):
                px0 = gutter + int((half * 24.0 + h0) / 48.0 * plot_w)
                px1 = max(px0 + 1, gutter + int((half * 24.0 + h1) / 48.0 * plot_w))
                dr.rectangle([px0, yy + pad, px1, yy + row_height - pad - 1], fill=_session_color(s))

                if show_stages and row_height >= 8 and s.stages:
                    for stg in s.stages:
                        if stg.end <= day_start or stg.start >= day_end:
                            continue
                        sh0 = (max(stg.start, day_start) - day_start).total_seconds() / day_len_s * 24.0
                        sh1 = (min(stg.end, day_end) - day_start).total_seconds() / day_len_s * 24.0
                        spx0 = gutter + int((half * 24.0 + sh0) / 48.0 * plot_w)
                        spx1 = max(spx0 + 1, gutter + int((half * 24.0 + sh1) / 48.0 * plot_w))
                        if stg.level == "rem":
                            dr.rectangle([spx0, yy + 1, spx1, yy + 3], fill=STAGE_REM_COLOR)
                        elif stg.level == "deep":
                            dr.rectangle([spx0, yy + row_height - 4, spx1, yy + row_height - 2], fill=STAGE_DEEP_COLOR)
                        elif stg.level == "wake":
                            mid_y = yy + row_height // 2
                            dr.rectangle([spx0, mid_y, spx1, mid_y + 1], fill=STAGE_WAKE_COLOR)

    if companion is not None:
        for cp in companion.control_points:
            i = (cp.date - start_date).days
            clock_m = cp.midpoint_hour % 24.0
            dot_col = CP_COLORS.get(cp.confidence, CP_COLORS["high"])
            if 0 <= i < num_days:
                cx = gutter + int(clock_m / 48.0 * plot_w)
                cy = top_h + i * row_height + row_height // 2
                od.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=dot_col, outline=(0, 0, 0, 255))
            if 1 <= i <= num_days:
                cx = gutter + int((24.0 + clock_m) / 48.0 * plot_w)
                cy = top_h + (i - 1) * row_height + row_height // 2
                od.ellipse([cx - 4, cy - 4, cx + 4, cy + 4], fill=dot_col, outline=(0, 0, 0, 255))

    out_path.parent.mkdir(parents=True, exist_ok=True)
    Image.alpha_composite(im, overlay_img).convert("RGB").save(out_path)
    return out_path


def format_chunk_table(
    export: LoadedSleepExport,
    start_date: date,
    num_days: int,
) -> str:
    """Format a compact per-day session table with exact local hours, duration, midpoint, score, and stage %."""
    end_date = start_date + timedelta(days=num_days - 1)
    by_start: dict[date, list[SleepSession]] = {}
    for s in export.sessions:
        sd = s.start.astimezone(export.tz).date()
        if start_date <= sd <= end_date:
            by_start.setdefault(sd, []).append(s)

    lines = [
        f"# Sleep sessions {start_date.isoformat()}..{end_date.isoformat()} ({export.zone_id})",
        "date       | dow | sessions (start-end local_h, dur_h, mid_h_from_00:00, score, W/R/D%)",
    ]
    for i in range(num_days):
        d = start_date + timedelta(days=i)
        d_start = datetime(d.year, d.month, d.day, 0, 0, 0, tzinfo=export.tz)
        parts: list[str] = []
        for s in by_start.get(d, []):
            sh = (s.start - d_start).total_seconds() / 3600.0
            eh = (s.end - d_start).total_seconds() / 3600.0
            mh = (sh + eh) / 2.0
            tot_m = max(1.0, s.duration_hours * 60.0)
            w_pct = int(round(100.0 * s.wake_minutes / tot_m))
            r_pct = int(round(100.0 * s.rem_minutes / tot_m))
            d_pct = int(round(100.0 * s.deep_minutes / tot_m))
            parts.append(
                f"{sh:05.2f}-{eh:05.2f} ({s.duration_hours:.2f}h, mid={mh:.2f}, sc={s.sleep_score:.2f}, "
                f"W{w_pct:02d}/R{r_pct:02d}/D{d_pct:02d})"
            )
        lines.append(f"{d.isoformat()} | {d.strftime('%a')} | " + ("; ".join(parts) if parts else "(none)"))
    return "\n".join(lines) + "\n"
