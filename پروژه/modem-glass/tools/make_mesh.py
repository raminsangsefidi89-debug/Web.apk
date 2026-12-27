#!/usr/bin/env python3
"""Generates the D-Link DSL-2640U style router mesh that ships in the APK.

Run from the project directory: python3 tools/make_mesh.py app/src/main/assets/modem_mesh.bin

Format (little endian):
    'MDL1' | int32 vCount | int32 iCount | int32 reserved
    float32 vCount*3 positions
    float32 vCount*3 normals
    uint8   vCount*3 colours (r,g,b)
    int32   iCount*3 indices
"""
import os
import struct
import sys

import numpy as np

PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DEFAULT_MESH = os.path.join(PROJECT_ROOT, "app/src/main/assets/modem_mesh.bin")

# ── palette (linear-ish sRGB bytes, the renderer only multiplies by a light term)
SHELL_TOP = (208, 214, 222)
SHELL_SIDE = (172, 180, 190)
SHELL_LOW = (104, 112, 122)
SHELL_HOT = (236, 240, 245)   # specular highlight band on the top shoulder
FASCIA = (26, 29, 34)
FASCIA_EDGE = (46, 51, 58)
VENT = (58, 64, 72)
PORT = (12, 14, 16)
PORT_LIP = (70, 76, 84)
ANT = (206, 212, 220)
ANT_TIP = (58, 63, 70)
FOOT = (34, 38, 44)
LOGO = (108, 116, 126)
LED_GREEN = (72, 226, 148)
LED_AMBER = (255, 179, 71)
LED_OFF = (52, 58, 64)


class Mesh:
    def __init__(self):
        self.v = []
        self.n = []
        self.c = []
        self.f = []

    def add(self, verts, normals, colour, faces=None, colours=None):
        base = len(self.v)
        verts = np.asarray(verts, dtype=np.float64)
        normals = np.asarray(normals, dtype=np.float64)
        self.v.extend(verts.tolist())
        self.n.extend(normals.tolist())
        if colours is None:
            self.c.extend([tuple(colour)] * len(verts))
        else:
            self.c.extend([tuple(int(x) for x in col) for col in colours])
        if faces is None:
            for i in range(0, len(verts), 3):
                self.f.append((base + i, base + i + 1, base + i + 2))
        else:
            for a, b, cc in faces:
                self.f.append((base + int(a), base + int(b), base + int(cc)))

    def stats(self):
        return len(self.v), len(self.f)


# ─────────────────────────────────────────────────────────── body shell
def _spow(base, e):
    return np.sign(base) * np.abs(base) ** e


def _se_point(U, V, a, b, c, e1, e2):
    x = a * _spow(np.cos(V), e1) * _spow(np.cos(U), e2)
    y = b * _spow(np.sin(V), e1)
    z = c * _spow(np.cos(V), e1) * _spow(np.sin(U), e2)
    return np.stack([x, y, z], axis=-1)


def superellipsoid(nu, nv, a, b, c, e1, e2):
    """Rounded-box shell. e→0 boxy, e→1 ellipsoid. Normals from parametric differences."""
    u = np.linspace(-np.pi, np.pi, nu, endpoint=False)
    v = np.linspace(-np.pi / 2, np.pi / 2, nv)
    U, V = np.meshgrid(u, v)

    P = _se_point(U, V, a, b, c, e1, e2)
    h = 1e-4
    Pu = (_se_point(U + h, V, a, b, c, e1, e2) - _se_point(U - h, V, a, b, c, e1, e2)) / (2 * h)
    Pv = (_se_point(U, V + h, a, b, c, e1, e2) - _se_point(U, V - h, a, b, c, e1, e2)) / (2 * h)
    N = np.cross(Pv, Pu)
    ln = np.linalg.norm(N, axis=-1, keepdims=True)
    ln[ln < 1e-12] = 1.0
    N = N / ln
    flip = np.einsum("ijk,ijk->ij", N, P) < 0
    N[flip] *= -1
    # the poles of the vertical direction are degenerate — reuse the neighbouring normal
    N[0] = N[1]
    N[-1] = N[-2]
    return P, N, U, V


