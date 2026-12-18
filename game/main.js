/* ============================================================
   ماشین‌ساز ۳D — ساختهٔ رامین
   بازی سه‌بعدی: گاراژ ساخت ماشین + رانندگی در اتاق اسباب‌بازی
   مدل ماشین: Toy Car (CC0) از Khronos glTF Sample Assets
   موتور: Three.js r149 (ES Module)
   ============================================================ */
import * as THREE from 'three';
import { GLTFLoader } from './lib/GLTFLoader.js';
import { RoomEnvironment } from './lib/RoomEnvironment.js';
import { RoundedBoxGeometry } from './utils/RoundedBoxGeometry.js';

// ---------- ابزارهای عمومی ----------
const $ = (id) => document.getElementById(id);
const clamp = (v, a, b) => Math.max(a, Math.min(b, v));
const lerp = (a, b, t) => a + (b - a) * t;
const fa = (n) => String(n).replace(/\d/g, (d) => '۰۱۲۳۴۵۶۷۸۹'[d]);
const TAU = Math.PI * 2;

// ---------- پیکربندی ماشین ----------
const COLORS = ['#e63946', '#f4a261', '#2a9d8f', '#38bdf8', '#a78bfa',
  '#f8fafc', '#1f2937', '#fbbf24', '#ec4899', '#65a30d'];

const MODES = {
  normal:  { label: 'معمولی', speed: 0.70, accel: 0.70, grip: 0.75, lift: 0,    squash: 1 },
  sport:   { label: 'اسپرت',  speed: 0.95, accel: 0.90, grip: 0.82, lift: -0.04, squash: 0.93 },
  offroad: { label: 'آفرود',  speed: 0.55, accel: 0.62, grip: 0.95, lift: 0.14,  squash: 1 },
};
const SIZES = {
  std:     { label: 'استاندارد',    speed: 1.00, accel: 1.00, grip: 1.00, ws: 1.0 },
  sport:   { label: 'کوچک اسپرت',  speed: 1.15, accel: 1.12, grip: 1.06, ws: 0.85 },
  offroad: { label: 'بزرگ آفرود',  speed: 0.90, accel: 0.95, grip: 1.10, ws: 1.35 },
};

const config = { mode: 'normal', color: COLORS[0], wheels: 'std', spoiler: false };

function computeStats() {
  const m = MODES[config.mode], s = SIZES[config.wheels];
  return {
    speed: clamp(m.speed * s.speed, 0, 1),
    accel: clamp(m.accel * s.accel, 0, 1),
    grip:  clamp(m.grip  * s.grip,  0, 1),
  };
}

// ---------- رندرر / صحنه ----------
const canvas = $('c');
const renderer = new THREE.WebGLRenderer({ canvas, antialias: true, powerPreference: 'high-performance' });
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
renderer.outputEncoding = THREE.sRGBEncoding;
// گرافیک بالاتر: تون‌مپینگ سینمایی + سایه‌های نرم بلادرنگ
renderer.toneMapping = THREE.ACESFilmicToneMapping;
renderer.toneMappingExposure = 1.15;
renderer.shadowMap.enabled = true;
renderer.shadowMap.type = THREE.PCFSoftShadowMap;

const scene = new THREE.Scene();
scene.background = new THREE.Color(0xf3e6d0);
scene.fog = new THREE.Fog(0xf3e6d0, 90, 300);

// محیط بازتابی (Studio Room) — بدنهٔ ماشین و شیشه برق می‌زنند
const pmrem = new THREE.PMREMGenerator(renderer);
scene.environment = pmrem.fromScene(new RoomEnvironment(), 0.04).texture;
pmrem.dispose();

const camera = new THREE.PerspectiveCamera(60, 1, 0.1, 600);
camera.position.set(0, 5, 12);

scene.add(new THREE.HemisphereLight(0xfff4e0, 0x8a6a48, 0.7));
const sun = new THREE.DirectionalLight(0xffe8c4, 1.25); // نور گرم از پنجره
sun.position.set(40, 70, -90);
sun.castShadow = true;
sun.shadow.mapSize.set(2048, 2048);
sun.shadow.camera.left = -75;
sun.shadow.camera.right = 75;
sun.shadow.camera.top = 75;
sun.shadow.camera.bottom = -75;
sun.shadow.camera.near = 10;
sun.shadow.camera.far = 240;
sun.shadow.bias = -0.0004;
sun.shadow.normalBias = 0.03;
sun.shadow.camera.updateProjectionMatrix();
scene.add(sun);

function resize() {
  const w = window.innerWidth, h = window.innerHeight;
  renderer.setSize(w, h, false);
  camera.aspect = w / h;
  camera.updateProjectionMatrix();
}
window.addEventListener('resize', resize);
resize();

