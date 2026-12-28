#!/usr/bin/env python3
"""Convert the modem GLB model into the light mesh used by the Android renderer (MDL1).

Usage:
    pip install numpy trimesh pillow
    python tools/convert_model.py

Input:  deliverables/model/dlink-dsl-2640u.glb  (output of the 3D modelling project)
Output: app/src/main/assets/modem_mesh.bin

It simplifies each part of the model with vertex clustering down to a fixed budget,
bakes the material colour by sampling the texture at every vertex, and finally writes
one small binary file with this layout:

    magic 'MDL1' | int vCount | int iCount | int reserved
    float32 pos[vCount*3] | float32 nrm[vCount*3] | uint8 col[vCount*3] | int32 idx[iCount]
"""

import os
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GLB = os.environ.get('GLB', os.path.join(ROOT, 'deliverables/model/dlink-dsl-2640u.glb'))
OUT = os.path.join(ROOT, 'app/src/main/assets/modem_mesh.bin')

BUDGET = {
    'GLTF': 1500, 'GLTF_1': 150, 'GLTF_2': 720, 'GLTF_3': 160, 'GLTF_4': 180,
    'GLTF_5': 0,
    'GLTF_6': 260, 'GLTF_7': 160, 'GLTF_8': 32, 'GLTF_9': 200, 'GLTF_10': 32,
    'GLTF_11': 200, 'GLTF_12': 44, 'GLTF_13': 44, 'GLTF_14': 36,
    'GLTF_15': 380, 'GLTF_16': 80, 'GLTF_17': 44, 'GLTF_18': 2,
    'GLTF_19': 110, 'GLTF_20': 90, 'GLTF_21': 210, 'GLTF_22': 210,
    'GLTF_23': 900,
    'GLTF_24': 80, 'GLTF_26': 80, 'GLTF_28': 80, 'GLTF_30': 80,
    'GLTF_32': 80, 'GLTF_34': 80, 'GLTF_36': 80,
    'GLTF_38': 70, 'GLTF_39': 70, 'GLTF_40': 70,
    'GLTF_41': 24, 'GLTF_42': 24, 'GLTF_43': 24, 'GLTF_44': 24,
    'GLTF_45': 24, 'GLTF_46': 24, 'GLTF_47': 24, 'GLTF_48': 24,
}

FALLBACK = {
    'Housing_DarkGreenBlack_ABS': (0.085, 0.095, 0.100),
    'TopPanel_MatteWithLogo': (0.095, 0.105, 0.110),
    'Bezel_GlossBlack_PearlStrip': (0.050, 0.055, 0.060),
    'Antenna_BlackRubber': (0.065, 0.067, 0.070),
    'Copper_BareConductor': (0.760, 0.420, 0.170),
}

def sample_texture(mat, uv, fallback):
    tex = getattr(mat, 'baseColorTexture', None)
    if tex is None or uv is None:
        return np.tile(np.array(fallback, dtype=np.float32), (len(uv), 1))
    try:
        img = tex.convert('RGB').resize((256, 256))
        arr = np.asarray(img, dtype=np.float32) / 255.0
        h, w, _ = arr.shape
        u = np.clip(uv[:, 0] % 1.0, 0, 0.9999)
        v = np.clip(uv[:, 1] % 1.0, 0, 0.9999)
        px = (u * (w - 1)).astype(int)
        py = ((1.0 - v) * (h - 1)).astype(int)
        return arr[py, px]
    except Exception as e:
        print('  tex fail:', e, file=sys.stderr)
        return np.tile(np.array(fallback, dtype=np.float32), (len(uv), 1))

def vertex_colors(g):
    mat = g.visual.material
    name = getattr(mat, 'name', None) or ''
    n = len(g.vertices)
    bc = getattr(mat, 'baseColorFactor', None)
    has_tex = getattr(mat, 'baseColorTexture', None) is not None
    if bc is not None and not has_tex:
        c = np.array([bc[0], bc[1], bc[2]], dtype=np.float32) / 255.0
        return np.tile(c, (n, 1))
    fb = FALLBACK.get(name, (0.09, 0.09, 0.10))
    uv = getattr(g.visual, 'uv', None)
    if uv is not None and len(uv) == n:
        return sample_texture(mat, np.asarray(uv, dtype=np.float32), fb)
    return np.tile(np.array(fb, dtype=np.float32), (n, 1))

