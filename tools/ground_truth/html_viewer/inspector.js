(() => {
  "use strict";
  const V = (window.DarkHourViewer = window.DarkHourViewer || {});

  function renderDatasetSummary(meta, container) {
    const datasetRows = [
      ["Span", `${meta.startDate} → ${meta.endDate} (${meta.totalDays}d)`],
      ["Zone", meta.zoneId],
      ["Sessions", `${meta.sessions} (from ${meta.rawSessions} raw)`],
      ["Companion", meta.companionFile || "(none)"],
      ["Control points", `${meta.controlPoints} (${meta.regimes} regimes)`],
    ];
    if (meta.skillVersion) datasetRows.push(["Skill version", meta.skillVersion]);
    if (meta.model) datasetRows.push(["Labeled by", meta.model]);
    if (meta.createdAt) datasetRows.push(["Produced", meta.createdAt]);
    container.innerHTML = datasetRows
      .map(([k, v]) => `<div class="kv"><span>${k}</span><span>${v}</span></div>`)
      .join("");
  }

  function updateMetricsBar(state, metricsBar, prevStreakBtn, nextStreakBtn) {
    const { data, rows } = state;
    const parts = [];
    const activeAlgs = data.algorithms.filter((a) => state.algEnabled.get(a.id));
    state.activeStreaks = [];

    if (!data.meta.companionFile) {
      parts.push(`<span>Showing <strong>${data.meta.totalDays}</strong> days (${data.meta.sessions} consolidated sleep sessions)</span>`);
      activeAlgs.forEach((a) => {
        parts.push(
          `<span><span class="swatch" style="background:${state.algColor.get(a.id)}"></span> ` +
          `<strong>${a.id}</strong> τ=${a.globalTau.toFixed(2)}h (${a.globalDailyDrift >= 0 ? "+" : ""}${(a.globalDailyDrift * 60).toFixed(1)}m/d)</span>`
        );
      });
    } else if (activeAlgs.length === 0) {
      const scorable = rows.filter((r) => r.gt && r.gt.sc).length;
      const nonSc = rows.filter((r) => r.gt && !r.gt.sc).length;
      parts.push(`<span>Ground Truth: <strong>${scorable}</strong> scorable days, <strong>${nonSc}</strong> non-scorable, <strong>${data.meta.controlPoints}</strong> control points</span>`);
    } else {
      activeAlgs.forEach((a, idx) => {
        const errs = [];
        for (const r of rows) {
          if (!r.gt || !r.gt.sc) continue;
          const p = a.days[r.d];
          if (!p || p.fc || p.gap) continue;
          errs.push(Math.abs(V.signedCircErr((p.s + p.e) / 2, r.gt.m)));
        }
        const streaks = V.computeStreaks(rows, a);
        if (idx === 0) state.activeStreaks = streaks;
        if (errs.length > 0) {
          errs.sort((x, y) => x - y);
          const mean = errs.reduce((s, x) => s + x, 0) / errs.length;
          const med = errs[Math.floor(errs.length * 0.5)];
          const p90 = errs[Math.min(errs.length - 1, Math.floor(errs.length * 0.9))];
          parts.push(
            `<span><span class="swatch" style="background:${state.algColor.get(a.id)}"></span> ` +
            `<strong>${a.id}</strong> n=${errs.length} MAE=<strong>${mean.toFixed(2)}h</strong> ` +
            `med=${med.toFixed(2)}h p90=${p90.toFixed(2)}h streaks(>2h)=<strong>${streaks.length}</strong></span>`
          );
        }
      });
    }

    metricsBar.innerHTML = parts.join(" &nbsp;|&nbsp; ");
    const showNav = state.activeStreaks.length > 0;
    prevStreakBtn.style.display = showNav ? "" : "none";
    nextStreakBtn.style.display = showNav ? "" : "none";
    state.streakIndex = -1;
  }

  function renderDayDetails(state, dateStr, container) {
    const idx = state.rowByDate.get(dateStr);
    if (idx === undefined) return;
    const r = state.rows[idx];
    let htmlStr = `<div class="kv"><span>Date</span><strong>${r.d} (${V.DOW_NAMES[r.dow]})</strong></div>`;

    if (r.gt) {
      const confBadge = `<span class="badge b-${r.gt.c}">${r.gt.c}</span>`;
      const scBadge = r.gt.sc ? "" : `<span class="badge b-nonsc">non-scorable</span>`;
      htmlStr += `<div class="kv"><span>Ground Truth</span><span>${V.fmtHour(r.gt.s)}–${V.fmtHour(r.gt.e)} (mid ${V.fmtHour(r.gt.m)})</span></div>`;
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

    const activeAlgs = state.data.algorithms.filter((a) => state.algEnabled.get(a.id));
    if (activeAlgs.length > 0) {
      htmlStr += `<div style="margin-top:8px;border-top:1px solid #232c3d;padding-top:6px">`;
      activeAlgs.forEach((a) => {
        const p = a.days[r.d];
        if (!p || p.gap) {
          htmlStr += `<div class="kv"><span>${a.id}</span><span>(gap/none)</span></div>`;
        } else {
          const mid = (p.s + p.e) / 2;
          const err = r.gt ? V.signedCircErr(mid, r.gt.m) : null;
          const errTxt = err !== null ? ` | err ${(err >= 0 ? "+" : "") + err.toFixed(2)}h` : "";
          htmlStr += `<div class="kv"><span><span class="swatch" style="background:${state.algColor.get(a.id)}"></span> ${a.id}</span><span>${V.fmtHour(mid)} (τ=${p.tau.toFixed(2)}h)${errTxt}</span></div>`;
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
    container.innerHTML = htmlStr;
  }

  V.renderDatasetSummary = renderDatasetSummary;
  V.updateMetricsBar = updateMetricsBar;
  V.renderDayDetails = renderDayDetails;
})();