// ---------- بافت‌های اتاق ----------
function woodFloorTexture() {
  const c = document.createElement('canvas');
  c.width = c.height = 512;
  const g = c.getContext('2d');
  for (let row = 0; row < 8; row++) {
    const y = row * 64;
    const l = 58 + (Math.random() * 10 - 5);
    g.fillStyle = `hsl(32,46%,${l}%)`;
    g.fillRect(0, y, 512, 64);
    // خط جداکننده تخته‌ها
    g.fillStyle = 'rgba(90,60,30,.55)';
    g.fillRect(0, y, 512, 3);
    // درز عمودی تصادفی
    const sx = ((row * 173 + 61) % 448) + 32;
    g.fillRect(sx, y, 3, 64);
    // بافت چوب
    for (let i = 0; i < 26; i++) {
      g.strokeStyle = `rgba(${100 + Math.random() * 60 | 0},${70 + Math.random() * 40 | 0},30,.16)`;
      g.lineWidth = 1 + Math.random();
      g.beginPath();
      const gy = y + 4 + Math.random() * 56;
      g.moveTo(0, gy);
      g.bezierCurveTo(170, gy + (Math.random() * 8 - 4), 340, gy + (Math.random() * 8 - 4), 512, gy);
      g.stroke();
    }
  }
  const t = new THREE.CanvasTexture(c);
  t.wrapS = t.wrapT = THREE.RepeatWrapping;
  t.repeat.set(14, 14);
  t.encoding = THREE.sRGBEncoding;
  t.anisotropy = renderer.capabilities.getMaxAnisotropy();
  return t;
}

function starPath(g, cx, cy, r) {
  g.beginPath();
  for (let i = 0; i < 10; i++) {
    const rr = i % 2 ? r * 0.45 : r;
    const a = -Math.PI / 2 + (i * Math.PI) / 5;
    const x = cx + Math.cos(a) * rr, y = cy + Math.sin(a) * rr;
    i ? g.lineTo(x, y) : g.moveTo(x, y);
  }
  g.closePath();
  g.fill();
}

function wallpaperTexture() {
  const c = document.createElement('canvas');
  c.width = 256; c.height = 512;
  const g = c.getContext('2d');
  // راه‌راه عمودی کاغذ دیواری
  for (let x = 0; x < 256; x += 64) {
    g.fillStyle = (x / 64) % 2 ? '#b9c7d6' : '#cdd9e5';
    g.fillRect(x, 0, 64, 512);
  }
  // ستاره‌های طلایی
  g.fillStyle = '#f2c94c';
  for (let i = 0; i < 16; i++) {
    starPath(g, (i * 97 + 40) % 256, (i * 173 + 70) % 512, 7);
  }
  const t = new THREE.CanvasTexture(c);
  t.wrapS = t.wrapT = THREE.RepeatWrapping;
  t.repeat.set(14, 1.4);
  t.encoding = THREE.sRGBEncoding;
  t.anisotropy = renderer.capabilities.getMaxAnisotropy();
  return t;
}

// ---------- کف، دیوارها، سقف ----------
const floor = new THREE.Mesh(
  new THREE.PlaneGeometry(304, 304),
  new THREE.MeshStandardMaterial({ map: woodFloorTexture(), roughness: 0.9 })
);
floor.rotation.x = -Math.PI / 2;
scene.add(floor);

const wallMat = new THREE.MeshStandardMaterial({ map: wallpaperTexture(), roughness: 1 });
const WALL_H = 42, ROOM = 152;
[
  [0, -ROOM, 0],        // روبه‌رو
  [0, ROOM, Math.PI],   // پشت
  [-ROOM, 0, Math.PI / 2],
  [ROOM, 0, -Math.PI / 2],
].forEach(([x, z, ry]) => {
  const w = new THREE.Mesh(new THREE.PlaneGeometry(ROOM * 2, WALL_H), wallMat);
  w.position.set(x, WALL_H / 2, z);
  w.rotation.y = ry;
  scene.add(w);
});

// سقف
const ceiling = new THREE.Mesh(
  new THREE.PlaneGeometry(ROOM * 2, ROOM * 2),
  new THREE.MeshStandardMaterial({ color: 0xf6efe3, roughness: 1 })
);
ceiling.rotation.x = Math.PI / 2;
ceiling.position.y = WALL_H;
scene.add(ceiling);

// پنجره گرم روی دیوار روبه‌رو
const windowGlow = new THREE.Mesh(
  new THREE.PlaneGeometry(44, 18),
  new THREE.MeshBasicMaterial({ color: 0xfff3d0, toneMapped: false })
);
windowGlow.position.set(30, 24, -ROOM + 0.5);
scene.add(windowGlow);
// نرم‌افزار نوری گرم که از پنجره روی پیست می‌ریزد
const windowLight = new THREE.PointLight(0xfff0cf, 1.5, 260);
windowLight.position.set(30, 24, -ROOM + 8);
scene.add(windowLight);
const frameMat = new THREE.MeshStandardMaterial({ color: 0xb98a5a, roughness: 0.8 });
[[46, 1, 30, 24 + 9.5, -ROOM + 0.8], [46, 1, 30, 24 - 9.5, -ROOM + 0.8],
 [1, 20, 30 - 22.5, 24, -ROOM + 0.8], [1, 20, 30 + 22.5, 24, -ROOM + 0.8]].forEach(([bw, bh, x, y, z]) => {
  const bar = new THREE.Mesh(new RoundedBoxGeometry(bw, bh, 0.6, 2, 0.14), frameMat);
  bar.position.set(x, y, z);
  scene.add(bar);
});

// ---------- پیست (کف اتاق) ----------
const road = new THREE.Mesh(
  new THREE.RingGeometry(28, 40, 96),
  new THREE.MeshStandardMaterial({ color: 0xe9d3a9, roughness: 0.95 })
);
road.rotation.x = -Math.PI / 2;
road.position.y = 0.02;
scene.add(road);

[28.2, 39.7].forEach((r) => {
  const edge = new THREE.Mesh(
    new THREE.RingGeometry(r, r + 0.35, 96),
    new THREE.MeshBasicMaterial({ color: 0xffffff, toneMapped: false })
  );
  edge.rotation.x = -Math.PI / 2;
  edge.position.y = 0.035;
  scene.add(edge);
});

