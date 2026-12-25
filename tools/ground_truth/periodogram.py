"""Circular harmonic periodogram for sleep exports.

Mirrors `:core` `Periodogram.kt` so HTML review reports display an exact periodogram
without requiring algorithm predictions or JVM execution.
"""

from __future__ import annotations

import math

from sleep_export import LoadedSleepExport, parse_zone


def compute_periodogram(
    export: LoadedSleepExport,
    min_period: float = 23.0,
    max_period: float = 26.0,
    step: float = 0.01,
) -> dict | None:
    """Compute a sliding-window circular harmonic periodogram over main sleeps."""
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
