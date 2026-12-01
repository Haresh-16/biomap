// 3D workspace: textured ODM mesh (GLB) with click-to-place observation markers.
import * as THREE from 'three';
import { GLTFLoader } from 'three/examples/jsm/loaders/GLTFLoader.js';
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js';

import { api } from '../lib/api.js';
import { errorToast, h, labelColor, mount, toast } from '../lib/ui.js';

export async function modelView(surveyId) {
  const survey = await api.get(`/api/surveys/${surveyId}`);
  if (!survey.modelUrl) {
    toast('This survey has no 3D model', 'error');
    location.hash = `#/projects/${survey.projectId}`;
    return;
  }
  const project = await api.get(`/api/projects/${survey.projectId}`);
  const canEdit = project.myRole !== 'VIEWER';

  const canvasWrap = h('div', { class: 'map viewer3d' });
  const status = h('div', { class: 'viewer-status' }, 'Loading model…');
  canvasWrap.append(status);
  const listEl = h('ul', { class: 'ann-list flat' });
  const formEl = h('div', {});
  let placing = false;
  const placeBtn = h('button', { class: 'tool', onclick: () => { placing = !placing; placeBtn.classList.toggle('active', placing); canvasWrap.style.cursor = placing ? 'crosshair' : ''; } }, 'Place marker');

  mount(h('section', { class: 'workspace' }, canvasWrap, h('aside', { class: 'sidebar' },
    h('a', { href: `#/projects/${survey.projectId}`, class: 'back' }, `← ${project.name}`),
    h('h2', {}, `${survey.name} · 3D`),
    h('p', { class: 'muted small' }, 'Drag to orbit, right-drag to pan, scroll to zoom.'),
    canEdit ? h('div', { class: 'toolbar' }, placeBtn) : null,
    formEl,
    h('h3', {}, 'Markers'),
    listEl,
    h('a', { class: 'button', href: `#/surveys/${surveyId}/map` }, '2D map'))));

  // --- scene
  const renderer = new THREE.WebGLRenderer({ antialias: true });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio, 2));
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  canvasWrap.prepend(renderer.domElement);
  const scene = new THREE.Scene();
  scene.background = new THREE.Color('#e9efe9');
  scene.add(new THREE.HemisphereLight(0xffffff, 0x445544, 2.2));
  const camera = new THREE.PerspectiveCamera(55, 1, 0.1, 100000);
  const controls = new OrbitControls(camera, renderer.domElement);
  controls.enableDamping = true;

  const resize = () => {
    const { clientWidth: w, clientHeight: hgt } = canvasWrap;
    renderer.setSize(w, hgt, false);
    camera.aspect = w / Math.max(1, hgt);
    camera.updateProjectionMatrix();
  };
  const ro = new ResizeObserver(resize);
  ro.observe(canvasWrap);
  resize();

  let running = true;
  (function loop() {
    if (!running) return;
    controls.update();
    renderer.render(scene, camera);
    requestAnimationFrame(loop);
  })();

  // ODM meshes are Z-up in projected metres; rotate into three.js's Y-up world. Markers are stored in
  // the mesh's own (local) coordinates so they stay put however the viewer frames the model.
  const pivot = new THREE.Group();
  pivot.rotation.x = -Math.PI / 2;
  scene.add(pivot);
  let model;
  try {
    const gltf = await new GLTFLoader().loadAsync(survey.modelUrl, (e) => {
      if (e.total) status.textContent = `Loading model… ${Math.round((e.loaded / e.total) * 100)}%`;
    });
    model = gltf.scene;
    pivot.add(model);
    // centre the model at the origin
    const box = new THREE.Box3().setFromObject(pivot);
    const center = box.getCenter(new THREE.Vector3());
    pivot.position.sub(center);
    pivot.updateMatrixWorld(true); // localToWorld/worldToLocal below need current matrices
    const size = box.getSize(new THREE.Vector3()).length();
    camera.near = size / 1000; camera.far = size * 10; camera.updateProjectionMatrix();
    camera.position.set(0, size * 0.6, size * 0.6);
    controls.target.set(0, 0, 0);
    status.remove();
  } catch (e) {
    status.textContent = 'Could not load the 3D model.';
    errorToast(e);
  }

  // --- markers
  const markers = new THREE.Group();
  scene.add(markers);
  const markerSize = () => (model ? new THREE.Box3().setFromObject(model).getSize(new THREE.Vector3()).length() / 150 : 1);
  const byId = new Map();

  function addMarker(a) {
    const m = new THREE.Mesh(new THREE.SphereGeometry(markerSize(), 16, 12),
      new THREE.MeshBasicMaterial({ color: new THREE.Color(labelColor(a.label).replace(/ /g, ', ')) }));
    const [x, y, z] = a.geometry.coordinates;
    m.position.copy(model.localToWorld(new THREE.Vector3(x, y, z)));
    m.userData = a;
    markers.add(m);
    byId.set(a.id, m);
  }

  function refreshList() {
    listEl.replaceChildren(...[...byId.values()].map((m) => h('li', {
      onclick: () => { controls.target.copy(m.position); showForm(m.userData, m); },
    }, h('span', { class: 'swatch', style: `background:${labelColor(m.userData.label)}` }), m.userData.label,
      m.userData.properties?.count > 1 ? ` ×${m.userData.properties.count}` : '')));
    if (!byId.size) listEl.append(h('li', { class: 'muted small' }, canEdit ? 'Use “Place marker”, then click the model.' : 'No markers yet.'));
  }

  function showForm(a, mesh, localPoint) {
    const isNew = !a;
    const label = h('input', { value: a?.label || '', placeholder: 'Species or feature', disabled: !canEdit });
    const count = h('input', { type: 'number', min: 0, value: a?.properties?.count ?? 1, disabled: !canEdit });
    const notes = h('textarea', { rows: 2, disabled: !canEdit }, a?.properties?.notes || '');
    formEl.replaceChildren(h('div', { class: 'card form compact' },
      h('h3', {}, isNew ? 'New marker' : 'Marker'),
      h('label', {}, 'Label', label), h('label', {}, 'Count', count), h('label', {}, 'Notes', notes),
      canEdit ? h('div', { class: 'actions' },
        h('button', {
          class: 'primary',
          onclick: async () => {
            if (!label.value.trim()) return toast('Label required', 'error');
            const props = { count: Number(count.value), ...(notes.value ? { notes: notes.value } : {}) };
            try {
              if (isNew) {
                const saved = await api.post(`/api/surveys/${surveyId}/annotations`, {
                  kind: 'MODEL', label: label.value.trim(), properties: props,
                  geometry: { type: 'Point', coordinates: [localPoint.x, localPoint.y, localPoint.z].map((v) => +v.toFixed(4)) },
                });
                addMarker(saved);
              } else {
                const saved = await api.put(`/api/annotations/${a.id}`, { label: label.value.trim(), properties: props });
                mesh.userData = saved;
                mesh.material.color = new THREE.Color(labelColor(saved.label).replace(/ /g, ', '));
              }
              formEl.replaceChildren();
              refreshList();
            } catch (e) { errorToast(e); }
          },
        }, 'Save'),
        !isNew ? h('button', {
          class: 'danger',
          onclick: async () => {
            try { await api.del(`/api/annotations/${a.id}`); markers.remove(mesh); byId.delete(a.id); formEl.replaceChildren(); refreshList(); }
            catch (e) { errorToast(e); }
          },
        }, 'Delete') : null) : null));
  }

  const raycaster = new THREE.Raycaster();
  let downAt = null;
  renderer.domElement.addEventListener('pointerdown', (e) => (downAt = [e.clientX, e.clientY]));
  renderer.domElement.addEventListener('pointerup', (e) => {
    if (!model || !downAt || Math.hypot(e.clientX - downAt[0], e.clientY - downAt[1]) > 4) return; // was a drag
    const r = renderer.domElement.getBoundingClientRect();
    raycaster.setFromCamera(new THREE.Vector2(((e.clientX - r.left) / r.width) * 2 - 1, -((e.clientY - r.top) / r.height) * 2 + 1), camera);
    const hitMarker = raycaster.intersectObjects(markers.children)[0];
    if (hitMarker) { showForm(hitMarker.object.userData, hitMarker.object); return; }
    if (!placing) return;
    const hit = raycaster.intersectObject(model, true)[0];
    if (!hit) return;
    placing = false; placeBtn.classList.remove('active'); canvasWrap.style.cursor = '';
    showForm(null, null, model.worldToLocal(hit.point.clone()));
  });

  if (model) {
    const anns = await api.get(`/api/surveys/${surveyId}/annotations?kind=MODEL`);
    anns.forEach(addMarker);
  }
  refreshList();

  return () => { running = false; ro.disconnect(); renderer.dispose(); };
}
