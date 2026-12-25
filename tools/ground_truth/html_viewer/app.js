(() => {
  "use strict";
  const V = window.DarkHourViewer;
  const DATA = JSON.parse(document.getElementById("payload").textContent);

  const state = {
    data: DATA,
    rows: DATA.rows,
    rowByDate: new Map(DATA.rows.map((r, i) => [r.d, i])),
    gtTauSeries: V.buildGtTauSeries(DATA.rows),
    algEnabled: new Map(DATA.algorithms.map((a, idx) => [a.id, DATA.algorithms.length <= 2 || idx === 0])),
    algColor: new Map(DATA.algorithms.map((a, idx) => [a.id, V.ALG_PALETTE[idx % V.ALG_PALETTE.length]])),
    rowHeight: 8,
    doublePlot: true,
    newestFirst: false,
    colorMode: "duration",
    showGt: true,
    showCps: true,
    showRegimes: true,
    showCharts: true,
    highlightDiff: true,
    pinnedDate: null,
    hoveredDate: null,
    tauHoverIdx: null,
    pgramHoverPeriod: null,
    activeStreaks: [],
    streakIndex: -1,
  };

  const axisCanvas = document.getElementById("axisHeader");
  const actCanvas = document.getElementById("actogram");
  const tauCanvas = document.getElementById("tauChart");
  const pgramCanvas = document.getElementById("periodogramChart");
  const chartsDock = document.getElementById("chartsDock");
  const tauReadout = document.getElementById("tauReadout");
  const pgramReadout = document.getElementById("pgramReadout");
  const scrollHost = document.getElementById("scrollHost");
  const scrollSpacer = document.getElementById("scrollSpacer");
  const rowHeightInput = document.getElementById("rowHeight");
  const rowHeightVal = document.getElementById("rowHeightVal");
  const jumpDateInput = document.getElementById("jumpDate");
  const metricsBar = document.getElementById("metricsBar");
  const dayDetailsBox = document.getElementById("dayDetails");
  const prevStreakBtn = document.getElementById("prevStreakBtn");
  const nextStreakBtn = document.getElementById("nextStreakBtn");

  document.getElementById("titleText").textContent = DATA.meta.sourceFile;
  jumpDateInput.min = DATA.meta.startDate;
  jumpDateInput.max = DATA.meta.endDate;
  jumpDateInput.value = DATA.meta.startDate;

  if (!DATA.meta.companionFile) {
    document.getElementById("gtControls").style.display = "none";
  }

  V.renderDatasetSummary(DATA.meta, document.getElementById("datasetSummary"));

  const drawActogram = () => V.drawActogram(state, actCanvas, scrollHost);
  const drawAxis = () => V.drawAxis(state, axisCanvas);
  const drawTauChart = () => V.drawTauChart(state, tauCanvas, tauReadout);
  const drawPeriodogram = () => V.drawPeriodogram(state, pgramCanvas, pgramReadout);
  const refreshMetrics = () => V.updateMetricsBar(state, metricsBar, prevStreakBtn, nextStreakBtn);
  const showDay = (dateStr) => V.renderDayDetails(state, dateStr, dayDetailsBox);

  // Algorithm toggle pills
  const algControls = document.getElementById("algControls");
  if (DATA.algorithms.length === 0) {
    algControls.style.display = "none";
  } else {
    DATA.algorithms.forEach((alg) => {
      const lbl = document.createElement("label");
      lbl.className = "pill";
      const cb = document.createElement("input");
      cb.type = "checkbox";
      cb.checked = state.algEnabled.get(alg.id);
      cb.addEventListener("change", () => {
        state.algEnabled.set(alg.id, cb.checked);
        refreshMetrics();
        drawActogram();
        drawTauChart();
      });
      const sw = document.createElement("span");
      sw.className = "swatch";
      sw.style.background = state.algColor.get(alg.id);
      lbl.append(cb, sw, document.createTextNode(alg.id));
      algControls.appendChild(lbl);
    });
    if (DATA.meta.companionFile) {
      const diffLbl = document.createElement("label");
      const diffCb = document.createElement("input");
      diffCb.type = "checkbox";
      diffCb.checked = state.highlightDiff;
      diffCb.addEventListener("change", () => {
        state.highlightDiff = diffCb.checked;
        drawActogram();
      });
      diffLbl.append(diffCb, document.createTextNode("Highlight >2h err"));
      algControls.appendChild(diffLbl);
    }
  }

  function resize() {
    const dpr = window.devicePixelRatio || 1;
    const w = scrollHost.clientWidth;
    const h = scrollHost.clientHeight;
    scrollSpacer.style.height = `${state.rows.length * state.rowHeight}px`;

    axisCanvas.width = Math.max(1, Math.floor(w * dpr));
    axisCanvas.height = Math.floor(30 * dpr);
    axisCanvas.style.width = `${w}px`;
    axisCanvas.style.height = "30px";

    actCanvas.width = Math.max(1, Math.floor(w * dpr));
    actCanvas.height = Math.max(1, Math.floor(h * dpr));
    actCanvas.style.width = `${w}px`;
    actCanvas.style.height = `${h}px`;

    if (state.showCharts) {
      const tw = tauCanvas.parentElement.clientWidth;
      const th = tauCanvas.parentElement.clientHeight;
      tauCanvas.width = Math.max(1, Math.floor(tw * dpr));
      tauCanvas.height = Math.max(1, Math.floor(th * dpr));

      const pw = pgramCanvas.parentElement.clientWidth;
      const ph = pgramCanvas.parentElement.clientHeight;
      pgramCanvas.width = Math.max(1, Math.floor(pw * dpr));
      pgramCanvas.height = Math.max(1, Math.floor(ph * dpr));
    }

    drawAxis();
    drawActogram();
    if (state.showCharts) {
      drawTauChart();
      drawPeriodogram();
    }
  }

  function jumpToDate(dateStr) {
    const idx = state.rowByDate.get(dateStr);
    if (idx === undefined) return;
    const disp = V.chronToDisplayIndex(state, idx);
    scrollHost.scrollTop = Math.max(0, disp * state.rowHeight - scrollHost.clientHeight * 0.35);
    state.pinnedDate = dateStr;
    showDay(dateStr);
    drawActogram();
    if (state.showCharts) drawTauChart();
  }

  // Toolbar bindings
  rowHeightInput.addEventListener("input", () => {
    const anchorRow = Math.floor(scrollHost.scrollTop / state.rowHeight);
    state.rowHeight = parseInt(rowHeightInput.value, 10);
    rowHeightVal.textContent = `${state.rowHeight}px`;
    scrollSpacer.style.height = `${state.rows.length * state.rowHeight}px`;
    scrollHost.scrollTop = anchorRow * state.rowHeight;
    drawActogram();
  });
  document.getElementById("plotMode").addEventListener("change", (e) => {
    state.doublePlot = e.target.value === "double";
    drawAxis();
    drawActogram();
  });
  document.getElementById("orderMode").addEventListener("change", (e) => {
    state.newestFirst = e.target.value === "newest";
    drawActogram();
  });
  document.getElementById("colorMode").addEventListener("change", (e) => {
    state.colorMode = e.target.value;
    drawActogram();
  });
  document.getElementById("showGt").addEventListener("change", (e) => {
    state.showGt = e.target.checked;
    drawActogram();
    drawTauChart();
  });
  document.getElementById("showCps").addEventListener("change", (e) => {
    state.showCps = e.target.checked;
    drawActogram();
  });
  document.getElementById("showRegimes").addEventListener("change", (e) => {
    state.showRegimes = e.target.checked;
    drawActogram();
  });
  document.getElementById("showCharts").addEventListener("change", (e) => {
    state.showCharts = e.target.checked;
    chartsDock.classList.toggle("hidden", !state.showCharts);
    resize();
  });
  document.getElementById("jumpBtn").addEventListener("click", () => jumpToDate(jumpDateInput.value));
  nextStreakBtn.addEventListener("click", () => {
    if (!state.activeStreaks.length) return;
    state.streakIndex = (state.streakIndex + 1) % state.activeStreaks.length;
    jumpToDate(state.activeStreaks[state.streakIndex].start);
  });
  prevStreakBtn.addEventListener("click", () => {
    if (!state.activeStreaks.length) return;
    state.streakIndex = (state.streakIndex - 1 + state.activeStreaks.length) % state.activeStreaks.length;
    jumpToDate(state.activeStreaks[state.streakIndex].start);
  });

  // Actogram pointer & scroll events
  scrollHost.addEventListener("scroll", () => requestAnimationFrame(drawActogram));
  actCanvas.addEventListener("mousemove", (e) => {
    const rect = actCanvas.getBoundingClientRect();
    const disp = Math.floor((scrollHost.scrollTop + (e.clientY - rect.top)) / state.rowHeight);
    if (disp >= 0 && disp < state.rows.length) {
      const d = state.rows[V.displayIndexToChron(state, disp)].d;
      if (d !== state.hoveredDate) {
        state.hoveredDate = d;
        if (!state.pinnedDate) showDay(d);
        drawActogram();
        if (state.showCharts) drawTauChart();
      }
    }
  });
  actCanvas.addEventListener("mouseleave", () => {
    state.hoveredDate = null;
    drawActogram();
    if (state.showCharts) drawTauChart();
  });
  actCanvas.addEventListener("click", (e) => {
    const rect = actCanvas.getBoundingClientRect();
    const disp = Math.floor((scrollHost.scrollTop + (e.clientY - rect.top)) / state.rowHeight);
    if (disp >= 0 && disp < state.rows.length) {
      const d = state.rows[V.displayIndexToChron(state, disp)].d;
      state.pinnedDate = state.pinnedDate === d ? null : d;
      showDay(d);
      drawActogram();
      if (state.showCharts) drawTauChart();
    }
  });

  // Tau & Periodogram chart pointer events
  tauCanvas.addEventListener("mousemove", (e) => {
    const idx = V.tauIdxFromEvent(state, tauCanvas, e);
    if (idx !== state.tauHoverIdx) {
      state.tauHoverIdx = idx;
      drawTauChart();
    }
  });
  tauCanvas.addEventListener("mouseleave", () => {
    state.tauHoverIdx = null;
    drawTauChart();
  });
  tauCanvas.addEventListener("click", (e) => {
    const idx = V.tauIdxFromEvent(state, tauCanvas, e);
    if (idx >= 0 && idx < state.rows.length) jumpToDate(state.rows[idx].d);
  });

  pgramCanvas.addEventListener("mousemove", (e) => {
    const pg = DATA.periodogram;
    if (!pg) return;
    state.pgramHoverPeriod = V.pgramPeriodFromEvent(pg, pgramCanvas, e);
    drawPeriodogram();
  });
  pgramCanvas.addEventListener("mouseleave", () => {
    state.pgramHoverPeriod = null;
    drawPeriodogram();
  });

  window.addEventListener("resize", resize);
  refreshMetrics();
  resize();
})();
