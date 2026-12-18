/* ============================================================
   ماشین‌ساز ۳D — بازی سه‌بعدی ساخت ماشین + رانندگی
   موتور: Three.js (UMD) — بدون نیاز به بیلد جاوااسکریپت
   ============================================================ */
(function () {
'use strict';

// ---------- ابزارهای عمومی ----------
const $ = (id) => document.getElementById(id);
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const lerp = (a, b, t) => a + (b - a) * t;
const fa = (n) => String(n).replace(/\d/g, (d) => '۰۱۲۳۴۵۶۷۸۹'[d]);
const TAU = Math.PI * 2;

// ---------- پیکربندی ماشین ----------
const COLORS = ['#e63946', '#f4a261', '#2a9d8f', '#38bdf8', '#a78bfa',
  '#f8fafc', '#1f2937', '#fbbf24', '#ec4899', '#65a30d'];

const BODIES = {
  sedan:   { label: 'سدان',   speed: 0.62, accel: 0.60, grip: 0.66 },
  sport:   { label: 'اسپرت',  speed: 0.92, accel: 0.86, grip: 0.80 },
  offroad: { label: 'آفرود',  speed: 0.52, accel: 0.56, grip: 0.92 },
};
const WHEELS = {
  classic: { label: 'کلاسیک', speed: 1.00, accel: 1.00, grip: 1.00, r: 0.42, width: 0.34, rim: 0.55, spokes: 6 },
  sport:   { label: 'اسپرت',  speed: 1.16, accel: 1.12, grip: 1.14, r: 0.39, width: 0.44, rim: 0.66, spokes: 10 },
  offroad: { label: 'آفرود',  speed: 0.90, accel: 0.96, grip: 1.06, r: 0.58, width: 0.48, rim: 0.48, spokes: 8 },
};

const config = { body: 'sedan', color: COLORS[0], wheels: 'classic', spoiler: false };

function computeStats() {
  const b = BODIES[config.body], w = WHEELS[config.wheels];
  return {
    speed: clamp(b.speed * w.speed, 0, 1),
    accel: clamp(b.accel * w.accel, 0, 1),
    grip:  clamp(b.grip  * w.grip,  0, 1),
  };
}

// ---------- رندرر / صحنه ----------
const canvas = $('c');
const renderer = new THREE.WebGLRenderer({ canvas, antialias: true, powerPreference: 'high-performance' });
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.outputEncoding = THREE.sRGBEncoding;

const scene = new THREE.Scene();
scene.background = new THREE.Color(0x9ec9f0);
scene.fog = new THREE.Fog(0x9ec9f0, 90, 320);

const camera = new THREE.PerspectiveCamera(60, 1, 0.1, 600);
camera.position.set(0, 5, 12);

scene.add(new THREE.HemisphereLight(0xcfe4ff, 0x3d5a33, 0.85));
const sun = new THREE.DirectionalLight(0xffffff, 0.95);
sun.position.set(70, 110, 50);
scene.add(sun);

function resize() {
  const w = window.innerWidth, h = window.innerHeight;
  renderer.setSize(w, h, false);
  camera.aspect = w / h;
  camera.updateProjectionMatrix();
}
window.addEventListener('resize', resize);
resize();

// ---------- زمین و پیست ----------
function grassTexture() {
  const c = document.createElement('canvas');
  c.width = c.height = 256;
  const g = c.getContext('2d');
  g.fillStyle = '#3f7d46';
  g.fillRect(0, 0, 256, 256);
  for (let i = 0; i < 2600; i++) {
    g.fillStyle = `rgba(${30 + Math.random() * 60 | 0},${90 + Math.random() * 70 | 0},${40 + Math.random() * 50 | 0},.35)`;
    g.fillRect(Math.random() * 256, Math.random() * 256, 2, 2);
  }
  const t = new THREE.CanvasTexture(c);
  t.wrapS = t.wrapT = THREE.RepeatWrapping;
  t.repeat.set(30, 30);
  t.encoding = THREE.sRGBEncoding;
  return t;
}

const ground = new THREE.Mesh(
  new THREE.PlaneGeometry(500, 500),
  new THREE.MeshStandardMaterial({ map: grassTexture(), roughness: 1 })
);
ground.rotation.x = -Math.PI / 2;
scene.add(ground);

// آسفالت (حلقه‌ای به شعاع ۲۸ تا ۴۰)
const road = new THREE.Mesh(
  new THREE.RingGeometry(28, 40, 96),
  new THREE.MeshStandardMaterial({ color: 0x363b42, roughness: 0.95 })
);
road.rotation.x = -Math.PI / 2;
road.position.y = 0.02;
scene.add(road);

// خطوط لبه
[28.2, 39.7].forEach((r, i) => {
  const edge = new THREE.Mesh(
    new THREE.RingGeometry(r, r + 0.35, 96),
    new THREE.MeshBasicMaterial({ color: 0xe8e8e8 })
  );
  edge.rotation.x = -Math.PI / 2;
  edge.position.y = 0.035;
  scene.add(edge);
});

// خط چین وسط پیست
const dashGeo = new THREE.PlaneGeometry(2.0, 0.35);
dashGeo.rotateX(-Math.PI / 2); // صاف شدن در صفحه XZ
const dashMat = new THREE.MeshBasicMaterial({ color: 0xf5f5f5 });
for (let i = 0; i < 60; i++) {
  const a = (i / 60) * TAU;
  const dash = new THREE.Mesh(dashGeo, dashMat);
  dash.position.set(Math.sin(a) * 34, 0.04, Math.cos(a) * 34);
  dash.rotation.y = a; // محور طول در امتداد مماس
  scene.add(dash);
}

// ---------- نقاط کنترل (۶ دروازه) ----------
const GATE_R = 34, GATE_N = 6;
const gates = [];
const gateMatIdle = new THREE.MeshStandardMaterial({ color: 0x9aa3ad, roughness: 0.6 });
const gateMatNext = new THREE.MeshStandardMaterial({ color: 0xfbbf24, emissive: 0xf59e0b, emissiveIntensity: 0.7, roughness: 0.4 });
const gateMatDone = new THREE.MeshStandardMaterial({ color: 0x22c55e, emissive: 0x16a34a, emissiveIntensity: 0.45, roughness: 0.4 });

for (let k = 0; k < GATE_N; k++) {
  const a = (k / GATE_N) * TAU;
  const g = new THREE.Group();
  const mkPost = (r) => {
    const p = new THREE.Mesh(new THREE.CylinderGeometry(0.28, 0.32, 4.6, 12), gateMatIdle);
    p.position.set(Math.sin(a) * r, 2.3, Math.cos(a) * r);
    g.add(p);
    return p;
  };
  const p1 = mkPost(29.6), p2 = mkPost(38.4);
  const bar = new THREE.Mesh(new THREE.BoxGeometry(9.2, 0.55, 0.55), gateMatIdle);
  bar.position.set(Math.sin(a) * GATE_R, 4.6, Math.cos(a) * GATE_R);
  bar.rotation.y = a - Math.PI / 2;
  g.add(bar);
  scene.add(g);
  gates.push({ a, group: g, mats: [p1.material, p2.material, bar.material], meshes: [p1, p2, bar] });
}

function setGateStates(nextIdx) {
  gates.forEach((gt, i) => {
    const m = i === nextIdx ? gateMatNext : (i < nextIdx ? gateMatDone : gateMatIdle);
    gt.meshes.forEach((ms) => (ms.material = m));
  });
}

// ---------- مخروط‌ها ----------
const cones = [];
const coneGeo = new THREE.ConeGeometry(0.45, 1.15, 14);
const coneMat = new THREE.MeshStandardMaterial({ color: 0xff7a1a, roughness: 0.6 });
const coneBaseMat = new THREE.MeshStandardMaterial({ color: 0x22262b, roughness: 0.9 });

function spawnCone(x, z) {
  const g = new THREE.Group();
  const cone = new THREE.Mesh(coneGeo, coneMat);
  cone.position.y = 0.68;
  const base = new THREE.Mesh(new THREE.BoxGeometry(0.8, 0.12, 0.8), coneBaseMat);
  base.position.y = 0.06;
  g.add(cone, base);
  g.position.set(x, 0, z);
  scene.add(g);
  cones.push({ mesh: g, vx: 0, vz: 0, spin: 0, hit: 0 });
}

(function placeCones() {
  let placed = 0;
  while (placed < 26) {
    const a = Math.random() * TAU;
    const r = 10 + Math.random() * 130;
    if (r > 26 && r < 42) continue;          // روی پیست نرو
    if (r < 12) continue;                     // کنار سکوی گاراژ نرو
    // کمی هم روی پیست برای چالش
    const onRoad = Math.random() < 0.35;
    const rr = onRoad ? 30 + Math.random() * 8 : r;
    spawnCone(Math.sin(a) * rr, Math.cos(a) * rr);
    placed++;
  }
  // چند مخروط روی خود پیست
  for (let i = 0; i < 8; i++) {
    const a = Math.random() * TAU;
    const rr = 30 + Math.random() * 8;
    spawnCone(Math.sin(a) * rr, Math.cos(a) * rr);
  }
})();

// ---------- درختان و صخره‌ها (مانع) ----------
const obstacles = [];
function spawnTree(x, z) {
  const g = new THREE.Group();
  const trunk = new THREE.Mesh(
    new THREE.CylinderGeometry(0.35, 0.5, 2.2, 8),
    new THREE.MeshStandardMaterial({ color: 0x6b4a2b, roughness: 1 })
  );
  trunk.position.y = 1.1;
  const leafMat = new THREE.MeshStandardMaterial({ color: 0x2f7d3a, roughness: 1 });
  const l1 = new THREE.Mesh(new THREE.ConeGeometry(2.2, 3.4, 10), leafMat);
  l1.position.y = 3.4;
  const l2 = new THREE.Mesh(new THREE.ConeGeometry(1.6, 2.6, 10), leafMat);
  l2.position.y = 5.2;
  g.add(trunk, l1, l2);
  g.position.set(x, 0, z);
  const s = 0.8 + Math.random() * 0.7;
  g.scale.setScalar(s);
  scene.add(g);
  obstacles.push({ x, z, r: 1.6 * s });
}
function spawnRock(x, z) {
  const rock = new THREE.Mesh(
    new THREE.DodecahedronGeometry(1.4 + Math.random() * 1.4, 0),
    new THREE.MeshStandardMaterial({ color: 0x8b9199, roughness: 1, flatShading: true })
  );
  rock.position.set(x, 0.9, z);
  rock.rotation.set(Math.random(), Math.random(), Math.random());
  scene.add(rock);
  obstacles.push({ x, z, r: 1.9 });
}
(function placeScenery() {
  for (let i = 0; i < 46; i++) {
    const a = Math.random() * TAU;
    const r = 46 + Math.random() * 95;
    spawnTree(Math.sin(a) * r, Math.cos(a) * r);
  }
  for (let i = 0; i < 14; i++) {
    const a = Math.random() * TAU;
    const r = 46 + Math.random() * 90;
    spawnRock(Math.sin(a) * r, Math.cos(a) * r);
  }
  // صخره‌های داخل میدان
  for (let i = 0; i < 6; i++) {
    const a = Math.random() * TAU;
    const r = 14 + Math.random() * 11;
    spawnRock(Math.sin(a) * r, Math.cos(a) * r);
  }
})();

// ---------- سکوی گاراژ (وسط میدان) ----------
const pad = new THREE.Mesh(
  new THREE.CircleGeometry(7, 48),
  new THREE.MeshStandardMaterial({ color: 0x171c24, roughness: 0.35, metalness: 0.4 })
);
pad.rotation.x = -Math.PI / 2;
pad.position.y = 0.05;
scene.add(pad);
const padRing = new THREE.Mesh(
  new THREE.RingGeometry(7, 7.5, 48),
  new THREE.MeshBasicMaterial({ color: 0x38bdf8, side: THREE.DoubleSide })
);
padRing.rotation.x = -Math.PI / 2;
padRing.position.y = 0.06;
scene.add(padRing);

// ---------- ساخت مدل ماشین ----------
function buildWheel(spec) {
  const g = new THREE.Group();
  const tire = new THREE.Mesh(
    new THREE.CylinderGeometry(spec.r, spec.r, spec.width, 22),
    new THREE.MeshStandardMaterial({ color: 0x14161a, roughness: 0.95 })
  );
  tire.rotation.z = Math.PI / 2;
  const rim = new THREE.Mesh(
    new THREE.CylinderGeometry(spec.r * spec.rim, spec.r * spec.rim, spec.width + 0.03, 20),
    new THREE.MeshStandardMaterial({ color: 0xd7dde6, metalness: 0.85, roughness: 0.25 })
  );
  rim.rotation.z = Math.PI / 2;
  g.add(tire, rim);
  const spokeMat = new THREE.MeshStandardMaterial({ color: 0x9aa3ad, metalness: 0.8, roughness: 0.3 });
  for (let i = 0; i < spec.spokes; i++) {
    const sp = new THREE.Mesh(new THREE.BoxGeometry(spec.width + 0.06, spec.r * 0.9, 0.08), spokeMat);
    sp.rotation.x = (i / spec.spokes) * TAU;
    g.add(sp);
  }
  return g;
}

let carGroup = null;

function buildCar() {
  if (carGroup) { scene.remove(carGroup); disposeGroup(carGroup); }
  const b = BODIES[config.body];
  const wSpec = WHEELS[config.wheels];
  const g = new THREE.Group();

  const isSport = config.body === 'sport';
  const isOff = config.body === 'offroad';

  const L = isOff ? 4.7 : isSport ? 4.6 : 4.4;
  const W = isOff ? 2.2 : isSport ? 2.1 : 2.0;
  const clearance = isOff ? 0.62 : isSport ? 0.3 : 0.38;
  const bodyH = isSport ? 0.62 : isOff ? 0.85 : 0.72;
  const cabH = isOff ? 0.95 : isSport ? 0.55 : 0.72;
  const cabL = isOff ? L * 0.5 : L * 0.44;

  const bodyMat = new THREE.MeshStandardMaterial({ color: config.color, metalness: 0.45, roughness: 0.38 });
  const glassMat = new THREE.MeshStandardMaterial({ color: 0x182433, metalness: 0.6, roughness: 0.15 });
  const trimMat = new THREE.MeshStandardMaterial({ color: 0x22262b, roughness: 0.8 });

  const add = (mesh, x, y, z) => { mesh.position.set(x, y, z); g.add(mesh); return mesh; };

  // بدنه اصلی
  const chassis = add(new THREE.Mesh(new THREE.BoxGeometry(W, bodyH, L), bodyMat), 0, clearance + bodyH / 2, 0);
  // کاپوت جلو (پایین‌تر برای اسپرت)
  if (isSport) add(new THREE.Mesh(new THREE.BoxGeometry(W * 0.92, bodyH * 0.55, L * 0.3), bodyMat), 0, clearance + bodyH * 0.32, L * 0.36);
  // سقف/کابین
  const cabY = clearance + bodyH + cabH / 2;
  add(new THREE.Mesh(new THREE.BoxGeometry(W * 0.86, cabH, cabL), glassMat), 0, cabY, -L * 0.06);
  add(new THREE.Mesh(new THREE.BoxGeometry(W * 0.8, 0.1, cabL * 0.92), bodyMat), 0, cabY + cabH / 2, -L * 0.06);
  // سینی/باربند آفرود
  if (isOff) {
    add(new THREE.Mesh(new THREE.BoxGeometry(W * 0.7, 0.12, cabL * 0.8), trimMat), 0, cabY + cabH / 2 + 0.14, -L * 0.06);
  }
  // سپرها
  add(new THREE.Mesh(new THREE.BoxGeometry(W * 1.0, 0.28, 0.25), trimMat), 0, clearance + 0.12, L / 2 + 0.05);
  add(new THREE.Mesh(new THREE.BoxGeometry(W * 1.0, 0.28, 0.25), trimMat), 0, clearance + 0.12, -L / 2 - 0.05);
  // چراغ‌ها
  const hlMat = new THREE.MeshStandardMaterial({ color: 0xfff3c4, emissive: 0xffe9a8, emissiveIntensity: 0.9 });
  const tlMat = new THREE.MeshStandardMaterial({ color: 0xff3b3b, emissive: 0xff0000, emissiveIntensity: 0.7 });
  [-1, 1].forEach((s) => {
    add(new THREE.Mesh(new THREE.BoxGeometry(0.42, 0.18, 0.1), hlMat), s * W * 0.32, clearance + bodyH * 0.72, L / 2 + 0.02);
    add(new THREE.Mesh(new THREE.BoxGeometry(0.4, 0.16, 0.1), tlMat), s * W * 0.34, clearance + bodyH * 0.7, -L / 2 - 0.02);
  });
  // بال عقب
  if (config.spoiler) {
    const sw = W * 0.95;
    [-1, 1].forEach((s) => add(new THREE.Mesh(new THREE.BoxGeometry(0.1, 0.4, 0.14), trimMat), s * W * 0.34, clearance + bodyH + 0.2, -L * 0.44));
    add(new THREE.Mesh(new THREE.BoxGeometry(sw, 0.1, 0.55), bodyMat), 0, clearance + bodyH + 0.42, -L * 0.44);
  }

  // چرخ‌ها (جلو روی پیووت فرمان)
  const wheels = [], pivots = [];
  const wr = wSpec.r, ww = wSpec.width;
  const wx = W / 2 - ww / 2 + 0.06;
  const wz = L * 0.31;
  [[wx, wz], [-wx, wz], [wx, -wz], [-wx, -wz]].forEach(([px, pz], i) => {
    const wheel = buildWheel(wSpec);
    const pivot = new THREE.Group();
    pivot.position.set(px, wr, pz);
    pivot.add(wheel);
    g.add(pivot);
    wheels.push(wheel);
    if (i < 2) pivots.push(pivot);
  });

  // سایه‌کاذب
  const blob = new THREE.Mesh(
    new THREE.CircleGeometry(Math.max(L, W) * 0.6, 24),
    new THREE.MeshBasicMaterial({ color: 0x000000, transparent: true, opacity: 0.3, depthWrite: false })
  );
  blob.rotation.x = -Math.PI / 2;
  blob.position.y = 0.07;
  g.add(blob);

  g.userData = { wheels, pivots, L, W };
  carGroup = g;
  scene.add(g);
  return g;
}

function disposeGroup(root) {
  root.traverse((o) => {
    if (o.geometry) o.geometry.dispose();
    if (o.material) {
      (Array.isArray(o.material) ? o.material : [o.material]).forEach((m) => m.dispose());
    }
  });
}

// ---------- وضعیت بازی ----------
const STATE = { MENU: 'menu', GARAGE: 'garage', HELP: 'help', DRIVE: 'drive', PAUSED: 'paused', OVER: 'over' };
let state = STATE.MENU;

const car = { x: 0, z: 0, heading: Math.PI / 2, speed: 0 };
let stats = computeStats();
let timeLeft = 90;
let score = 0;
let gatesPassed = 0;
let nextGate = 0;
let lapDone = 0;
let camAngle = 0;
let engineOn = false;
let toastUntil = 0;

const input = { gas: false, brake: false, left: false, right: false };

// ---------- صدا ----------
let audioCtx = null, engOsc = null, engGain = null, engFilter = null;
function initAudio() {
  if (audioCtx) return;
  try {
    audioCtx = new (window.AudioContext || window.webkitAudioContext)();
    engOsc = audioCtx.createOscillator();
    engOsc.type = 'sawtooth';
    engFilter = audioCtx.createBiquadFilter();
    engFilter.type = 'lowpass';
    engFilter.frequency.value = 500;
    engGain = audioCtx.createGain();
    engGain.gain.value = 0;
    engOsc.connect(engFilter).connect(engGain).connect(audioCtx.destination);
    engOsc.start();
  } catch (e) { audioCtx = null; }
}
function beep(freq, dur, vol) {
  if (!audioCtx) return;
  try {
    const o = audioCtx.createOscillator(), gn = audioCtx.createGain();
    o.type = 'square';
    o.frequency.value = freq;
    gn.gain.setValueAtTime(vol || 0.06, audioCtx.currentTime);
    gn.gain.exponentialRampToValueAtTime(0.0001, audioCtx.currentTime + (dur || 0.15));
    o.connect(gn).connect(audioCtx.destination);
    o.start();
    o.stop(audioCtx.currentTime + (dur || 0.15));
  } catch (e) { /* بی‌صدا */ }
}
function setEngine(active) {
  engineOn = active;
  if (!audioCtx || !engGain) return;
  engGain.gain.setTargetAtTime(active ? 0.045 : 0, audioCtx.currentTime, 0.1);
}

// ---------- رابط کاربری ----------
const overlays = ['menu', 'garage', 'help', 'pause', 'gameover'];
function showOverlay(name) {
  overlays.forEach((o) => $(o).classList.toggle('show', o === name));
}
function toast(text) {
  const el = $('toast');
  const now = performance.now();
  if (now < toastUntil) return;
  toastUntil = now + 700;
  el.textContent = text;
  el.classList.add('show');
  clearTimeout(el._t);
  el._t = setTimeout(() => el.classList.remove('show'), 700);
}
function updateHud() {
  $('hudTime').textContent = fa(Math.max(0, Math.ceil(timeLeft)));
  $('hudScore').textContent = fa(score);
  $('hudGate').textContent = fa(gatesPassed % GATE_N) + '/' + fa(GATE_N);
  $('speedVal').innerHTML = fa(Math.round(Math.abs(car.speed) * 3.6)) + '<small> km/h</small>';
}
function refreshStats() {
  stats = computeStats();
  $('stSpeed').style.width = Math.round(stats.speed * 100) + '%';
  $('stAccel').style.width = Math.round(stats.accel * 100) + '%';
  $('stGrip').style.width = Math.round(stats.grip * 100) + '%';
}
function refreshChips() {
  const map = { optBody: config.body, optWheels: config.wheels, optSpoiler: config.spoiler ? 'on' : 'off' };
  Object.keys(map).forEach((id) => {
    $(id).querySelectorAll('.chip').forEach((c) => c.classList.toggle('on', c.dataset.v === map[id]));
  });
  $('optColor').querySelectorAll('.sw').forEach((s) => s.classList.toggle('on', s.dataset.v === config.color));
}
function loadBest() {
  try { return parseInt(localStorage.getItem('cargame_best') || '0', 10) || 0; } catch (e) { return 0; }
}
function saveBest(v) {
  try { localStorage.setItem('cargame_best', String(v)); } catch (e) { /* نادیده */ }
}
function refreshBestLabels() {
  const b = loadBest();
  $('bestScore').textContent = b > 0 ? '🏆 بهترین امتیاز: ' + fa(b) : '';
}

// رنگ‌ها
COLORS.forEach((c) => {
  const el = document.createElement('div');
  el.className = 'sw';
  el.style.background = c;
  el.dataset.v = c;
  el.addEventListener('click', () => { config.color = c; refreshChips(); buildCar(); });
  $('optColor').appendChild(el);
});

function bindChips(id, apply) {
  $(id).querySelectorAll('.chip').forEach((chip) => {
    chip.addEventListener('click', () => { apply(chip.dataset.v); refreshChips(); refreshStats(); buildCar(); });
  });
}
bindChips('optBody', (v) => (config.body = v));
bindChips('optWheels', (v) => (config.wheels = v));
bindChips('optSpoiler', (v) => (config.spoiler = v === 'on'));

// ---------- ورودی ----------
window.addEventListener('keydown', (e) => {
  const k = e.key.toLowerCase();
  if (['arrowup', 'arrowdown', 'arrowleft', 'arrowright', ' '].includes(k)) e.preventDefault();
  if (k === 'arrowup' || k === 'w') input.gas = true;
  if (k === 'arrowdown' || k === 's' || k === ' ') input.brake = true;
  if (k === 'arrowleft' || k === 'a') input.left = true;
  if (k === 'arrowright' || k === 'd') input.right = true;
  if (k === 'escape') window.__gameBack();
});
window.addEventListener('keyup', (e) => {
  const k = e.key.toLowerCase();
  if (k === 'arrowup' || k === 'w') input.gas = false;
  if (k === 'arrowdown' || k === 's' || k === ' ') input.brake = false;
  if (k === 'arrowleft' || k === 'a') input.left = false;
  if (k === 'arrowright' || k === 'd') input.right = false;
});

document.querySelectorAll('.ctl').forEach((el) => {
  const key = el.dataset.in;
  const on = (e) => { e.preventDefault(); input[key] = true; el.classList.add('active'); initAudio(); };
  const off = (e) => { e.preventDefault(); input[key] = false; el.classList.remove('active'); };
  el.addEventListener('pointerdown', on);
  el.addEventListener('pointerup', off);
  el.addEventListener('pointercancel', off);
  el.addEventListener('pointerleave', off);
  el.addEventListener('contextmenu', (e) => e.preventDefault());
});
document.addEventListener('touchmove', (e) => { if (state === STATE.DRIVE) e.preventDefault(); }, { passive: false });

// ---------- حرکت بین حالت‌ها ----------
function parkCarOnPad() {
  // ماشین در منو/گاراژ روی سکوی وسط میدان می‌ایستد
  car.x = 0; car.z = 0; car.speed = 0;
}
function goMenu() {
  state = STATE.MENU;
  parkCarOnPad();
  showOverlay('menu');
  $('hud').classList.remove('show');
  setEngine(false);
  refreshBestLabels();
}
function goGarage() {
  state = STATE.GARAGE;
  parkCarOnPad();
  showOverlay('garage');
  $('hud').classList.remove('show');
  setEngine(false);
  refreshChips();
  refreshStats();
}
function goHelp() {
  state = STATE.HELP;
  showOverlay('help');
}
function resetDrive() {
  // شروع کمی قبل از دروازه ۰
  const a0 = -0.42;
  car.x = Math.sin(a0) * GATE_R;
  car.z = Math.cos(a0) * GATE_R;
  car.heading = a0 + Math.PI / 2;
  car.speed = 0;
  timeLeft = 90;
  score = 0;
  gatesPassed = 0;
  lapDone = 0;
  nextGate = 0;
  setGateStates(0);
  // صاف کردن مخروط‌های جابه‌جاشده
  cones.forEach((c) => {
    c.vx = c.vz = c.spin = 0;
    c.mesh.rotation.set(0, 0, 0);
  });
  updateHud();
}
function startDrive() {
  initAudio();
  if (audioCtx && audioCtx.state === 'suspended') audioCtx.resume();
  resetDrive();
  state = STATE.DRIVE;
  showOverlay(null);
  $('hud').classList.add('show');
  setEngine(true);
}
function pauseDrive() {
  if (state !== STATE.DRIVE) return;
  state = STATE.PAUSED;
  showOverlay('pause');
  setEngine(false);
  input.gas = input.brake = input.left = input.right = false;
}
function resumeDrive() {
  if (state !== STATE.PAUSED) return;
  state = STATE.DRIVE;
  showOverlay(null);
  setEngine(true);
}
function gameOver() {
  state = STATE.OVER;
  setEngine(false);
  const best = loadBest();
  const isRecord = score > best;
  if (isRecord) saveBest(score);
  $('finalScore').textContent = fa(score);
  $('finalGates').textContent = 'درووازه‌ها: ' + fa(gatesPassed) + ' — دور کامل: ' + fa(lapDone);
  $('finalBest').textContent = (isRecord ? '🎉 رکورد جدید! ' : 'بهترین رکورد: ') + fa(Math.max(score, best));
  showOverlay('gameover');
  beep(220, 0.4, 0.08);
}

// دکمه‌ها
$('btnGoGarage').addEventListener('click', () => { initAudio(); goGarage(); });
$('btnQuickDrive').addEventListener('click', () => { initAudio(); startDrive(); });
$('btnHelp').addEventListener('click', goHelp);
$('btnHelpBack').addEventListener('click', goMenu);
$('btnDrive').addEventListener('click', startDrive);
$('btnGarageBack').addEventListener('click', goMenu);
$('btnPause').addEventListener('click', pauseDrive);
$('btnResume').addEventListener('click', resumeDrive);
$('btnToGarage').addEventListener('click', goGarage);
$('btnToMenu').addEventListener('click', goMenu);
$('btnRetry').addEventListener('click', startDrive);
$('btnOverGarage').addEventListener('click', goGarage);
$('btnOverMenu').addEventListener('click', goMenu);

// دکمه بازگشت اندروید — true یعنی مدیریت شد
window.__gameBack = function () {
  if (state === STATE.DRIVE) { pauseDrive(); return true; }
  if (state === STATE.PAUSED) { goGarage(); return true; }
  if (state === STATE.GARAGE) { goMenu(); return true; }
  if (state === STATE.HELP) { goMenu(); return true; }
  if (state === STATE.OVER) { goMenu(); return true; }
  return false; // در منو → بستن اپ
};

// ---------- فیزیک و به‌روزرسانی ----------
function updateDrive(dt) {
  const maxSpeed = 20 + stats.speed * 22;         // m/s
  const accelF = 9 + stats.accel * 14;
  const turnRate = 1.35 + stats.grip * 1.15;

  // شتاب/ترمز
  if (input.gas) car.speed += accelF * dt;
  else if (input.brake) car.speed -= accelF * 1.7 * dt;
  else car.speed -= car.speed * 0.85 * dt;         // مقاومت هوا
  if (!input.gas && !input.brake) car.speed -= Math.sign(car.speed) * Math.min(Math.abs(car.speed), 2.2 * dt);
  car.speed = clamp(car.speed, -8, maxSpeed);

  // فرمان
  const steer = (input.left ? 1 : 0) + (input.right ? -1 : 0); // چپ = heading بیشتر
  const gripFactor = clamp(Math.abs(car.speed) / 5, 0, 1) * Math.sign(car.speed || 1);
  car.heading += steer * turnRate * gripFactor * dt;

  // جابه‌جایی
  const fx = Math.sin(car.heading), fz = Math.cos(car.heading);
  car.x += fx * car.speed * dt;
  car.z += fz * car.speed * dt;

  // برخورد با درختان/صخره‌ها
  for (const o of obstacles) {
    const dx = car.x - o.x, dz = car.z - o.z;
    const d = Math.hypot(dx, dz);
    const minD = o.r + 1.5;
    if (d < minD && d > 0.001) {
      const nx = dx / d, nz = dz / d;
      car.x = o.x + nx * minD;
      car.z = o.z + nz * minD;
      car.speed = -car.speed * 0.35;
      beep(120, 0.12, 0.05);
    }
  }

  // مرز جهان
  const rr = Math.hypot(car.x, car.z);
  if (rr > 160) {
    car.x = (car.x / rr) * 160;
    car.z = (car.z / rr) * 160;
    car.speed *= -0.4;
  }

  // مخروط‌ها
  for (const c of cones) {
    const dx = c.mesh.position.x - car.x;
    const dz = c.mesh.position.z - car.z;
    const d = Math.hypot(dx, dz);
    if (d < 1.9 && c.hit <= 0) {
      c.hit = 0.5;
      const nx = d > 0.001 ? dx / d : 1, nz = d > 0.001 ? dz / d : 0;
      c.vx = nx * (4 + Math.abs(car.speed) * 0.5);
      c.vz = nz * (4 + Math.abs(car.speed) * 0.5);
      score += 10;
      toast(' مخروط +۱۰');
      beep(660, 0.08, 0.05);
    }
    if (c.hit > 0) c.hit -= dt;
    if (Math.abs(c.vx) + Math.abs(c.vz) > 0.05) {
      c.mesh.position.x += c.vx * dt;
      c.mesh.position.z += c.vz * dt;
      c.vx *= Math.pow(0.12, dt);
      c.vz *= Math.pow(0.12, dt);
      c.spin += (Math.abs(c.vx) + Math.abs(c.vz)) * dt * 2;
      c.mesh.rotation.y = c.spin;
    }
  }

  // دروازه‌های نقطه کنترل
  const gt = gates[nextGate];
  const gx = Math.sin(gt.a) * GATE_R, gz = Math.cos(gt.a) * GATE_R;
  if (Math.hypot(car.x - gx, car.z - gz) < 4.6) {
    score += 100;
    gatesPassed++;
    nextGate = (nextGate + 1) % GATE_N;
    if (nextGate === 0) {
      lapDone++;
      score += 500;
      toast('دور کامل! ۵۰۰+');
      beep(1046, 0.25, 0.08);
    } else {
      toast('نقطه کنترل ۱۰۰+');
      beep(880, 0.15, 0.07);
    }
    setGateStates(nextGate);
  }

  // زمان
  timeLeft -= dt;
  if (timeLeft <= 0) { timeLeft = 0; updateHud(); gameOver(); return; }
  updateHud();
}

function updateCarVisual(dt) {
  if (!carGroup) return;
  carGroup.position.set(car.x, 0, car.z);

  const driving = state === STATE.DRIVE || state === STATE.PAUSED || state === STATE.OVER;
  if (driving) carGroup.rotation.y = car.heading;
  // در حالت گاراژ/منو چرخش نمایشی توسط حلقه اصلی انجام می‌شود

  // چرخش چرخ‌ها بر اساس سرعت واقعی
  const wheelR = WHEELS[config.wheels].r;
  const spin = (car.speed / wheelR) * dt;
  carGroup.userData.wheels.forEach((w) => { w.rotation.x += spin; });

  // فرمان چرخ‌های جلو: چپ = زاویه مثبت
  const steerVis = state === STATE.DRIVE
    ? ((input.left ? 1 : 0) + (input.right ? -1 : 0)) * 0.42
    : 0;
  carGroup.userData.pivots.forEach((p) => {
    p.rotation.y = lerp(p.rotation.y, steerVis, 1 - Math.pow(0.001, dt));
  });
}

function updateCamera(dt) {
  if (state === STATE.DRIVE || state === STATE.PAUSED || state === STATE.OVER) {
    const fx = Math.sin(car.heading), fz = Math.cos(car.heading);
    const back = 8.5 + Math.abs(car.speed) * 0.1;
    const tx = car.x - fx * back;
    const tz = car.z - fz * back;
    const k = 1 - Math.pow(0.0008, dt);
    camera.position.x = lerp(camera.position.x, tx, k);
    camera.position.z = lerp(camera.position.z, tz, k);
    camera.position.y = lerp(camera.position.y, 3.6 + Math.abs(car.speed) * 0.02, k);
    camera.lookAt(car.x + fx * 3, 1.2, car.z + fz * 3);
    const targetFov = 58 + clamp(Math.abs(car.speed) / maxSpeedNow(), 0, 1) * 14;
    if (Math.abs(camera.fov - targetFov) > 0.05) {
      camera.fov = lerp(camera.fov, targetFov, 1 - Math.pow(0.01, dt));
      camera.updateProjectionMatrix();
    }
  } else {
    // حالت گاراژ/منو: چرخش آرام دور ماشین
    camAngle += dt * 0.22;
    const d = state === STATE.GARAGE ? 9.5 : 12;
    camera.position.set(Math.sin(camAngle) * d, state === STATE.GARAGE ? 3.6 : 5, Math.cos(camAngle) * d);
    camera.lookAt(0, 1.1, 0);
    if (Math.abs(camera.fov - 55) > 0.05) {
      camera.fov = lerp(camera.fov, 55, 1 - Math.pow(0.01, dt));
      camera.updateProjectionMatrix();
    }
  }
}
function maxSpeedNow() { return 20 + stats.speed * 22; }

// ---------- حلقه اصلی ----------
const clock = new THREE.Clock();
function loop() {
  requestAnimationFrame(loop);
  const dt = Math.min(clock.getDelta(), 0.05);

  if (state === STATE.DRIVE) updateDrive(dt);

  // چرخش نمایشی ماشین در گاراژ/منو
  if ((state === STATE.GARAGE || state === STATE.MENU) && carGroup) {
    carGroup.rotation.y += dt * 0.4;
  }

  updateCarVisual(dt);
  updateCamera(dt);

  // موتور صوتی
  if (engineOn && engOsc && audioCtx) {
    const kmh = Math.abs(car.speed) * 3.6;
    engOsc.frequency.setTargetAtTime(55 + kmh * 2.4, audioCtx.currentTime, 0.08);
    engFilter.frequency.setTargetAtTime(350 + kmh * 18, audioCtx.currentTime, 0.1);
  }

  renderer.render(scene, camera);
}

// ---------- راه‌اندازی ----------
buildCar();
refreshChips();
refreshStats();
refreshBestLabels();
setGateStates(0);
resetDrive();
goMenu();
loop();

})();