// خط چین وسط پیست
const dashGeo = new THREE.PlaneGeometry(2.0, 0.35);
dashGeo.rotateX(-Math.PI / 2);
const dashMat = new THREE.MeshBasicMaterial({ color: 0xffffff, toneMapped: false });
for (let i = 0; i < 60; i++) {
  const a = (i / 60) * TAU;
  const dash = new THREE.Mesh(dashGeo, dashMat);
  dash.position.set(Math.sin(a) * 34, 0.04, Math.cos(a) * 34);
  dash.rotation.y = a;
  scene.add(dash);
}

// جدول قرمز-سفید دور پیست (مثل عکس)
(function curbs() {
  const N = 64;
  const geo = new RoundedBoxGeometry(2.2, 0.55, 1.1, 2, 0.16); // گوشه‌های گِرد اسباب‌بازی
  const red = new THREE.InstancedMesh(geo, new THREE.MeshStandardMaterial({ color: 0xd93a3a, roughness: 0.7 }), N / 2);
  const white = new THREE.InstancedMesh(geo, new THREE.MeshStandardMaterial({ color: 0xf7f3ea, roughness: 0.7 }), N / 2);
  const dummy = new THREE.Object3D();
  let ri = 0, wi = 0;
  for (let i = 0; i < N; i++) {
    const a = (i / N) * TAU;
    dummy.position.set(Math.sin(a) * 40.9, 0.27, Math.cos(a) * 40.9);
    dummy.rotation.set(0, a, 0);
    dummy.updateMatrix();
    if (i % 2) red.setMatrixAt(ri++, dummy.matrix);
    else white.setMatrixAt(wi++, dummy.matrix);
  }
  red.instanceMatrix.needsUpdate = true;
  white.instanceMatrix.needsUpdate = true;
  scene.add(red, white);
})();

// ---------- نقاط کنترل (۶ دروازه بلوکی) ----------
const GATE_R = 34, GATE_N = 6;
const gates = [];
const gateMatIdle = new THREE.MeshStandardMaterial({ color: 0x9aa3ad, roughness: 0.6 });
const gateMatNext = new THREE.MeshStandardMaterial({ color: 0xfbbf24, emissive: 0xf59e0b, emissiveIntensity: 0.7, roughness: 0.4 });
const gateMatDone = new THREE.MeshStandardMaterial({ color: 0x22c55e, emissive: 0x16a34a, emissiveIntensity: 0.45, roughness: 0.4 });

for (let k = 0; k < GATE_N; k++) {
  const a = (k / GATE_N) * TAU;
  const g = new THREE.Group();
  const meshes = [];
  // ستون‌های بلوکی (۳ مکعب روی هم)
  [29.6, 38.4].forEach((r) => {
    for (let s = 0; s < 3; s++) {
      const cube = new THREE.Mesh(new RoundedBoxGeometry(0.7, 0.7, 0.7, 2, 0.1), gateMatIdle);
      cube.position.set(Math.sin(a) * r, 0.37 + s * 0.72, Math.cos(a) * r);
      cube.rotation.y = a + s * 0.3;
      g.add(cube);
      meshes.push(cube);
    }
  });
  const bar = new THREE.Mesh(new RoundedBoxGeometry(9.4, 0.6, 0.7, 2, 0.14), gateMatIdle);
  bar.position.set(Math.sin(a) * GATE_R, 2.55, Math.cos(a) * GATE_R);
  bar.rotation.y = a - Math.PI / 2;
  g.add(bar);
  meshes.push(bar);
  scene.add(g);
  gates.push({ a, meshes });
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
  const base = new THREE.Mesh(new RoundedBoxGeometry(0.8, 0.12, 0.8, 2, 0.05), coneBaseMat);
  base.position.y = 0.06;
  g.add(cone, base);
  g.position.set(x, 0, z);
  scene.add(g);
  cones.push({ mesh: g, vx: 0, vz: 0, spin: 0, hit: 0 });
}

(function placeCones() {
  let placed = 0;
  while (placed < 24) {
    const a = Math.random() * TAU;
    const r = 12 + Math.random() * 118;
    if (r > 26 && r < 42) continue;
    if (r < 12) continue;
    const onRoad = Math.random() < 0.35;
    const rr = onRoad ? 30 + Math.random() * 8 : r;
    spawnCone(Math.sin(a) * rr, Math.cos(a) * rr);
    placed++;
  }
  for (let i = 0; i < 8; i++) {
    const a = Math.random() * TAU;
    const rr = 30 + Math.random() * 8;
    spawnCone(Math.sin(a) * rr, Math.cos(a) * rr);
  }
})();

// ---------- دکور اتاق: بلوک، قلعه، مدادشمعی، توپ ----------
const obstacles = [];
const BLOCK_COLORS = [0xe74c3c, 0x3498db, 0x2ecc71, 0xf1c40f, 0x9b59b6, 0xe67e22];

function spawnBlockStack(x, z) {
  const n = 1 + Math.floor(Math.random() * 4);
  let y = 0;
  const s0 = 1.7 + Math.random() * 1.5;
  for (let k = 0; k < n; k++) {
    const s = s0 * (1 - k * 0.12);
    const cube = new THREE.Mesh(
      new RoundedBoxGeometry(s, s, s, 2, Math.min(s * 0.14, 0.35)),
      new THREE.MeshStandardMaterial({ color: BLOCK_COLORS[Math.floor(Math.random() * BLOCK_COLORS.length)], roughness: 0.55 })
    );
    cube.position.set(x + (Math.random() - 0.5) * 0.4, y + s / 2, z + (Math.random() - 0.5) * 0.4);
    cube.rotation.y = Math.random() * 0.6;
    scene.add(cube);
    y += s * 0.98;
  }
  obstacles.push({ x, z, r: s0 * 0.8 });
}

