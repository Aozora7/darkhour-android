(() => {
  "use strict";
  const V = (window.DarkHourViewer = window.DarkHourViewer || {});

  const TAU_PAD = { left: 46, right: 14, top: 10, bottom: 22 };
  const PGRAM_PAD = { left: 40, right: 12, top: 10, bottom: 22 };

  function drawTauChart(state, tauCanvas, tauReadout) {
    if (!state.showCharts) return;
    const { data, rows, gtTauSeries, showGt } = state;
    const dpr = window.devicePixelRatio || 1;
    const w = tauCanvas.width / dpr;
    const h = tauCanvas.height / dpr;
    if (w < 40 || h < 30) return;
    const ctx = tauCanvas.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.fillStyle = "#0f131b";
    ctx.fillRect(0, 0, w, h);

    const plotL = TAU_PAD.left;
    const plotR = w - TAU_PAD.right;
    const plotT = TAU_PAD.top;
    const plotB = h - TAU_PAD.bottom;
    const plotW = Math.max(1, plotR - plotL);
    const plotH = Math.max(1, plotB - plotT);

    const activeAlgs = data.algorithms.filter((a) => state.algEnabled.get(a.id));
    let minTau = 23.6;
    let maxTau = 25.4;
    for (const alg of activeAlgs) {
      for (const r of rows) {
        const p = alg.days[r.d];
        if (p && !p.gap && Number.isFinite(p.tau)) {
          if (p.tau < minTau) minTau = p.tau;
          if (p.tau > maxTau) maxTau = p.tau;
        }
      }
    }
    if (showGt && data.meta.companionFile) {
      for (let i = 0; i < gtTauSeries.length; i++) {
        const v = gtTauSeries[i];
        if (v !== null && Number.isFinite(v)) {
          if (v < minTau) minTau = v;
          if (v > maxTau) maxTau = v;
        }
      }
    }
    minTau = Math.max(21.5, Math.floor((minTau - 0.15) * 2) / 2);
    maxTau = Math.min(27.5, Math.ceil((maxTau + 0.15) * 2) / 2);
    if (maxTau - minTau < 1.0) {
      minTau -= 0.5;
      maxTau += 0.5;
    }

    const xOf = (idx) => plotL + (rows.length > 1 ? (idx / (rows.length - 1)) * plotW : plotW / 2);
    const yOf = (tau) => plotB - ((tau - minTau) / (maxTau - minTau)) * plotH;

    // Horizontal gridlines & Y ticks
    ctx.font = "10px ui-monospace, SFMono-Regular, Menlo, monospace";
    ctx.textBaseline = "middle";
    const yStep = (maxTau - minTau) > 3.5 ? 1.0 : 0.5;
    for (let t = Math.ceil(minTau / yStep) * yStep; t <= maxTau + 1e-6; t += yStep) {
      const y = yOf(t);
      const is24 = Math.abs(t - 24.0) < 1e-4;
      ctx.strokeStyle = is24 ? "#526380" : "#1c2433";
      ctx.lineWidth = is24 ? 1.2 : 1;
      ctx.beginPath();
      ctx.moveTo(plotL, y);
      ctx.lineTo(plotR, y);
      ctx.stroke();
      ctx.fillStyle = is24 ? "#dce6f8" : "#8896b0";
      ctx.textAlign = "right";
      ctx.fillText(`${t.toFixed(1)}h`, plotL - 5, y);
    }

    // X ticks (years or months depending on span)
    ctx.textAlign = "center";
    ctx.textBaseline = "top";
    const spanDays = rows.length;
    const minPxBetweenLabels = 56;
    let lastLabelX = -1e9;
    for (let i = 0; i < rows.length; i++) {
      const dStr = rows[i].d;
      const isYear = dStr.endsWith("-01-01");
      const isMonth = dStr.endsWith("-01");
      if (spanDays > 500 && !isYear && !(spanDays < 900 && dStr.endsWith("-07-01"))) continue;
      if (spanDays <= 500 && !isMonth) continue;
      const x = xOf(i);
      if (x - lastLabelX < minPxBetweenLabels) continue;
      lastLabelX = x;
      ctx.strokeStyle = isYear ? "#2c384d" : "#1a2230";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(x, plotT);
      ctx.lineTo(x, plotB);
      ctx.stroke();
      ctx.fillStyle = isYear ? "#c6d3ea" : "#8896b0";
      ctx.fillText(dStr.slice(0, 7), x, plotB + 5);
    }

    // Ground truth tau line (dashed orange)
    if (showGt && data.meta.companionFile) {
      ctx.save();
      ctx.strokeStyle = "rgba(255, 122, 82, 0.85)";
      ctx.lineWidth = 1.4;
      ctx.setLineDash([4, 3]);
      ctx.beginPath();
      let started = false;
      for (let i = 0; i < rows.length; i++) {
        const v = gtTauSeries[i];
        if (v === null || !Number.isFinite(v)) {
          started = false;
          continue;
        }
        const x = xOf(i);
        const y = yOf(Math.max(minTau, Math.min(maxTau, v)));
        if (!started) {
          ctx.moveTo(x, y);
          started = true;
        } else {
          ctx.lineTo(x, y);
        }
      }
      ctx.stroke();
      ctx.restore();
    }

    // Algorithm single continuous lines (solid for observed, dashed for forecast)
    for (const alg of activeAlgs) {
      const color = state.algColor.get(alg.id);
      for (const forecastPass of [false, true]) {
        ctx.save();
        ctx.strokeStyle = color;
        ctx.lineWidth = forecastPass ? 1.3 : 1.8;
        ctx.globalAlpha = forecastPass ? 0.65 : 0.95;
        if (forecastPass) ctx.setLineDash([3, 3]);
        ctx.beginPath();
        let started = false;
        for (let i = 0; i < rows.length; i++) {
          const p = alg.days[rows[i].d];
          if (!p || p.gap || Boolean(p.fc) !== forecastPass || !Number.isFinite(p.tau)) {
            started = false;
            continue;
          }
          const x = xOf(i);
          const y = yOf(Math.max(minTau, Math.min(maxTau, p.tau)));
          if (!started) {
            ctx.moveTo(x, y);
            started = true;
          } else {
            ctx.lineTo(x, y);
          }
        }
        ctx.stroke();
        ctx.restore();
      }
    }

    // Synchronized cursor from tau hover, actogram hover, or pinned date
    const activeIdx = state.tauHoverIdx !== null
      ? state.tauHoverIdx
      : (state.hoveredDate ? state.rowByDate.get(state.hoveredDate) : (state.pinnedDate ? state.rowByDate.get(state.pinnedDate) : undefined));
    if (activeIdx !== undefined && activeIdx >= 0 && activeIdx < rows.length) {
      const cx = xOf(activeIdx);
      ctx.strokeStyle = "rgba(220, 232, 255, 0.55)";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(cx, plotT);
      ctx.lineTo(cx, plotB);
      ctx.stroke();

      const dStr = rows[activeIdx].d;
      const items = [dStr];
      if (showGt && gtTauSeries[activeIdx] !== null) {
        items.push(`GT ${gtTauSeries[activeIdx].toFixed(2)}h`);
      }
      for (const alg of activeAlgs) {
        const p = alg.days[dStr];
        if (p && !p.gap) {
          const driftMin = (p.tau - 24.0) * 60;
          items.push(`${alg.id} ${p.tau.toFixed(2)}h (${driftMin >= 0 ? "+" : ""}${driftMin.toFixed(0)}m/d)`);
        }
      }
      tauReadout.textContent = items.join(" · ");
    } else {
      tauReadout.textContent = "Click to jump to date on actogram";
    }
  }

  function drawPeriodogram(state, pgramCanvas, pgramReadout) {
    if (!state.showCharts) return;
    const dpr = window.devicePixelRatio || 1;
    const w = pgramCanvas.width / dpr;
    const h = pgramCanvas.height / dpr;
    if (w < 40 || h < 30) return;
    const ctx = pgramCanvas.getContext("2d");
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.fillStyle = "#0f131b";
    ctx.fillRect(0, 0, w, h);

    const pg = state.data.periodogram;
    if (!pg || !pg.points || pg.points.length < 2) {
      ctx.fillStyle = "#8896b0";
      ctx.font = "11px ui-sans-serif, system-ui, sans-serif";
      ctx.textAlign = "center";
      ctx.textBaseline = "middle";
      ctx.fillText("Not enough data for periodogram", w / 2, h / 2);
      pgramReadout.textContent = "";
      return;
    }

    const plotL = PGRAM_PAD.left;
    const plotR = w - PGRAM_PAD.right;
    const plotT = PGRAM_PAD.top;
    const plotB = h - PGRAM_PAD.bottom;
    const plotW = Math.max(1, plotR - plotL);
    const plotH = Math.max(1, plotB - plotT);

    const minP = pg.displayMin;
    const maxP = pg.displayMax;
    const pts = pg.points.filter((pt) => pt[0] >= minP - 1e-6 && pt[0] <= maxP + 1e-6);
    if (pts.length < 2) return;

    const maxY = Math.max(pg.peakPower, pg.significanceThreshold, 0.05) * 1.12;
    const xOf = (p) => plotL + ((p - minP) / Math.max(1e-6, maxP - minP)) * plotW;
    const yOf = (v) => plotB - (Math.max(0, v) / maxY) * plotH;

    // Y gridlines
    ctx.font = "10px ui-monospace, SFMono-Regular, Menlo, monospace";
    ctx.textBaseline = "middle";
    for (let i = 0; i <= 3; i++) {
      const val = (maxY * i) / 3;
      const y = yOf(val);
      ctx.strokeStyle = "#1c2433";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(plotL, y);
      ctx.lineTo(plotR, y);
      ctx.stroke();
      ctx.fillStyle = "#8896b0";
      ctx.textAlign = "right";
      ctx.fillText(val.toFixed(2), plotL - 5, y);
    }

    // X ticks (every 0.5h)
    ctx.textAlign = "center";
    ctx.textBaseline = "top";
    for (let p = Math.ceil(minP * 2) / 2; p <= maxP + 1e-6; p += 0.5) {
      const x = xOf(p);
      const is24 = Math.abs(p - 24.0) < 1e-4;
      ctx.strokeStyle = is24 ? "#526380" : "#1c2433";
      ctx.lineWidth = is24 ? 1.2 : 1;
      ctx.beginPath();
      ctx.moveTo(x, plotT);
      ctx.lineTo(x, plotB);
      ctx.stroke();
      ctx.fillStyle = is24 ? "#dce6f8" : "#8896b0";
      ctx.fillText(`${p.toFixed(1)}h`, x, plotB + 5);
    }

    // Significance threshold line (p < 0.01)
    if (pg.significanceThreshold <= maxY) {
      const sy = yOf(pg.significanceThreshold);
      ctx.save();
      ctx.strokeStyle = "#e57373";
      ctx.lineWidth = 1.1;
      ctx.setLineDash([4, 3]);
      ctx.beginPath();
      ctx.moveTo(plotL, sy);
      ctx.lineTo(plotR, sy);
      ctx.stroke();
      ctx.restore();
    }

    // Area + curve
    ctx.beginPath();
    ctx.moveTo(xOf(pts[0][0]), plotB);
    for (const pt of pts) ctx.lineTo(xOf(pt[0]), yOf(pt[1]));
    ctx.lineTo(xOf(pts[pts.length - 1][0]), plotB);
    ctx.closePath();
    ctx.fillStyle = "rgba(56, 232, 255, 0.14)";
    ctx.fill();

    ctx.beginPath();
    pts.forEach((pt, idx) => {
      const x = xOf(pt[0]);
      const y = yOf(pt[1]);
      if (idx === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    });
    ctx.strokeStyle = "#38e8ff";
    ctx.lineWidth = 1.8;
    ctx.stroke();

    // Peak marker
    const px = xOf(pg.peakPeriod);
    const py = yOf(pg.peakPower);
    ctx.beginPath();
    ctx.arc(px, py, 3.5, 0, Math.PI * 2);
    ctx.fillStyle = "#ffffff";
    ctx.fill();
    ctx.strokeStyle = "#38e8ff";
    ctx.lineWidth = 1.5;
    ctx.stroke();

    // Hover crosshair
    if (state.pgramHoverPeriod !== null) {
      const nearest = pts.reduce((best, pt) =>
        Math.abs(pt[0] - state.pgramHoverPeriod) < Math.abs(best[0] - state.pgramHoverPeriod) ? pt : best
      );
      const hx = xOf(nearest[0]);
      const hy = yOf(nearest[1]);
      ctx.strokeStyle = "rgba(220, 232, 255, 0.45)";
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.moveTo(hx, plotT);
      ctx.lineTo(hx, plotB);
      ctx.stroke();
      ctx.beginPath();
      ctx.arc(hx, hy, 3, 0, Math.PI * 2);
      ctx.fillStyle = "#ffd166";
      ctx.fill();
      pgramReadout.textContent = `${nearest[0].toFixed(2)}h · power ${nearest[1].toFixed(3)} (peak ${pg.peakPeriod.toFixed(2)}h)`;
    } else {
      const sigTxt = pg.peakPower > pg.significanceThreshold ? "p<0.01" : "n.s.";
      pgramReadout.textContent = `Peak ${pg.peakPeriod.toFixed(2)}h (${sigTxt}) · 24h=${pg.power24h.toFixed(2)}`;
    }
  }

  function tauIdxFromEvent(state, tauCanvas, e) {
    const rect = tauCanvas.getBoundingClientRect();
    const x = e.clientX - rect.left;
    const plotW = Math.max(1, rect.width - TAU_PAD.left - TAU_PAD.right);
    const frac = Math.max(0, Math.min(1, (x - TAU_PAD.left) / plotW));
    return Math.round(frac * Math.max(0, state.rows.length - 1));
  }

  function pgramPeriodFromEvent(pg, pgramCanvas, e) {
    const rect = pgramCanvas.getBoundingClientRect();
    const plotW = Math.max(1, rect.width - PGRAM_PAD.left - PGRAM_PAD.right);
    const frac = Math.max(0, Math.min(1, (e.clientX - rect.left - PGRAM_PAD.left) / plotW));
    return pg.displayMin + frac * (pg.displayMax - pg.displayMin);
  }

  V.drawTauChart = drawTauChart;
  V.drawPeriodogram = drawPeriodogram;
  V.tauIdxFromEvent = tauIdxFromEvent;
  V.pgramPeriodFromEvent = pgramPeriodFromEvent;
})();
