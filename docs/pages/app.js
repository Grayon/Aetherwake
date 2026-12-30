/* ============================================================================
 * 《逐鲸 · AETHERWAKE》 v2 Cinematic Scrollytelling & Spatial Audio Engine
 * - Sequence I:   Eclipse Iris Portal Opening + Procedural Chinese Ink Mist
 * - Sequence II:  18-Chapter Sticky Film Cross-Dissolve + Altitude Spline
 * - Sequence III: Sculptural Minimalist 360° MIT KEMAR Binaural Stage (HRTF)
 * - Sequence IV:  Contact Sheet Lightbox, Full-Bleed Trailer & Index Drawer
 * ============================================================================ */

(function () {
  "use strict";

  const DATA = window.AETHERWAKE_DATA;
  if (!DATA) return;

  const reducedMotion =
    window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  function clamp(v, lo, hi) {
    return Math.max(lo, Math.min(hi, v));
  }

  function lerp(a, b, t) {
    return a + (b - a) * t;
  }

  function midiToHz(midi) {
    return 440 * Math.pow(2, (midi - 69) / 12);
  }

  function formatClock(totalSec) {
    const s = Math.max(0, Math.min(2100, Math.round(totalSec)));
    const mm = String(Math.floor(s / 60)).padStart(2, "0");
    const ss = String(s % 60).padStart(2, "0");
    return `${mm}:${ss}`;
  }

  /* ==========================================================================
   * WEB AUDIO SPATIAL ENGINE (Muted by default until explicit user gesture)
   * ========================================================================== */
  const SpatialAudio = (function () {
    let ctx = null;
    let master = null;
    let bus = null;
    let panner = null;
    let fallbackPan = null;
    let analyserL = null;
    let analyserR = null;
    let running = false;
    let mode = "whale";
    let timer = null;
    let step = 0;

    const beacon = { nx: 0.52, ny: -0.44, azDeg: 50, distM: 5.2 };

    function boot() {
      if (ctx) {
        if (ctx.state === "suspended") ctx.resume();
        return true;
      }
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return false;
      ctx = new AC();
      master = ctx.createGain();
      master.gain.value = 0.72;
      bus = ctx.createGain();
      bus.gain.value = 1.0;

      try {
        panner = ctx.createPanner();
        panner.panningModel = "HRTF";
        panner.distanceModel = "inverse";
        panner.refDistance = 1.4;
        panner.maxDistance = 18;
        panner.rolloffFactor = 1.25;
        bus.connect(panner);
        panner.connect(master);
      } catch (_e) {
        panner = null;
        if (ctx.createStereoPanner) {
          fallbackPan = ctx.createStereoPanner();
          bus.connect(fallbackPan);
          fallbackPan.connect(master);
        } else {
          bus.connect(master);
        }
      }

      const splitter = ctx.createChannelSplitter(2);
      analyserL = ctx.createAnalyser();
      analyserR = ctx.createAnalyser();
      analyserL.fftSize = 128;
      analyserR.fftSize = 128;
      master.connect(splitter);
      splitter.connect(analyserL, 0);
      splitter.connect(analyserR, 1);
      master.connect(ctx.destination);
      applyPos();
      return true;
    }

    function setPos(nx, ny) {
      const r = Math.hypot(nx, ny);
      const cr = clamp(r, 0.14, 1.0);
      const s = r > 0.0001 ? cr / r : 1;
      beacon.nx = nx * s;
      beacon.ny = ny * s;
      const azRad = Math.atan2(beacon.nx, -beacon.ny);
      beacon.azDeg = Math.round((azRad * 180) / Math.PI);
      beacon.distM = Number((1.2 + cr * 8.8).toFixed(1));
      applyPos();
    }

    function applyPos() {
      if (!ctx) return;
      const now = ctx.currentTime;
      const x = beacon.nx * 7.6;
      const z = beacon.ny * 7.6;
      const y = 0.2 * Math.sin(now * 0.5);
      if (panner) {
        if (panner.positionX) {
          panner.positionX.setTargetAtTime(x, now, 0.025);
          panner.positionY.setTargetAtTime(y, now, 0.025);
          panner.positionZ.setTargetAtTime(z, now, 0.025);
        } else if (panner.setPosition) {
          panner.setPosition(x, y, z);
        }
      } else if (fallbackPan) {
        fallbackPan.pan.setTargetAtTime(clamp(beacon.nx, -1, 1), now, 0.025);
      }
    }

    function playWhale(isCalf) {
      if (!ctx || !bus) return;
      const now = ctx.currentTime;
      // Sunrise A-D-E (mother Kun) vs Aurora inverted E-D-A (calf)
      const motif = isCalf ? [76, 74, 69] : [57, 62, 64];
      const midi = motif[step % motif.length];
      step++;
      const freq = midiToHz(midi) * (isCalf ? 1.0 : 0.5);
      const dur = isCalf ? 1.5 : 2.2;

      const osc1 = ctx.createOscillator();
      const osc2 = ctx.createOscillator();
      const filter = ctx.createBiquadFilter();
      const env = ctx.createGain();

      osc1.type = isCalf ? "triangle" : "sawtooth";
      osc2.type = "sine";
      osc1.frequency.setValueAtTime(freq * (isCalf ? 1.03 : 0.92), now);
      osc1.frequency.exponentialRampToValueAtTime(freq, now + 0.35);
      osc1.frequency.exponentialRampToValueAtTime(freq * (isCalf ? 0.96 : 1.02), now + dur);

      osc2.frequency.setValueAtTime(freq * (isCalf ? 2.0 : 0.5), now);
      osc2.frequency.exponentialRampToValueAtTime(freq * (isCalf ? 1.98 : 0.51), now + dur);

      filter.type = "lowpass";
      filter.frequency.setValueAtTime(isCalf ? 2100 : 420, now);
      filter.frequency.exponentialRampToValueAtTime(isCalf ? 1300 : 880, now + dur * 0.45);
      filter.frequency.exponentialRampToValueAtTime(isCalf ? 640 : 260, now + dur);
      filter.Q.value = isCalf ? 4.0 : 2.8;

      env.gain.setValueAtTime(0.0001, now);
      env.gain.linearRampToValueAtTime(isCalf ? 0.22 : 0.34, now + 0.3);
      env.gain.exponentialRampToValueAtTime(0.0001, now + dur);

      osc1.connect(filter);
      osc2.connect(filter);
      filter.connect(env);
      env.connect(bus);

      osc1.start(now);
      osc2.start(now);
      osc1.stop(now + dur + 0.05);
      osc2.stop(now + dur + 0.05);
    }

    function playLockTone(midi, isEighth, spatial) {
      if (!ctx) return;
      const dest = spatial && bus ? bus : master;
      if (!dest) return;
      const now = ctx.currentTime;
      const freq = midiToHz(midi);
      const osc = ctx.createOscillator();
      const over = ctx.createOscillator();
      const overG = ctx.createGain();
      const env = ctx.createGain();

      osc.type = isEighth ? "triangle" : "sine";
      over.type = "sine";
      osc.frequency.setValueAtTime(freq, now);
      over.frequency.setValueAtTime(freq * (isEighth ? 1.5 : 2.756), now);
      overG.gain.value = isEighth ? 0.36 : 0.16;

      env.gain.setValueAtTime(0.0001, now);
      env.gain.linearRampToValueAtTime(isEighth ? 0.3 : 0.19, now + 0.012);
      env.gain.exponentialRampToValueAtTime(0.0001, now + (isEighth ? 0.85 : 0.42));

      osc.connect(env);
      over.connect(overG);
      overG.connect(env);
      env.connect(dest);
      osc.start(now);
      over.start(now);
      osc.stop(now + 0.9);
      over.stop(now + 0.9);
    }

    function playSonar() {
      if (!ctx || !bus) return;
      const now = ctx.currentTime;
      const osc = ctx.createOscillator();
      const sub = ctx.createOscillator();
      const subG = ctx.createGain();
      const env = ctx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(1174.66, now);
      osc.frequency.exponentialRampToValueAtTime(1168, now + 0.85);
      sub.type = "triangle";
      sub.frequency.setValueAtTime(587.33, now);
      subG.gain.value = 0.2;
      env.gain.setValueAtTime(0.0001, now);
      env.gain.linearRampToValueAtTime(0.3, now + 0.01);
      env.gain.exponentialRampToValueAtTime(0.0001, now + 1.15);
      osc.connect(env);
      sub.connect(subG);
      subG.connect(env);
      env.connect(bus);
      osc.start(now);
      sub.start(now);
      osc.stop(now + 1.2);
      sub.stop(now + 1.2);
    }

    function schedule() {
      clearInterval(timer);
      if (!running) return;
      const tick = () => {
        if (!running) return;
        if (mode === "whale") playWhale(false);
        else if (mode === "calf") playWhale(true);
        else if (mode === "locks") {
          const phrase = DATA.phrases.dawn.notes;
          const idx = step % 8;
          playLockTone(phrase[idx], idx === 7, true);
          step++;
        } else {
          playSonar();
        }
      };
      tick();
      const ms = mode === "locks" ? 360 : mode === "sonar" ? 1350 : mode === "calf" ? 1550 : 2150;
      timer = setInterval(tick, ms);
    }

    function start() {
      if (!boot()) return false;
      running = true;
      step = 0;
      schedule();
      return true;
    }

    function stop() {
      running = false;
      clearInterval(timer);
      timer = null;
    }

    function setMode(m) {
      mode = m;
      step = 0;
      if (running) schedule();
    }

    function playPhrase(key) {
      if (!boot()) return;
      const p = DATA.phrases[key] || DATA.phrases.flight;
      p.notes.forEach((midi, i) => {
        setTimeout(() => playLockTone(midi, i === 7, false), i * 165);
      });
    }

    function sampleEnergy() {
      if (!running || !analyserL || !analyserR) return { l: 0, r: 0 };
      const bL = new Uint8Array(analyserL.fftSize);
      const bR = new Uint8Array(analyserR.fftSize);
      analyserL.getByteTimeDomainData(bL);
      analyserR.getByteTimeDomainData(bR);
      let sL = 0;
      let sR = 0;
      for (let i = 0; i < bL.length; i++) {
        const dL = (bL[i] - 128) / 128;
        const dR = (bR[i] - 128) / 128;
        sL += dL * dL;
        sR += dR * dR;
      }
      return {
        l: clamp(Math.sqrt(sL / bL.length) * 3.5, 0, 1),
        r: clamp(Math.sqrt(sR / bR.length) * 3.5, 0, 1)
      };
    }

    return {
      start,
      stop,
      isRunning: () => running,
      setMode,
      setPos,
      beacon,
      playPhrase,
      sampleEnergy
    };
  })();

  /* ==========================================================================
   * SEQUENCE I — PROCEDURAL CHINESE INK-MIST CANVAS (Opening Background)
   * ========================================================================== */
  function initInkMistCanvas() {
    const canvas = document.getElementById("ink-mist-canvas");
    if (!canvas) return;
    const ctx = canvas.getContext("2d");

    let w = 1440;
    let h = 900;
    let dpr = Math.min(window.devicePixelRatio || 1, 2);

    const plumes = Array.from({ length: 7 }, (_, i) => ({
      x: (i / 6) * 1.1 - 0.05,
      y: 0.25 + (i % 3) * 0.25,
      rx: 0.28 + (i % 4) * 0.08,
      ry: 0.14 + (i % 3) * 0.05,
      speed: (i % 2 === 0 ? 1 : -1) * (0.008 + i * 0.002),
      phase: i * 1.35,
      warm: i === 2 || i === 5
    }));

    const embers = Array.from({ length: 34 }, () => ({
      x: Math.random(),
      y: Math.random(),
      r: 0.6 + Math.random() * 1.3,
      vx: 0.005 + Math.random() * 0.01,
      phase: Math.random() * Math.PI * 2
    }));

    function resize() {
      const rect = canvas.getBoundingClientRect();
      w = Math.max(300, rect.width);
      h = Math.max(300, rect.height);
      dpr = Math.min(window.devicePixelRatio || 1, 2);
      canvas.width = Math.round(w * dpr);
      canvas.height = Math.round(h * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    }

    function draw(now) {
      const t = now * 0.001;
      ctx.clearRect(0, 0, w, h);

      // Subtle monochrome ink cloud ribbons
      for (const p of plumes) {
        const cx = ((p.x + (reducedMotion ? 0 : t * p.speed)) % 1.4 + 1.4) % 1.4 - 0.2;
        const cy = p.y + Math.sin(t * 0.28 + p.phase) * 0.04;
        const px = cx * w;
        const py = cy * h;
        const rad = Math.max(w, h) * p.rx;

        const g = ctx.createRadialGradient(px, py, 0, px, py, rad);
        if (p.warm) {
          g.addColorStop(0, "rgba(226, 154, 59, 0.055)");
          g.addColorStop(0.55, "rgba(226, 154, 59, 0.015)");
          g.addColorStop(1, "rgba(4, 6, 8, 0)");
        } else {
          g.addColorStop(0, "rgba(232, 236, 239, 0.042)");
          g.addColorStop(0.55, "rgba(122, 134, 145, 0.016)");
          g.addColorStop(1, "rgba(4, 6, 8, 0)");
        }
        ctx.fillStyle = g;
        ctx.beginPath();
        ctx.ellipse(px, py, rad, rad * 0.52, Math.sin(t * 0.1 + p.phase) * 0.25, 0, Math.PI * 2);
        ctx.fill();
      }

      // Fine drifting solar-gold motes
      for (const e of embers) {
        if (!reducedMotion) {
          e.x += e.vx * 0.016;
          if (e.x > 1.04) e.x = -0.04;
        }
        const a = 0.16 + 0.34 * (0.5 + 0.5 * Math.sin(t * 1.1 + e.phase));
        ctx.beginPath();
        ctx.arc(e.x * w, e.y * h + Math.sin(t * 0.6 + e.phase) * 6, e.r, 0, Math.PI * 2);
        ctx.fillStyle = `rgba(244, 195, 122, ${a})`;
        ctx.fill();
      }

      if (!reducedMotion) requestAnimationFrame(draw);
    }

    resize();
    window.addEventListener("resize", resize);
    requestAnimationFrame(draw);
  }

  /* ==========================================================================
   * SEAMLESS SCROLL CHOREOGRAPHY (Sequence I Iris + Sequence II 18-Ch Film + Rail)
   * ========================================================================== */
  function initScrollChoreography() {
    const openingTrack = document.getElementById("opening-track");
    const irisPortal = document.getElementById("iris-portal");
    const irisImg = document.getElementById("iris-img");
    const corona = document.getElementById("eclipse-corona");
    const charLeft = document.getElementById("monument-char-left");
    const charRight = document.getElementById("monument-char-right");
    const openSub = document.getElementById("opening-sub-group");
    const openTopMeta = document.querySelector(".opening-meta-top");
    const openBottom = document.querySelector(".opening-bottom");

    const voyageTrack = document.getElementById("voyage-track");
    const voyageStage = voyageTrack ? voyageTrack.querySelector(".voyage-stage") : null;
    const layerA = document.getElementById("film-layer-a");
    const layerB = document.getElementById("film-layer-b");
    const actKicker = document.getElementById("voyage-act-kicker");
    const actClock = document.getElementById("voyage-act-clock");
    const chNumEl = document.getElementById("voyage-ch-num");
    const chZhEl = document.getElementById("voyage-ch-zh");
    const chEnEl = document.getElementById("voyage-ch-en");
    const chPoeticEl = document.getElementById("voyage-ch-poetic");
    const chNoteEl = document.getElementById("voyage-ch-note");
    const phraseBtn = document.getElementById("voyage-phrase-btn");
    const altSvg = document.getElementById("altitude-svg");
    const ticksWrap = document.getElementById("chapter-ticks");
    const jumpAct1 = document.getElementById("jump-act-1");
    const jumpAct2 = document.getElementById("jump-act-2");

    const railTime = document.getElementById("rail-time");
    const railFill = document.getElementById("rail-fill");
    const railAlt = document.getElementById("rail-alt");

    // Preload all 18 chapter images in memory so cross-dissolves are instantaneous
    DATA.chapters.forEach((ch) => {
      const pre = new Image();
      pre.src = ch.img;
    });

    // Build 18 chapter ticks
    const tickBtns = DATA.chapters.map((ch, idx) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "ch-tick";
      btn.setAttribute("data-ch-idx", String(idx));
      btn.setAttribute("aria-label", `跳转至第 ${ch.num} 章 ${ch.title}`);
      btn.innerHTML = `
        <span>${String(ch.num).padStart(2, "0")}</span>
        <span class="ch-tick-name">${ch.title}</span>
      `;
      btn.addEventListener("click", () => scrollToChapter(idx));
      if (ticksWrap) ticksWrap.appendChild(btn);
      return btn;
    });

    // Build continuous razor-thin Altitude SVG Spline (900x54)
    const splinePts = [];
    if (altSvg) {
      const W = 900;
      const H = 54;
      const padX = 14;
      const minAlt = -800;
      const maxAlt = 4800;
      const xAt = (i) => padX + (i / (DATA.chapters.length - 1)) * (W - padX * 2);
      const yAt = (alt) => 6 + ((maxAlt - alt) / (maxAlt - minAlt)) * (H - 12);
      const seaY = yAt(0);
      const splitX = (xAt(7) + xAt(8)) / 2;

      DATA.chapters.forEach((ch, i) => splinePts.push({ x: xAt(i), y: yAt(ch.alt) }));
      let d = `M ${splinePts[0].x.toFixed(1)} ${splinePts[0].y.toFixed(1)}`;
      for (let i = 1; i < splinePts.length; i++) {
        const p0 = splinePts[i - 1];
        const p1 = splinePts[i];
        const mx = ((p0.x + p1.x) / 2).toFixed(1);
        d += ` C ${mx} ${p0.y.toFixed(1)}, ${mx} ${p1.y.toFixed(1)}, ${p1.x.toFixed(1)} ${p1.y.toFixed(1)}`;
      }

      altSvg.innerHTML = `
        <line x1="${padX}" y1="${seaY.toFixed(1)}" x2="${W - padX}" y2="${seaY.toFixed(1)}" stroke="rgba(232,236,239,0.14)" stroke-dasharray="3 4" stroke-width="1"/>
        <line x1="${splitX.toFixed(1)}" y1="2" x2="${splitX.toFixed(1)}" y2="${H - 2}" stroke="rgba(226,154,59,0.42)" stroke-dasharray="2 3" stroke-width="1"/>
        <path d="${d}" fill="none" stroke="rgba(232,236,239,0.34)" stroke-width="1.2"/>
        <circle id="alt-playhead-halo" cx="${splinePts[0].x.toFixed(1)}" cy="${splinePts[0].y.toFixed(1)}" r="7" fill="rgba(226,154,59,0.22)"/>
        <circle id="alt-playhead" cx="${splinePts[0].x.toFixed(1)}" cy="${splinePts[0].y.toFixed(1)}" r="3.2" fill="#E29A3B"/>
      `;
    }

    const playhead = document.getElementById("alt-playhead");
    const playheadHalo = document.getElementById("alt-playhead-halo");

    let activeChapterIdx = -1;
    let frontIsA = true;
    let smoothOpenP = 0;
    let smoothVoyageP = 0;

    function scrollToChapter(idx) {
      if (!voyageTrack || !openingTrack) return;
      const vh = window.innerHeight;
      const activeStart = openingTrack.offsetTop + openingTrack.offsetHeight - vh;
      const voyageEnd = voyageTrack.offsetTop + voyageTrack.offsetHeight - vh;
      const activeSpan = Math.max(1, voyageEnd - activeStart);
      const frac = clamp((idx + 0.35) / DATA.chapters.length, 0, 0.995);
      smoothOpenP = 1;
      smoothVoyageP = frac;
      applyChapter(idx);
      window.scrollTo({
        top: Math.round(activeStart + frac * activeSpan),
        behavior: "auto"
      });
    }

    if (jumpAct1) jumpAct1.addEventListener("click", () => scrollToChapter(0));
    if (jumpAct2) jumpAct2.addEventListener("click", () => scrollToChapter(8));
    if (phraseBtn) {
      phraseBtn.addEventListener("click", () => {
        const ch = DATA.chapters[Math.max(0, activeChapterIdx)];
        SpatialAudio.playPhrase(ch.phraseKey);
      });
    }

    function applyChapter(idx) {
      if (idx === activeChapterIdx) return;
      activeChapterIdx = idx;
      const ch = DATA.chapters[idx];
      const phrase = DATA.phrases[ch.phraseKey] || DATA.phrases.flight;

      // Cross-dissolve full-bleed gameplay frame without flicker
      if (layerA && layerB) {
        const incoming = frontIsA ? layerB : layerA;
        const outgoing = frontIsA ? layerA : layerB;
        incoming.src = ch.img;
        incoming.alt = `${String(ch.num).padStart(2, "0")} ${ch.title} — ${ch.en}`;
        incoming.style.opacity = "1";
        incoming.style.zIndex = "2";
        outgoing.style.opacity = "0";
        outgoing.style.zIndex = "1";
        frontIsA = !frontIsA;
      }

      if (actKicker) actKicker.textContent = `${ch.actLabel} · ${ch.phase}`;
      if (actClock) actClock.textContent = `${ch.start} — ${ch.end}  /  ALT ${ch.altStr}`;
      if (chNumEl) chNumEl.textContent = String(ch.num).padStart(2, "0");
      if (chZhEl) chZhEl.textContent = ch.title;
      if (chEnEl) chEnEl.textContent = ch.en;
      if (chPoeticEl) chPoeticEl.textContent = ch.poetic;
      if (chNoteEl) chNoteEl.textContent = ch.note;
      if (phraseBtn) phraseBtn.textContent = `▶ 试听本章八锁音阶 · ${phrase.label}`;

      tickBtns.forEach((btn, i) => btn.classList.toggle("is-active", i === idx));
      if (jumpAct1) jumpAct1.classList.toggle("is-active", ch.act === 1);
      if (jumpAct2) jumpAct2.classList.toggle("is-active", ch.act === 2);
    }

    function computeTargets() {
      const y = window.scrollY;
      const vh = Math.max(1, window.innerHeight);

      let openP = 0;
      let activeStart = 0;
      if (openingTrack) {
        const span = Math.max(1, openingTrack.offsetHeight - vh);
        openP = clamp((y - openingTrack.offsetTop) / span, 0, 1);
        activeStart = openingTrack.offsetTop + span;
      }

      let voyageP = 0;
      if (voyageTrack) {
        const voyageEnd = voyageTrack.offsetTop + voyageTrack.offsetHeight - vh;
        const span = Math.max(1, voyageEnd - activeStart);
        voyageP = clamp((y - activeStart) / span, 0, 1);
      }

      const maxScroll = Math.max(1, document.documentElement.scrollHeight - vh);
      const docP = clamp(y / maxScroll, 0, 1);
      return { openP, voyageP, docP };
    }

    function updateFrame(immediate) {
      const { openP, voyageP, docP } = computeTargets();
      const k = immediate || reducedMotion ? 1 : 0.18;
      smoothOpenP = lerp(smoothOpenP, openP, k);
      smoothVoyageP = lerp(smoothVoyageP, voyageP, k);

      // 1. Sequence I — Eclipse Iris Expansion + Parting Title
      if (irisPortal && irisImg && corona) {
        const startR = window.innerWidth < 720 ? 25 : 22;
        const radiusVal = startR + Math.pow(smoothOpenP, 1.35) * 95; // 22vmin -> 117vmax
        const unit = smoothOpenP > 0.35 ? "vmax" : "vmin";
        // Blend smoothly in px so there is zero unit jump!
        const minDim = Math.min(window.innerWidth, window.innerHeight);
        const maxDim = Math.hypot(window.innerWidth, window.innerHeight);
        const rPx = lerp(minDim * (startR / 100), maxDim * 0.78, Math.pow(smoothOpenP, 1.28));
        irisPortal.style.clipPath = `circle(${rPx.toFixed(1)}px at 50% 48%)`;
        void radiusVal;
        void unit;

        const imgScale = lerp(1.14, 1.0, smoothOpenP);
        const imgBright = lerp(0.76, 0.94, smoothOpenP);
        irisImg.style.transform = `scale(${imgScale.toFixed(4)})`;
        irisImg.style.filter = `brightness(${imgBright.toFixed(3)}) contrast(1.06) saturate(0.95)`;

        const coronaScale = lerp(1, 3.6, Math.pow(smoothOpenP, 1.25));
        const coronaOp = clamp(1 - smoothOpenP * 1.35, 0, 1);
        corona.style.transform = `translate(-50%, -50%) scale(${coronaScale.toFixed(3)})`;
        corona.style.opacity = coronaOp.toFixed(3);
      }

      if (charLeft && charRight && openSub) {
        const part = Math.pow(smoothOpenP, 1.15);
        const shiftVw = part * 20;
        const op = clamp(1 - smoothOpenP * 1.45, 0, 1);
        charLeft.style.transform = `translateX(${(-shiftVw).toFixed(2)}vw)`;
        charRight.style.transform = `translateX(${shiftVw.toFixed(2)}vw)`;
        charLeft.style.opacity = op.toFixed(3);
        charRight.style.opacity = op.toFixed(3);
        openSub.style.opacity = clamp(1 - smoothOpenP * 2.1, 0, 1).toFixed(3);
        openSub.style.transform = `translateY(${(part * 28).toFixed(1)}px)`;
      }

      // Fade opening top & bottom chrome completely to 0 before voyageStage fades in at openP >= 0.68
      const openChromeOp = clamp(1 - smoothOpenP / 0.48, 0, 1);
      if (openTopMeta) {
        openTopMeta.style.opacity = openChromeOp.toFixed(3);
      }
      if (openBottom) {
        openBottom.style.opacity = openChromeOp.toFixed(3);
        openBottom.style.pointerEvents = openChromeOp > 0.15 ? "auto" : "none";
      }

      // Seamless in-place dissolve from expanded Eclipse Iris into 18-Chapter Film Stage
      if (voyageStage) {
        const vOp = clamp((smoothOpenP - 0.68) / 0.30, 0, 1);
        voyageStage.style.opacity = vOp.toFixed(3);
        voyageStage.classList.toggle("is-interactive", vOp > 0.55);
      }

      // 2. Sequence II — Continuous 18-Chapter Film Cross-Dissolve + Spline Playhead
      const totalCh = DATA.chapters.length;
      const exactIdx = smoothVoyageP * (totalCh - 0.001);
      const chIdx = clamp(Math.floor(exactIdx), 0, totalCh - 1);
      const localP = exactIdx - chIdx;
      applyChapter(chIdx);

      // Gentle Ken-Burns scale & subtle parallax drift inside each chapter
      const activeLayer = frontIsA ? layerA : layerB;
      if (activeLayer && !reducedMotion) {
        const kb = lerp(1.06, 1.0, localP);
        const py = lerp(1.2, -1.2, localP);
        activeLayer.style.transform = `scale(${kb.toFixed(4)}) translateY(${py.toFixed(2)}%)`;
      }

      // Interpolate playhead along altitude spline
      if (playhead && playheadHalo && splinePts.length === totalCh) {
        const f = clamp(smoothVoyageP * (totalCh - 1), 0, totalCh - 1);
        const i0 = Math.floor(f);
        const i1 = Math.min(totalCh - 1, i0 + 1);
        const frac = f - i0;
        const px = lerp(splinePts[i0].x, splinePts[i1].x, frac);
        const py = lerp(splinePts[i0].y, splinePts[i1].y, frac);
        playhead.setAttribute("cx", px.toFixed(1));
        playhead.setAttribute("cy", py.toFixed(1));
        playheadHalo.setAttribute("cx", px.toFixed(1));
        playheadHalo.setAttribute("cy", py.toFixed(1));
      }

      // 3. Right-Edge Fixed Hairline Scroll Timecode (00:00 -> 35:00)
      if (railFill) railFill.style.height = `${(docP * 100).toFixed(1)}%`;
      if (railTime) {
        const sec = voyageP > 0 && voyageP < 1 ? voyageP * 2100 : docP * 2100;
        railTime.textContent = formatClock(sec);
      }
      if (railAlt) {
        const ch = DATA.chapters[chIdx];
        railAlt.textContent = `${String(ch.num).padStart(2, "0")} ${ch.code} · ${ch.altStr}`;
      }

      requestAnimationFrame(() => updateFrame(false));
    }

    // Immediate snap on load & jump events so programmatic scroll screenshots reflect exact state
    window.addEventListener("scroll", () => {
      const { openP, voyageP } = computeTargets();
      if (Math.abs(openP - smoothOpenP) > 0.25 || Math.abs(voyageP - smoothVoyageP) > 0.15) {
        smoothOpenP = openP;
        smoothVoyageP = voyageP;
      }
    }, { passive: true });

    applyChapter(0);
    updateFrame(true);
  }

  /* ==========================================================================
   * SEQUENCE III — SCULPTURAL MINIMALIST 360° MIT KEMAR BINAURAL STAGE
   * ========================================================================== */
  function initKemarStage() {
    const canvas = document.getElementById("kemar-stage-canvas");
    if (!canvas) return;
    const ctx = canvas.getContext("2d");

    const powerBtn = document.getElementById("kemar-power-btn");
    const powerLabel = document.getElementById("kemar-power-label");
    const motifBtns = Array.from(document.querySelectorAll(".motif-btn[data-motif]"));
    const orbitBtn = document.getElementById("kemar-orbit-btn");

    const valAz = document.getElementById("k-az");
    const valDist = document.getElementById("k-dist");
    const valItd = document.getElementById("k-itd");
    const valBin = document.getElementById("k-bin");

    let dragging = false;
    let orbiting = false;
    let orbitAngle = Math.atan2(SpatialAudio.beacon.nx, -SpatialAudio.beacon.ny);
    let orbitRadius = Math.hypot(SpatialAudio.beacon.nx, SpatialAudio.beacon.ny);

    function syncTelemetry() {
      const b = SpatialAudio.beacon;
      const azRad = (b.azDeg * Math.PI) / 180;
      const itdUs = Math.round(Math.sin(azRad) * 680);
      const azBin = Math.round((Math.abs(azRad) * 36) / Math.PI);
      const bin = 18 * 37 + Math.min(36, azBin);

      if (valAz) valAz.textContent = `${b.azDeg > 0 ? "+" : ""}${b.azDeg}°`;
      if (valDist) valDist.textContent = `${b.distM.toFixed(1)} M`;
      if (valItd) valItd.textContent = `${itdUs >= 0 ? "+" : ""}${itdUs} µS`;
      if (valBin) valBin.textContent = `#${bin}`;
    }

    function syncPowerUI() {
      const live = SpatialAudio.isRunning();
      if (powerBtn) powerBtn.classList.toggle("is-live", live);
      if (powerLabel) {
        powerLabel.textContent = live
          ? "双耳声场运行中 · 点击静音"
          : "戴上耳机 · 启动双耳声场";
      }
    }

    if (powerBtn) {
      powerBtn.addEventListener("click", () => {
        if (SpatialAudio.isRunning()) SpatialAudio.stop();
        else SpatialAudio.start();
        syncPowerUI();
      });
    }

    motifBtns.forEach((btn) => {
      btn.addEventListener("click", () => {
        const m = btn.getAttribute("data-motif");
        motifBtns.forEach((b) => b.classList.toggle("is-active", b === btn));
        SpatialAudio.setMode(m);
        if (!SpatialAudio.isRunning()) {
          SpatialAudio.start();
          syncPowerUI();
        }
      });
    });

    if (orbitBtn) {
      orbitBtn.addEventListener("click", () => {
        orbiting = !orbiting;
        orbitBtn.classList.toggle("is-active", orbiting);
        if (orbiting) {
          orbitAngle = Math.atan2(SpatialAudio.beacon.nx, -SpatialAudio.beacon.ny);
          orbitRadius = clamp(Math.hypot(SpatialAudio.beacon.nx, SpatialAudio.beacon.ny), 0.56, 0.78);
          if (!SpatialAudio.isRunning()) {
            SpatialAudio.start();
            syncPowerUI();
          }
        }
      });
    }

    function moveFromPointer(clientX, clientY) {
      const rect = canvas.getBoundingClientRect();
      const cx = rect.left + rect.width / 2;
      const cy = rect.top + rect.height / 2;
      const r = rect.width * 0.42;
      SpatialAudio.setPos((clientX - cx) / r, (clientY - cy) / r);
      syncTelemetry();
    }

    canvas.addEventListener("pointerdown", (e) => {
      dragging = true;
      orbiting = false;
      if (orbitBtn) orbitBtn.classList.remove("is-active");
      canvas.setPointerCapture(e.pointerId);
      moveFromPointer(e.clientX, e.clientY);
    });
    canvas.addEventListener("pointermove", (e) => {
      if (!dragging) return;
      moveFromPointer(e.clientX, e.clientY);
    });
    canvas.addEventListener("pointerup", () => (dragging = false));
    canvas.addEventListener("pointercancel", () => (dragging = false));

    let last = performance.now();
    function render(now) {
      const dt = Math.min(0.05, (now - last) / 1000);
      last = now;
      const t = now * 0.001;

      if (orbiting) {
        orbitAngle += dt * 0.65;
        SpatialAudio.setPos(Math.sin(orbitAngle) * orbitRadius, -Math.cos(orbitAngle) * orbitRadius);
        syncTelemetry();
      }

      const size = canvas.clientWidth || 440;
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      if (canvas.width !== Math.round(size * dpr)) {
        canvas.width = Math.round(size * dpr);
        canvas.height = Math.round(size * dpr);
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, size, size);

      const cx = size / 2;
      const cy = size / 2;
      const maxR = size * 0.42;
      const energy = SpatialAudio.sampleEnergy();

      // Ultra-clean white hairline concentric acoustic geometry + 36 KEMAR pinna calibration ticks
      [0.25, 0.5, 0.75, 1.0].forEach((f, idx) => {
        ctx.beginPath();
        ctx.arc(cx, cy, maxR * f, 0, Math.PI * 2);
        ctx.strokeStyle =
          idx === 3 ? "rgba(232, 236, 239, 0.28)" : "rgba(232, 236, 239, 0.09)";
        ctx.lineWidth = idx === 3 ? 1 : 0.75;
        ctx.stroke();
      });

      for (let deg = 0; deg < 360; deg += 10) {
        const rad = (deg * Math.PI) / 180;
        const major = deg % 30 === 0;
        const r0 = maxR * (major ? 0.955 : 0.975);
        ctx.beginPath();
        ctx.moveTo(cx + Math.cos(rad) * r0, cy + Math.sin(rad) * r0);
        ctx.lineTo(cx + Math.cos(rad) * maxR, cy + Math.sin(rad) * maxR);
        ctx.strokeStyle = major ? "rgba(232, 236, 239, 0.34)" : "rgba(232, 236, 239, 0.14)";
        ctx.lineWidth = 0.8;
        ctx.stroke();
      }

      // Architectural cross axes
      ctx.strokeStyle = "rgba(232, 236, 239, 0.08)";
      ctx.lineWidth = 0.75;
      ctx.beginPath();
      ctx.moveTo(cx - maxR - 14, cy);
      ctx.lineTo(cx + maxR + 14, cy);
      ctx.moveTo(cx, cy - maxR - 14);
      ctx.lineTo(cx, cy + maxR + 14);
      ctx.stroke();

      // Cardinal monospace azimuth ticks
      ctx.font = '400 10px "JetBrains Mono", monospace';
      ctx.fillStyle = "rgba(122, 134, 145, 0.9)";
      ctx.textAlign = "center";
      ctx.fillText("0°  FRONT", cx, cy - maxR - 18);
      ctx.fillText("180°  REAR", cx, cy + maxR + 24);
      ctx.textAlign = "left";
      ctx.fillText("+90°", cx + maxR + 10, cy + 3);
      ctx.textAlign = "right";
      ctx.fillText("-90°", cx - maxR - 10, cy + 3);

      // Minimalist KEMAR Listener Silhouette at Center + Subtle L/R Ear Arcs
      const lWave = 22 + (SpatialAudio.isRunning() ? energy.l * 24 : Math.max(0, -SpatialAudio.beacon.nx) * 8);
      const rWave = 22 + (SpatialAudio.isRunning() ? energy.r * 24 : Math.max(0, SpatialAudio.beacon.nx) * 8);

      ctx.beginPath();
      ctx.arc(cx, cy, lWave, Math.PI * 0.72, Math.PI * 1.28);
      ctx.strokeStyle = "rgba(232, 236, 239, 0.45)";
      ctx.lineWidth = 1.2;
      ctx.stroke();

      ctx.beginPath();
      ctx.arc(cx, cy, rWave, -Math.PI * 0.28, Math.PI * 0.28);
      ctx.strokeStyle = "rgba(226, 154, 59, 0.75)";
      ctx.lineWidth = 1.2;
      ctx.stroke();

      ctx.beginPath();
      ctx.arc(cx, cy, 14, 0, Math.PI * 2);
      ctx.fillStyle = "#040608";
      ctx.fill();
      ctx.strokeStyle = "rgba(232, 236, 239, 0.75)";
      ctx.lineWidth = 1.2;
      ctx.stroke();

      // Forward nose triangle
      ctx.beginPath();
      ctx.moveTo(cx - 3.5, cy - 14);
      ctx.lineTo(cx, cy - 21);
      ctx.lineTo(cx + 3.5, cy - 14);
      ctx.closePath();
      ctx.fillStyle = "#E29A3B";
      ctx.fill();

      // Acoustic Orb Position
      const bx = cx + SpatialAudio.beacon.nx * maxR;
      const by = cy + SpatialAudio.beacon.ny * maxR;

      // Hairline acoustic vector from listener to orb
      ctx.beginPath();
      ctx.moveTo(cx, cy);
      ctx.lineTo(bx, by);
      ctx.strokeStyle = "rgba(226, 154, 59, 0.48)";
      ctx.lineWidth = 1;
      ctx.stroke();

      // Radiating eclipse-gold acoustic ripples
      const rings = SpatialAudio.isRunning() ? 3 : 2;
      for (let i = 0; i < rings; i++) {
        const phase = (t * (SpatialAudio.isRunning() ? 0.75 : 0.35) + i / rings) % 1;
        ctx.beginPath();
        ctx.arc(bx, by, 10 + phase * 48, 0, Math.PI * 2);
        ctx.strokeStyle = `rgba(226, 154, 59, ${(1 - phase) * (SpatialAudio.isRunning() ? 0.65 : 0.34)})`;
        ctx.lineWidth = 1;
        ctx.stroke();
      }

      // Single Sculptural Solar Eclipse-Gold Orb
      const glow = ctx.createRadialGradient(bx, by, 2, bx, by, 22);
      glow.addColorStop(0, "rgba(244, 195, 122, 0.95)");
      glow.addColorStop(0.45, "rgba(226, 154, 59, 0.42)");
      glow.addColorStop(1, "rgba(226, 154, 59, 0)");
      ctx.beginPath();
      ctx.arc(bx, by, 22, 0, Math.PI * 2);
      ctx.fillStyle = glow;
      ctx.fill();

      ctx.beginPath();
      ctx.arc(bx, by, 7.5, 0, Math.PI * 2);
      ctx.fillStyle = "#E29A3B";
      ctx.strokeStyle = "#E8ECEF";
      ctx.lineWidth = 1.2;
      ctx.fill();
      ctx.stroke();

      requestAnimationFrame(render);
    }

    syncTelemetry();
    syncPowerUI();
    requestAnimationFrame(render);
  }

  /* ==========================================================================
   * SEQUENCE IV — CONTACT SHEET, LIGHTBOX, TRAILER & INDEX DRAWER
   * ========================================================================== */
  function initMonographAndChrome() {
    // 1. Asymmetric Contact Sheet
    const sheet = document.getElementById("contact-sheet");
    const lb = document.getElementById("lightbox");
    const lbImg = document.getElementById("lb-img");
    const lbFig = document.getElementById("lb-fig");
    const lbCap = document.getElementById("lb-caption");
    let lbIdx = 0;

    function openLb(i) {
      if (!lb) return;
      lbIdx = (i + DATA.plates.length) % DATA.plates.length;
      const p = DATA.plates[lbIdx];
      if (lbImg) {
        lbImg.src = p.img;
        lbImg.alt = p.title;
      }
      if (lbFig) lbFig.textContent = `${p.fig}  ·  ${p.time}  —  ${p.title}`;
      if (lbCap) lbCap.textContent = p.caption;
      lb.classList.add("is-open");
      lb.setAttribute("aria-hidden", "false");
    }

    function closeLb() {
      if (!lb) return;
      lb.classList.remove("is-open");
      lb.setAttribute("aria-hidden", "true");
    }

    if (sheet) {
      sheet.innerHTML = DATA.plates
        .map(
          (p, i) => `
          <figure class="plate is-${p.layout || "major"}" data-plate-idx="${i}" tabindex="0" role="button" aria-label="放大查看 ${p.title}">
            <div class="plate-frame">
              <img src="${p.img}" alt="${p.title}" />
            </div>
            <figcaption class="plate-meta">
              <div>
                <span class="plate-fig">${p.fig} · ${p.time}</span>
                <span class="plate-title">${p.title}</span>
              </div>
              <p class="plate-caption">${p.caption}</p>
            </figcaption>
          </figure>
        `
        )
        .join("");

      sheet.querySelectorAll(".plate").forEach((el) => {
        const idx = Number(el.getAttribute("data-plate-idx"));
        el.addEventListener("click", () => openLb(idx));
        el.addEventListener("keydown", (e) => {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            openLb(idx);
          }
        });
      });
    }

    const lbClose = document.getElementById("lb-close");
    const lbPrev = document.getElementById("lb-prev");
    const lbNext = document.getElementById("lb-next");
    if (lbClose) lbClose.addEventListener("click", closeLb);
    if (lbPrev) lbPrev.addEventListener("click", () => openLb(lbIdx - 1));
    if (lbNext) lbNext.addEventListener("click", () => openLb(lbIdx + 1));
    if (lb) {
      lb.addEventListener("click", (e) => {
        if (e.target === lb) closeLb();
      });
    }

    // 2. Full-Bleed Trailer Player
    const trailerBtn = document.getElementById("trailer-play-btn");
    const trailerBox = document.getElementById("trailer-fullbleed");
    if (trailerBtn && trailerBox) {
      trailerBtn.addEventListener("click", () => {
        const video = document.createElement("video");
        video.controls = true;
        video.autoplay = true;
        video.playsInline = true;
        video.poster = "./assets/trailer_cover.jpg";
        video.src = DATA.release.trailerUrl;
        trailerBox.innerHTML = "";
        trailerBox.appendChild(video);
        video.play().catch(() => {});
      });
    }

    // 3. Copy SHA-256
    const copySha = document.getElementById("copy-sha-btn");
    if (copySha) {
      copySha.addEventListener("click", () => {
        if (navigator.clipboard && navigator.clipboard.writeText) {
          navigator.clipboard.writeText(DATA.release.sha256).then(() => {
            copySha.textContent = "已复制 ✓";
            setTimeout(() => (copySha.textContent = "复制 SHA-256"), 2000);
          });
        }
      });
    }

    // 4. Minimal Fullscreen Index / Trilogy Drawer
    const drawer = document.getElementById("index-drawer");
    const openDrawerBtn = document.getElementById("open-drawer-btn");
    const closeDrawerBtn = document.getElementById("close-drawer-btn");

    function setDrawer(open) {
      if (!drawer) return;
      drawer.classList.toggle("is-open", open);
      drawer.setAttribute("aria-hidden", open ? "false" : "true");
    }

    if (openDrawerBtn) openDrawerBtn.addEventListener("click", () => setDrawer(true));
    if (closeDrawerBtn) closeDrawerBtn.addEventListener("click", () => setDrawer(false));
    if (drawer) {
      drawer.querySelectorAll("a[href^='#']").forEach((a) => {
        a.addEventListener("click", () => setDrawer(false));
      });
    }

    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape") {
        closeLb();
        setDrawer(false);
      } else if (lb && lb.classList.contains("is-open")) {
        if (e.key === "ArrowLeft") openLb(lbIdx - 1);
        if (e.key === "ArrowRight") openLb(lbIdx + 1);
      }
    });
  }

  document.addEventListener("DOMContentLoaded", () => {
    initInkMistCanvas();
    initScrollChoreography();
    initKemarStage();
    initMonographAndChrome();
  });
})();
