#!/usr/bin/env python3
"""Renders the shipped modem mesh into a seamless motion-graphics loop (WebM).

Same geometry as the Android live renderer — nothing about the model changes — but
the frames are ray-shaded here once and played back on phones whose GPU cannot keep
up with the live 3D view.

    python3 tools/make_motion.py            # writes modem-glass/app/src/main/assets/modem_motion.webm

Needs numpy, pillow and imageio-ffmpeg (which ships the ffmpeg binary with libvpx).
"""
import os
import struct
import subprocess
import tempfile

import numpy as np
from PIL import Image, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MESH = os.path.join(ROOT, "modem-glass/app/src/main/assets/modem_mesh.bin")
OUT = os.path.join(ROOT, "modem-glass/app/src/main/assets/modem_motion.webm")

W, H = 960, 600
SS = 2                      # supersampling factor
FPS = 30
FRAMES = 150                # 5 s, seamless

# LED strip on the front fascia, read straight out of the mesh (same numbers as the app)
LEDS = [(x, 0.3286, 0.3754, (255, 176, 84)) for x in (-0.2989,)] + [
    (x, 0.3286, 0.3754, (86, 236, 172)) for x in (
        -0.2099, -0.1643, -0.1208, -0.0752, -0.0317,
        0.0139, 0.0574, 0.1029, 0.1465, 0.1920
    )
]


def led_intensity(i, t):
    """A soft data pulse that runs along the strip and loops cleanly."""
    base = 0.72 + 0.28 * np.sin(2 * np.pi * (t * 2 + i * 0.08))
    pulse = np.exp(-((((t * 1.0) - i * 0.055) % 1.0) - 0.5) ** 2 / 0.004)
    return float(np.clip(base * 0.7 + pulse, 0.18, 1.35))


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


def unit(v):
    return v / np.linalg.norm(v)


L_KEY = unit(np.array([-0.42, 0.74, 0.62]))
L_FILL = unit(np.array([0.72, 0.10, 0.55]))
L_RIM = unit(np.array([0.15, 0.35, -0.92]))
H_KEY = unit(L_KEY + np.array([0.0, 0.0, 1.0]))
H_FILL = unit(L_FILL + np.array([0.0, 0.0, 1.0]))


def background(Wp, Hp):
    """Dark studio gradient with a cool pool of light behind the product."""
    ys = np.linspace(0, 1, Hp)[:, None]
    xs = np.linspace(0, 1, Wp)[None, :]
    top = np.array([13, 17, 24], dtype=np.float64)
    bot = np.array([4, 6, 9], dtype=np.float64)
    img = top[None, None, :] * (1 - ys[..., None]) + bot[None, None, :] * ys[..., None]
    img = np.repeat(img, Wp, axis=1)
    cx, cy, rad = 0.46, 0.34, 0.62
    d = np.sqrt(((xs - cx) * 1.05) ** 2 + ((ys - cy) * 0.85) ** 2) / rad
    glow = np.clip(1 - d, 0, 1) ** 2.1
    img += glow[..., None] * np.array([26, 44, 68], dtype=np.float64)
    # wide cool rim from the right
    d2 = np.sqrt(((xs - 0.95) ** 2 + (ys - 0.55) ** 2)) / 0.75
    g2 = np.clip(1 - d2, 0, 1) ** 3
    img += g2[..., None] * np.array([10, 18, 28], dtype=np.float64)
    return img / 255.0


def shade_vertices(NV, base, cam_z):
    """Per-vertex colour: soft key, fill, fresnel rim, two speculars, gentle AO."""
    diff = np.clip(NV @ L_KEY, 0, 1)
    fill = np.clip(NV @ L_FILL, 0, 1)
    rim = np.clip(NV @ L_RIM, 0, 1)
    fres = (1.0 - np.clip(np.abs(NV[:, 2]), 0, 1)) ** 2.2
    spec = np.clip(NV @ H_KEY, 0, 1) ** 64
    spec2 = np.clip(NV @ H_FILL, 0, 1) ** 24
    env = np.clip(NV[:, 1] * 0.5 + 0.5, 0, 1) ** 1.2

    lum = base.mean(axis=1)
    key = 0.26 + 0.86 * diff
    vertical = 0.80 + 0.24 * np.clip(NV[:, 1], 0, 1)
    col = base * (key * vertical)[:, None]
    col += base * fill[:, None] * 0.20
    col += (env[:, None] ** 0.9) * (0.09 * (0.3 + 0.7 * lum))[:, None] * np.array([0.55, 0.75, 1.0])
    col += fres[:, None] * 0.42 * np.array([0.42, 0.66, 1.00])
    col += rim[:, None] * 0.05
    col += spec[:, None] * 1.05
    col += spec2[:, None] * 0.30
    return np.clip(col, 0, 1)


