import { config } from './config.js';
import { accessToken } from './auth.js';

export class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

async function request(method, path, body) {
  const token = await accessToken();
  if (!token) {
    location.hash = '#/login';
    throw new ApiError(401, 'unauthorized', 'Please sign in');
  }
  const r = await fetch(`${config.apiUrl}${path}`, {
    method,
    headers: { Authorization: `Bearer ${token}`, ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}) },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  if (r.status === 204) return null;
  const data = r.headers.get('content-type')?.includes('json') ? await r.json() : await r.text();
  if (!r.ok) {
    if (r.status === 401) location.hash = '#/login';
    if (r.status === 402) window.dispatchEvent(new CustomEvent('biomap:upgrade', { detail: data?.message }));
    throw new ApiError(r.status, data?.error || 'error', data?.message || `Request failed (${r.status})`);
  }
  return data;
}

export const api = {
  get: (p) => request('GET', p),
  post: (p, b = {}) => request('POST', p, b),
  put: (p, b) => request('PUT', p, b),
  patch: (p, b) => request('PATCH', p, b),
  del: (p) => request('DELETE', p),
  publicGet: async (p) => (await fetch(`${config.apiUrl}${p}`)).json(),
};

/** Upload files straight to S3 with presigned URLs, 4 at a time. onProgress(done, total). */
export async function uploadImages(surveyId, files, onProgress) {
  const BATCH = 100;
  let done = 0;
  for (let i = 0; i < files.length; i += BATCH) {
    const batch = files.slice(i, i + BATCH);
    const specs = batch.map((f) => ({ name: f.name, contentType: f.type || 'application/octet-stream' }));
    const urls = await api.post(`/api/surveys/${surveyId}/upload-urls`, { files: specs });
    const byName = new Map(batch.map((f) => [f.name, f]));
    const queue = [...urls];
    const worker = async () => {
      while (queue.length) {
        const u = queue.shift();
        const f = byName.get(u.name);
        const r = await fetch(u.url, {
          method: 'PUT', body: f, headers: { 'Content-Type': f.type || 'application/octet-stream' },
        });
        if (!r.ok) throw new Error(`Upload failed for ${u.name} (${r.status})`);
        onProgress?.(++done, files.length);
      }
    };
    await Promise.all([worker(), worker(), worker(), worker()]);
  }
}