def decimate(v, f, c, budget):
    if budget <= 0 or len(f) <= budget:
        return v, f, c
    lo, hi = 1e-5, 3.0
    best = None
    for _ in range(30):
        mid = (lo + hi) * 0.5
        key = np.floor(v / mid).astype(np.int64)
        _, inv = np.unique(key, axis=0, return_inverse=True)
        inv = inv.reshape(-1)
        nf = inv[f]
        ok = (nf[:, 0] != nf[:, 1]) & (nf[:, 1] != nf[:, 2]) & (nf[:, 0] != nf[:, 2])
        nf = nf[ok]
        if len(nf) > budget:
            lo = mid
        else:
            hi = mid
            best = (inv, nf)
    if best is None:
        return v, f, c
    inv, nf = best
    _, fi = np.unique(np.sort(nf, axis=1), axis=0, return_index=True)
    nf = nf[np.sort(fi)]
    nv = int(inv.max()) + 1
    p = np.zeros((nv, 3)); w = np.zeros(nv)
    np.add.at(p, inv, v); np.add.at(w, inv, 1.0); w[w == 0] = 1
    p /= w[:, None]
    col = np.zeros((nv, 3)); np.add.at(col, inv, c); col /= w[:, None]
    return p, nf, col

def smooth_normals(v, f):
    fn = np.cross(v[f[:, 1]] - v[f[:, 0]], v[f[:, 2]] - v[f[:, 0]])
    n = np.zeros_like(v)
    np.add.at(n, f[:, 0], fn); np.add.at(n, f[:, 1], fn); np.add.at(n, f[:, 2], fn)
    ln = np.linalg.norm(n, axis=1); ln[ln == 0] = 1
    return n / ln[:, None]

sc = trimesh.load(GLB, force='scene')
V, C, F = [], [], []
base = 0
tot = 0
items = []
for node in sc.graph.nodes_geometry:
    T, gname = sc.graph[node]
    items.append((gname, T))
items.sort(key=lambda t: t[0])
for name, T in items:
    g = sc.geometry[name]
    if name not in BUDGET or BUDGET[name] == 0:
        continue
    v = trimesh.transform_points(np.array(g.vertices, dtype=np.float64), T)
    f = np.asarray(g.faces, dtype=np.int64)
    c = vertex_colors(g).astype(np.float64)
    v2, f2, c2 = decimate(v, f, c, BUDGET[name])
    V.append(v2); C.append(c2); F.append(f2 + base)
    base += len(v2); tot += len(f2)
    print('%-10s %6d -> %5d' % (name, len(f), len(f2)))

verts = np.concatenate(V)
faces = np.concatenate(F)
cols = np.concatenate(C)

body = verts[(verts[:, 1] < 3.5)]
cx = (body[:, 0].min() + body[:, 0].max()) / 2
cz = (body[:, 2].min() + body[:, 2].max()) / 2
cy = 1.6
scale = 1.0 / max(body[:, 0].max() - body[:, 0].min(), body[:, 2].max() - body[:, 2].min())
verts = (verts - np.array([cx, cy, cz])) * scale
nrm = smooth_normals(verts, faces)

with open(OUT, 'wb') as fh:
    fh.write(b'MDL1')
    fh.write(struct.pack('<iii', len(verts), len(faces) * 3, 0))
    fh.write(verts.astype('<f4').tobytes())
    fh.write(nrm.astype('<f4').tobytes())
    fh.write(np.clip(cols, 0, 1).__mul__(255).astype(np.uint8).tobytes())
    fh.write(faces.astype('<i4').tobytes())

print('verts', len(verts), 'tris', len(faces))
print('TRANSFORM cx=%.5f cy=%.5f cz=%.5f scale=%.6f' % (cx, cy, cz, scale))
# LED window centres (spec.ts) in normalised model space
STRIP_X0, STRIP_X1 = -6.4, 7.4
LEDN = [0.14,0.225,0.31,0.385,0.455,0.52,0.585,0.655,0.775]
NAMES = ['power','dsl','internet','lan1','lan2','lan3','lan4','wlan','status']
for n, nm in zip(LEDN, NAMES):
    wx = STRIP_X0 + n * (STRIP_X1 - STRIP_X0)
    p = (np.array([wx, 1.58, 5.93]) - np.array([cx, cy, cz])) * scale
    print('LED %-9s %.5f %.5f %.5f' % (nm, p[0], p[1], p[2]))
print('bounds', verts.min(axis=0), verts.max(axis=0))