def render_frame(P, N, C, I, t, W=W, H=H, ss=SS):
    yaw = -0.62 + 2 * np.pi * t
    pitch = 0.30 + 0.045 * np.sin(2 * np.pi * t)
    dist = 2.62
    cy, sy = np.cos(yaw), np.sin(yaw)
    cp, sp = np.cos(pitch), np.sin(pitch)
    R = np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])

    ctr = (P.min(0) + P.max(0)) / 2.0
    V = (P - ctr) @ R.T
    NV = N @ R.T

    Wp, Hp = W * ss, H * ss
    # perspective fit: project with focal 1, then scale the projected box into the frame
    Vz = V[:, 2]
    inv = 1.0 / np.maximum(dist - Vz, 0.15)
    nx = V[:, 0] * inv
    ny = -V[:, 1] * inv
    span_x = max(nx.max() - nx.min(), 1e-4)
    span_y = max(ny.max() - ny.min(), 1e-4)
    focal = min(Wp * 0.86 / span_x, Hp * 0.74 / span_y)
    cx_fit = (nx.max() + nx.min()) / 2
    cy_fit = (ny.max() + ny.min()) / 2
    px = (nx - cx_fit) * focal + Wp / 2
    py = (ny - cy_fit) * focal + Hp * 0.44
    pz = dist - Vz

    F = I.copy()
    Tn = np.cross(V[F[:, 1]] - V[F[:, 0]], V[F[:, 2]] - V[F[:, 0]])
    flip = np.einsum("ij,ij->i", Tn, NV[F[:, 0]] + NV[F[:, 1]] + NV[F[:, 2]]) < 0
    F[flip] = F[flip][:, ::-1]

    nz = (NV[F[:, 0], 2] + NV[F[:, 1], 2] + NV[F[:, 2], 2]) / 3.0
    keep = nz > 0.015

    vcol = shade_vertices(NV, C.astype(np.float64) / 255.0, dist)

    img = background(Wp, Hp)
    zb = np.full((Hp, Wp), -1e9)

    sx, sy2 = px, py
    depth_tri = (pz[F[:, 0]] + pz[F[:, 1]] + pz[F[:, 2]]) / 3.0
    order = np.argsort(-depth_tri)
    for t_i in order:
        if not keep[t_i]:
            continue
        i0, i1, i2 = F[t_i]
        x0, y0, x1, y1, x2, y2 = sx[i0], sy2[i0], sx[i1], sy2[i1], sx[i2], sy2[i2]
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
        zc = 1.0 / (a / pz[i0] + b / pz[i1] + c / pz[i2] + 1e-9)
        sub = img[ymin:ymax + 1, xmin:xmax + 1]
        zs = zb[ymin:ymax + 1, xmin:xmax + 1]
        upd = m & (zc > zs)
        if not upd.any():
            continue
        col = (vcol[i0][None, None, :] * a[..., None] +
               vcol[i1][None, None, :] * b[..., None] +
               vcol[i2][None, None, :] * c[..., None])
        sub[upd] = col[upd]
        zs[upd] = zc[upd]

    mask = zb > -1e8

    # soft contact shadow under the body
    sh = np.zeros((Hp, Wp))
    ybase = Hp * 0.845
    yy = np.arange(Hp)[:, None]
    xx = np.arange(Wp)[None, :]
    sh = np.exp(-(((xx - Wp * 0.5) / (Wp * 0.30)) ** 2 + ((yy - ybase) / (Hp * 0.045)) ** 2))
    sh = np.array(Image.fromarray((sh * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(12 * ss)),
                  dtype=np.float64) / 255.0
    img *= (1 - sh * np.where(mask, 0.18, 0.75))[..., None]

    # glass floor: mirrored, blurred, dimmed copy below the model's base line
    horizon = int(Hp * 0.845)
    top_h = min(horizon, Hp - horizon)
    if top_h > 8:
        src = img[horizon - top_h:horizon][::-1]
        blurred = Image.fromarray((np.clip(src, 0, 1) * 255).astype(np.uint8)).filter(
            ImageFilter.GaussianBlur(5 * ss))
        srcf = np.asarray(blurred, dtype=np.float64) / 255.0
        fade = (np.clip(1 - np.arange(top_h) / (top_h * 0.92), 0, 1) * 0.34)[:, None, None]
        region = img[horizon:horizon + top_h]
        img[horizon:horizon + top_h] = region * (1 - fade) + srcf * fade

    # LED bloom
    led_layer = np.zeros((Hp, Wp))
    led_rgb = np.zeros((Hp, Wp, 3))
    for li, (lx, ly, lz, rgb) in enumerate(LEDS):
        p = np.array([lx, ly, lz]) - ctr
        vv = R @ p
        invz = 1.0 / max(dist - vv[2], 0.15)
        sxp = (vv[0] * invz - cx_fit) * focal + Wp / 2
        syp = (-vv[1] * invz - cy_fit) * focal + Hp * 0.44
        if vv[2] < -0.2:
            continue
        r = 5.5 * ss
        x0 = int(max(0, sxp - r * 4)); x1 = int(min(Wp - 1, sxp + r * 4))
        y0 = int(max(0, syp - r * 4)); y1 = int(min(Hp - 1, syp + r * 4))
        if x1 <= x0 or y1 <= y0:
            continue
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1), np.arange(y0, y1 + 1))
        dd = np.sqrt((gx - sxp) ** 2 + (gy - syp) ** 2) / r
        spot = np.clip(1 - dd, 0, 1) ** 2.4
        amp = led_intensity(li, t)
        led_layer[y0:y1 + 1, x0:x1 + 1] += spot * amp
        led_rgb[y0:y1 + 1, x0:x1 + 1] += (spot * amp)[..., None] * (np.array(rgb) / 255.0)
    led_layer = np.clip(led_layer, 0, 1)
    img += led_rgb * 1.35

    # soft stage glow under the product
    stage = np.exp(-(((xx - Wp * 0.5) / (Wp * 0.34)) ** 2 + ((yy - Hp * 0.83) / (Hp * 0.10)) ** 2))
    img += stage[..., None] * np.array([0.05, 0.10, 0.17])

    # slow diagonal light sweep across the backdrop (the "motion" in the motion graphic)
    ang = 2 * np.pi * t
    streak_x = Wp * (0.5 + 0.42 * np.sin(ang))
    band = np.exp(-((xx - streak_x) / (Wp * 0.16)) ** 2) * np.clip(1 - np.abs(yy - Hp * 0.42) / (Hp * 0.9), 0, 1)
    img += (band * 0.055)[..., None] * np.array([0.55, 0.75, 1.0])

    # vignette + slight filmic curve
    vx = (xx - Wp / 2) / (Wp / 2)
    vy = (yy - Hp / 2) / (Hp / 2)
    vig = np.clip(1 - 0.42 * (vx ** 2 + vy ** 2), 0, 1)
    img *= vig[..., None]
    img = np.clip(img, 0, 1) ** 0.92

    out = (img * 255).astype(np.uint8)
    im = Image.fromarray(out).resize((W, H), Image.LANCZOS)
    return im


def main():
    P, N, C, I = load(MESH)
    tmp = tempfile.mkdtemp(prefix="motion_")
    print("frames ->", tmp)
    for f in range(FRAMES):
        im = render_frame(P, N, C, I, f / FRAMES)
        im.save(os.path.join(tmp, f"f{f:04d}.png"))
        if f == 0:
            im.save(os.path.join(ROOT, "modem-glass/app/src/main/assets/modem_poster.jpg"), quality=92)
        if f % 10 == 0:
            print("frame", f, flush=True)

    ff = None
    try:
        import imageio_ffmpeg
        ff = imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        ff = "ffmpeg"

    cmd = [
        ff, "-y", "-framerate", str(FPS), "-i", os.path.join(tmp, "f%04d.png"),
        "-c:v", "libvpx-vp9", "-b:v", "0", "-crf", "32",
        "-pix_fmt", "yuv420p", "-row-mt", "1", "-tile-columns", "2",
        "-an", "-movflags", "+faststart", OUT,
    ]
    print(" ".join(cmd))
    subprocess.run(cmd, check=True)
    print("wrote", OUT, os.path.getsize(OUT), "bytes")


if __name__ == "__main__":
    main()
