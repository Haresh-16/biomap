// 2D annotation workspace: orthomosaic (COG read directly from S3) + drawing tools for observations.
import 'ol/ol.css';
import Map from 'ol/Map.js';
import View from 'ol/View.js';
import TileLayer from 'ol/layer/Tile.js';
import WebGLTileLayer from 'ol/layer/WebGLTile.js';
import VectorLayer from 'ol/layer/Vector.js';
import OSM from 'ol/source/OSM.js';
import GeoTIFF from 'ol/source/GeoTIFF.js';
import VectorSource from 'ol/source/Vector.js';
import GeoJSON from 'ol/format/GeoJSON.js';
import Draw from 'ol/interaction/Draw.js';
import Modify from 'ol/interaction/Modify.js';
import Select from 'ol/interaction/Select.js';
import Snap from 'ol/interaction/Snap.js';
import { transformExtent } from 'ol/proj.js';
import { getCenter } from 'ol/extent.js';
import { Circle, Fill, Stroke, Style, Text } from 'ol/style.js';
import ScaleLine from 'ol/control/ScaleLine.js';

import { api } from '../lib/api.js';
import { download, errorToast, h, labelColor, mount, toast } from '../lib/ui.js';

const geojson = new GeoJSON({ dataProjection: 'EPSG:4326', featureProjection: 'EPSG:3857' });

function styleFor(feature, selected) {
  const label = feature.get('label') || 'unlabelled';
  const color = labelColor(label);
  const count = feature.get('count');
  return new Style({
    image: new Circle({ radius: selected ? 9 : 7, fill: new Fill({ color }), stroke: new Stroke({ color: '#fff', width: 2 }) }),
    stroke: new Stroke({ color, width: selected ? 4 : 2.5 }),
    fill: new Fill({ color: color.replace('hsl(', 'hsla(').replace(')', ' / 0.22)') }),
    text: new Text({
      text: count > 1 ? `${label} ×${count}` : label, offsetY: -16, font: '600 12px system-ui, sans-serif',
      fill: new Fill({ color: '#14241b' }), stroke: new Stroke({ color: 'rgba(255,255,255,0.9)', width: 3 }),
    }),
  });
}