def shell_colours(P):
    """Vertical gradient: bright shoulders, cool flanks, darker underside."""
    y = P[..., 1]
    span = y.max() - y.min()
    t = np.clip((y - y.min()) / span, 0, 1)  # 0 bottom → 1 top
    top = np.array(SHELL_TOP, dtype=np.float64)
    side = np.array(SHELL_SIDE, dtype=np.float64)
    low = np.array(SHELL_LOW, dtype=np.float64)
    hot = np.array(SHELL_HOT, dtype=np.float64)
    out = np.where(t[..., None] < 0.5,
                   low + (side - low) * (t[..., None] / 0.5),
                   side + (top - side) * ((t[..., None] - 0.5) / 0.5))
    # slight sheen where the shell turns from side to top
    band = np.exp(-((t - 0.78) / 0.10) ** 2)[..., None]
    out = out * (1 - 0.32 * band) + hot * (0.32 * band)
    return np.clip(out, 0, 255)


def build_body(mesh, nu=64, nv=38, a=0.50, b=0.265, c=0.360, e1=0.34, e2=0.30):
    P, N, U, V = superellipsoid(nu, nv, a, b, c, e1, e2)
    col = shell_colours(P)
    rows, cols = P.shape[0], P.shape[1]
    flat_p = P.reshape(-1, 3)
    flat_n = N.reshape(-1, 3)
    flat_c = col.reshape(-1, 3)
    faces = []
    for i in range(rows - 1):
        for j in range(cols):
            j2 = (j + 1) % cols
            p0 = i * cols + j
            p1 = i * cols + j2
            p2 = (i + 1) * cols + j2
            p3 = (i + 1) * cols + j
            faces.append((p0, p1, p2))
            faces.append((p0, p2, p3))
    mesh.add(flat_p, flat_n, None, faces=faces, colours=flat_c)
    return P


def build_fascia(mesh, nu=64, nv=38, a=0.50, b=0.265, c=0.360, e1=0.34, e2=0.30,
                 y_lo=-0.095, y_hi=0.095, z_min=0.15):
    """Dark band wrapped over the true front of the shell (offset along the normal)."""
    P, N, U, V = superellipsoid(nu, nv, a, b, c, e1, e2)
    rows, cols = P.shape[0], P.shape[1]
    off = 0.006
    Q = P + N * off
    keep_v = (Q[..., 1] > y_lo) & (Q[..., 1] < y_hi) & (Q[..., 2] > z_min)
    verts, normals, colours, index = [], [], [], {}
    for i in range(rows - 1):
        for j in range(cols):
            j2 = (j + 1) % cols
            quad = [(i, j), (i, j2), (i + 1, j2), (i + 1, j)]
            if not all(keep_v[q] for q in quad):
                continue
            ids = []
            for (ii, jj) in quad:
                key = (ii, jj)
                if key not in index:
                    index[key] = len(verts)
                    verts.append(Q[ii, jj])
                    normals.append(N[ii, jj])
                    # subtle top/bottom edge lightening of the fascia
                    edge = min(abs(Q[ii, jj, 1] - y_lo), abs(Q[ii, jj, 1] - y_hi))
                    colours.append(FASCIA_EDGE if edge < 0.012 else FASCIA)
                ids.append(index[key])
            mesh.add(np.array([verts[ids[0]], verts[ids[1]], verts[ids[2]]]),
                     np.array([normals[ids[0]], normals[ids[1]], normals[ids[2]]]),
                     None, colours=[colours[ids[0]], colours[ids[1]], colours[ids[2]]])
            mesh.add(np.array([verts[ids[0]], verts[ids[2]], verts[ids[3]]]),
                     np.array([normals[ids[0]], normals[ids[2]], normals[ids[3]]]),
                     None, colours=[colours[ids[0]], colours[ids[2]], colours[ids[3]]])


# ─────────────────────────────────────────────────────────── helpers
def quad(mesh, p0, p1, p2, p3, colour, normal=None):
    p0, p1, p2, p3 = map(lambda p: np.array(p, dtype=np.float64), (p0, p1, p2, p3))
    if normal is None:
        n = np.cross(p1 - p0, p2 - p0)
        ln = np.linalg.norm(n)
        n = n / ln if ln else np.array([0.0, 1.0, 0.0])
    else:
        n = np.array(normal, dtype=np.float64)
        n /= np.linalg.norm(n)
    mesh.add(np.array([p0, p1, p2, p3]), np.array([n, n, n, n]), colour,
             faces=[(0, 1, 2), (0, 2, 3)])


