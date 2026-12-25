(() => {
  "use strict";
  const V = (window.DarkHourViewer = window.DarkHourViewer || {});

  function sleepBarColor(colorMode, s) {
    if (colorMode === "score") {
      const t = Math.max(0, Math.min(1, s.sc));
      const r = Math.round(220 - 150 * t);
      const g = Math.round(90 + 135 * t);
      const b = Math.round(90 + 145 * t);
      return `rgb(${r},${g},${b})`;
    }
    if (s.dur >= 5) return "#55a5ff";
    if (s.dur >= 3) return "#41cdaf";
    return "#e19b41";
  }

  function stageColor(ch) {
    if (ch === "r") return "#e16ed2";
    if (ch === "d") return "#2d5fd0";
    if (ch === "w") return "#f2d769";
    return "#6ea8fe";
  }

  function drawAxis(state, axisCanvas) {
    const dpr = window.devicePixelRatio || 1;
    const ctx = axisCanvas.getContext("2d");
    const w = axisCanvas.width / dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.fillStyle = "#131822";
    ctx.fillRect(0, 0, w, 30);

    const plotW = Math.max(100, w - V.GUTTER - 14);
    const totalH = state.doublePlot ? 48 : 24;
    const step = plotW < 520 ? 4 : 2;
    ctx.font = "11px ui-monospace, SFMono-Regular, Menlo, monospace";
    ctx.fillStyle = "#9aa7bd";
    ctx.textAlign = "center";
    ctx.fillText("Date", V.GUTTER / 2, 19);
    for (let hr = 0; hr <= totalH; hr += step) {
      const x = V.GUTTER + (hr / totalH) * plotW;
      ctx.fillStyle = hr === 24 ? "#dce6f8" : "#9aa7bd";
      ctx.fillText(String(hr % 24).padStart(2, "0"), x, 19);
    }
  }

  function drawNightOverlay(state, ctx, getTiming, rowIdx, yy, plotW, totalH, bandFill, midFill, halfCount) {
    const { rows, rowHeight } = state;
    for (let half = 0; half < halfCount; half++) {
      const curIdx = rowIdx + half;
      for (let delta = -1; delta <= 1; delta++) {
        const refIdx = curIdx + delta;
        if (refIdx < 0 || refIdx >= rows.length) continue;
        const t = getTiming(rows[refIdx]);
        if (!t) continue;
        const mid = V.normHour((t.s + t.e) / 2);
        const halfDur = (t.e - t.s) / 2;
        const c0 = Math.max(0, mid - halfDur + delta * 24);
        const c1 = Math.min(24, mid + halfDur + delta * 24);
        if (c1 > c0 && bandFill) {
          const x0 = V.GUTTER + ((half * 24 + c0) / totalH) * plotW;
          const x1 = V.GUTTER + ((half * 24 + c1) / totalH) * plotW;
          ctx.fillStyle = bandFill(t);
          ctx.fillRect(x0, yy, Math.max(1, x1 - x0), rowHeight);
        }
        const mc = mid + delta * 24;
        if (mc >= 0 && mc <= 24 && midFill) {
          const mx = V.GUTTER + ((half * 24 + mc) / totalH) * plotW;
          ctx.fillStyle = midFill(t);
          ctx.fillRect(mx - 1, yy, 2.2, rowHeight);
        }
      }
    }
  }

  function drawActogram(state, actCanvas, scrollHost) {
    const { rows, rowHeight, doublePlot, colorMode, showGt, showCps, showRegimes, highlightDiff } = state;
    const dpr = window.devicePixelRatio || 1;
    const ctx = actCanvas.getContext("2d");
    const w = actCanvas.width / dpr;
    const h = actCanvas.height / dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    ctx.fillStyle = "#0f1218";
    ctx.fillRect(0, 0, w, h);

    const plotW = Math.max(100, w - V.GUTTER - 14);
    const totalH = doublePlot ? 48 : 24;
    const halfCount = doublePlot ? 2 : 1;
    const scrollTop = scrollHost.scrollTop;

    const firstVis = Math.max(0, Math.floor(scrollTop / rowHeight) - 1);
    const lastVis = Math.min(rows.length - 1, Math.ceil((scrollTop + h) / rowHeight) + 1);

    // Vertical gridlines
    for (let hr = 0; hr <= totalH; hr += 2) {
      const x = V.GUTTER + (hr / totalH) * plotW;
      ctx.fillStyle = hr === 24 ? "#5a6885" : (hr % 6 === 0 ? "#2c3445" : "#1a202c");
      ctx.fillRect(x, 0, hr === 24 ? 1.5 : 1, h);
    }

    const activeAlgs = state.data.algorithms.filter((a) => state.algEnabled.get(a.id));
    ctx.font = `${Math.min(11, Math.max(9, rowHeight + 1))}px ui-monospace, SFMono-Regular, Menlo, monospace`;
    ctx.textBaseline = "middle";

    const labelEvery = rowHeight >= 11 ? 1 : (rowHeight >= 6 ? 7 : 30);

    for (let disp = firstVis; disp <= lastVis; disp++) {
      const idx = V.displayIndexToChron(state, disp);
      const r = rows[idx];
      const yy = disp * rowHeight - scrollTop;

      // Weekend gutter highlight
      if (r.dow >= 5) {
        ctx.fillStyle = "#1a2130";
        ctx.fillRect(0, yy, V.GUTTER - 2, rowHeight);
      }

      // Regime strip on left edge of gutter
      if (showRegimes && r.rg.length > 0) {
        const reg = r.rg[0];
        ctx.fillStyle = reg.kind === "gap" ? "#555" : (!reg.scorable ? "#a864e8" : (reg.kind === "alarm_truncated" ? "#f0a542" : "#3a86ff"));
        ctx.fillRect(0, yy, 3, rowHeight);
      }

      // Highlight >2h divergence vs first active algorithm
      if (highlightDiff && r.gt && r.gt.sc && activeAlgs.length > 0) {
        const p = activeAlgs[0].days[r.d];
        if (p && !p.fc && !p.gap) {
          const err = Math.abs(V.signedCircErr((p.s + p.e) / 2, r.gt.m));
          if (err > 2.0) {
            ctx.fillStyle = "rgba(255, 70, 95, 0.16)";
            ctx.fillRect(V.GUTTER, yy, plotW, rowHeight);
          }
        }
      }

      // Hover / pinned highlight
      if (r.d === state.pinnedDate || r.d === state.hoveredDate) {
        ctx.fillStyle = r.d === state.pinnedDate ? "rgba(104,176,255,0.22)" : "rgba(255,255,255,0.08)";
        ctx.fillRect(0, yy, w, rowHeight);
      }

      // Date labels + month/week hairlines
      const isMonthStart = r.d.endsWith("-01");
      if (isMonthStart) {
        ctx.fillStyle = "#333e54";
        ctx.fillRect(V.GUTTER, yy, plotW, 1);
      }
      if (isMonthStart || (labelEvery === 1) || (labelEvery === 7 && r.dow === 0)) {
        ctx.fillStyle = isMonthStart ? "#d7e2f7" : "#8f9db7";
        ctx.textAlign = "left";
        ctx.fillText(`${r.d} ${V.DOW_NAMES[r.dow][0]}`, 6, yy + rowHeight / 2);
      }

      // Ground truth overlay band + midpoint
      if (showGt) {
        drawNightOverlay(
          state,
          ctx,
          (row) => row.gt,
          idx,
          yy,
          plotW,
          totalH,
          (t) => (t.sc ? "rgba(255, 118, 82, 0.24)" : "rgba(195, 120, 235, 0.22)"),
          (t) => (t.sc ? "rgba(255, 165, 75, 0.9)" : "rgba(210, 140, 245, 0.85)"),
          halfCount,
        );
      }

      // Algorithm overlays (midpoints + translucent bands)
      for (const alg of activeAlgs) {
        const baseCol = state.algColor.get(alg.id);
        drawNightOverlay(
          state,
          ctx,
          (row) => {
            const p = alg.days[row.d];
            return p && !p.gap ? p : null;
          },
          idx,
          yy,
          plotW,
          totalH,
          (t) => {
            ctx.globalAlpha = t.fc ? 0.08 : 0.14;
            return baseCol;
          },
          (t) => {
            ctx.globalAlpha = t.fc ? 0.5 : 0.95;
            return baseCol;
          },
          halfCount,
        );
        ctx.globalAlpha = 1.0;
      }

      // Sleep bars
      const pad = rowHeight >= 8 ? 1.5 : 0.4;
      const barH = Math.max(1.2, rowHeight - pad * 2);
      for (let half = 0; half < halfCount; half++) {
        const curIdx = idx + half;
        if (curIdx < 0 || curIdx >= rows.length) continue;
        for (const s of rows[curIdx].sl) {
          const x0 = V.GUTTER + ((half * 24 + s.h0) / totalH) * plotW;
          const x1 = V.GUTTER + ((half * 24 + s.h1) / totalH) * plotW;
          if (colorMode === "stages" && s.stg.length > 0) {
            for (const stg of s.stg) {
              const sx0 = V.GUTTER + ((half * 24 + stg[0]) / totalH) * plotW;
              const sx1 = V.GUTTER + ((half * 24 + stg[1]) / totalH) * plotW;
              ctx.fillStyle = stageColor(stg[2]);
              ctx.fillRect(sx0, yy + pad, Math.max(1, sx1 - sx0), barH);
            }
          } else {
            ctx.fillStyle = sleepBarColor(colorMode, s);
            ctx.fillRect(x0, yy + pad, Math.max(1, x1 - x0), barH);
          }
        }
      }

      // Control point dots
      if (showGt && showCps) {
        for (let half = 0; half < halfCount; half++) {
          const curIdx = idx + half;
          if (curIdx < 0 || curIdx >= rows.length) continue;
          const cp = rows[curIdx].cp;
          if (!cp) continue;
          const cx = V.GUTTER + ((half * 24 + V.normHour(cp.m)) / totalH) * plotW;
          const cy = yy + rowHeight / 2;
          const rad = Math.max(2.5, Math.min(4.5, rowHeight * 0.45));
          ctx.beginPath();
          ctx.arc(cx, cy, rad, 0, Math.PI * 2);
          ctx.fillStyle = cp.c === "high" ? "#50f591" : (cp.c === "medium" ? "#ffe150" : "#ff5f91");
          ctx.fill();
          ctx.lineWidth = 1;
          ctx.strokeStyle = "#000";
          ctx.stroke();
        }
      }
    }
  }

  V.drawAxis = drawAxis;
  V.drawActogram = drawActogram;
})();