function spawnCrayon(x, z, color) {
  const g = new THREE.Group();
  const body = new THREE.Mesh(new THREE.CylinderGeometry(0.55, 0.55, 4, 14),
    new THREE.MeshStandardMaterial({ color, roughness: 0.6 }));
  body.position.y = 2;
  const tip = new THREE.Mesh(new THREE.ConeGeometry(0.55, 1.3, 14),
    new THREE.MeshStandardMaterial({ color: 0xf7f3ea, roughness: 0.6 }));
  tip.position.y = 4.65;
  const band = new THREE.Mesh(new THREE.CylinderGeometry(0.58, 0.58, 1.4, 14),
    new THREE.MeshStandardMaterial({ color: 0xf7f3ea, roughness: 0.7 }));
  band.position.y = 1.6;
  g.add(body, tip, band);
  g.position.set(x, 0, z);
  g.rotation.z = (Math.random() - 0.5) * 0.1;
  scene.add(g);
  obstacles.push({ x, z, r: 1.1 });
}

function spawnBall(x, z, color) {
  const ball = new THREE.Mesh(new THREE.SphereGeometry(2.4, 22, 16),
    new THREE.MeshStandardMaterial({ color, roughness: 0.35 }));
  ball.position.set(x, 2.4, z);
  scene.add(ball);
  obstacles.push({ x, z, r: 2.6 });
}

// قلعه بلوکی با طاق — روی پیست (زاویه بین دروازه ۳ و ۴)
(function castle() {
  const a = Math.PI + Math.PI / 6;
  const sin = Math.sin(a), cos = Math.cos(a);
  const mk = (r, h, color) => {
    const t = new THREE.Group();
    for (let i = 0; i < 3; i++) {
      const cube = new THREE.Mesh(new RoundedBoxGeometry(3.4, 2.2, 3.4, 2, 0.3),
        new THREE.MeshStandardMaterial({ color, roughness: 0.55 }));
      cube.position.y = 1.1 + i * 2.2;
      cube.rotation.y = i * 0.2;
      t.add(cube);
    }
    const roof = new THREE.Mesh(new THREE.ConeGeometry(2.6, 2.4, 4),
      new THREE.MeshStandardMaterial({ color: 0xd93a3a, roughness: 0.6 }));
    roof.position.y = 7.6;
    roof.rotation.y = Math.PI / 4;
    t.add(roof);
    t.position.set(sin * r, 0, cos * r);
    t.rotation.y = a;
    scene.add(t);
    obstacles.push({ x: sin * r, z: cos * r, r: 2.6 });
    return t;
  };
  mk(25.5, 0, 0x3498db);  // برج داخلی
  mk(42.5, 0, 0x2ecc71);  // برج بیرونی
  // پل ارتباطی روی پیست (از زیرش رد شو!)
  const bridge = new THREE.Group();
  const deck = new THREE.Mesh(new RoundedBoxGeometry(4.6, 1.6, 17.5, 2, 0.24),
    new THREE.MeshStandardMaterial({ color: 0x27ae60, roughness: 0.55 }));
  deck.position.y = 6.4;
  bridge.add(deck);
  for (let i = -1; i <= 1; i += 2) {
    const batt = new THREE.Mesh(new RoundedBoxGeometry(4.6, 0.9, 3.2, 2, 0.16),
      new THREE.MeshStandardMaterial({ color: 0xf1c40f, roughness: 0.55 }));
    batt.position.set(0, 7.6, i * 6.5);
    bridge.add(batt);
  }
  bridge.position.set(sin * 34, 0, cos * 34);
  bridge.rotation.y = a;
  scene.add(bridge);
})();

(function placeScenery() {
  for (let i = 0; i < 34; i++) {
    const a = Math.random() * TAU;
    const r = 47 + Math.random() * 80;
    spawnBlockStack(Math.sin(a) * r, Math.cos(a) * r);
  }
  spawnCrayon(58, 24, 0x8e44ad);
  spawnCrayon(-52, 46, 0x2980b9);
  spawnCrayon(34, -74, 0xc0392b);
  spawnCrayon(-66, -38, 0xf1c40f);
  spawnBall(56, -34, 0xe74c3c);
  spawnBall(-62, -18, 0x3498db);
  spawnBall(18, 78, 0xf1c40f);
})();

// ---------- فرش گاراژ (وسط میدان) ----------
[
  [7, 0x9e2b25, 0.05],
  [5.6, 0xf5e6c8, 0.06],
  [4.2, 0x2c6fbb, 0.07],
  [2.6, 0x9e2b25, 0.08],
].forEach(([r, color, y]) => {
  const disc = new THREE.Mesh(
    new THREE.CircleGeometry(r, 48),
    new THREE.MeshStandardMaterial({ color, roughness: 0.85 })
  );
  disc.rotation.x = -Math.PI / 2;
  disc.position.y = y;
  scene.add(disc);
});

// ---------- سایه‌های بلادرنگ برای کل صحنه ----------
scene.traverse((o) => {
  if (!o.isMesh) return;
  const m = o.material;
  if (!m || Array.isArray(m) || m.isMeshBasicMaterial) return; // بدون نور = بدون سایه
  if (o === floor || o === road || o === ceiling) { o.receiveShadow = true; return; }
  o.castShadow = true;
  o.receiveShadow = true;
});