def box(mesh, centre, size, colour, normal_up=False):
    cx, cy, cz = centre
    sx, sy, sz = (s / 2 for s in size)
    x0, x1 = cx - sx, cx + sx
    y0, y1 = cy - sy, cy + sy
    z0, z1 = cz - sz, cz + sz
    quad(mesh, (x0, y1, z0), (x1, y1, z0), (x1, y1, z1), (x0, y1, z1), colour, (0, 1, 0))
    quad(mesh, (x0, y0, z1), (x1, y0, z1), (x1, y0, z0), (x0, y0, z0), colour, (0, -1, 0))
    quad(mesh, (x0, y0, z1), (x0, y1, z1), (x1, y1, z1), (x1, y0, z1), colour, (0, 0, 1))
    quad(mesh, (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z0), colour, (0, 0, -1))
    quad(mesh, (x1, y0, z1), (x1, y1, z1), (x1, y1, z0), (x1, y0, z0), colour, (1, 0, 0))
    quad(mesh, (x0, y0, z0), (x0, y1, z0), (x0, y1, z1), (x0, y0, z1), colour, (-1, 0, 0))


def cylinder(mesh, base, tip, r0, r1, colour, segments=14, tip_colour=None, tilt_normals=False):
    base = np.array(base, dtype=np.float64)
    tip = np.array(tip, dtype=np.float64)
    axis = tip - base
    h = np.linalg.norm(axis)
    axis = axis / h
    helper = np.array([1.0, 0.0, 0.0]) if abs(axis[0]) < 0.9 else np.array([0.0, 0.0, 1.0])
    ex = np.cross(axis, helper)
    ex /= np.linalg.norm(ex)
    ey = np.cross(axis, ex)
    verts, normals, colours = [], [], []
    for i in range(segments + 1):
        t = i / segments * 2 * np.pi
        radial = np.cos(t) * ex + np.sin(t) * ey
        verts.append(base + radial * r0)
        normals.append(radial)
        colours.append(colour)
        verts.append(tip + radial * r1)
        normals.append(radial)
        colours.append(colour)
    faces = []
    for i in range(segments):
        a0 = 2 * i
        b0 = 2 * i + 1
        a1 = 2 * (i + 1)
        b1 = 2 * (i + 1) + 1
        faces.append((a0, a1, b1))
        faces.append((a0, b1, b0))
    mesh.add(np.array(verts), np.array(normals), None, faces=faces, colours=colours)
    # caps
    cap_col = tip_colour if tip_colour else colour
    mesh.add(np.array([tip, tip + ex * r1, tip + ey * r1]), np.array([axis] * 3), cap_col)
    mesh.add(np.array([tip, tip + ey * r1, tip - ex * r1]), np.array([axis] * 3), cap_col)
    mesh.add(np.array([tip, tip - ex * r1, tip - ey * r1]), np.array([axis] * 3), cap_col)
    mesh.add(np.array([tip, tip - ey * r1, tip + ex * r1]), np.array([axis] * 3), cap_col)


