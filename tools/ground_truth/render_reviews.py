# /// script
# requires-python = ">=3.11"
# dependencies = [
#   "tzdata>=2024.1",
# ]
# ///
"""Generate interactive HTML review reports (with algorithm predictions) for all sleep exports in /data.

Run with uv:
  uv run tools/ground_truth/render_reviews.py
  uv run tools/ground_truth/render_reviews.py --extra-days 30
  uv run tools/ground_truth/render_reviews.py --algorithms circular-ssm-v1
  uv run tools/ground_truth/render_reviews.py --skip-predictions
  uv run tools/ground_truth/render_reviews.py toasty27-2024
"""

from __future__ import annotations

import argparse
import os
from pathlib import Path
import subprocess
import sys

_SCRIPT_DIR = Path(__file__).resolve().parent
_REPO_ROOT = _SCRIPT_DIR.parent.parent
if str(_SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(_SCRIPT_DIR))

from companion import load_companion  # noqa: E402
from render_html import render_html_viewer  # noqa: E402
from sleep_export import load_sleep_export  # noqa: E402


def discover_sleep_exports(data_dir: Path, filters: list[str] | None = None) -> list[Path]:
    """Return sorted Dark Hour sleep export JSON files in data_dir."""
    if not data_dir.is_dir():
        raise FileNotFoundError(f"Data directory not found: {data_dir}")
    exports = sorted(
        p
        for p in data_dir.iterdir()
        if p.is_file()
        and p.name.endswith(".json")
        and not p.name.endswith(".ground-truth.json")
        and not p.name.endswith(".predictions.json")
    )
    if filters:
        lowered = [f.lower() for f in filters]
        exports = [p for p in exports if any(tok in p.name.lower() for tok in lowered)]
    return exports


def _gradle_executable(repo_root: Path) -> Path:
    name = "gradlew.bat" if os.name == "nt" else "gradlew"
    exe = repo_root / name
    if not exe.is_file():
        raise FileNotFoundError(f"Gradle wrapper not found: {exe}")
    return exe


def export_predictions_via_gradle(
    repo_root: Path,
    input_path: Path,
    out_dir: Path,
    algorithms: str = "all",
    extra_days: int = 30,
) -> None:
    """Invoke `:core:exportCircadianPredictions` for a file or directory."""
    out_dir.mkdir(parents=True, exist_ok=True)
    cmd = [
        str(_gradle_executable(repo_root)),
        ":core:exportCircadianPredictions",
        f"-PexportInput={input_path.resolve()}",
        f"-PexportOutput={out_dir.resolve()}",
        f"-PexportAlgorithms={algorithms}",
        f"-PexportExtraDays={extra_days}",
        "--console=plain",
    ]
    print(f"Running {':core:exportCircadianPredictions'} for {input_path}...", file=sys.stderr)
    subprocess.run(cmd, cwd=repo_root, check=True)


def render_all_reviews(
    data_dir: Path,
    out_dir: Path,
    algorithms: str = "all",
    extra_days: int = 30,
    skip_predictions: bool = False,
    filters: list[str] | None = None,
    repo_root: Path = _REPO_ROOT,
) -> list[Path]:
    exports = discover_sleep_exports(data_dir, filters)
    if not exports:
        raise FileNotFoundError(f"No matching sleep export JSON files found in {data_dir}")

    out_dir.mkdir(parents=True, exist_ok=True)
    if not skip_predictions:
        if not filters:
            export_predictions_via_gradle(
                repo_root=repo_root,
                input_path=data_dir,
                out_dir=out_dir,
                algorithms=algorithms,
                extra_days=extra_days,
            )
        else:
            for export_path in exports:
                export_predictions_via_gradle(
                    repo_root=repo_root,
                    input_path=export_path,
                    out_dir=out_dir,
                    algorithms=algorithms,
                    extra_days=extra_days,
                )

    rendered: list[Path] = []
    for export_path in exports:
        stem = export_path.stem
        companion_path = export_path.with_name(f"{stem}.ground-truth.json")
        companion = load_companion(companion_path) if companion_path.is_file() else None
        zone = companion.annotation_zone if companion else None
        loaded_export = load_sleep_export(export_path, zone_override=zone)

        pred_path = out_dir / f"{stem}.predictions.json"
        pred_paths = [pred_path] if pred_path.is_file() else []

        html_out = out_dir / f"{stem}.review.html"
        render_html_viewer(
            export=loaded_export,
            out_path=html_out,
            companion=companion,
            prediction_paths=pred_paths,
        )
        rendered.append(html_out.resolve())

    return rendered


def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(
        description="Run :core circadian algorithms and generate HTML review reports for /data exports.",
    )
    p.add_argument(
        "filters",
        nargs="*",
        help="Optional substring filter(s) to render only matching filenames in --data-dir.",
    )
    p.add_argument(
        "--data-dir",
        type=Path,
        default=_REPO_ROOT / "data",
        help="Directory containing Dark Hour sleep export JSON files (default: <repo>/data).",
    )
    p.add_argument(
        "--out-dir",
        type=Path,
        default=_REPO_ROOT / "build" / "reports" / "gt-review",
        help="Output directory for prediction sidecars and HTML reports (default: build/reports/gt-review).",
    )
    p.add_argument(
        "--algorithms",
        default="all",
        help="Comma-separated algorithm IDs or 'all' (default: all).",
    )
    p.add_argument(
        "--extra-days",
        type=int,
        default=30,
        help="Forecast days appended after the last sleep record (default: 30).",
    )
    p.add_argument(
        "--skip-predictions",
        action="store_true",
        help="Skip Gradle prediction export and reuse any existing *.predictions.json in --out-dir.",
    )
    return p


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    rendered = render_all_reviews(
        data_dir=args.data_dir,
        out_dir=args.out_dir,
        algorithms=args.algorithms,
        extra_days=args.extra_days,
        skip_predictions=args.skip_predictions,
        filters=args.filters or None,
    )
    print("\nGenerated HTML review reports:")
    for path in rendered:
        print(path)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