// ============================================================
//  مدل ماشین آماده (Toy Car — CC0) + رنگ‌آمیزی بدنه
// ============================================================
// اگر مدل برعکس به نظر رسید (دنباله‌روی عقب)، این را true کنید
const MODEL_FLIP = false;

let carTemplate = null;      // گروه نرمال‌شده با چرخ‌های جداشده
let toyMaterial = null;      // متریال بدنه (برای تعویض رنگ)
let origBaseImage = null;    // تصویر بافت اصلی
let recolorTexture = null;
let wheelR = 0.42;           // شعاع چرخ (محاسبه می‌شود)

function hueShiftBody(hex) {
  if (!toyMaterial || !origBaseImage) return;
  const img = origBaseImage;
  const w = img.width, h = img.height;
  const c = document.createElement('canvas');
  c.width = w; c.height = h;
  const ctx = c.getContext('2d', { willReadFrequently: true });
  ctx.drawImage(img, 0, 0);
  const id = ctx.getImageData(0, 0, w, h);
  const d = id.data;

  let tr = parseInt(hex.slice(1, 3), 16);
  let tg = parseInt(hex.slice(3, 5), 16);
  let tb = parseInt(hex.slice(5, 7), 16);

  // شاداب‌سازی رنگ: اشباع بیشتر تا ماشین «زنده» به نظر برسد، نه مرده و کدر
  const L0 = 0.3 * tr + 0.6 * tg + 0.1 * tb;
  const SAT = 1.3;
  tr = clamp(L0 + (tr - L0) * SAT, 0, 255);
  tg = clamp(L0 + (tg - L0) * SAT, 0, 255);
  tb = clamp(L0 + (tb - L0) * SAT, 0, 255);

  // میانگین روشنایی رنگ سبز اصلی بدنه (مبنای حفظ سایه‌روشن)
  let sumL = 0, cnt = 0;
  for (let i = 0; i < d.length; i += 4) {
    const r = d[i], g = d[i + 1], b = d[i + 2];
    if (g > r && g > b && g > 55) { sumL += 0.3 * r + 0.6 * g + 0.1 * b; cnt++; }
  }
  if (!cnt) return;
  const Lref = sumL / cnt || 120;

  for (let i = 0; i < d.length; i += 4) {
    const r = d[i], g = d[i + 1], b = d[i + 2];
    if (g > r && g > b && g > 55) {
      const L = 0.3 * r + 0.6 * g + 0.1 * b;
      const k = L / Lref;
      d[i] = Math.min(255, tr * k);
      d[i + 1] = Math.min(255, tg * k);
      d[i + 2] = Math.min(255, tb * k);
    }
  }
  ctx.putImageData(id, 0, 0);

  const tex = new THREE.CanvasTexture(c);
  tex.flipY = false;
  tex.encoding = THREE.sRGBEncoding;
  tex.wrapS = toyMaterial.map ? toyMaterial.map.wrapS : THREE.RepeatWrapping;
  tex.wrapT = toyMaterial.map ? toyMaterial.map.wrapT : THREE.RepeatWrapping;
  tex.needsUpdate = true;
  if (recolorTexture) recolorTexture.dispose();
  recolorTexture = tex;
  toyMaterial.map = tex;
  toyMaterial.needsUpdate = true;
}

function splitWheels(bodyMesh) {
  const geo = bodyMesh.geometry;
  const uv = geo.attributes.uv, idx = geo.index;
  if (!uv || !idx) return null;
  const isW = (i) => uv.getX(i) < 0.25 && uv.getY(i) < 0.25;

  // بررسی: آیا مثلث‌ها یا کاملاً داخل جزیره چرخ‌اند یا کاملاً بیرون؟
  let partial = 0;
  for (let t = 0; t < idx.count; t += 3) {
    const a = isW(idx[t]), b = isW(idx[t + 1]), c = isW(idx[t + 2]);
    const n = (a ? 1 : 0) + (b ? 1 : 0) + (c ? 1 : 0);
    if (n > 0 && n < 3) partial++;
  }
  if (partial > 30) return null;

  const pos = geo.attributes.position;
  const nor = geo.attributes.normal;
  const slotOf = (i) => {
    const x = pos.getX(i), z = pos.getZ(i);
    return (z > 0 ? 0 : 2) + (x > 0 ? 1 : 0); // 0:چپ‌جلو 1:راست‌جلو 2:چپ‌عقب 3:راست‌عقب
  };

  // مثلث‌های چرخ در ۴ گروه
  const tris = [[], [], [], []];
  const bodyIdx = [];
  for (let t = 0; t < idx.count; t += 3) {
    const a = idx[t], b = idx[t + 1], c = idx[t + 2];
    const na = isW(a), nb = isW(b), nc = isW(c);
    const n = (na ? 1 : 0) + (nb ? 1 : 0) + (nc ? 1 : 0);
    if (n === 0) bodyIdx.push(a, b, c);
    else if (n === 3) tris[slotOf(a)].push(a, b, c);
    // n<3: مرز مشترک — به بدنه بده تا پاره نشود
    else bodyIdx.push(a, b, c);
  }

  const mkGeom = (triList) => {
    const map = new Map();
    const P = [], N = [], U = [], I = [];
    for (const v of triList) {
      let ni = map.get(v);
      if (ni === undefined) {
        ni = map.size;
        map.set(v, ni);
        P.push(pos.getX(v), pos.getY(v), pos.getZ(v));
        N.push(nor.getX(v), nor.getY(v), nor.getZ(v));
        U.push(uv.getX(v), uv.getY(v));
      }
      I.push(ni);
    }
    const g = new THREE.BufferGeometry();
    g.setAttribute('position', new THREE.Float32BufferAttribute(P, 3));
    g.setAttribute('normal', new THREE.Float32BufferAttribute(N, 3));
    g.setAttribute('uv', new THREE.Float32BufferAttribute(U, 2));
    g.setIndex(I);
    return g;
  };

  // بازسازی هندسه بدنه بدون مثلث‌های چرخ
  const bodyGeo = new THREE.BufferGeometry();
  bodyGeo.setAttribute('position', pos.clone());
  bodyGeo.setAttribute('normal', nor.clone());
  bodyGeo.setAttribute('uv', uv.clone());
  bodyGeo.setIndex(bodyIdx);

  return { bodyGeo, wheelGeos: tris.map((t) => (t.length >= 9 ? mkGeom(t) : null)) };
}

