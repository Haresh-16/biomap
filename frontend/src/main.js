import './styles.css';
import { completeRedirect, isSignedIn, signOut } from './lib/auth.js';
import { h, modal, toast } from './lib/ui.js';
import { loginView } from './views/login.js';
import { projectsView } from './views/projects.js';
import { projectView } from './views/project.js';
import { billingView } from './views/billing.js';

const routes = [
  [/^#\/login$/, loginView, false],
  [/^#\/projects$/, projectsView, true],
  [/^#\/projects\/([\w-]+)$/, projectView, true],
  [/^#\/surveys\/([\w-]+)\/map$/, (...a) => import('./views/map.js').then((m) => m.mapView(...a)), true],
  [/^#\/surveys\/([\w-]+)\/model$/, (...a) => import('./views/model.js').then((m) => m.modelView(...a)), true],
  [/^#\/billing$/, billingView, true],
];

let cleanup = null;

async function route() {
  const hash = location.hash || '#/projects';
  if (cleanup) { try { cleanup(); } catch { /* view already gone */ } cleanup = null; }
  renderNav();
  for (const [re, view, needsAuth] of routes) {
    const m = hash.match(re);
    if (!m) continue;
    if (needsAuth && !isSignedIn()) { location.hash = '#/login'; return; }
    try {
      cleanup = (await view(...m.slice(1))) || null;
    } catch (e) {
      if (e?.status !== 401) toast(e.message || String(e), 'error');
    }
    return;
  }
  location.hash = '#/projects';
}

function renderNav() {
  const nav = document.getElementById('nav');
  nav.replaceChildren(...(isSignedIn()
    ? [h('a', { href: '#/projects' }, 'Projects'), h('a', { href: '#/billing' }, 'Plan'),
       h('button', { class: 'link', onclick: signOut }, 'Sign out')]
    : []));
}

// Any API call that hits a plan limit (HTTP 402) lands here.
window.addEventListener('biomap:upgrade', (e) => {
  modal('Upgrade to PRO', h('p', {}, e.detail || 'This needs the PRO plan.'), [
    { label: 'See plans', primary: true, run: (close) => { close(); location.hash = '#/billing'; } },
  ]);
});

window.addEventListener('hashchange', route);

(async () => {
  try {
    await completeRedirect();
  } catch (e) {
    toast(e.message, 'error');
  }
  route();
})();
