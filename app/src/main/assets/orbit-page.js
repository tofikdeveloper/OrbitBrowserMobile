// Orbit for Android: runs in every page before its own scripts. It talks to
// Orbit only through `orbitNative` (a WebView message channel that tells Orbit
// the real origin of the frame), so a page can never act for another site.
(() => {
  'use strict';
  if (window.__orbit) return;
  const native = window.orbitNative;
  const send = o => { try { native && native.postMessage(JSON.stringify(o)); } catch (e) {} };
  const top = window === window.top;
  const O = {};
  Object.defineProperty(window, '__orbit', { value: O, configurable: false, enumerable: false });

  /* ---------- sign-in forms: offer to save, fill on request ---------- */
  const visible = el => !!(el && (el.offsetParent !== null || el.getClientRects().length));
  const passwords = (root = document) => [...root.querySelectorAll('input[type=password]')].filter(visible);
  const userFor = pw => {
    if (!pw) return null;
    const scope = pw.form || document;
    const inputs = [...scope.querySelectorAll('input')].filter(i => visible(i) && /^(text|email|tel|)$/i.test(i.type || ''));
    let best = null;
    for (const i of inputs) {
      if (i.compareDocumentPosition(pw) & Node.DOCUMENT_POSITION_FOLLOWING) best = i;
    }
    return best || inputs[0] || null;
  };
  const setValue = (el, v) => {
    if (!el) return;
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set;
    el.focus();
    setter.call(el, v);
    el.dispatchEvent(new Event('input', { bubbles: true }));
    el.dispatchEvent(new Event('change', { bubbles: true }));
  };
  let lastSent = '', lastAt = 0, hasForm = null;
  const grab = scope => {
    const pw = passwords(scope && scope.querySelectorAll ? scope : document).find(p => p.value);
    if (!pw) return;
    const user = (userFor(pw)?.value || '').trim();
    const sig = user + '\n' + pw.value;
    if (sig === lastSent && Date.now() - lastAt < 4000) return;
    lastSent = sig; lastAt = Date.now();
    send({ t: 'save', user, pass: pw.value });
  };
  const checkForms = () => {
    const has = passwords().length > 0;
    if (has !== hasForm) { hasForm = has; send({ t: 'form', has }); }
  };
  if (top) {
    document.addEventListener('submit', e => grab(e.target), true);
    document.addEventListener('click', e => {
      const b = e.target.closest && e.target.closest('button, input[type=submit], [role=button]');
      if (!b) return;
      const form = b.form || b.closest('form');
      if (form ? passwords(form).length : passwords().length) grab(form || document);
    }, true);
    document.addEventListener('keydown', e => { if (e.key === 'Enter' && e.target && e.target.type === 'password') grab(e.target.form || document); }, true);
    let timer = 0;
    const later = () => { clearTimeout(timer); timer = setTimeout(checkForms, 400); };
    document.addEventListener('DOMContentLoaded', () => {
      checkForms();
      new MutationObserver(later).observe(document.documentElement, { childList: true, subtree: true });
    });
    addEventListener('load', () => { checkForms(); readable(); });
    if (native) native.onmessage = e => {
      let m; try { m = JSON.parse(e.data); } catch (x) { return; }
      if (m.t === 'fill') {
        const pw = passwords()[0];
        setValue(userFor(pw), m.user || '');
        setValue(pw, m.pass || '');
      }
    };
  }

  /* ---------- reader mode ---------- */
  const textOf = el => (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
  function readable() {
    let total = 0, count = 0;
    for (const p of document.querySelectorAll('article p, main p, p')) {
      const n = textOf(p).length;
      if (n >= 80) { total += n; count++; }
      if (total > 1500 && count >= 4) break;
    }
    send({ t: 'readable', v: total > 1500 && count >= 4 });
  }
  const skip = /(^|[\s_-])(share|sharing|comment|comments|related|promo|advert|ads?|social|newsletter|sidebar|footer|cookie|subscribe|recommend)([\s_-]|$)/i;
  O.reader = () => {
    const score = new Map();
    for (const p of document.querySelectorAll('p')) {
      const n = textOf(p).length;
      if (n < 40) continue;
      const a = p.parentElement, b = a && a.parentElement;
      if (a) score.set(a, (score.get(a) || 0) + n);
      if (b) score.set(b, (score.get(b) || 0) + n / 2);
    }
    let best = null, top = 0;
    for (const [el, s] of score) if (s > top) { top = s; best = el; }
    if (!best) return JSON.stringify({ ok: false });
    const blocks = [];
    const push = (t, text) => { text = (text || '').trim(); if (text) blocks.push({ t, text }); };
    const walk = el => {
      for (const n of el.children) {
        if (blocks.length > 800) return;
        const tag = n.tagName;
        if (/^(SCRIPT|STYLE|NAV|ASIDE|FOOTER|FORM|BUTTON|NOSCRIPT|IFRAME|SVG|INPUT|SELECT|TEXTAREA)$/.test(tag)) continue;
        if (skip.test((typeof n.className === 'string' ? n.className : '') + ' ' + (n.id || ''))) continue;
        if (!visible(n) && tag !== 'IMG') continue;
        if (/^H[1-4]$/.test(tag)) push('h', textOf(n));
        else if (tag === 'P') push('p', textOf(n));
        else if (tag === 'LI') push('li', textOf(n));
        else if (tag === 'BLOCKQUOTE') push('q', textOf(n));
        else if (tag === 'PRE') push('pre', n.innerText || '');
        else if (tag === 'IMG') {
          const src = n.currentSrc || n.src || '';
          if (/^https?:/.test(src) && (n.naturalWidth || n.width || 0) >= 120) blocks.push({ t: 'img', src, text: n.alt || '' });
        } else walk(n);
      }
    };
    walk(best);
    const meta = s => document.querySelector(s)?.content || '';
    const title = meta('meta[property="og:title"]') || textOf(document.querySelector('h1') || document.createElement('b')) || document.title;
    if (blocks[0] && blocks[0].t === 'h' && blocks[0].text === title) blocks.shift();
    return JSON.stringify({
      ok: blocks.filter(b => b.t === 'p').length >= 2,
      title, site: meta('meta[property="og:site_name"]') || location.hostname.replace(/^www\./, ''),
      byline: meta('meta[name="author"]'), url: location.href, blocks
    });
  };

  /* ---------- media: background play, notification, picture-in-picture ---------- */
  let last = null;
  const media = () => [...document.querySelectorAll('video, audio')];
  const report = () => {
    const playing = media().find(m => !m.paused && !m.ended && m.readyState > 2);
    if (playing) last = playing;
    const v = playing && playing.tagName === 'VIDEO' ? playing : null;
    send({ t: 'media', playing: !!playing, w: v ? v.videoWidth : 0, h: v ? v.videoHeight : 0, title: document.title });
  };
  for (const ev of ['play', 'playing', 'pause', 'ended', 'emptied']) document.addEventListener(ev, report, true);
  O.media = cmd => {
    if (cmd === 'pause') media().forEach(m => m.pause());
    else if (cmd === 'play' && last) last.play().catch(() => {});
    return cmd;
  };
  O.pip = on => {
    const v = (last && last.tagName === 'VIDEO') ? last : document.querySelector('video');
    if (!v) return false;
    if (on) {
      if (v.dataset.orbitPip === undefined) v.dataset.orbitPip = v.getAttribute('style') || '';
      v.style.cssText += ';position:fixed!important;inset:0!important;width:100vw!important;height:100vh!important;max-width:none!important;max-height:none!important;z-index:2147483647!important;background:#000!important;object-fit:contain!important;margin:0!important;transform:none!important';
    } else if (v.dataset.orbitPip !== undefined) {
      v.setAttribute('style', v.dataset.orbitPip);
      delete v.dataset.orbitPip;
    }
    return true;
  };
})();