async function loadCarModel() {
  const loader = new GLTFLoader();
  const gltf = await new Promise((res, rej) => loader.load('models/ToyCar.glb', res, undefined, rej));
  const root = gltf.scene;

  // حذف دوربین‌های داخل مدل
  const junk = [];
  root.traverse((o) => { if (o.isCamera) junk.push(o); });
  junk.forEach((o) => o.parent && o.parent.remove(o));

  // شیشه سنگین (transmission) را سبک می‌کنیم تا موبایل روان بماند
  root.traverse((o) => {
    if (o.isMesh && o.name === 'Glass') {
      o.material = new THREE.MeshPhysicalMaterial({
        color: 0xbfe9d6, transparent: true, opacity: 0.5,
        roughness: 0.06, metalness: 0, envMapIntensity: 1.5,
      });
    }
  });

  // نرمال‌سازی: طول ۴.۴ واحد، وسط صفر، کف صفر
  root.updateWorldMatrix(true, true);
  let box = new THREE.Box3().setFromObject(root);
  const size = box.getSize(new THREE.Vector3());
  root.scale.multiplyScalar(4.4 / size.z);
  root.updateWorldMatrix(true, true);
  box = new THREE.Box3().setFromObject(root);
  const center = box.getCenter(new THREE.Vector3());
  root.position.x -= center.x;
  root.position.y -= box.min.y;
  root.position.z -= center.z;
  root.updateWorldMatrix(true, true);

  // تبدیل همه مدل‌ها به هندسه‌ای در فضای بازی (bake)
  const meshes = [];
  root.traverse((o) => { if (o.isMesh) meshes.push(o); });
  const baked = new THREE.Group();
  let bodyMesh = null;
  for (const m of meshes) {
    m.updateWorldMatrix(true, false);
    m.geometry = m.geometry.clone().applyMatrix4(m.matrixWorld);
    m.position.set(0, 0, 0);
    m.rotation.set(0, 0, 0);
    m.scale.set(1, 1, 1);
    if (m.name === 'ToyCar') bodyMesh = m;
    if (m.material && m.material.name === 'ToyCar') toyMaterial = m.material;
    baked.add(m);
  }
  if (!bodyMesh) throw new Error('ToyCar mesh not found');

  // جدا کردن چرخ‌ها برای چرخش و فرمان
  const split = splitWheels(bodyMesh);
  if (split) {
    bodyMesh.geometry.dispose();
    bodyMesh.geometry = split.bodyGeo;
    split.wheelGeos.forEach((wg, i) => {
      if (!wg) return;
      const wheelMesh = new THREE.Mesh(wg, bodyMesh.material);
      // مرکز چرخ
      wg.computeBoundingBox();
      const c = wg.boundingBox.getCenter(new THREE.Vector3());
      wg.translate(-c.x, -c.y, -c.z);
      const spin = new THREE.Group();
      spin.name = 'spin' + i;
      spin.position.copy(c);
      spin.add(wheelMesh);
      const steer = new THREE.Group();
      steer.name = 'steer' + i;
      steer.position.copy(c);
      // اصلاح: spin باید داخل steer و در مرکز باشد
      spin.position.set(0, 0, 0);
      steer.add(spin);
      baked.add(steer);
      if (i === 0 || i === 1) { /* جلو */ }
    });
    // شعاع چرخ
    const anyWheel = split.wheelGeos.find((g) => g);
    if (anyWheel) {
      anyWheel.computeBoundingBox();
      const bb = anyWheel.boundingBox;
      wheelR = Math.max(bb.max.x - bb.min.x, bb.max.y - bb.min.y, bb.max.z - bb.min.z) / 2;
    }
    // جهت جلو (+Z): چرخ‌های جلو steer0/1 — slot ها: 0 چپ‌جلو، 1 راست‌جلو
  } else {
    // فعلاً بدون چرخ جدا — از مدل کامل استفاده می‌شود
  }

  // بدنهٔ لعابی: تبدیل به متریال فیزیکی با Clearcoat (برجستگی نور و برق اسباب‌بازی)
  if (toyMaterial) {
    const phys = new THREE.MeshPhysicalMaterial();
    phys.copy(toyMaterial);
    phys.name = toyMaterial.name;
    phys.clearcoat = 0.85;
    phys.clearcoatRoughness = 0.18;
    phys.envMapIntensity = 1.5;
    baked.traverse((o) => { if (o.isMesh && o.material === toyMaterial) o.material = phys; });
    toyMaterial = phys;
  }

  carTemplate = baked;
  carTemplate.userData.split = !!split;

  // رنگ پیش‌فرض
  if (toyMaterial && toyMaterial.map) {
    origBaseImage = toyMaterial.map.image;
    hueShiftBody(config.color);
  }
}