export async function mapView(surveyId) {
  const survey = await api.get(`/api/surveys/${surveyId}`);
  if (survey.status !== 'COMPLETED' || !survey.orthophotoUrl) {
    toast('This survey has not finished processing yet', 'error');
    location.hash = `#/projects/${survey.projectId}`;
    return;
  }
  const project = await api.get(`/api/projects/${survey.projectId}`);
  const canEdit = project.myRole !== 'VIEWER';

  // --- layers
  const ortho = new WebGLTileLayer({
    source: new GeoTIFF({ sources: [{ url: survey.orthophotoUrl }], normalize: true, interpolate: true }),
    style: { color: ['array', ['band', 1], ['band', 2], ['band', 3], ['band', 4]] },
  });
  const vectors = new VectorSource();
  const vectorLayer = new VectorLayer({ source: vectors, style: (f) => styleFor(f, false) });

  const mapEl = h('div', { class: 'map' });
  const extent = transformExtent(survey.bounds, 'EPSG:4326', 'EPSG:3857');
  const map = new Map({
    target: mapEl,
    layers: [new TileLayer({ source: new OSM(), opacity: 0.6 }), ortho, vectorLayer],
    view: new View({ projection: 'EPSG:3857', center: getCenter(extent), zoom: 18, maxZoom: 26 }),
    controls: [new ScaleLine()],
  });

  // --- sidebar
  const listEl = h('div', { class: 'ann-list' });
  const formEl = h('div', { class: 'ann-form' });
  const labelsList = h('datalist', { id: 'labels' });
  const toolButtons = {};

  function refreshList() {
    const byLabel = new globalThis.Map();
    vectors.getFeatures().forEach((f) => {
      const l = f.get('label');
      if (!l) return;
      const g = byLabel.get(l) || { features: [], total: 0 };
      g.features.push(f);
      g.total += Number(f.get('count') ?? 1);
      byLabel.set(l, g);
    });
    labelsList.replaceChildren(...[...byLabel.keys()].map((l) => h('option', { value: l })));
    listEl.replaceChildren(...(byLabel.size ? [...byLabel.entries()].sort().map(([l, g]) => h('details', { open: true },
      h('summary', {}, h('span', { class: 'swatch', style: `background:${labelColor(l)}` }), l, h('span', { class: 'count' }, g.total)),
      h('ul', {}, ...g.features.map((f) => h('li', {
        onclick: () => {
          map.getView().fit(f.getGeometry().getExtent(), { maxZoom: 22, duration: 300, padding: [80, 80, 80, 80] });
          select.getFeatures().clear(); select.getFeatures().push(f); showForm(f);
        },
      }, `${f.getGeometry().getType()}${f.get('notes') ? ` · ${f.get('notes').slice(0, 40)}` : ''}`)))))
      : [h('p', { class: 'muted small' }, canEdit ? 'Pick a tool and click on the map to record an observation.' : 'No observations yet.')]));
  }

  function showForm(feature) {
    if (!feature) { formEl.replaceChildren(); return; }
    const isNew = !feature.getId();
    const label = h('input', { list: 'labels', value: feature.get('label') || '', placeholder: 'Species or class, e.g. Painted stork', disabled: !canEdit });
    const count = h('input', { type: 'number', min: 0, step: 1, value: feature.get('count') ?? 1, disabled: !canEdit });
    const conf = h('input', { type: 'range', min: 0, max: 1, step: 0.05, value: feature.get('confidence') ?? 0.8, disabled: !canEdit });
    const confOut = h('output', {}, Math.round((feature.get('confidence') ?? 0.8) * 100) + '%');
    conf.addEventListener('input', () => (confOut.textContent = Math.round(conf.value * 100) + '%'));
    const notes = h('textarea', { rows: 2, placeholder: 'Behaviour, age class, nest status…', disabled: !canEdit }, feature.get('notes') || '');

    const save = async () => {
      if (!label.value.trim()) { toast('Give it a species or class label', 'error'); return; }
      const body = {
        kind: 'MAP',
        geometry: geojson.writeGeometryObject(feature.getGeometry(), { decimals: 8 }),
        label: label.value.trim(),
        properties: { count: Number(count.value), confidence: Number(conf.value), ...(notes.value ? { notes: notes.value } : {}) },
      };
      try {
        const saved = isNew ? await api.post(`/api/surveys/${surveyId}/annotations`, body)
                            : await api.put(`/api/annotations/${feature.getId()}`, body);
        feature.setId(saved.id);
        feature.setProperties({ label: saved.label, ...saved.properties, createdBy: saved.createdBy });
        select.getFeatures().clear();
        showForm(null);
        refreshList();
        toast('Saved', 'ok');
      } catch (e) { errorToast(e); }
    };
    const remove = async () => {
      try {
        if (!isNew) await api.del(`/api/annotations/${feature.getId()}`);
        vectors.removeFeature(feature);
        select.getFeatures().clear();
        showForm(null);
        refreshList();
      } catch (e) { errorToast(e); }
    };
    formEl.replaceChildren(h('div', { class: 'card form compact' },
      h('h3', {}, isNew ? 'New observation' : 'Observation'),
      h('label', {}, 'Label', label),
      h('div', { class: 'row' }, h('label', {}, 'Count', count), h('label', {}, 'Confidence ', confOut, conf)),
      h('label', {}, 'Notes', notes),
      canEdit ? h('div', { class: 'actions' },
        h('button', { class: 'primary', onclick: save }, 'Save'),
        h('button', { class: 'danger', onclick: remove }, isNew ? 'Discard' : 'Delete')) : null));
    label.focus();
  }

  // --- interactions
  const select = new Select({ layers: [vectorLayer], style: (f) => styleFor(f, true), hitTolerance: 6 });
  select.on('select', (e) => showForm(e.selected[0] || null));
  map.addInteraction(select);

  let draw = null;
  const snap = new Snap({ source: vectors });
  if (canEdit) {
    const modify = new Modify({ features: select.getFeatures() });
    modify.on('modifyend', async (e) => {
      for (const f of e.features.getArray()) {
        if (!f.getId()) continue;
        try {
          await api.put(`/api/annotations/${f.getId()}`, { geometry: geojson.writeGeometryObject(f.getGeometry(), { decimals: 8 }) });
        } catch (err) { errorToast(err); }
      }
    });
    map.addInteraction(modify);
    map.addInteraction(snap);
  }

  function setTool(type) {
    if (draw) { map.removeInteraction(draw); draw = null; }
    Object.entries(toolButtons).forEach(([k, b]) => b.classList.toggle('active', k === (type || 'Select')));
    if (!type) { select.setActive(true); return; }
    select.setActive(false);
    draw = new Draw({ source: vectors, type });
    draw.on('drawend', (e) => {
      setTimeout(() => { // let the feature land in the source first
        select.getFeatures().clear();
        select.getFeatures().push(e.feature);
        showForm(e.feature);
        setTool(null);
      });
    });
    map.addInteraction(draw);
    map.removeInteraction(snap); map.addInteraction(snap); // snap must be added after draw
  }

  const tool = (name, type, hint) => (toolButtons[name] = h('button', { class: 'tool', title: hint, onclick: () => setTool(type) }, name));
  const opacity = h('input', { type: 'range', min: 0, max: 1, step: 0.05, value: 1, oninput: (e) => ortho.setOpacity(Number(e.target.value)) });

  const sidebar = h('aside', { class: 'sidebar' },
    h('a', { href: `#/projects/${survey.projectId}`, class: 'back' }, `← ${project.name}`),
    h('h2', {}, survey.name),
    h('p', { class: 'muted small' }, `${survey.imageCount} images · ${survey.capturedOn || ''}`),
    canEdit ? h('div', { class: 'toolbar' },
      tool('Select', null, 'Select and edit'), tool('Point', 'Point', 'An individual, nest or burrow'),
      tool('Line', 'LineString', 'A transect or edge'), tool('Area', 'Polygon', 'A colony, patch or habitat zone')) : null,
    h('label', { class: 'small' }, 'Orthomosaic opacity', opacity),
    formEl,
    h('h3', {}, 'Observations'),
    listEl,
    labelsList,
    h('div', { class: 'actions' },
      h('button', {
        onclick: async () => {
          try { download(`${survey.name}.geojson`, JSON.stringify(await api.get(`/api/surveys/${surveyId}/annotations/export.geojson`), null, 2), 'application/geo+json'); }
          catch (e) { errorToast(e); }
        },
      }, 'Export GeoJSON'),
      survey.options?.model3d ? h('a', { class: 'button', href: `#/surveys/${surveyId}/model` }, '3D view') : null));

  mount(h('section', { class: 'workspace' }, mapEl, sidebar));
  map.updateSize();
  map.getView().fit(extent, { padding: [40, 40, 40, 40] });
  if (canEdit) toolButtons.Select.classList.add('active');

  const onKey = (e) => {
    if (e.key === 'Escape') { setTool(null); if (draw) draw.abortDrawing?.(); }
  };
  window.addEventListener('keydown', onKey);

  // --- data
  const anns = await api.get(`/api/surveys/${surveyId}/annotations?kind=MAP`);
  vectors.addFeatures(anns.map((a) => {
    const f = geojson.readFeature({ type: 'Feature', id: a.id, geometry: a.geometry, properties: { label: a.label, ...a.properties, createdBy: a.createdBy } });
    return f;
  }));
  refreshList();

  return () => { window.removeEventListener('keydown', onKey); map.setTarget(null); };
}
