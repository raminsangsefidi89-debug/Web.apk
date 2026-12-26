#!/usr/bin/env python3
"""Renders the shipped router mesh to the images used by the README.

Same maths as the Android renderer: rotated vertex normals for back-face culling,
a far-to-near painter's pass with a z-buffer, one directional light and a soft
contact shadow. Run:

    python3 tools/render_model.py

Needs numpy + pillow.
"""
import os
import struct
import sys

import numpy as np
from PIL import Image, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MESH = os.path.join(ROOT, "modem-glass/app/src/main/assets/modem_mesh.bin")
DOCS = os.path.join(ROOT, "modem-glass/docs")

BG = (9, 12, 17)


def load(path):
    d = open(path, "rb").read()
    vc, ic, _ = struct.unpack("<3i", d[4:16])
    o = 16
    P = np.frombuffer(d, dtype="<f4", count=vc * 3, offset=o).reshape(-1, 3).astype(np.float64)
    o += vc * 12
    N = np.frombuffer(d, dtype="<f4", count=vc * 3, offset=o).reshape(-1, 3).astype(np.float64)
    o += vc * 12
    C = np.frombuffer(d, dtype=np.uint8, count=vc * 3, offset=o).reshape(-1, 3)
    o += vc * 3
    I = np.frombuffer(d, dtype="<i4", count=ic, offset=o).reshape(-1, 3).copy()
    return P, N, C, I


def render(P, N, C, I, W, H, yaw=-0.45, pitch=0.28, fit=0.90, bg=BG, shadow=True, ss=2):
    cy, sy, cp, sp = np.cos(yaw), np.sin(yaw), np.cos(pitch), np.sin(pitch)
    R = np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
    V = P @ R.T
    NV = N @ R.T

    F = I.copy()
    Tn = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]])
    flip = np.einsum("ij,ij->i", Tn, NV[F[:, 0]] + NV[F[:, 1]] + NV[F[:, 2]]) < 0
    F[flip] = F[flip][:, ::-1]

    nz = (NV[F[:, 0], 2] + NV[F[:, 1], 2] + NV[F[:, 2], 2]) / 3.0
    keep = nz > 0.015

    L = np.array([-0.28, 0.66, 0.70])
    L /= np.linalg.norm(L)
    sh = np.clip(((NV[F[:, 0]] + NV[F[:, 1]] + NV[F[:, 2]]) / 3.0) @ L, 0, 1)

    mn, mx = V[:, :2].min(0), V[:, :2].max(0)
    ext = max(mx[0] - mn[0], (mx[1] - mn[1]) * W / H)
    sc = fit / ext
    Wp, Hp = W * ss, H * ss
    img = np.tile(np.array(bg, dtype=np.float64) / 255.0, (Hp, Wp, 1))
    zb = np.full((Hp, Wp), -1e9)
    cx = (mn[0] + mx[0]) / 2
    cyc = (mn[1] + mx[1]) / 2
    sx = ((V[:, 0] - cx) * sc + 0.5) * Wp
    syy = (0.5 - (V[:, 1] - cyc) * sc) * Hp
    col = C[F[:, 0]].astype(np.float64) / 255.0

    if shadow:
        gx0, gy0 = int(Wp * 0.16), int(Hp * 0.80)
        pad = 26 * ss
        pad_img = np.zeros((Hp, Wp), dtype=np.float64)
        pad_img[gy0:gy0 + pad, gx0:Wp - gx0] = 1.0

    for t in np.argsort(V[F, 2].mean(axis=1)):
        if not keep[t]:
            continue
        i0, i1, i2 = F[t]
        x0, y0 = sx[i0], syy[i0]
        x1, y1 = sx[i1], syy[i1]
        x2, y2 = sx[i2], syy[i2]
        xmin = int(max(0, np.floor(min(x0, x1, x2))))
        xmax = int(min(Wp - 1, np.ceil(max(x0, x1, x2))))
        ymin = int(max(0, np.floor(min(y0, y1, y2))))
        ymax = int(min(Hp - 1, np.ceil(max(y0, y1, y2))))
        if xmax < xmin or ymax < ymin:
            continue
        gx, gy = np.meshgrid(np.arange(xmin, xmax + 1), np.arange(ymin, ymax + 1))
        den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
        if abs(den) < 1e-9:
            continue
        a = ((y1 - y2) * (gx - x2) + (x2 - x1) * (gy - y2)) / den
        b = ((y2 - y0) * (gx - x2) + (x0 - x2) * (gy - y2)) / den
        c = 1 - a - b
        m = (a >= -1e-6) & (b >= -1e-6) & (c >= -1e-6)
        if not m.any():
            continue
        zc = V[i0, 2] * a + V[i1, 2] * b + V[i2, 2] * c
        base = np.clip(col[t] * (0.45 + 0.75 * sh[t]), 0, 1)
        sub = img[ymin:ymax + 1, xmin:xmax + 1]
        zs = zb[ymin:ymax + 1, xmin:xmax + 1]
        upd = m & (zc > zs)
        sub[upd] = base
        zs[upd] = zc[upd]

    if shadow:
        sh_img = Image.fromarray((pad_img * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(30 * ss))
        alpha = np.array(sh_img, dtype=np.float64) / 255.0 * 0.35
        mask = zb > -1e8
        alpha = np.where(mask, 0.0, alpha)
        img *= (1 - alpha[..., None] * 0.85)

    out = (np.clip(img, 0, 1) ** 0.95 * 255).astype(np.uint8)
    im = Image.fromarray(out).resize((W, H), Image.LANCZOS)
    return im


def main():
    P, N, C, I = load(MESH)
    os.makedirs(DOCS, exist_ok=True)

    card = render(P, N, C, I, 640, 540, yaw=-0.45, pitch=0.28, fit=0.88)
    card.save(os.path.join(DOCS, "3d-view.jpg"), quality=92)

    hero = render(P, N, C, I, 1200, 760, yaw=-0.50, pitch=0.26, fit=0.66)
    hero.save(os.path.join(DOCS, "3d-preview.png"))
    print("wrote docs/3d-view.jpg and docs/3d-preview.png")


if __name__ == "__main__":
    main()