// ماشین پشتیبان اگر مدل لود نشود (جعبه‌ای ساده)
function buildFallbackCar(g) {
  const bodyMat = new THREE.MeshStandardMaterial({ color: config.color, metalness: 0.35, roughness: 0.45 });
  const body = new THREE.Mesh(new RoundedBoxGeometry(2, 0.8, 4.4, 3, 0.2), bodyMat);
  body.position.y = 0.8;
  g.add(body);
  const cab = new THREE.Mesh(new RoundedBoxGeometry(1.7, 0.7, 2, 3, 0.16),
    new THREE.MeshStandardMaterial({ color: 0x182433, roughness: 0.3 }));
  cab.position.set(0, 1.5, -0.3);
  g.add(cab);
  const wheels = [], pivots = [];
  [[0.9, 1.4], [-0.9, 1.4], [0.9, -1.4], [-0.9, -1.4]].forEach(([px, pz], i) => {
    const w = new THREE.Mesh(new THREE.CylinderGeometry(0.42, 0.42, 0.34, 18),
      new THREE.MeshStandardMaterial({ color: 0x14161a, roughness: 0.95 }));
    w.rotation.z = Math.PI / 2;
    const pivot = new THREE.Group();
    pivot.position.set(px, 0.42, pz);
    pivot.add(w);
    g.add(pivot);
    wheels.push(w);
    if (i < 2) pivots.push(pivot);
  });
  g.userData = { wheels, pivots, fallback: true };
}

// اشتراک‌گذاری هندسه/متریال اسپویلر و سایه (بدون نشت حافظه)
const spoilerGeo = {
  wing: new RoundedBoxGeometry(1.9, 0.1, 0.55, 2, 0.045),
  strut: new RoundedBoxGeometry(0.1, 0.4, 0.14, 2, 0.045),
};
const blobGeo = new THREE.CircleGeometry(2.7, 24);

let carGroup = null;

function buildCar() {
  if (carGroup) scene.remove(carGroup); // منابع مشترک‌اند — dispose نمی‌کنیم
  const g = new THREE.Group();

  if (carTemplate) {
    const visual = carTemplate.clone(true);
    const m = MODES[config.mode], s = SIZES[config.wheels];
    visual.scale.y = m.squash;
    visual.position.y = m.lift + wheelR * (s.ws - 1);
    if (MODEL_FLIP) visual.rotation.y = Math.PI;
    g.add(visual);

    const wheels = [], pivots = [];
    visual.traverse((o) => {
      if (o.name.startsWith('spin')) wheels.push(o);
      // فقط چرخ‌های جلو (steer0 چپ‌جلو، steer1 راست‌جلو) فرمان می‌خورند
      if (o.name === 'steer0' || o.name === 'steer1') pivots.push(o);
    });
    // بزرگ/کوچک کردن چرخ‌ها
    pivots.forEach((p) => p.scale.setScalar(s.ws));
    g.userData = { wheels, pivots, visual };
  } else {
    buildFallbackCar(g);
  }

  // بال عقب
  if (config.spoiler) {
    const mat = new THREE.MeshStandardMaterial({ color: 0x22262b, roughness: 0.7 });
    [-1, 1].forEach((sx) => {
      const strut = new THREE.Mesh(spoilerGeo.strut, mat);
      strut.position.set(sx * 0.7, 1.05, -1.95);
      g.add(strut);
    });
    const wing = new THREE.Mesh(spoilerGeo.wing, mat);
    wing.position.set(0, 1.3, -1.95);
    g.add(wing);
  }

  // سایه‌کاذب (مکمل سایهٔ بلادرنگ — زیر ماشین را پر می‌کند)
  const blob = new THREE.Mesh(blobGeo,
    new THREE.MeshBasicMaterial({ color: 0x000000, transparent: true, opacity: 0.18, depthWrite: false }));
  blob.rotation.x = -Math.PI / 2;
  blob.position.y = 0.09;
  g.add(blob);

  // سایهٔ واقعی خود ماشین روی پیست
  g.traverse((o) => {
    if (!o.isMesh || !o.material || Array.isArray(o.material)) return;
    if (o.material.isMeshBasicMaterial) return;      // سایه‌کاذب استثنا
    if (o.name === 'Glass') { o.castShadow = false; return; } // شیشه سایهٔ شفاف نمی‌اندازد
    o.castShadow = true;
    o.receiveShadow = true;
  });

  carGroup = g;
  scene.add(g);
  return g;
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
  const map = { optBody: config.mode, optWheels: config.wheels, optSpoiler: config.spoiler ? 'on' : 'off' };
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
  el.addEventListener('click', () => {
    config.color = c;
    refreshChips();
    hueShiftBody(c);
    buildCar();
  });
  $('optColor').appendChild(el);
});

function bindChips(id, apply) {
  $(id).querySelectorAll('.chip').forEach((chip) => {
    chip.addEventListener('click', () => { apply(chip.dataset.v); refreshChips(); refreshStats(); buildCar(); });
  });
}
bindChips('optBody', (v) => (config.mode = v));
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
  return false;
};

