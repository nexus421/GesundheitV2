// Offizielle Nieserverwaltung: das bisschen JavaScript, das wirklich etwas besser macht (SPEC 10.4).
// Kein Framework, kein Build-Schritt. Alles über Event-Delegation, CSP-tauglich (kein Inline-Code).
(function () {
  'use strict';

  const $ = (sel, root) => (root || document).querySelector(sel);
  const $$ = (sel, root) => Array.from((root || document).querySelectorAll(sel));

  // ---------- CSRF-Token an jede htmx-Anfrage (SPEC 10.5) ----------
  document.addEventListener('htmx:configRequest', (e) => {
    const meta = $('meta[name="csrf-token"]');
    if (meta) e.detail.headers['X-CSRF-Token'] = meta.content;
  });

  // Fehlerantworten (4xx/5xx) als Meldung zeigen statt still zu schlucken.
  document.addEventListener('htmx:responseError', (e) => {
    toast(e.detail.xhr.responseText || 'Fehler', true);
  });
  document.addEventListener('htmx:sendError', () => toast('Keine Verbindung zum Amt.', true));

  function toast(text, error) {
    const box = $('#meldung');
    if (!box) return;
    const div = document.createElement('div');
    div.className = 'toast' + (error ? ' fehler' : '');
    div.setAttribute('role', 'status');
    div.dataset.autohide = '6000';
    div.textContent = text;
    box.replaceChildren(div);
    scheduleAutohide();
  }

  // ---------- Meldungen automatisch ausblenden ----------
  function scheduleAutohide() {
    $$('[data-autohide]:not([data-geplant])').forEach((el) => {
      el.dataset.geplant = '1';
      setTimeout(() => {
        el.classList.add('weg');
        setTimeout(() => el.remove(), 400);
      }, parseInt(el.dataset.autohide, 10) || 6000);
    });
  }
  document.addEventListener('htmx:afterSettle', scheduleAutohide);
  document.addEventListener('DOMContentLoaded', scheduleAutohide);

  // ---------- Dialoge schließen ----------
  document.addEventListener('click', (e) => {
    const t = e.target.closest('[data-schliessen]');
    if (!t) return;
    // Hintergrund nur bei Klick direkt auf ihn, Knopf immer.
    if (t.classList.contains('dialog-hintergrund') && e.target !== t) return;
    const d = $('#dialog');
    if (d) d.replaceChildren();
  });
  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') { const d = $('#dialog'); if (d) d.replaceChildren(); }
  });

  // ---------- Rückfrage vor gefährlichen Aktionen ----------
  document.addEventListener('click', (e) => {
    const b = e.target.closest('[data-bestaetigen]');
    if (b && !window.confirm(b.dataset.bestaetigen)) e.preventDefault();
  });

  // ---------- Live-Aktualisierung per SSE ----------
  document.addEventListener('DOMContentLoaded', () => {
    const url = document.body.dataset.sse;
    if (!url || !window.EventSource) return;
    let timer = null;
    const es = new EventSource(url);
    es.addEventListener('heute', () => {
      clearTimeout(timer); // kurz bündeln, falls mehrere Ereignisse kommen
      timer = setTimeout(() => htmx.trigger(document.body, 'heute-geaendert'), 150);
    });
  });

  // ---------- Kacheln: Tippen = Nieser, lange drücken = Doppelnieser (SPEC 5.2) ----------
  const LONG_MS = 600;
  let press = null;

  function report(tile, weight) {
    tile.classList.add('gemeldet');
    setTimeout(() => tile.classList.remove('gemeldet'), 700);
    htmx.ajax('POST', tile.dataset.melden, { target: '#dialog', swap: 'innerHTML', values: { gewicht: String(weight) } });
  }

  document.addEventListener('pointerdown', (e) => {
    const tile = e.target.closest('[data-melden]');
    if (!tile || tile.disabled || e.button > 0) return;
    const p = { tile, fired: false };
    p.timer = setTimeout(() => {
      p.fired = true;
      tile.classList.add('lang');
      setTimeout(() => tile.classList.remove('lang'), 500);
      if (navigator.vibrate) navigator.vibrate(30);
      report(tile, 2);
    }, LONG_MS);
    press = p;
  });
  const cancelPress = () => { if (press) clearTimeout(press.timer); };
  document.addEventListener('pointerup', cancelPress);
  document.addEventListener('pointercancel', () => { cancelPress(); press = null; });
  document.addEventListener('pointerleave', cancelPress);

  document.addEventListener('click', (e) => {
    const tile = e.target.closest('[data-melden]');
    if (!tile || tile.disabled) return;
    if (press && press.tile === tile && press.fired) { press = null; return; } // schon als Doppelnieser gemeldet
    press = null;
    report(tile, 1);
  });
  document.addEventListener('contextmenu', (e) => {
    if (e.target.closest('[data-melden]')) e.preventDefault();
  });

  // ---------- Vereidigung (SPEC 4) ----------
  document.addEventListener('DOMContentLoaded', () => {
    const form = $('#eid');
    if (!form) return;
    const steps = $$('fieldset[data-schritt]', form);

    function showStep(n) {
      steps.forEach((fs) => { fs.hidden = fs.dataset.schritt !== String(n); });
      window.scrollTo({ top: 0, behavior: 'smooth' });
      if (n === 2) showCard(0);
      if (n === 4) sizeCanvas();
    }

    // Schritt 1 prüfen
    function validStep1() {
      const fs = steps[0];
      for (const el of $$('input, select', fs)) {
        if (!el.checkValidity()) { el.reportValidity(); return false; }
      }
      const art = $('input[name="avatar-art"]:checked', fs);
      const foto = $('input[name="foto"]', fs);
      if (art && art.value === 'PHOTO' && foto && foto.files.length === 0) {
        foto.setCustomValidity('Bitte ein Foto auswählen.');
        foto.reportValidity();
        foto.setCustomValidity('');
        return false;
      }
      const tag = $('select[name="geb-tag"]', fs).value;
      const monat = $('select[name="geb-monat"]', fs).value;
      if ((tag === '') !== (monat === '')) {
        const sel = tag === '' ? $('select[name="geb-tag"]', fs) : $('select[name="geb-monat"]', fs);
        sel.setCustomValidity('Bitte Tag und Monat angeben oder beides leer lassen.');
        sel.reportValidity();
        sel.setCustomValidity('');
        return false;
      }
      return true;
    }

    form.addEventListener('click', (e) => {
      const next = e.target.closest('[data-weiter]');
      if (!next) return;
      const fs = next.closest('fieldset');
      const n = parseInt(fs.dataset.schritt, 10);
      if (n === 1 && !validStep1()) return;
      showStep(n + 1);
    });

    // Schritt 2: Regelkarten
    const cards = $$('[data-karte]', form);
    const readStamp = $('.gelesen', form);
    let shownAt = 0;
    function showCard(i) {
      cards.forEach((c, j) => { c.hidden = j !== i; });
      shownAt = Date.now();
      const btn = $('[data-karte-weiter]', cards[i]);
      const lock = btn && parseInt(btn.dataset.sperre || '0', 10);
      if (lock) {
        btn.disabled = true;
        setTimeout(() => { btn.disabled = false; }, lock);
      }
    }
    form.addEventListener('click', (e) => {
      const btn = e.target.closest('[data-karte-weiter]');
      if (!btn) return;
      const card = btn.closest('[data-karte]');
      const i = cards.indexOf(card);
      if (Date.now() - shownAt < 1000 && readStamp) {
        readStamp.hidden = false;
        readStamp.classList.remove('zeigen');
        void readStamp.offsetWidth;
        readStamp.classList.add('zeigen');
        setTimeout(() => { readStamp.hidden = true; }, 1600);
      }
      if (i < cards.length - 1) showCard(i + 1);
      else showStep(3);
    });

    // Schritt 3: Kontrollfrage
    form.addEventListener('click', (e) => {
      const a = e.target.closest('[data-antwort]');
      if (!a) return;
      const fs = a.closest('fieldset');
      $$('.antwort', fs).forEach((p) => { p.hidden = !p.classList.contains(a.dataset.antwort); });
      $('[data-weiter]', fs).hidden = false;
    });

    // Schritt 4: Unterschrift
    const canvas = $('#unterschrift-feld');
    const ctx = canvas.getContext('2d');
    let drawing = false;

    // Wie viele Pixel tatsächlich Tinte tragen (robuster als Bewegungen zu zählen).
    function inkPixels() {
      const d = ctx.getImageData(0, 0, canvas.width, canvas.height).data;
      let n = 0;
      for (let i = 3; i < d.length; i += 16) if (d[i] > 0) n++;
      return n;
    }
    function sizeCanvas() {
      ctx.lineWidth = 3;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      ctx.strokeStyle = '#1a1a1a';
    }
    function pos(e) {
      const r = canvas.getBoundingClientRect();
      return [(e.clientX - r.left) * canvas.width / r.width, (e.clientY - r.top) * canvas.height / r.height];
    }
    canvas.addEventListener('pointerdown', (e) => {
      drawing = true;
      canvas.setPointerCapture(e.pointerId);
      const [x, y] = pos(e);
      ctx.beginPath();
      ctx.moveTo(x, y);
    });
    canvas.addEventListener('pointermove', (e) => {
      if (!drawing) return;
      const [x, y] = pos(e);
      ctx.lineTo(x, y);
      ctx.stroke();
    });
    ['pointerup', 'pointercancel'].forEach((t) => canvas.addEventListener(t, () => { drawing = false; }));
    form.addEventListener('click', (e) => {
      if (!e.target.closest('[data-unterschrift-leeren]')) return;
      ctx.clearRect(0, 0, canvas.width, canvas.height);
    });

    // Schwur-Knopf: 3 Sekunden halten
    const oath = $('[data-schwur]', form);
    const msg = $('.schwur-meldung', form);
    const HOLD_MS = 3000;
    let start = 0;
    let raf = 0;
    let done = false;
    function frame() {
      const p = Math.min(1, (Date.now() - start) / HOLD_MS);
      oath.style.setProperty('--fortschritt', String(p));
      if (p >= 1) { finish(); return; }
      raf = requestAnimationFrame(frame);
    }
    function finish() {
      done = true;
      cancelAnimationFrame(raf);
      $('#unterschrift-daten').value = canvas.toDataURL('image/png');
      msg.textContent = 'Wird verbucht …';
      oath.disabled = true;
      form.requestSubmit();
    }
    oath.addEventListener('pointerdown', (e) => {
      if (oath.disabled) return;
      if (inkPixels() < 30) {
        msg.textContent = 'Bitte zuerst unterschreiben.';
        return;
      }
      oath.setPointerCapture(e.pointerId);
      done = false;
      msg.textContent = '';
      start = Date.now();
      raf = requestAnimationFrame(frame);
    });
    const release = () => {
      if (!start || done) return;
      // Zeit zählt, nicht die Animation (die pausiert z. B. in Hintergrund-Tabs).
      if (Date.now() - start >= HOLD_MS) {
        finish();
        return;
      }
      cancelAnimationFrame(raf);
      start = 0;
      oath.style.setProperty('--fortschritt', '0');
      msg.textContent = 'Das war ein Doppelnieser. Nochmal.';
    };
    oath.addEventListener('pointerup', release);
    oath.addEventListener('pointercancel', release);
    oath.addEventListener('contextmenu', (e) => e.preventDefault());

    // Fehler vom Server: Knopf wieder freigeben, ggf. zu Schritt 1
    document.addEventListener('htmx:afterSwap', (e) => {
      if (e.detail.target && e.detail.target.id === 'eid-fehler') {
        oath.disabled = false;
        oath.style.setProperty('--fortschritt', '0');
        msg.textContent = '';
        const s = $('[data-schritt]', e.detail.target);
        if (s) showStep(parseInt(s.dataset.schritt, 10));
      }
    });
  });
})();
