#!/usr/bin/env python3
"""Turns the photoreal D-Link DSL-2640U glTF into the mesh the app ships.

The app renders vertex-coloured triangles (no textures on a low-end GPU), so the
base-colour textures of the glTF are *baked* into the vertex colours here, once.
Everything is merged into a single buffer, decimated to a phone-sized triangle
count and written in the app's MDL1 format.

    python3 tools/glb_to_assets.py path/to/model.glb

Writes:
    پروژه/modem-glass/app/src/main/assets/modem_mesh.bin
    tools/mesh_leds.json                       (LED icon centres, used by the view + video)

Needs: trimesh, numpy, pillow, fast_simplification.
"""
import json
import os
import struct
import sys

import numpy as np
import trimesh

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_textures  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_MESH = os.path.join(ROOT, "پروژه/modem-glass/app/src/main/assets/modem_mesh.bin")
OUT_LEDS = os.path.join(ROOT, "tools/mesh_leds.json")

TARGET_TRIS = 12000

# only the outside of the product — the model also contains an exploded antenna
# cable, the PCB and the interior cavity, which would blow up the bounds
ALLOW = {
    "Housing_DarkGreenBlack_ABS",
    "TopPanel_MatteWithLogo",
    "Bezel_GlossBlack_PearlStrip",
    "LED_Emission",
    "Antenna_BlackRubber",
    "SMA_BrassGold",
    "RJ45_AmberPlastic",
    "RJ11_IvoryPlastic",
    "DC_BlackBezel",
}


def material_of(geom):
    vis = getattr(geom, "visual", None)
    return getattr(vis, "material", None) if vis is not None else None


def tex_of(mat):
    """The glTF's own maps are blank placeholders — use the generated artwork."""
    if mat is None:
        return None
    name = str(getattr(mat, "name", ""))
    return make_textures.texture_for(name)


def sample(tex, uv):
    if tex is None or uv is None:
        return None
    h, w, _ = tex.shape
    u = np.mod(uv[:, 0], 1.0)
    v = np.mod(uv[:, 1], 1.0)
    x = np.clip((u * (w - 1)).astype(int), 0, w - 1)
    y = np.clip(((1.0 - v) * (h - 1)).astype(int), 0, h - 1)
    return tex[y, x]


def collect(glb):
    scene = trimesh.load(glb, force="scene")
    pos, nrm, col, idx, emissive = [], [], [], [], []
    base = 0
    led_points = []
    for node in scene.graph.nodes_geometry:
        T, name = scene.graph[node]
        g = scene.geometry[name]
        if len(g.faces) == 0:
            continue
        g = g.copy()
        g.apply_transform(T)
        if str(getattr(material_of(g), "name", "")) in ("Bezel_GlossBlack_PearlStrip", "LED_Emission"):
            # flush with the front lip, otherwise the lip hides the strip at any angle
            g.vertices[:, 2] += 0.26
        mat = material_of(g)
        if mat is not None and str(getattr(mat, "name", "")) not in ALLOW:
            continue
        tex = tex_of(mat) if mat is not None else None
        uv = getattr(g.visual, "uv", None)
        vcol = np.tile(np.array([0.62, 0.65, 0.68]), (len(g.vertices), 1))

        factor = getattr(mat, "baseColorFactor", None) if mat is not None else None
        if factor is not None:
            f = np.asarray(factor, dtype=np.float64)
            if f.max() > 1.0:
                f = f / 255.0
            vcol = np.tile(f[:3], (len(g.vertices), 1))
        sampled = sample(tex, uv)
        if sampled is not None:
            vcol = sampled * (vcol if factor is not None else 1.0)

        emis = np.zeros(len(g.vertices), dtype=bool)
        if mat is not None and "LED" in str(getattr(mat, "name", "")):
            emis[:] = True
            led_points.append((g.vertices.copy(), g.centroid.copy()))

        pos.append(g.vertices.astype(np.float64))
        nrm.append(g.vertex_normals.astype(np.float64))
        col.append(np.clip(vcol, 0, 1))
        idx.append(g.faces.astype(np.int64) + base)
        emissive.append(emis)
        base += len(g.vertices)

    P = np.concatenate(pos)
    N = np.concatenate(nrm)
    C = np.concatenate(col)
    F = np.concatenate(idx)
    E = np.concatenate(emissive)
    return P, N, C, F, E, led_points


