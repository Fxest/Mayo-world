// VideoDetector: runs in every frame. It only reports; the app decides whether to take over.
(() => {
  const bridge = () => window.NativeVideoBridge;
  const offered = new Set();
  let active = null, listening = false;
  const usable = v => /^https?:/i.test(v.currentSrc) && !v.mediaKeys && !v.dataset.mayoDrm;
  const main = v => v.offsetWidth >= 200 && v.offsetHeight >= 110 && !v.muted && !v.loop &&
    (!isFinite(v.duration) || v.duration >= 45);
  const post = (type, v) => {
    const b = bridge();
    if (!b) return;
    if (!listening) {
      listening = true;
      b.onmessage = e => {
        const m = JSON.parse(e.data);
        if (!active) return;
        if (m.type === 'pause') { if (document.fullscreenElement) document.exitFullscreen(); active.pause(); }
        if (m.type === 'return') {
          if (isFinite(active.duration) && m.position > 0) active.currentTime = m.position;
          if (m.failed) active.play().catch(() => {});
        }
      };
    }
    b.postMessage(JSON.stringify({
      type, url: v.currentSrc, poster: v.poster || '', title: document.title, currentTime: v.currentTime,
      duration: isFinite(v.duration) ? v.duration : 0, mimeType: (v.querySelector('source') || {}).type || '',
      source: location.href
    }));
  };
  const on = (name, fn) => document.addEventListener(name, e => {
    if (e.target instanceof HTMLVideoElement) fn(e.target);
  }, true);
  on('encrypted', v => { v.dataset.mayoDrm = '1'; });
  on('loadedmetadata', v => { if (usable(v)) post('found', v); });
  on('playing', v => {
    // Offered once per address, and only right after a tap, so closing the app player leaves the site usable.
    if (!usable(v) || !main(v) || offered.has(v.currentSrc)) return;
    if (navigator.userActivation && !navigator.userActivation.isActive) return;
    offered.add(v.currentSrc);
    active = v;
    post('play', v);
  });
})();
