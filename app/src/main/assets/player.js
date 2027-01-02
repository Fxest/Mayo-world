// Mayo player: replaces a page's video controls, in every frame.
(() => {
  if (/(^|\.)youtube(-nocookie)?\.com$/.test(location.hostname)) return;
  const done = new WeakSet();
  const send = (open, src) => window.mayoVideo && window.mayoVideo.postMessage(JSON.stringify({ open, src: src || '' }));
  const time = s => isFinite(s) ? (s >= 3600 ? Math.floor(s / 3600) + ':' : '') +
    String(Math.floor(s / 60) % 60).padStart(2, '0') + ':' + String(Math.floor(s % 60)).padStart(2, '0') : 'LIVE';
  const el = (parent, css, text, tap) => {
    const e = document.createElement('div');
    e.style.cssText = css;
    if (text) e.textContent = text;
    if (tap) e.addEventListener('click', ev => { ev.stopPropagation(); tap(e); });
    parent.appendChild(e);
    return e;
  };
  const btn = 'pointer-events:auto;min-width:34px;height:34px;display:flex;align-items:center;justify-content:center;border-radius:17px;background:rgba(20,18,14,.55);border:1px solid rgba(255,255,255,.18);padding:0 6px;';

  function attach(v) {
    const box = v.parentElement;
    if (done.has(v) || !box || v.offsetWidth < 200 || (v.muted && v.loop && v.autoplay)) return;
    done.add(v);
    if (getComputedStyle(box).position === 'static') box.style.position = 'relative';
    const layer = el(box, 'position:absolute;z-index:2147483647;color:#fff;font:13px sans-serif;user-select:none;-webkit-user-select:none;overflow:hidden;touch-action:pan-y;');
    const ui = el(layer, 'position:absolute;inset:0;pointer-events:none;background:linear-gradient(rgba(0,0,0,.45),transparent 30%,transparent 65%,rgba(0,0,0,.6));');
    let locked = false, timer, lastTap = 0, hold, held = 0, from;
    const full = () => document.fullscreenElement === box;
    const show = () => {
      ui.style.display = locked ? 'none' : 'block';
      lock.style.display = full() ? 'flex' : 'none';
      clearTimeout(timer);
      timer = setTimeout(() => { if (!v.paused) { ui.style.display = lock.style.display = menu.style.display = 'none'; } }, 3500);
    };
    const top = el(ui, 'position:absolute;top:8px;left:8px;right:8px;display:flex;gap:8px;align-items:center;');
    const back = el(top, btn, '‹', () => document.exitFullscreen());
    const title = el(top, 'flex:1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;');
    el(top, btn, '⋯', () => menu.style.display = menu.style.display === 'flex' ? 'none' : 'flex');
    el(ui, btn + 'position:absolute;right:8px;top:50%;margin-top:-17px;', '⭳', () => {
      if (full()) document.exitFullscreen();
      send(true, v.currentSrc);
    });
    const bottom = el(ui, 'position:absolute;left:8px;right:8px;bottom:6px;display:flex;gap:6px;align-items:center;');
    const play = el(bottom, btn, '', () => { v.paused ? v.play() : v.pause(); show(); });
    const now = el(bottom, '');
    const seek = document.createElement('input');
    seek.type = 'range'; seek.max = 1000;
    seek.style.cssText = 'pointer-events:auto;flex:1;min-width:0;accent-color:#F6C945;';
    seek.addEventListener('input', () => { if (isFinite(v.duration)) v.currentTime = seek.value / 1000 * v.duration; show(); });
    bottom.appendChild(seek);
    const total = el(bottom, '');
    const speed = el(bottom, btn, '1x', () => menu.style.display = 'flex');
    const mute = el(bottom, btn, '', () => { v.muted = !v.muted; show(); });
    el(bottom, btn, '⛶', () => full() ? document.exitFullscreen()
      : box.requestFullscreen().catch(() => send(true, v.currentSrc)));
    const menu = el(ui, 'display:none;position:absolute;left:8px;right:8px;bottom:48px;flex-wrap:wrap;gap:6px;justify-content:center;');
    [.25, .5, .75, 1, 1.25, 1.5, 1.75, 2, 2.5, 3].forEach(r => el(menu, btn, r + 'x', () => {
      v.playbackRate = r; menu.style.display = 'none';
    }));
    el(menu, btn, 'Pakai pemutar situs', () => { clearInterval(loop); layer.remove(); v.controls = true; });
    const lock = el(layer, btn + 'display:none;position:absolute;left:12px;top:50%;margin-top:-17px;', '🔓', () => {
      locked = !locked; lock.textContent = locked ? '🔒' : '🔓'; show();
    });

    // Tap: controls. Double tap: 10 s. Hold: 2x. Swipe in fullscreen: seek.
    ['click', 'dblclick', 'touchstart', 'touchend', 'pointerup', 'pointerdown', 'contextmenu'].forEach(n =>
      layer.addEventListener(n, e => { e.stopPropagation(); if (n === 'contextmenu') e.preventDefault(); }));
    const release = () => { clearTimeout(hold); if (held) { v.playbackRate = held; held = 0; } };
    layer.addEventListener('pointerdown', e => {
      from = { x: e.clientX, at: v.currentTime, target: e.target };
      if (!locked && (e.target === layer)) hold = setTimeout(() => { held = v.playbackRate; v.playbackRate = 2; }, 500);
    });
    layer.addEventListener('pointercancel', release);
    layer.addEventListener('pointerup', e => {
      const long = held; release();
      if (long || !from || from.target !== layer) return;
      const dx = e.clientX - from.x;
      if (locked) { lock.style.display = 'flex'; return show(); }
      if (full() && Math.abs(dx) > 30) v.currentTime = from.at + dx / layer.offsetWidth * 90;
      else if (Date.now() - lastTap < 300) v.currentTime += e.clientX - layer.getBoundingClientRect().left < layer.offsetWidth / 2 ? -10 : 10;
      else if (ui.style.display === 'block') { ui.style.display = lock.style.display = 'none'; lastTap = Date.now(); return; }
      lastTap = Date.now(); show();
    });

    const loop = setInterval(() => {
      if (!v.isConnected) { clearInterval(loop); layer.remove(); return; }
      const f = full();
      if (v.controls) v.controls = false;
      layer.style.left = (f ? 0 : v.offsetLeft) + 'px';
      layer.style.top = (f ? 0 : v.offsetTop) + 'px';
      layer.style.width = f ? '100%' : v.offsetWidth + 'px';
      layer.style.height = f ? '100%' : v.offsetHeight + 'px';
      layer.style.touchAction = f ? 'none' : 'pan-y';
      back.style.visibility = f ? 'visible' : 'hidden';
      title.textContent = f ? document.title : '';
      play.textContent = v.paused ? '▶' : '❚❚';
      mute.textContent = v.muted ? '🔇' : '🔊';
      speed.textContent = v.playbackRate + 'x';
      now.textContent = time(v.currentTime);
      total.textContent = time(v.duration);
      if (isFinite(v.duration)) seek.value = v.currentTime / v.duration * 1000;
    }, 300);
    let css;
    box.addEventListener('fullscreenchange', () => {
      if (full()) { css = v.style.cssText; v.style.cssText += ';width:100%!important;height:100%!important;max-height:none!important;object-fit:contain;'; }
      else { v.style.cssText = css || ''; locked = false; lock.textContent = '🔓'; }
      show();
    });
    send(false, v.currentSrc);
    show();
  }
  ['loadedmetadata', 'play'].forEach(n => document.addEventListener(n, e => {
    if (e.target instanceof HTMLVideoElement) { attach(e.target); send(false, e.target.currentSrc); }
  }, true));
})();