def normalise(P, N):
    """Centre on x/z, sit on the floor, scale the longest side to 1.0 (app units)."""
    mn, mx = P.min(0), P.max(0)
    c = (mn + mx) / 2
    P = P.copy()
    P[:, 0] -= c[0]
    P[:, 2] -= c[2]
    P[:, 1] -= mn[1]
    size = float(max(mx - mn))
    P /= size
    return P, N, size, np.array([c[0], mn[1], c[2]])


def decimate_with_colors(P, C, F, target):
    """Simplify the geometry, then take each new vertex' colour from the closest
    original vertex — that keeps the printed labels and the LED strip readable."""
    if len(F) <= target:
        return P, C, F

    import fast_simplification
    ratio = 1.0 - target / float(len(F))
    v, f = fast_simplification.simplify(
        P.astype(np.float32), F.astype(np.int32), target_reduction=ratio
    )
    mesh = trimesh.Trimesh(vertices=v.astype(np.float64), faces=f.astype(np.int64), process=True)
    V = np.asarray(mesh.vertices)
    Fc = np.asarray(mesh.faces)

    from scipy.spatial import cKDTree
    tree = cKDTree(P.astype(np.float32))
    _, nearest = tree.query(V.astype(np.float32), k=1)
    cols = C[nearest].copy()

    # the pearl indicator strip is a 4 mm band; a 12k-triangle budget smears its
    # bright print into the surrounding black bezel, so keep the band bright here
    band = (V[:, 2] > 0.372) & (V[:, 1] > 0.068) & (V[:, 1] < 0.118)
    cols[band] = np.array([0.90, 0.905, 0.885])
    return V, cols, Fc, np.asarray(mesh.vertex_normals)


def led_centres(offset, scale):
    """The nine indicator windows, from the model's own layout (spec.ts)."""
    out = []
    strip_z, strip_y = 5.80 + 0.26, 1.74 - 0.14
    for ident, n, _label, on in make_textures.LEDS:
        p = (np.array([make_textures.led_x(n), strip_y, strip_z]) - offset) / scale
        out.append({"id": ident, "on": bool(on),
                    "pos": [round(float(p[0]), 4), round(float(p[1]), 4), round(float(p[2]), 4)]})
    return out


def write_mdl1(P, N, C, F, path):
    vc = len(P)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as fh:
        fh.write(b"MDL1")
        fh.write(struct.pack("<3i", vc, F.size, 0))
        fh.write(P.astype("<f4").tobytes())
        fh.write(N.astype("<f4").tobytes())
        fh.write((np.clip(C, 0, 1) * 255).astype(np.uint8).tobytes())
        fh.write(F.astype("<i4").tobytes())
    return os.path.getsize(path)


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    glb = sys.argv[1]
    P, N, C, F, E, led_sets = collect(glb)
    print("collected", len(P), "verts", len(F), "tris")

    # LEDs glow: lift the emissive strip so it reads as lit
    if E.any():
        C[E] = np.clip(C[E] * 1.25 + 0.18, 0, 1)

    # the albedo of the real product is very dark; the phone renderer adds its own
    # light, so bake a gamma-lifted albedo or the housing reads as a black blob
    C = np.clip(C, 0, 1) ** 0.50

    P, N, size, offset = normalise(P, N)
    leds = led_centres(np.array([offset[0], offset[1], offset[2]]), size)
    print("led centres", [(l["id"], l["pos"]) for l in leds])

    P2, C2, F2, N2 = decimate_with_colors(P, C, F, TARGET_TRIS)
    print("decimated to", len(F2), "tris", len(P2), "verts")

    size_bytes = write_mdl1(P2, N2, C2, F2, OUT_MESH)
    print("wrote", OUT_MESH, size_bytes, "bytes")

    with open(OUT_LEDS, "w") as fh:
        json.dump({"leds": leds, "scale": size,
                   "bbox": {"min": P2.min(0).round(4).tolist(), "max": P2.max(0).round(4).tolist()}}, fh, indent=2)
    print("wrote", OUT_LEDS)


if __name__ == "__main__":
    main()
