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
    div.setAttribute('role', error ? 'alert' : 'status');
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

  // ---------- Drucken (Urkunde) ----------
  document.addEventListener('click', (e) => {
    if (e.target.closest('[data-drucken]')) window.print();
  });

  // ---------- PNG aus einem SVG erzeugen (Urkunde, SPEC 7) ----------
  document.addEventListener('click', (e) => {
    const b = e.target.closest('[data-png]');
    if (!b) return;
    const img = new Image();
    img.onload = () => {
      const c = document.createElement('canvas');
      c.width = parseInt(b.dataset.breite, 10) || img.naturalWidth || 1280;
      c.height = parseInt(b.dataset.hoehe, 10) || img.naturalHeight || 832;
      c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
      c.toBlob((blob) => {
        if (!blob) { toast('PNG konnte nicht erzeugt werden.', true); return; }
        const a = document.createElement('a');
        a.href = URL.createObjectURL(blob);
        a.download = b.dataset.dateiname || 'schild.png';
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(() => URL.revokeObjectURL(a.href), 2000);
      }, 'image/png');
    };
    img.onerror = () => toast('PNG konnte nicht erzeugt werden.', true);
    img.src = b.dataset.png;
  });

  // ---------- Sprungziele: zugeklappte Bereiche öffnen ----------
  // Ein Link wie /akten#neu-regel zeigt auf einen <details>-Bereich. Ohne Öffnen bliebe das Formular unsichtbar.
  function revealHash() {
    // Fehler in einem Formular (Seite kommt ohne Anker zurück): dorthin springen.
    const formError = document.querySelector('details[open] .hinweis.fehler');
    if (formError) { formError.scrollIntoView({ block: 'center' }); return; }
    if (!location.hash) return;
    const target = document.getElementById(decodeURIComponent(location.hash.slice(1)));
    if (!target) return;
    for (let el = target; el; el = el.parentElement) {
      if (el.tagName === 'DETAILS') el.open = true;
    }
    target.scrollIntoView({ block: 'start' });
    const first = target.querySelector('input:not([type=hidden]), select, textarea');
    if (first && target.tagName === 'DETAILS') first.focus({ preventScroll: true });
  }
  document.addEventListener('DOMContentLoaded', revealHash);
  window.addEventListener('hashchange', revealHash);

  // ---------- Live-Aktualisierung per SSE ----------
  document.addEventListener('DOMContentLoaded', () => {
    const url = document.body.dataset.sse;
    if (!url || !window.EventSource) return;
    const timers = {};
    const es = new EventSource(url);
    const relay = (name, eventName) => es.addEventListener(name, () => {
      clearTimeout(timers[name]); // kurz bündeln, falls mehrere Ereignisse kommen
      timers[name] = setTimeout(() => htmx.trigger(document.body, eventName), 150);
    });
    relay('heute', 'heute-geaendert');
    relay('akten', 'akten-geaendert');
  });

  // ---------- Schilder: Tippen = Nieser, lange drücken = Doppelnieser (SPEC 5.2) ----------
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
      if (navigator.vibrate && navigator.userActivation && navigator.userActivation.hasBeenActive) navigator.vibrate(30);
      report(tile, 2);
    }, LONG_MS);
    press = p;
  });
  const cancelPress = () => { if (press) clearTimeout(press.timer); };
  document.addEventListener('pointerup', cancelPress);
  document.addEventListener('pointercancel', () => { cancelPress(); press = null; });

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

  // ---------- Unterschriftsfelder ----------
  function setupCanvas(canvas) {
    if (canvas.dataset.bereit) return;
    canvas.dataset.bereit = '1';
    const ctx = canvas.getContext('2d');
    ctx.lineWidth = 3;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.strokeStyle = '#111111';
    let drawing = false;
    const pos = (e) => {
      const r = canvas.getBoundingClientRect();
      return [(e.clientX - r.left) * canvas.width / r.width, (e.clientY - r.top) * canvas.height / r.height];
    };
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
  }

  /** Wie viele Pixel tatsächlich Tinte tragen (robuster als Bewegungen zu zählen). */
  function inkPixels(canvas) {
    const d = canvas.getContext('2d').getImageData(0, 0, canvas.width, canvas.height).data;
    let n = 0;
    for (let i = 3; i < d.length; i += 16) if (d[i] > 0) n++;
    return n;
  }

  document.addEventListener('DOMContentLoaded', () => $$('canvas.unterschrift').forEach(setupCanvas));
  document.addEventListener('click', (e) => {
    const b = e.target.closest('[data-unterschrift-leeren]');
    if (!b) return;
    const c = $('canvas.unterschrift', b.closest('form'));
    if (c) c.getContext('2d').clearRect(0, 0, c.width, c.height);
  });

  // ---------- Schwur-Knopf: 3 Sekunden halten (Vereidigung, neue Fassung, Ja zu einer neuen Regel) ----------
  const HOLD_MS = 3000;
  let hold = null;

  function holdFinish(h) {
    h.done = true;
    cancelAnimationFrame(h.raf);
    const form = h.button.closest('form');
    const canvas = $('canvas.unterschrift', form);
    const data = $('input[name="unterschrift"]', form);
    if (canvas && data) data.value = canvas.toDataURL('image/png');
    if (h.msg) h.msg.textContent = 'Wird verbucht …';
    h.button.disabled = true;
    form.requestSubmit();
  }

  document.addEventListener('pointerdown', (e) => {
    const b = e.target.closest('[data-schwur]');
    if (!b || b.disabled) return;
    const form = b.closest('form');
    const msg = $('.schwur-meldung', form) || $('.schwur-meldung', form.parentElement);
    const canvas = $('canvas.unterschrift', form);
    if (canvas && inkPixels(canvas) < 30) { if (msg) msg.textContent = 'Bitte zuerst unterschreiben.'; return; }
    b.setPointerCapture(e.pointerId);
    if (msg) msg.textContent = '';
    const h = { button: b, msg, start: Date.now(), done: false, raf: 0 };
    const frame = () => {
      const p = Math.min(1, (Date.now() - h.start) / HOLD_MS);
      b.style.setProperty('--fortschritt', String(p));
      if (p >= 1) { holdFinish(h); return; }
      h.raf = requestAnimationFrame(frame);
    };
    h.raf = requestAnimationFrame(frame);
    hold = h;
  });
  const holdRelease = () => {
    const h = hold;
    hold = null;
    if (!h || h.done) return;
    // Zeit zählt, nicht die Animation (die pausiert z. B. in Hintergrund-Tabs).
    if (Date.now() - h.start >= HOLD_MS) { holdFinish(h); return; }
    cancelAnimationFrame(h.raf);
    h.button.style.setProperty('--fortschritt', '0');
    if (h.msg) h.msg.textContent = 'Das war ein Doppelnieser. Nochmal.';
  };
  document.addEventListener('pointerup', holdRelease);
  document.addEventListener('pointercancel', holdRelease);
  document.addEventListener('contextmenu', (e) => { if (e.target.closest('[data-schwur]')) e.preventDefault(); });

  // Fehler vom Server: Knopf wieder freigeben
  document.addEventListener('htmx:afterSwap', (e) => {
    if (!e.detail.target || e.detail.target.id !== 'eid-fehler') return;
    $$('[data-schwur]').forEach((b) => { b.disabled = false; b.style.setProperty('--fortschritt', '0'); });
    $$('.schwur-meldung').forEach((m) => { m.textContent = ''; });
  });

  // ---------- Vereidigung: Schritte (SPEC 4) ----------
  document.addEventListener('DOMContentLoaded', () => {
    const form = $('#eid');
    if (!form) return;
    const steps = $$('fieldset[data-schritt]', form);

    function showStep(n) {
      steps.forEach((fs) => { fs.hidden = fs.dataset.schritt !== String(n); });
      window.scrollTo({ top: 0, behavior: 'smooth' });
      if (n === 2) showCard(0);
    }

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

    // Schritt 3: Kontrollfragen. Falsche Antworten werden gesperrt und hinterlassen den Vermerk.
    form.addEventListener('click', (e) => {
      const a = e.target.closest('[data-antwort]');
      if (!a) return;
      const q = a.closest('.quizfrage');
      $$('.antwort', q).forEach((p) => { p.hidden = !p.classList.contains(a.dataset.antwort); });
      if (a.dataset.antwort === 'richtig') {
        q.classList.add('geloest');
        a.classList.add('richtig');
        $$('[data-antwort]', q).forEach((b) => { b.disabled = true; });
      } else {
        a.disabled = true;
        a.classList.add('falsch');
        $('#ungenau', form).value = '1';
      }
      const fs = a.closest('fieldset');
      $('[data-weiter]', fs).hidden = $$('.quizfrage', fs).some((x) => !x.classList.contains('geloest'));
    });

    // Fehler vom Server mit Schrittangabe: dorthin springen
    document.addEventListener('htmx:afterSwap', (e) => {
      if (!e.detail.target || e.detail.target.id !== 'eid-fehler') return;
      const s = $('[data-schritt]', e.detail.target);
      if (s) showStep(parseInt(s.dataset.schritt, 10));
    });
  });
})();
