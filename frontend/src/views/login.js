import { config } from '../lib/config.js';
import { isSignedIn, signIn } from '../lib/auth.js';
import { h, mount, toast } from '../lib/ui.js';

export function loginView() {
  if (isSignedIn()) { location.hash = '#/projects'; return; }
  const dev = config.authMode === 'dev';
  const email = h('input', { type: 'email', placeholder: 'you@example.org', required: true, autocomplete: 'email' });
  const form = h('form', {
    class: 'card login-card',
    onsubmit: async (e) => {
      e.preventDefault();
      try {
        await signIn(email.value);
        if (dev) location.hash = '#/projects';
      } catch (err) {
        toast(err.message, 'error');
      }
    },
  },
  h('h1', {}, 'Map what lives there.'),
  h('p', { class: 'muted' },
    'Turn drone flights into orthomosaics and 3D models, then mark species, nests and habitat right on the imagery. ',
    'Repeat the survey and watch the counts change.'),
  dev ? h('label', {}, 'Email (local dev sign-in)', email) : null,
  h('button', { class: 'primary', type: 'submit' }, dev ? 'Sign in' : 'Sign in or create account'));
  mount(h('section', { class: 'login' }, form));
}
