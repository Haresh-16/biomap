// Sign-in: Cognito Hosted UI with Authorization Code + PKCE (no client secret in the browser),
// or a local "dev" mode where the API mints tokens for any email.
import { config } from './config.js';

const KEY = 'biomap.auth';
const PKCE = 'biomap.pkce';

function load() {
  try { return JSON.parse(sessionStorage.getItem(KEY)) || null; } catch { return null; }
}
function save(t) {
  sessionStorage.setItem(KEY, JSON.stringify(t));
}

function b64url(bytes) {
  return btoa(String.fromCharCode(...new Uint8Array(bytes))).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}
function randomString(n = 48) {
  return b64url(crypto.getRandomValues(new Uint8Array(n)));
}

export function isSignedIn() {
  const t = load();
  return !!t && (t.expiresAt > Date.now() + 30_000 || !!t.refreshToken);
}

export async function accessToken() {
  let t = load();
  if (!t) return null;
  if (t.expiresAt <= Date.now() + 30_000) {
    if (!t.refreshToken) { signOutLocal(); return null; }
    t = await refresh(t.refreshToken);
  }
  return t?.accessToken || null;
}

export async function signIn(email) {
  if (config.authMode === 'dev') {
    const r = await fetch(`${config.apiUrl}/api/dev/token`, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email }),
    });
    if (!r.ok) throw new Error('Dev sign-in failed. Is the API running with the dev profile?');
    const j = await r.json();
    save({ accessToken: j.access_token, expiresAt: Date.now() + j.expires_in * 1000 });
    return;
  }
  const verifier = randomString(64);
  const challenge = b64url(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(verifier)));
  const state = randomString(16);
  sessionStorage.setItem(PKCE, JSON.stringify({ verifier, state, returnTo: location.hash || '#/projects' }));
  const q = new URLSearchParams({
    response_type: 'code',
    client_id: config.cognitoClientId,
    redirect_uri: config.redirectUri,
    scope: 'openid email',
    code_challenge_method: 'S256',
    code_challenge: challenge,
    state,
  });
  location.assign(`${config.cognitoDomain}/oauth2/authorize?${q}`);
}

/** Call once on page load: finishes the Cognito redirect if there is a ?code= in the URL. */
export async function completeRedirect() {
  const params = new URLSearchParams(location.search);
  const code = params.get('code');
  if (!code) return false;
  const pkce = JSON.parse(sessionStorage.getItem(PKCE) || '{}');
  sessionStorage.removeItem(PKCE);
  history.replaceState(null, '', location.pathname + (pkce.returnTo || '#/projects'));
  if (!pkce.verifier || params.get('state') !== pkce.state) throw new Error('Sign-in state mismatch; please try again.');
  const t = await tokenRequest({
    grant_type: 'authorization_code', client_id: config.cognitoClientId, code,
    redirect_uri: config.redirectUri, code_verifier: pkce.verifier,
  });
  save({ accessToken: t.access_token, refreshToken: t.refresh_token, expiresAt: Date.now() + t.expires_in * 1000 });
  return true;
}

async function refresh(refreshToken) {
  try {
    const t = await tokenRequest({ grant_type: 'refresh_token', client_id: config.cognitoClientId, refresh_token: refreshToken });
    const next = { accessToken: t.access_token, refreshToken, expiresAt: Date.now() + t.expires_in * 1000 };
    save(next);
    return next;
  } catch {
    signOutLocal();
    return null;
  }
}

async function tokenRequest(body) {
  const r = await fetch(`${config.cognitoDomain}/oauth2/token`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams(body),
  });
  if (!r.ok) throw new Error(`Token request failed (${r.status})`);
  return r.json();
}

function signOutLocal() {
  sessionStorage.removeItem(KEY);
}

export function signOut() {
  signOutLocal();
  if (config.authMode === 'cognito' && config.cognitoDomain) {
    const q = new URLSearchParams({ client_id: config.cognitoClientId, logout_uri: config.redirectUri });
    location.assign(`${config.cognitoDomain}/logout?${q}`);
  } else {
    location.hash = '#/login';
  }
}