# ─────────────────────────────────────────────────────────── details
def build_details(mesh):
    # ---- top vent slots
    for k in range(7):
        z = -0.09 + k * 0.045
        quad(mesh,
             (-0.235, 0.2695, z), (-0.115, 0.2695, z),
             (-0.115, 0.2695, z + 0.019), (-0.235, 0.2695, z + 0.019),
             VENT, (0, 1, 0))
    # ---- logo plate + wordmark bar on the top right
    quad(mesh, (0.10, 0.2692, -0.10), (0.30, 0.2692, -0.10),
         (0.30, 0.2692, 0.02), (0.10, 0.2692, 0.02), (196, 202, 210), (0, 1, 0))
    quad(mesh, (0.145, 0.2705, -0.055), (0.255, 0.2705, -0.055),
         (0.255, 0.2705, -0.025), (0.145, 0.2705, -0.025), LOGO, (0, 1, 0))

    # ---- front status LEDs (green, one amber power)
    led_x = [-0.30, -0.21, -0.12, -0.03, 0.06, 0.15]
    for i, x in enumerate(led_x):
        colour = LED_AMBER if i == 0 else LED_GREEN
        quad(mesh, (x, 0.028, 0.3718), (x + 0.042, 0.028, 0.3718),
             (x + 0.042, 0.062, 0.3718), (x, 0.062, 0.3718), colour, (0, 0, 1))
        # dark bezel under each LED
        quad(mesh, (x - 0.004, 0.024, 0.3712), (x + 0.046, 0.024, 0.3712),
             (x + 0.046, 0.066, 0.3712), (x - 0.004, 0.066, 0.3712), LED_OFF, (0, 0, 1))

    # ---- WPS button on the front right
    quad(mesh, (0.26, -0.02, 0.3722), (0.34, -0.02, 0.3722),
         (0.34, 0.028, 0.3722), (0.26, 0.028, 0.3722), (150, 158, 168), (0, 0, 1))

    # ---- rear ports
    y_port = -0.02
    for i, x in enumerate([-0.30, -0.18, -0.06, 0.06]):
        quad(mesh, (x - 0.045, y_port - 0.038, -0.3655), (x + 0.045, y_port - 0.038, -0.3655),
             (x + 0.045, y_port + 0.038, -0.3655), (x - 0.045, y_port + 0.038, -0.3655),
             PORT_LIP, (0, 0, -1))
        quad(mesh, (x - 0.036, y_port - 0.030, -0.3662), (x + 0.036, y_port - 0.030, -0.3662),
             (x + 0.036, y_port + 0.030, -0.3662), (x - 0.036, y_port + 0.030, -0.3662),
             PORT, (0, 0, -1))
    # DSL (RJ11) + power jack
    for x, w in ((-0.42, 0.05), (0.30, 0.058)):
        quad(mesh, (x - w / 2, y_port - 0.026, -0.3655), (x + w / 2, y_port - 0.026, -0.3655),
             (x + w / 2, y_port + 0.026, -0.3655), (x - w / 2, y_port + 0.026, -0.3655),
             PORT, (0, 0, -1))

    # ---- antennas
    for sx in (-0.285, 0.285):
        cylinder(mesh, (sx, 0.16, -0.300), (sx * 1.06, 0.60, -0.360), 0.040, 0.028,
                 ANT, segments=16, tip_colour=ANT_TIP)
        cylinder(mesh, (sx, 0.215, -0.312), (sx, 0.150, -0.298), 0.048, 0.048,
                 (150, 157, 166), segments=16)

    # ---- feet
    for sx in (-0.34, 0.34):
        for sz in (-0.20, 0.20):
            box(mesh, (sx, -0.272, sz), (0.13, 0.03, 0.10), FOOT)


def main(path):
    mesh = Mesh()
    build_body(mesh)
    build_fascia(mesh)
    build_details(mesh)
    V = np.array(mesh.v)
    N = np.array(mesh.n, dtype=np.float64)
    C = np.array(mesh.c, dtype=np.uint8)
    F = np.array(mesh.f, dtype=np.int32)

    # make the winding agree with the (outward) baked normals
    raw = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]])
    agree = np.einsum("ij,ij->i", raw, N[F[:, 0]] + N[F[:, 1]] + N[F[:, 2]])
    if agree.mean() < 0:
        F = F[:, ::-1].copy()

    ln = np.linalg.norm(N, axis=1, keepdims=True)
    ln[ln == 0] = 1.0
    N = N / ln

    # centre the model on x/z, sit it on y = 0, normalise to ±0.5 footprint
    mn = V.min(axis=0)
    mx = V.max(axis=0)
    centre = np.array([(mn[0] + mx[0]) / 2, mn[1], (mn[2] + mx[2]) / 2])
    V = V - centre
    scale = 1.0 / max(mx[0] - mn[0], mx[2] - mn[2])
    V = V * scale

    payload = b"MDL1" + struct.pack("<3i", len(V), len(F) * 3, 0)
    payload += np.asarray(V, dtype="<f4").tobytes()
    payload += np.asarray(N, dtype="<f4").tobytes()
    payload += C.tobytes()
    payload += F.astype("<i4").tobytes()
    with open(path, "wb") as fh:
        fh.write(payload)
    print(f"{path}: {len(V)} verts, {len(F)} tris, {len(payload)} bytes")
    print("bbox", V.min(axis=0).round(3), V.max(axis=0).round(3))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1
         else DEFAULT_MESH)
