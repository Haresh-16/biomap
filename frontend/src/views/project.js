import { api, uploadImages } from '../lib/api.js';
import { STATUS_LABEL, errorToast, fmtDate, h, labelColor, modal, mount, toast } from '../lib/ui.js';

export async function projectView(projectId) {
  const project = await api.get(`/api/projects/${projectId}`);
  const canEdit = project.myRole !== 'VIEWER';
  const isOwner = project.myRole === 'OWNER';

  const surveysBox = h('div', { class: 'survey-list' });
  const panel = h('div', {});
  let timer = null;
  let activeTab = 'surveys';

  async function loadSurveys() {
    const surveys = await api.get(`/api/projects/${projectId}/surveys`);
    surveysBox.replaceChildren(...(surveys.length
      ? surveys.map(surveyCard)
      : [h('div', { class: 'empty card' }, h('p', {}, 'No surveys yet. Each drone flight over the site is one survey.'))]));
    const busy = surveys.some((s) => s.status === 'QUEUED' || s.status === 'PROCESSING');
    clearInterval(timer);
    if (busy) timer = setInterval(loadSurveys, 8000);
  }

  function surveyCard(s) {
    const fileInput = h('input', {
      type: 'file', multiple: true, accept: '.jpg,.jpeg,.tif,.tiff,.png,.dng,.txt', hidden: true,
      onchange: async () => {
        const files = [...fileInput.files];
        if (!files.length) return;
        const bar = h('progress', { max: files.length, value: 0 });
        const status = h('span', {}, `Uploading 0/${files.length}`);
        card.append(h('div', { class: 'upload-progress' }, bar, status));
        try {
          await uploadImages(s.id, files, (done, total) => { bar.value = done; status.textContent = `Uploading ${done}/${total}`; });
          toast(`${files.length} files uploaded`, 'ok');
          loadSurveys();
        } catch (e) { errorToast(e); }
      },
    });
    const busy = s.status === 'QUEUED' || s.status === 'PROCESSING';
    const actions = [];
    if (s.status === 'COMPLETED') {
      actions.push(h('a', { class: 'button primary', href: `#/surveys/${s.id}/map` }, 'Open map'));
      if (s.options?.model3d) actions.push(h('a', { class: 'button', href: `#/surveys/${s.id}/model` }, '3D model'));
    }
    if (canEdit && !busy) {
      actions.push(h('button', { onclick: () => fileInput.click() }, s.imageCount ? 'Add images' : 'Upload images'));
      actions.push(h('button', {
        onclick: async () => {
          try { await api.post(`/api/surveys/${s.id}/process`); toast('Queued for processing', 'ok'); loadSurveys(); }
          catch (e) { errorToast(e); }
        },
      }, s.status === 'COMPLETED' ? 'Reprocess' : 'Process'));
      actions.push(h('button', {
        class: 'danger',
        onclick: () => modal('Delete survey?', h('p', {}, `“${s.name}”, its imagery and all its annotations will be deleted.`), [{
          label: 'Delete', primary: true,
          run: async (close) => { try { await api.del(`/api/surveys/${s.id}`); close(); loadSurveys(); } catch (e) { errorToast(e); } },
        }]),
      }, 'Delete'));
    }
    const card = h('article', { class: 'card survey-card' },
      h('div', { class: 'survey-head' },
        h('div', {}, h('h3', {}, s.name),
          h('p', { class: 'muted' }, `Flown ${fmtDate(s.capturedOn)} · ${s.imageCount || 0} images · ${s.options?.quality || 'standard'} quality`,
            s.options?.model3d ? ' · 3D' : '')),
        h('span', { class: `pill pill-${s.status.toLowerCase()}` }, STATUS_LABEL[s.status])),
      busy ? h('div', { class: 'progress' }, h('div', { style: `width:${s.progress}%` }), h('span', {}, `${s.progress}%`)) : null,
      s.status === 'FAILED' && s.error ? h('p', { class: 'error-text' }, s.error) : null,
      h('div', { class: 'actions' }, ...actions),
      fileInput);
    return card;
  }

  function newSurvey() {
    const name = h('input', { placeholder: 'e.g. Dry season, flight 1', maxlength: 200 });
    const date = h('input', { type: 'date', value: new Date().toISOString().slice(0, 10) });
    const quality = h('select', {},
      h('option', { value: 'fast' }, 'Fast: orthomosaic only, quickest'),
      h('option', { value: 'standard', selected: true }, 'Standard'),
      h('option', { value: 'high' }, 'High: finest detail, slowest'));
    const model3d = h('input', { type: 'checkbox' });
    modal('New survey', h('div', { class: 'form' },
      h('label', {}, 'Name', name), h('label', {}, 'Flight date', date), h('label', {}, 'Quality', quality),
      h('label', { class: 'check' }, model3d, 'Also build a textured 3D model ', h('span', { class: 'badge' }, 'PRO'))), [{
      label: 'Create', primary: true,
      run: async (close) => {
        try {
          await api.post(`/api/projects/${projectId}/surveys`, {
            name: name.value, capturedOn: date.value || null, quality: quality.value, model3d: model3d.checked,
          });
          close();
          loadSurveys();
        } catch (e) { errorToast(e); }
      },
    }]);
  }

  async function showTrends() {
    const rows = await api.get(`/api/projects/${projectId}/species-summary`);
    if (!rows.length) {
      panel.replaceChildren(h('div', { class: 'empty card' }, h('p', {}, 'Annotate species on survey maps to see counts over time here.')));
      return;
    }
    const surveys = [...new Map(rows.map((r) => [r.surveyId, r])).values()];
    const labels = [...new Set(rows.map((r) => r.label))].sort();
    const cell = new Map(rows.map((r) => [`${r.label}|${r.surveyId}`, r.total]));
    const max = Math.max(...rows.map((r) => r.total));
    panel.replaceChildren(h('div', { class: 'card table-wrap' }, h('table', { class: 'trends' },
      h('thead', {}, h('tr', {}, h('th', {}, 'Species / class'),
        ...surveys.map((s) => h('th', {}, s.surveyName, h('br'), h('small', {}, s.capturedOn || ''))))),
      h('tbody', {}, ...labels.map((l) => h('tr', {},
        h('th', {}, h('span', { class: 'swatch', style: `background:${labelColor(l)}` }), l),
        ...surveys.map((s) => {
          const v = cell.get(`${l}|${s.surveyId}`) || 0;
          return h('td', {}, h('div', { class: 'bar', style: `width:${(v / max) * 100}%;background:${labelColor(l)}` }), h('span', {}, v));
        })))))));
  }

  async function showMembers() {
    const members = await api.get(`/api/projects/${projectId}/members`);
    const email = h('input', { type: 'email', placeholder: 'colleague@example.org' });
    const role = h('select', {}, h('option', { value: 'EDITOR' }, 'Editor: can upload and annotate'),
      h('option', { value: 'VIEWER' }, 'Viewer: read-only'));
    panel.replaceChildren(h('div', { class: 'card' },
      h('ul', { class: 'members' }, ...members.map((m) => h('li', {},
        h('span', {}, m.email), h('span', { class: `role role-${m.role.toLowerCase()}` }, m.role),
        isOwner && m.role !== 'OWNER'
          ? h('button', { class: 'link danger', onclick: async () => { try { await api.del(`/api/projects/${projectId}/members/${m.userId}`); showMembers(); } catch (e) { errorToast(e); } } }, 'Remove')
          : null))),
      isOwner ? h('form', {
        class: 'inline-form',
        onsubmit: async (e) => {
          e.preventDefault();
          try { await api.post(`/api/projects/${projectId}/members`, { email: email.value, role: role.value }); showMembers(); }
          catch (err) { errorToast(err); }
        },
      }, email, role, h('button', { class: 'primary', type: 'submit' }, 'Add')) : null,
      isOwner ? h('p', { class: 'muted small' }, 'Collaborators need to have signed in once. Sharing is a PRO feature.') : null));
  }

  function tab(id, label, fn) {
    return h('button', {
      class: `tab ${activeTab === id ? 'active' : ''}`,
      onclick: async (e) => {
        activeTab = id;
        e.target.parentElement.querySelectorAll('.tab').forEach((t) => t.classList.toggle('active', t === e.target));
        try { await fn(); } catch (err) { errorToast(err); }
      },
    }, label);
  }

  const showSurveys = async () => { panel.replaceChildren(surveysBox); await loadSurveys(); };

  mount(h('section', { class: 'page' },
    h('a', { href: '#/projects', class: 'back' }, '← Projects'),
    h('div', { class: 'page-head' },
      h('div', {}, h('h1', {}, project.name), project.description ? h('p', { class: 'muted' }, project.description) : null),
      canEdit ? h('button', { class: 'primary', onclick: newSurvey }, 'New survey') : null),
    h('div', { class: 'tabs' }, tab('surveys', 'Surveys', showSurveys), tab('trends', 'Species over time', showTrends),
      tab('members', 'Members', showMembers),
      isOwner ? h('button', {
        class: 'tab danger-tab',
        onclick: () => modal('Delete project?', h('p', {}, 'All surveys, imagery and annotations will be permanently deleted.'), [{
          label: 'Delete project', primary: true,
          run: async (close) => { try { await api.del(`/api/projects/${projectId}`); close(); location.hash = '#/projects'; } catch (e) { errorToast(e); } },
        }]),
      }, 'Delete project') : null),
    panel));

  await showSurveys();
  return () => clearInterval(timer);
}
