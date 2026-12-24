# /// script
# requires-python = ">=3.11"
# dependencies = [
#   "pillow>=10.0.0",
#   "tzdata>=2024.1",
# ]
# ///
"""CLI for algorithm-free inspection, validation, and HTML/PNG review of Dark Hour sleep exports.

Run with uv:
  uv run tools/ground_truth/gt_tool.py info data/<export>.json
  uv run tools/ground_truth/gt_tool.py overview data/<export>.json --out build/reports/gt/overview.png
  uv run tools/ground_truth/gt_tool.py chunk data/<export>.json --start 2026-07-01 --days 90 --out-png build/reports/gt/q3.png --out-txt build/reports/gt/q3.txt
  uv run tools/ground_truth/gt_tool.py validate data/<export>.ground-truth.json
  uv run tools/ground_truth/gt_tool.py html data/<export>.json --gt data/<export>.ground-truth.json --out build/reports/gt/review.html
"""

from __future__ import annotations

import argparse
from datetime import date
import json
from pathlib import Path
import sys

# Ensure sibling modules under tools/ground_truth/ are importable when invoked via `uv run`
_SCRIPT_DIR = Path(__file__).resolve().parent
if str(_SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(_SCRIPT_DIR))

from companion import load_companion, validate_companion  # noqa: E402
from render_html import render_html_viewer  # noqa: E402
from render_png import format_chunk_table, render_chunk_png, render_overview_png  # noqa: E402
from sleep_export import load_sleep_export, summarize_export  # noqa: E402


def cmd_info(args: argparse.Namespace) -> int:
    export = load_sleep_export(Path(args.sleep_json), zone_override=args.zone)
    print(json.dumps(summarize_export(export), indent=2))
    return 0


def cmd_overview(args: argparse.Namespace) -> int:
    companion = load_companion(Path(args.gt)) if args.gt else None
    zone = args.zone or (companion.annotation_zone if companion else None)
    export = load_sleep_export(Path(args.sleep_json), zone_override=zone)
    out = render_overview_png(export, Path(args.out), companion=companion)
    print(f"Wrote overview PNG: {out}")
    return 0


def cmd_chunk(args: argparse.Namespace) -> int:
    companion = load_companion(Path(args.gt)) if args.gt else None
    zone = args.zone or (companion.annotation_zone if companion else None)
    export = load_sleep_export(Path(args.sleep_json), zone_override=zone)
    start_d = date.fromisoformat(args.start) if args.start else export.start_date
    if start_d is None:
        raise ValueError("Sleep export has no sessions")
    if args.out_png:
        out_png = render_chunk_png(
            export=export,
            start_date=start_d,
            num_days=args.days,
            out_path=Path(args.out_png),
            companion=companion,
            row_height=args.row_height,
            show_stages=not args.no_stages,
        )
        print(f"Wrote chunk PNG: {out_png}")
    if args.out_txt:
        out_txt = Path(args.out_txt)
        out_txt.parent.mkdir(parents=True, exist_ok=True)
        out_txt.write_text(format_chunk_table(export, start_d, args.days), encoding="utf-8")
        print(f"Wrote chunk table: {out_txt}")
    if not args.out_png and not args.out_txt:
        print(format_chunk_table(export, start_d, args.days), end="")
    return 0


def cmd_strip_png(args: argparse.Namespace) -> int:
    companion = load_companion(Path(args.gt)) if args.gt else None
    zone = args.zone or (companion.annotation_zone if companion else None)
    export = load_sleep_export(Path(args.sleep_json), zone_override=zone)
    if not export.start_date or not export.end_date:
        raise ValueError("Sleep export has no sessions")
    start_d = date.fromisoformat(args.start) if args.start else export.start_date
    end_d = date.fromisoformat(args.end) if args.end else export.end_date
    num_days = (end_d - start_d).days + 1
    out_png = render_chunk_png(
        export=export,
        start_date=start_d,
        num_days=num_days,
        out_path=Path(args.out),
        companion=companion,
        row_height=args.row_height,
        show_stages=not args.no_stages,
    )
    print(f"Wrote strip PNG ({num_days} days): {out_png}")
    return 0


