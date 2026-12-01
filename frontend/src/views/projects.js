import { api } from '../lib/api.js';
import { errorToast, fmtDate, h, modal, mount } from '../lib/ui.js';

export async function projectsView() {
  const [projects, me] = await Promise.all([api.get('/api/projects'), api.get('/api/me')]);

  const newProject = () => {
    const name = h('input', { placeholder: 'e.g. Pallikaranai marsh, north transect', maxlength: 200 });
    const desc = h('textarea', { rows: 3, placeholder: 'Site, purpose, protocol…' });
    modal('New project', h('div', { class: 'form' }, h('label', {}, 'Name', name), h('label', {}, 'Description', desc)), [{
      label: 'Create', primary: true,
      run: async (close) => {
        try {
          const p = await api.post('/api/projects', { name: name.value, description: desc.value });
          close();
          location.hash = `#/projects/${p.id}`;
        } catch (e) { errorToast(e); }
      },
    }]);
  };

  mount(h('section', { class: 'page' },
    h('div', { class: 'page-head' },
      h('div', {},
        h('h1', {}, 'Projects'),
        h('p', { class: 'muted' }, `${me.email} · ${me.plan} plan · ${me.usage.projects}/${me.limits.maxProjects} projects · `,
          `${me.usage.processingJobsThisMonth}/${me.limits.processingJobsPerMonth} processing jobs this month`)),
      h('button', { class: 'primary', onclick: newProject }, 'New project')),
    projects.length === 0
      ? h('div', { class: 'empty card' }, h('p', {}, 'No projects yet. A project is a site you survey over time.'),
          h('button', { class: 'primary', onclick: newProject }, 'Create your first project'))
      : h('div', { class: 'grid' }, ...projects.map((p) =>
          h('a', { class: 'card project-card', href: `#/projects/${p.id}` },
            h('h3', {}, p.name),
            h('p', { class: 'muted clamp' }, p.description || 'No description'),
            h('div', { class: 'meta' }, h('span', { class: `role role-${p.myRole.toLowerCase()}` }, p.myRole),
              h('span', {}, fmtDate(p.createdAt))))))));
}