// ---------- فیزیک و به‌روزرسانی ----------
function updateDrive(dt) {
  const maxSpeed = 20 + stats.speed * 22;
  const accelF = 9 + stats.accel * 14;
  const turnRate = 1.35 + stats.grip * 1.15;

  if (input.gas) car.speed += accelF * dt;
  else if (input.brake) car.speed -= accelF * 1.7 * dt;
  else car.speed -= car.speed * 0.85 * dt;
  if (!input.gas && !input.brake) car.speed -= Math.sign(car.speed) * Math.min(Math.abs(car.speed), 2.2 * dt);
  car.speed = clamp(car.speed, -8, maxSpeed);

  const steer = (input.left ? 1 : 0) + (input.right ? -1 : 0);
  const gripFactor = clamp(Math.abs(car.speed) / 5, 0, 1) * Math.sign(car.speed || 1);
  car.heading += steer * turnRate * gripFactor * dt;

  const fx = Math.sin(car.heading), fz = Math.cos(car.heading);
  car.x += fx * car.speed * dt;
  car.z += fz * car.speed * dt;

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

  const rr = Math.hypot(car.x, car.z);
  if (rr > 142) {
    car.x = (car.x / rr) * 142;
    car.z = (car.z / rr) * 142;
    car.speed *= -0.4;
  }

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

  timeLeft -= dt;
  if (timeLeft <= 0) { timeLeft = 0; updateHud(); gameOver(); return; }
  updateHud();
}

function updateCarVisual(dt) {
  if (!carGroup) return;
  // نفس کشیدن آرام ماشین پارک‌شده — «زنده» بودن ماشین
  const parked = state === STATE.MENU || state === STATE.GARAGE || state === STATE.HELP;
  const bob = parked ? Math.sin(performance.now() * 0.0021) * 0.045 : 0;
  carGroup.position.set(car.x, bob, car.z);

  const driving = state === STATE.DRIVE || state === STATE.PAUSED || state === STATE.OVER;
  if (driving) carGroup.rotation.y = car.heading;

  const ud = carGroup.userData;
  // انعطاف زندهٔ بدنه: خم شدن در پیچ و شتاب/ترمز
  if (ud.visual) {
    const FLIP = MODEL_FLIP ? -1 : 1;
    const steerIn = state === STATE.DRIVE
      ? ((input.left ? 1 : 0) + (input.right ? -1 : 0)) : 0;
    const roll = -steerIn * 0.05 * FLIP;
    const pitch = state === STATE.DRIVE
      ? (input.gas ? -0.018 : 0) + (input.brake ? 0.022 : 0) : 0;
    const k = 1 - Math.pow(0.002, dt);
    ud.visual.rotation.z = lerp(ud.visual.rotation.z, roll, k);
    ud.visual.rotation.x = lerp(ud.visual.rotation.x, pitch * FLIP, k);
  }
  if (ud.wheels) {
    const spin = (car.speed / wheelR) * dt;
    ud.wheels.forEach((w) => { w.rotation.x += spin; });
  }
  const steerVis = state === STATE.DRIVE
    ? ((input.left ? 1 : 0) + (input.right ? -1 : 0)) * 0.42
    : 0;
  if (ud.pivots) {
    ud.pivots.forEach((p) => {
      p.rotation.y = lerp(p.rotation.y, steerVis, 1 - Math.pow(0.001, dt));
    });
  }
}

function maxSpeedNow() { return 20 + stats.speed * 22; }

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

// ---------- حلقه اصلی ----------
const clock = new THREE.Clock();
function loop() {
  requestAnimationFrame(loop);
  const dt = Math.min(clock.getDelta(), 0.05);

  if (state === STATE.DRIVE) updateDrive(dt);

  if ((state === STATE.GARAGE || state === STATE.MENU) && carGroup) {
    carGroup.rotation.y += dt * 0.4;
  }

  updateCarVisual(dt);
  updateCamera(dt);

  if (engineOn && engOsc && audioCtx) {
    const kmh = Math.abs(car.speed) * 3.6;
    engOsc.frequency.setTargetAtTime(55 + kmh * 2.4, audioCtx.currentTime, 0.08);
    engFilter.frequency.setTargetAtTime(350 + kmh * 18, audioCtx.currentTime, 0.1);
  }

  renderer.render(scene, camera);
}

// ---------- اسکرین «رامین» + راه‌اندازی ----------
const splashEl = $('splash');
const bootT0 = performance.now();
let modelSettled = false;
let splashFast = false;
let splashFinished = false;

function finishSplash() {
  if (!modelSettled || splashFinished) return;
  splashFinished = true;
  const wait = splashFast ? 0 : Math.max(0, 2300 - (performance.now() - bootT0));
  setTimeout(() => {
    splashEl.classList.add('hide');
    goMenu();
    setTimeout(() => splashEl.classList.remove('show'), 750);
  }, wait);
}
splashEl.addEventListener('click', () => { splashFast = true; finishSplash(); });

async function boot() {
  // ماشین فوری (پشتیبان یا مدل) تا صحنه خالی نباشد
  buildCar();
  refreshChips();
  refreshStats();
  refreshBestLabels();
  setGateStates(0);
  resetDrive();
  state = STATE.MENU; // منو تا پایان اسکرین پنهان است
  loop();

  try {
    await loadCarModel();
  } catch (e) {
    console.warn('ToyCar model failed to load — fallback car in use', e);
  }
  buildCar(); // بازسازی با مدل آماده
  modelSettled = true;
  finishSplash();
}

boot();
