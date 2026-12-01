// Tiny DOM helpers: no framework, so the bundle stays small and S3/CloudFront-friendly.

export function h(tag, attrs = {}, ...children) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (v === undefined || v === null || v === false) continue;
    if (k.startsWith('on') && typeof v === 'function') el.addEventListener(k.slice(2).toLowerCase(), v);
    else if (k === 'class') el.className = v;
    else if (k === 'html') el.innerHTML = v; // only ever used with static strings
    else if (v === true) el.setAttribute(k, '');
    else el.setAttribute(k, v);
  }
  for (const c of children.flat()) {
    if (c === null || c === undefined || c === false) continue;
    el.append(c instanceof Node ? c : document.createTextNode(String(c)));
  }
  return el;
}

export function mount(el) {
  const app = document.getElementById('app');
  app.replaceChildren(el);
  return app;
}

let toastTimer;
export function toast(message, kind = 'info') {
  const t = document.getElementById('toast');
  t.textContent = message;
  t.className = `show ${kind}`;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (t.className = ''), 4500);
}

export function errorToast(e) {
  if (e?.status === 402) return; // upgrade dialog handles it
  toast(e?.message || String(e), 'error');
}

export function modal(title, body, actions = []) {
  const close = () => overlay.remove();
  const overlay = h('div', { class: 'modal-overlay', onclick: (e) => e.target === overlay && close() },
    h('div', { class: 'modal', role: 'dialog', 'aria-label': title },
      h('h2', {}, title),
      body,
      h('div', { class: 'modal-actions' },
        ...actions.map((a) => h('button', { class: a.primary ? 'primary' : '', onclick: () => a.run(close) }, a.label)),
        h('button', { onclick: close }, 'Close'))));
  document.body.append(overlay);
  return close;
}

export function fmtDate(d) {
  if (!d) return 'n/a';
  return new Date(d).toLocaleDateString(undefined, { year: 'numeric', month: 'short', day: 'numeric' });
}

export const STATUS_LABEL = {
  CREATED: 'Awaiting images', QUEUED: 'Queued', PROCESSING: 'Processing', COMPLETED: 'Ready', FAILED: 'Failed',
};

/** Stable, readable colour per species label. */
export function labelColor(label) {
  let hash = 0;
  for (const ch of label || '') hash = (hash * 31 + ch.charCodeAt(0)) | 0;
  return `hsl(${Math.abs(hash) % 360} 62% 42%)`;
}

export function download(filename, text, type = 'application/json') {
  const a = h('a', { href: URL.createObjectURL(new Blob([text], { type })), download: filename });
  document.body.append(a);
  a.click();
  setTimeout(() => { URL.revokeObjectURL(a.href); a.remove(); }, 1000);
}