def cmd_validate(args: argparse.Namespace) -> int:
    companion_path = Path(args.companion_json)
    companion = load_companion(companion_path)
    source_path = (companion_path.parent / companion.source_file).resolve()
    export = load_sleep_export(source_path, zone_override=companion.annotation_zone) if source_path.is_file() else None
    report = validate_companion(companion, export)
    print(json.dumps({
        "ok": report.ok,
        "errors": list(report.errors),
        "warnings": list(report.warnings),
        "stats": report.stats,
    }, indent=2))
    return 0 if report.ok else 1


def cmd_html(args: argparse.Namespace) -> int:
    companion = load_companion(Path(args.gt)) if args.gt else None
    zone = args.zone or (companion.annotation_zone if companion else None)
    export = load_sleep_export(Path(args.sleep_json), zone_override=zone)
    preds = [Path(p) for p in (args.predictions or [])]
    out = render_html_viewer(export, Path(args.out), companion=companion, prediction_paths=preds)
    print(f"Wrote interactive HTML inspector: {out}")
    return 0


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(description="Dark Hour ground-truth inspection and review toolkit.")
    sub = p.add_subparsers(dest="command", required=True)

    p_info = sub.add_parser("info", help="Print summary statistics for a Health Connect sleep export JSON.")
    p_info.add_argument("sleep_json")
    p_info.add_argument("--zone", default=None, help="Override display/analysis zoneId.")
    p_info.set_defaults(func=cmd_info)

    p_ov = sub.add_parser("overview", help="Render a multi-year double-plotted overview PNG.")
    p_ov.add_argument("sleep_json")
    p_ov.add_argument("--out", required=True, help="Output PNG path.")
    p_ov.add_argument("--gt", default=None, help="Optional companion .ground-truth.json overlay.")
    p_ov.add_argument("--zone", default=None)
    p_ov.set_defaults(func=cmd_overview)

    p_chunk = sub.add_parser("chunk", help="Render a detailed N-day actogram PNG and/or daily text table.")
    p_chunk.add_argument("sleep_json")
    p_chunk.add_argument("--start", default=None, help="Start date YYYY-MM-DD (defaults to export start).")
    p_chunk.add_argument("--days", type=int, default=90, help="Number of days to include (default 90).")
    p_chunk.add_argument("--out-png", default=None, help="Output PNG path.")
    p_chunk.add_argument("--out-txt", default=None, help="Output daily text table path.")
    p_chunk.add_argument("--gt", default=None, help="Optional companion .ground-truth.json overlay.")
    p_chunk.add_argument("--row-height", type=int, default=10, help="Row height in pixels (default 10).")
    p_chunk.add_argument("--no-stages", action="store_true", help="Hide REM/Deep/Wake stage sub-bands.")
    p_chunk.add_argument("--zone", default=None)
    p_chunk.set_defaults(func=cmd_chunk)

    p_strip = sub.add_parser("strip-png", help="Render a continuous tall PNG across a custom or full date range.")
    p_strip.add_argument("sleep_json")
    p_strip.add_argument("--out", required=True, help="Output PNG path.")
    p_strip.add_argument("--start", default=None)
    p_strip.add_argument("--end", default=None)
    p_strip.add_argument("--gt", default=None)
    p_strip.add_argument("--row-height", type=int, default=6)
    p_strip.add_argument("--no-stages", action="store_true")
    p_strip.add_argument("--zone", default=None)
    p_strip.set_defaults(func=cmd_strip_png)

    p_val = sub.add_parser("validate", help="Validate a companion .ground-truth.json file.")
    p_val.add_argument("companion_json")
    p_val.set_defaults(func=cmd_validate)

    p_html = sub.add_parser("html", help="Generate a self-contained HTML actogram inspector.")
    p_html.add_argument("sleep_json")
    p_html.add_argument("--out", required=True, help="Output HTML path.")
    p_html.add_argument("--gt", default=None, help="Optional companion .ground-truth.json overlay.")
    p_html.add_argument(
        "--predictions",
        nargs="*",
        default=[],
        help="Optional :core:exportCircadianPredictions JSON file(s) for review comparison.",
    )
    p_html.add_argument("--zone", default=None)
    p_html.set_defaults(func=cmd_html)

    return p


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    return args.func(args)


if __name__ == "__main__":
    raise SystemExit(main())
