(() => {
  "use strict";
  const V = (window.DarkHourViewer = window.DarkHourViewer || {});

  V.ALG_PALETTE = ["#38e8ff", "#a7ff4d", "#ff66d9", "#ffd166", "#ff8fab"];
  V.GUTTER = 104;
  V.DOW_NAMES = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"];

  function normHour(h) {
    return ((h % 24) + 24) % 24;
  }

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

  function buildGtTauSeries(rows) {
    const series = new Array(rows.length).fill(null);
    for (let i = 1; i < rows.length; i++) {
      const prev = rows[i - 1].gt;
      const cur = rows[i].gt;
      if (prev && cur && prev.sc && cur.sc) {
        series[i] = 24.0 + (cur.m - prev.m);
      }
    }
    return series;
  }

  function computeStreaks(rows, alg) {
    const streaks = [];
    let cur = null;
    for (const r of rows) {
      if (!r.gt || !r.gt.sc) {
        if (cur) {
          if (cur.len >= 3) streaks.push(cur);
          cur = null;
        }
        continue;
      }
      const p = alg.days[r.d];
      if (!p || p.fc || p.gap) {
        if (cur) {
          if (cur.len >= 3) streaks.push(cur);
          cur = null;
        }
        continue;
      }
      const err = Math.abs(signedCircErr((p.s + p.e) / 2, r.gt.m));
      if (err > 2.0) {
        if (!cur) cur = { start: r.d, end: r.d, len: 1, peak: err };
        else {
          cur.end = r.d;
          cur.len += 1;
          cur.peak = Math.max(cur.peak, err);
        }
      } else if (cur) {
        if (cur.len >= 3) streaks.push(cur);
        cur = null;
      }
    }
    if (cur && cur.len >= 3) streaks.push(cur);
    return streaks;
  }

  function displayIndexToChron(state, dispIdx) {
    return state.newestFirst ? state.rows.length - 1 - dispIdx : dispIdx;
  }

  function chronToDisplayIndex(state, chronIdx) {
    return state.newestFirst ? state.rows.length - 1 - chronIdx : chronIdx;
  }

  V.normHour = normHour;
  V.signedCircErr = signedCircErr;
  V.fmtHour = fmtHour;
  V.buildGtTauSeries = buildGtTauSeries;
  V.computeStreaks = computeStreaks;
  V.displayIndexToChron = displayIndexToChron;
  V.chronToDisplayIndex = chronToDisplayIndex;
})();
