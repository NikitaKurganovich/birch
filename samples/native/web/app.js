(() => {
  'use strict';

  const root = document.getElementById('native-root');
  if (!root) return;

  const state = {
    screen: 'counter',
    count: 0,
    scaleTarget: 1,
    scaleCurrent: 1,
    scaleVelocity: 0,
    scaleRaf: null,
    panel: 0,
    visible: true,
    visRemovalTimer: null,
  };

  // Frame monitor matching Birch's 120-frame sliding window.
  const frameRing = new Float64Array(120);
  let frameHead = 0;
  let frameCount = 0;
  let frameWindowMs = 0;

  function recordFrameMs(dtMs) {
    if (dtMs <= 0) return;
    if (frameCount === 120) frameWindowMs -= frameRing[frameHead];
    frameRing[frameHead] = dtMs;
    frameHead = (frameHead + 1) % 120;
    if (frameCount < 120) frameCount++;
    frameWindowMs += dtMs;
  }

  function currentFps() {
    if (frameCount < 2 || frameWindowMs <= 0) return 0;
    return (frameCount * 1000) / frameWindowMs;
  }

  function percentileMs(p) {
    if (frameCount === 0) return 0;
    const arr = Array.from(frameRing.subarray(0, frameCount)).sort((a, b) => a - b);
    const idx = Math.max(0, Math.min(arr.length - 1, Math.floor((arr.length - 1) * p)));
    return arr[idx];
  }

  function el(tag, className, text) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined) node.textContent = text;
    return node;
  }

  function btn(label, onClick) {
    const b = el('button', 'birch-button', label);
    b.type = 'button';
    b.addEventListener('click', onClick);
    return b;
  }

  function displayTwoDecimals(value) {
    const hundredths = Math.trunc(value * 100);
    const sign = hundredths < 0 ? '-' : '';
    const abs = Math.abs(hundredths);
    return `${sign}${Math.trunc(abs / 100)}.${Math.trunc((abs % 100) / 10)}${abs % 10}`;
  }

  const selection = el('div', 'demo-selection');
  const navRow = el('div', 'nav-row');
  const contentSlot = el('div');
  contentSlot.style.display = 'flex';
  contentSlot.style.flexDirection = 'column';
  contentSlot.style.flex = '1 1 0%';
  contentSlot.style.minWidth = '0';
  contentSlot.style.minHeight = '0';

  navRow.append(
    btn('Counter', () => switchScreen('counter')),
    btn('Animation', () => switchScreen('animation')),
    btn('Layout', () => switchScreen('layout')),
    btn('Scroll', () => switchScreen('scroll')),
  );
  selection.append(navRow, contentSlot);

  // DevOverlay matching samples/birch/app web main
  const devOverlay = el('div', 'dev-overlay');
  const devTitle = el('div', 'dev-line', 'Native DevTools');
  const devFps = el('div', 'dev-line', 'fps        0');
  const devP50 = el('div', 'dev-line', 'frame p50  0.0 ms');
  const devP95 = el('div', 'dev-line', 'frame p95  0.0 ms');
  const devNodes = el('div', 'dev-line', 'nodes      0');
  devOverlay.append(devTitle, devFps, devP50, devP95, devNodes);

  root.append(selection, devOverlay);

  setInterval(() => {
    devFps.textContent = `fps        ${Math.round(currentFps())}`;
    devP50.textContent = `frame p50  ${percentileMs(0.5).toFixed(1)} ms`;
    devP95.textContent = `frame p95  ${percentileMs(0.95).toFixed(1)} ms`;
    devNodes.textContent = `nodes      ${root.querySelectorAll('*').length + 1}`;
  }, 250);

  function stopAnimLoops() {
    if (state.scaleRaf !== null) {
      cancelAnimationFrame(state.scaleRaf);
      state.scaleRaf = null;
    }
    if (state.visRemovalTimer !== null) {
      clearTimeout(state.visRemovalTimer);
      state.visRemovalTimer = null;
    }
  }

  function switchScreen(next) {
    stopAnimLoops();
    state.screen = next;
    renderScreen();
  }

  function renderCounter() {
    const col = el('div', 'counter-screen');
    const title = el('div', 'counter-title', 'Birch Counter');
    const taps = el('div', 'counter-taps', `Taps: ${state.count}`);
    const row = el('div', 'counter-actions');

    row.append(
      btn('Decrement', () => {
        state.count--;
        taps.textContent = `Taps: ${state.count}`;
      }),
      btn('Increment', () => {
        state.count++;
        taps.textContent = `Taps: ${state.count}`;
      }),
    );

    col.append(title, taps, row);
    contentSlot.append(col);
  }

  function renderAnimation() {
    const col = el('div', 'animation-screen');
    const title = el('div', 'anim-title', 'Animation demo');
    const scaleLabel = el('div', '', `scale: ${displayTwoDecimals(state.scaleCurrent)}`);

    const scaleOuter = el('div', 'scale-outer');
    scaleOuter.style.width = `${state.scaleCurrent * 100}px`;
    scaleOuter.style.height = `${state.scaleCurrent * 60}px`;

    const scaleInner = el('div', 'scale-inner');
    if (state.scaleCurrent !== 1) {
      scaleInner.style.scale = `${state.scaleCurrent} ${state.scaleCurrent}`;
    }
    scaleInner.append(el('div', 'scale-label', 'size'));
    scaleOuter.append(scaleInner);

    function applyScaleDom() {
      scaleLabel.textContent = `scale: ${displayTwoDecimals(state.scaleCurrent)}`;
      scaleOuter.style.width = `${state.scaleCurrent * 100}px`;
      scaleOuter.style.height = `${state.scaleCurrent * 60}px`;
      if (state.scaleCurrent === 1) {
        scaleInner.style.removeProperty('scale');
      } else {
        scaleInner.style.scale = `${state.scaleCurrent} ${state.scaleCurrent}`;
      }
    }

    function startScaleSpring() {
      if (state.scaleRaf !== null) return;
      let lastTs = -1;
      const omega0 = 20.0; // sqrt(400)
      const step = (ts) => {
        if (state.screen !== 'animation') {
          state.scaleRaf = null;
          return;
        }
        if (lastTs >= 0) {
          const dtMs = ts - lastTs;
          recordFrameMs(dtMs);
          const dt = Math.max(0, dtMs / 1000);
          const x0 = state.scaleCurrent - state.scaleTarget;
          const v0 = state.scaleVelocity;
          const a = x0;
          const b = v0 + omega0 * x0;
          const env = Math.exp(-omega0 * dt);
          const x1 = env * (a + b * dt);
          const v1 = env * (b - omega0 * (a + b * dt));
          state.scaleCurrent = state.scaleTarget + x1;
          state.scaleVelocity = v1;

          if (Math.abs(state.scaleTarget - state.scaleCurrent) <= 0.01 && Math.abs(state.scaleVelocity) <= 0.01) {
            state.scaleCurrent = state.scaleTarget;
            state.scaleVelocity = 0;
            applyScaleDom();
            state.scaleRaf = null;
            return;
          }
          applyScaleDom();
        }
        lastTs = ts;
        state.scaleRaf = requestAnimationFrame(step);
      };
      state.scaleRaf = requestAnimationFrame(step);
    }

    const scaleBtns = el('div', 'anim-row');
    scaleBtns.append(
      btn('grow', () => {
        state.scaleTarget *= 1.25;
        startScaleSpring();
      }),
      btn('shrink', () => {
        state.scaleTarget /= 1.25;
        startScaleSpring();
      }),
    );

    const crossfadeBox = el('div', 'crossfade-box');
    const panelZero = el('div', 'crossfade-panel', 'panel one');
    const panelOne = el('div', 'crossfade-panel', 'panel two');
    panelZero.style.opacity = state.panel === 0 ? '1' : '0';
    panelOne.style.opacity = state.panel === 1 ? '1' : '0';
    crossfadeBox.append(panelZero, panelOne);

    const panelBtns = el('div', 'anim-row-tight');
    panelBtns.append(
      btn('one', () => {
        state.panel = 0;
        panelZero.style.opacity = '1';
        panelOne.style.opacity = '0';
      }),
      btn('two', () => {
        state.panel = 1;
        panelZero.style.opacity = '0';
        panelOne.style.opacity = '1';
      }),
    );

    const visBox = el('div', 'visibility-box');
    const visText = el('div', '', 'now you see me');
    visBox.append(visText);
    const spacer = el('div', 'anim-spacer');
    spacer.style.height = state.visible ? '16px' : '0px';

    const toggleBtn = btn(state.visible ? 'hide' : 'show', () => {
      state.visible = !state.visible;
      toggleBtn.textContent = state.visible ? 'hide' : 'show';
      spacer.style.height = state.visible ? '16px' : '0px';
      if (state.visRemovalTimer !== null) {
        clearTimeout(state.visRemovalTimer);
        state.visRemovalTimer = null;
      }
      if (state.visible) {
        if (!visBox.contains(visText)) visBox.append(visText);
        visBox.style.opacity = '0';
        void visBox.offsetWidth;
        visBox.style.opacity = '1';
      } else {
        visBox.style.opacity = '0';
        state.visRemovalTimer = setTimeout(() => {
          if (!state.visible && visBox.contains(visText)) visText.remove();
          state.visRemovalTimer = null;
        }, 150);
      }
    });

    if (!state.visible) {
      visText.remove();
    }

    col.append(
      title,
      scaleLabel,
      scaleBtns,
      scaleOuter,
      panelBtns,
      crossfadeBox,
      toggleBtn,
      visBox,
      spacer,
    );
    contentSlot.append(col);
  }

  function renderLayout() {
    const col = el('div', 'layout-screen');
    col.append(el('div', 'section-title', 'Layout gallery'));

    function addArrangement(name, justify, alignItems, gap, heightPx) {
      const sec = el('div', 'arr-section');
      sec.append(el('div', 'caption', name));
      const row = el('div', 'arr-row demo-extent');
      if (justify) row.style.justifyContent = justify;
      if (alignItems) row.style.alignItems = alignItems;
      if (gap) row.style.gap = `${gap}px`;
      if (heightPx) row.style.height = `${heightPx}px`;
      row.append(el('div', '', 'A'), el('div', '', 'BB'), el('div', '', 'CCC'));
      sec.append(row);
      col.append(sec);
    }

    addArrangement('SpacedBy(8)', 'flex-start', 'stretch', 8, null);
    addArrangement('Start', 'flex-start', 'stretch', 0, null);
    addArrangement('End', 'flex-end', 'stretch', 0, null);
    addArrangement('Center', 'center', 'stretch', 0, null);
    addArrangement('SpaceBetween', 'space-between', 'stretch', 0, null);
    addArrangement('SpaceAround', 'space-around', 'stretch', 0, null);
    addArrangement('SpaceEvenly', 'space-evenly', 'stretch', 0, null);
    addArrangement('SpacedBy(8, Center)', 'flex-start', 'center', 8, 56);
    addArrangement('SpacedBy(8, End)', 'flex-start', 'flex-end', 8, 56);

    col.append(el('div', 'section-title', 'Cross-axis alignment (Row)'));
    const crossRow = el('div', 'cross-row');
    ['flex-start', 'center', 'flex-end'].forEach((align) => {
      const cell = el('div', 'cross-cell demo-extent');
      cell.style.alignItems = align;
      cell.append(el('div', '', 'Xy'));
      crossRow.append(cell);
    });
    col.append(crossRow);

    col.append(el('div', 'section-title', 'SpacedBy with alignment override'));
    [
      ['center', 'centered'],
      ['flex-end', 'end-aligned'],
    ].forEach(([align, label]) => {
      const r = el('div', 'arr-row demo-extent');
      r.style.height = '64px';
      r.style.gap = '8px';
      r.style.alignItems = align;
      const tall = el('div', 'caption', 'tall\nbox');
      tall.style.whiteSpace = 'pre';
      r.append(tall, el('div', '', label));
      col.append(r);
    });

    col.append(el('div', 'section-title', 'Box anchors'));
    const grid = el('div', 'anchor-grid');
    const vAnchors = ['start', 'center', 'end'];
    const hAnchors = ['start', 'center', 'end'];
    vAnchors.forEach((va) => {
      const row = el('div', 'anchor-row');
      hAnchors.forEach((ha) => {
        const box = el('div', 'anchor-box demo-extent');
        const child = el('div', 'caption', 'O');
        child.style.gridArea = '1 / 1';
        child.style.justifySelf = ha;
        child.style.alignSelf = va;
        box.append(child);
        row.append(box);
      });
      grid.append(row);
    });
    col.append(grid);

    col.append(el('div', 'section-title', 'Box grow child fills'));
    const fillBox = el('div', 'fill-box demo-extent');
    const fillInner = el('div', 'fill-box-inner');
    fillInner.append(el('div', '', 'fills the Box'));
    fillBox.append(fillInner);
    col.append(fillBox);

    contentSlot.append(col);
  }

  function renderScroll() {
    const col = el('div', 'scroll-screen');
    col.append(el('div', 'section-title', 'Scroll demo'));
    const vp = el('div', 'scroll-viewport');
    const frag = document.createDocumentFragment();
    for (let i = 0; i < 60; i++) {
      frag.append(el('div', '', `row ${i}`));
    }
    vp.append(frag);
    col.append(vp, btn('Scroll', () => {}));
    contentSlot.append(col);
  }

  function renderScreen() {
    contentSlot.replaceChildren();
    switch (state.screen) {
      case 'counter':
        renderCounter();
        break;
      case 'animation':
        renderAnimation();
        break;
      case 'layout':
        renderLayout();
        break;
      case 'scroll':
        renderScroll();
        break;
    }
  }

  renderScreen();
})();
