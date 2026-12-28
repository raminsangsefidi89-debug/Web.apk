#!/usr/bin/env python3
"""Renders the D-Link DSL-2640U glTF into the app's motion-graphic loop.

A slow cinematic orbit (yaw + dolly + tilt, all periodic so the loop has no seam)
with per-pixel base-colour textures, studio key/fill/rim lighting, a glass floor with
reflection and contact shadow, blooming indicator windows and a light sweep.

    python3 tools/make_motion.py path/to/model.glb [--still 0.0 out.png]

Writes:
    پروژه/modem-glass/app/src/main/assets/modem_motion.webm
    پروژه/modem-glass/app/src/main/assets/modem_poster.jpg

Needs numpy, pillow, trimesh, imageio-ffmpeg.
"""
import os
import subprocess
import sys
import tempfile

import numpy as np
import trimesh
from PIL import Image, ImageFilter

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_textures  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSETS = os.path.join(ROOT, "پروژه/modem-glass/app/src/main/assets")
OUT_WEBM = os.path.join(ASSETS, "modem_motion.webm")
OUT_POSTER = os.path.join(ASSETS, "modem_poster.jpg")
OUT_POSTER_PNG = os.path.join(ASSETS, "modem_poster.png")

W, H = 960, 600
SS = 2
FPS = int(os.environ.get("MM_FPS", "24"))
FRAMES = int(os.environ.get("MM_FRAMES", "240"))    # 10 s loop at 24 fps
# no background at all: the clip is rendered with a real alpha channel so the app can
# lay it over its own glass gradient
TRANSPARENT = os.environ.get("MM_TRANSPARENT", "1") == "1"
TITLE_BIG = "DSL-2640U"
TITLE_SMALL = os.environ.get("MM_TITLE_SMALL", "D-Link")
FONT_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

BG_TOP = np.array([15, 19, 26], dtype=np.float64)
BG_BOT = np.array([3, 4, 6], dtype=np.float64)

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

KEY = np.array([-0.45, 0.72, 0.53]); KEY /= np.linalg.norm(KEY)
FILL = np.array([0.68, 0.22, 0.50]); FILL /= np.linalg.norm(FILL)
RIM = np.array([0.05, 0.42, -0.91]); RIM /= np.linalg.norm(RIM)
HALF = KEY + np.array([0.0, 0.0, 1.0]); HALF /= np.linalg.norm(HALF)


class Surface:
    def __init__(self, name, tex, base, rough, metal, emissive, emissive_map=None):
        self.name = name
        self.tex = tex
        self.base = base
        self.rough = rough
        self.metal = metal
        self.emissive = emissive
        self.emissive_map = emissive_map
        self.additive = emissive_map is not None


def build(glb):
    scene = trimesh.load(glb, force="scene")
    verts, norms, uvs, faces, tri_mat = [], [], [], [], []
    surfaces, by_key, base_index = [], {}, 0

    for node in scene.graph.nodes_geometry:
        T, name = scene.graph[node]
        g = scene.geometry[name]
        mat = getattr(getattr(g, "visual", None), "material", None)
        mname = str(getattr(mat, "name", "") or "default")
        if mname not in ALLOW or len(g.faces) == 0:
            continue
        g = g.copy()
        g.apply_transform(T)
        if mname in ("Bezel_GlossBlack_PearlStrip", "LED_Emission"):
            # the bezel sits 1.5 mm behind the front lip, which hides the printed
            # strip at any useful camera elevation — bring it flush to the front face
            # (the LED window plane a hair further out so the two never z-fight)
            g.vertices[:, 2] += 0.32 if mname == "LED_Emission" else 0.26

        if mname not in by_key:
            f = getattr(mat, "baseColorFactor", None)
            base = np.array([0.55, 0.58, 0.60])
            if f is not None:
                f = np.asarray(f, dtype=np.float64)
                base = (f[:3] / 255.0) if f.max() > 1.0 else f[:3]
            rough = float(getattr(mat, "roughnessFactor", 0.55) or 0.55)
            metal = float(getattr(mat, "metallicFactor", 0.0) or 0.0)
            by_key[mname] = len(surfaces)
            surfaces.append(Surface(
                mname,
                make_textures.texture_for(mname),
                base, rough, metal,
                1.0 if "LED" in mname else 0.0,
                make_textures.emissive_for(mname),
            ))
        sid = by_key[mname]

        uv = getattr(g.visual, "uv", None)
        if uv is None:
            uv = np.zeros((len(g.vertices), 2))
        verts.append(np.asarray(g.vertices, dtype=np.float64))
        norms.append(np.asarray(g.vertex_normals, dtype=np.float64))
        uvs.append(np.asarray(uv, dtype=np.float64))
        faces.append(np.asarray(g.faces, dtype=np.int64) + base_index)
        tri_mat.append(np.full(len(g.faces), sid, dtype=np.int32))
        base_index += len(g.vertices)

    P = np.concatenate(verts)
    N = np.concatenate(norms)
    UV = np.concatenate(uvs)
    F = np.concatenate(faces)
    M = np.concatenate(tri_mat)

    mn, mx = P.min(0), P.max(0)
    ctr = np.array([(mn[0] + mx[0]) / 2, mn[1], (mn[2] + mx[2]) / 2])
    scale = float(max(mx - mn))
    P = (P - ctr) / scale

    # indicator windows, straight from the model's own layout
    strip_z, strip_y = 5.80 + 0.32, 1.74 - 0.14
    leds = []
    for ident, n, _label, on in make_textures.LEDS:
        x = make_textures.led_x(n)
        p = (np.array([x, strip_y, strip_z]) - ctr) / scale
        leds.append((p, on, ident))
    return P, N, UV, F, M, surfaces, leds


def background(Wp, Hp):
    ys = np.linspace(0, 1, Hp)[:, None, None]
    img = BG_TOP[None, None, :] * (1 - ys) + BG_BOT[None, None, :] * ys
    img = np.repeat(img, Wp, axis=1)
    xs = np.linspace(0, 1, Wp)[None, :]
    yy = np.linspace(0, 1, Hp)[:, None]
    d = np.sqrt((xs - 0.46) ** 2 + ((yy - 0.34) * 0.92) ** 2) / 0.60
    img = img + (np.clip(1 - d, 0, 1) ** 2.4)[..., None] * np.array([26, 44, 68])
    return img / 255.0


def sample_bilinear(tex, u, v):
    th, tw, _ = tex.shape
    fx = np.mod(u, 1.0) * (tw - 1)
    fy = np.mod(v, 1.0) * (th - 1)
    x0 = np.clip(fx.astype(int), 0, tw - 2)
    y0 = np.clip(fy.astype(int), 0, th - 2)
    dx = (fx - x0)[..., None]
    dy = (fy - y0)[..., None]
    c00 = tex[y0, x0]
    c10 = tex[y0, x0 + 1]
    c01 = tex[y0 + 1, x0]
    c11 = tex[y0 + 1, x0 + 1]
    top = c00 * (1 - dx) + c10 * dx
    bot = c01 * (1 - dx) + c11 * dx
    return top * (1 - dy) + bot * dy


def look_at(pos, target, up=(0.0, 1.0, 0.0)):
    pos = np.asarray(pos, dtype=np.float64)
    target = np.asarray(target, dtype=np.float64)
    fwd = target - pos
    fwd /= np.linalg.norm(fwd)
    right = np.cross(fwd, np.asarray(up, dtype=np.float64))
    right /= np.linalg.norm(right)
    upv = np.cross(right, fwd)
    return pos, right, upv, fwd


def project(P, cam, Wp, Hp, fov_deg):
    pos, right, upv, fwd = cam
    d = P - pos
    zc = np.maximum(d @ fwd, 1e-3)
    f = (Hp * 0.5) / np.tan(np.radians(fov_deg) * 0.5)
    return Wp * 0.5 + f * (d @ right) / zc, Hp * 0.5 - f * (d @ upv) / zc, zc


TARGET = np.array([0.0, 0.265, 0.0])
FOV = 30.0


def camera_path(t):
    """One slow sway + a small dolly, all from harmonics so frame 0 == frame N."""
    th = 2 * np.pi * t
    # one slow sway per loop: the front of the modem never leaves the camera, and
    # because it is a harmonic of t frame 0 and the last frame still match exactly
    yaw = -0.35 + 1.02 * np.sin(th)
    pitch = 0.200 + 0.050 * np.sin(th + 1.1) + 0.016 * np.sin(2 * th)
    dist = 2.26 + 0.09 * np.cos(th)
    if os.environ.get("MM_YAW"):
        yaw = float(os.environ["MM_YAW"])
    if os.environ.get("MM_PITCH"):
        pitch = float(os.environ["MM_PITCH"])
    if os.environ.get("MM_DIST"):
        dist = float(os.environ["MM_DIST"])
    target = TARGET
    if os.environ.get("MM_TARGET"):
        target = np.array([float(v) for v in os.environ["MM_TARGET"].split(",")])
    pos = target + dist * np.array([np.sin(yaw) * np.cos(pitch), np.sin(pitch), np.cos(yaw) * np.cos(pitch)])
    if os.environ.get("MM_POS"):
        pos = np.array([float(v) for v in os.environ["MM_POS"].split(",")])
    return look_at(pos, target), dist


def title_layer(Wp, Hp, t):
    """The model name, drawn big and *behind* the modem (occluded by the mesh).

    It parallaxes a little against the camera so it reads as depth, not as a caption.
    """
    try:
        from PIL import ImageDraw, ImageFont
        big = ImageFont.truetype(FONT_BOLD, int(Hp * 0.185))
        small = ImageFont.truetype(FONT_BOLD, int(Hp * 0.055))
    except Exception:
        return None
    layer = Image.new("L", (Wp, Hp), 0)
    d = ImageDraw.Draw(layer)
    shift = -0.055 * Wp * np.sin(2 * np.pi * t)
    d.text((Wp * 0.5 + shift, Hp * 0.545), TITLE_BIG, font=big, fill=255, anchor="mm")
    d.text((Wp * 0.5 + shift * 1.9, Hp * 0.315), TITLE_SMALL, font=small, fill=190, anchor="mm")
    layer = layer.filter(ImageFilter.GaussianBlur(1.2))
    return np.asarray(layer, dtype=np.float64) / 255.0


def render(P, N, UV, F, M, surfaces, leds, t, Wout=W, Hout=H, ss=SS):
    cam, dist = camera_path(t)
    fov = float(os.environ.get("MM_FOV", FOV))
    Wp, Hp = Wout * ss, Hout * ss
    px, py, pz = project(P, cam, Wp, Hp, fov)

    _, right, upv, fwd = cam
    NV = N @ np.stack([right, upv, fwd], axis=1)
    vn = (NV[F[:, 0]] + NV[F[:, 1]] + NV[F[:, 2]]) / 3.0
    vn /= np.maximum(np.linalg.norm(vn, axis=1, keepdims=True), 1e-6)
    keep = np.abs(vn[:, 2]) > 0.004
    vn = np.where(vn[:, 2:3] < 0, -vn, vn)

    # the bezel / indicator plane is pushed a hair proud of the front lip so the
    # printing stays visible; from behind that sliver would peek around the body,
    # so hide the two decal surfaces whenever the front faces away
    # fwd points from the camera into the scene: fwd[2] < 0 means the camera is on the
    # front (LED) side. Only when it swings round to the back must the proud decal
    # plane be dropped, otherwise it peeks around the silhouette.
    _, _, _, bwd = cam
    if bwd[2] > -0.10:
        for si, sf in enumerate(surfaces):
            if sf.name in ("Bezel_GlossBlack_PearlStrip", "LED_Emission"):
                keep[M == si] = False

    diff = np.clip(vn @ KEY, 0, 1)
    fill = np.clip(vn @ FILL, 0, 1)
    rim = np.clip(1.0 - np.abs(vn[:, 2]), 0, 1) ** 2.2
    spec = np.clip(vn @ HALF, 0, 1) ** 60
    spec_soft = np.clip(vn @ HALF, 0, 1) ** 9
    sky = np.clip(vn[:, 1], 0, 1)

    if TRANSPARENT:
        img = np.zeros((Hp, Wp, 3), dtype=np.float64)   # nothing behind the model
        alpha = np.zeros((Hp, Wp), dtype=np.float64)
    else:
        img = background(Wp, Hp)
        alpha = None
    zb = np.full((Hp, Wp), 1e9)
    mid = np.full((Hp, Wp), -1, dtype=np.int16)     # which surface is on top

    tt = title_layer(Wp, Hp, t)
    if tt is not None:
        # the printing sits in the same 3D space: it is laid down first, so every
        # triangle of the housing that lands on top of it simply covers it
        img = img + (tt * 0.42)[..., None] * np.array([0.60, 0.76, 1.0])
        if TRANSPARENT:
            alpha = np.maximum(alpha, tt * 0.42)

    tri_z = (pz[F[:, 0]] + pz[F[:, 1]] + pz[F[:, 2]]) / 3.0
    order = np.argsort(-tri_z)

    for ti in order:
        if not keep[ti]:
            continue
        i0, i1, i2 = F[ti]
        x0, y0, x1, y1, x2, y2 = px[i0], py[i0], px[i1], py[i1], px[i2], py[i2]
        xmin = int(max(0, np.floor(min(x0, x1, x2))))
        xmax = int(min(Wp - 1, np.ceil(max(x0, x1, x2))))
        ymin = int(max(0, np.floor(min(y0, y1, y2))))
        ymax = int(min(Hp - 1, np.ceil(max(y0, y1, y2))))
        if xmax < xmin or ymax < ymin:
            continue
        den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
        if abs(den) < 1e-9:
            continue
        gx, gy = np.meshgrid(np.arange(xmin, xmax + 1), np.arange(ymin, ymax + 1))
        a = ((y1 - y2) * (gx - x2) + (x2 - x1) * (gy - y2)) / den
        b = ((y2 - y0) * (gx - x2) + (x0 - x2) * (gy - y2)) / den
        c = 1.0 - a - b
        m = (a >= -1e-5) & (b >= -1e-5) & (c >= -1e-5)
        if not m.any():
            continue

        iz = a / pz[i0] + b / pz[i1] + c / pz[i2]
        zc = 1.0 / np.maximum(iz, 1e-9)
        zs = zb[ymin:ymax + 1, xmin:xmax + 1]
        upd = m & (zc < zs)
        if not upd.any():
            continue

        surf = surfaces[M[ti]]
        if surf.tex is not None:
            uu = (a * UV[i0, 0] / pz[i0] + b * UV[i1, 0] / pz[i1] + c * UV[i2, 0] / pz[i2]) * zc
            vv = (a * UV[i0, 1] / pz[i0] + b * UV[i1, 1] / pz[i1] + c * UV[i2, 1] / pz[i2]) * zc
            base = sample_bilinear(surf.tex, uu, vv)
        else:
            base = np.broadcast_to(surf.base, a.shape + (3,)).copy()

        light = 0.42 + 1.05 * diff[ti] + 0.22 * fill[ti] + 0.12 * sky[ti]
        col = base * light[..., None]
        gloss = 1.0 - min(1.0, max(0.0, surf.rough))
        col = col + (spec[ti] * gloss * 0.55)[..., None] * np.array([0.85, 0.92, 1.0])
        col = col + (spec_soft[ti] * gloss * 0.16)[..., None] * np.array([0.80, 0.90, 1.0])
        col = col + (rim[ti] * 0.28)[..., None] * np.array([0.30, 0.52, 0.85])
        col = col + base * (0.18 * sky[ti])

        sub = img[ymin:ymax + 1, xmin:xmax + 1]
        if surf.additive:
            # the lit indicator windows are an additive overlay: they glow through the
            # pearl strip without hiding the printing underneath
            uu = (a * UV[i0, 0] / pz[i0] + b * UV[i1, 0] / pz[i1] + c * UV[i2, 0] / pz[i2]) * zc
            vv = (a * UV[i0, 1] / pz[i0] + b * UV[i1, 1] / pz[i1] + c * UV[i2, 1] / pz[i2]) * zc
            em = sample_bilinear(surf.emissive_map, uu, vv)
            sub[upd] = np.clip(sub[upd] + em[upd] * 0.85, 0, 1)
            if TRANSPARENT:
                alpha[ymin:ymax + 1, xmin:xmax + 1][upd] = 1.0
            continue

        sub[upd] = np.clip(col, 0, 1)[upd]
        zs[upd] = zc[upd]
        mid[ymin:ymax + 1, xmin:xmax + 1][upd] = M[ti]
        if TRANSPARENT:
            alpha[ymin:ymax + 1, xmin:xmax + 1][upd] = 1.0

    mask = zb < 1e8

    # contact shadow + glossy floor
    yy = np.arange(Hp)[:, None]
    xx = np.arange(Wp)[None, :]
    base_px, _, _ = project(np.array([[0.0, 0.0, 0.0]]), cam, Wp, Hp, FOV)
    floor_y = float(np.ravel(base_px)[0])
    sh = np.exp(-(((xx - Wp * 0.5) / (Wp * 0.26)) ** 2 + ((yy - floor_y) / (Hp * 0.045)) ** 2))
    sh = np.asarray(Image.fromarray((sh * 255).astype(np.uint8)).filter(
        ImageFilter.GaussianBlur(9 * ss)), dtype=np.float64) / 255.0
    img *= (1 - sh * np.where(mask, 0.18, 0.70))[..., None]

    horizon = int(min(Hp - 4, max(4, floor_y)))
    top_h = min(horizon, Hp - horizon)
    if top_h > 8:
        src = img[horizon - top_h:horizon][::-1]
        blurred = Image.fromarray((np.clip(src, 0, 1) * 255).astype(np.uint8)).filter(
            ImageFilter.GaussianBlur(3 * ss))
        srcf = np.asarray(blurred, dtype=np.float64) / 255.0
        fade = (np.clip(1 - np.arange(top_h) / (top_h * 0.85), 0, 1) * 0.32)[:, None, None]
        region = img[horizon:horizon + top_h]
        img[horizon:horizon + top_h] = region * (1 - fade) + srcf * fade

    # indicator bloom, pulse running along the strip
    strip_ids = {i for i, sf in enumerate(surfaces)
                 if sf.name in ("Bezel_GlossBlack_PearlStrip", "LED_Emission")}
    lpos = np.array([p for p, _, _ in leds])
    lpx, lpy, lpz = project(lpos, cam, Wp, Hp, FOV)
    for li, (_, on, ident) in enumerate(leds):
        if not on:
            continue
        sxp, syp, sz = lpx[li], lpy[li], lpz[li]
        # the bloom may only sit on the indicator strip: if the pixel on top belongs
        # to any other surface the light would bleed through the housing
        ix, iy = int(np.clip(sxp, 0, Wp - 1)), int(np.clip(syp, 0, Hp - 1))
        if int(mid[iy, ix]) not in strip_ids:
            continue
        amp = 0.62 + 0.38 * np.cos(2 * np.pi * (t * 1.5 - li * 0.08))
        tint = np.array([1.0, 0.60, 0.22]) if ident == "power" else np.array([0.26, 1.0, 0.58])
        r = max(1.5 * ss, 0.0085 * Hp / sz)
        x0 = int(max(0, sxp - r * 9)); x1 = int(min(Wp - 1, sxp + r * 9))
        y0 = int(max(0, syp - r * 9)); y1 = int(min(Hp - 1, syp + r * 9))
        if x1 <= x0 or y1 <= y0:
            continue
        gx, gy = np.meshgrid(np.arange(x0, x1 + 1), np.arange(y0, y1 + 1))
        dd = np.sqrt((gx - sxp) ** 2 + (gy - syp) ** 2) / max(r, 0.5)
        halo = np.clip(1 - dd / 9.0, 0, 1) ** 3.0 * 0.45
        core = np.clip(1 - dd / 1.9, 0, 1) ** 1.5 * 1.15
        img[y0:y1 + 1, x0:x1 + 1] += ((halo + core) * amp)[..., None] * tint

    # light sweep
    sxp = Wp * (0.5 + 0.42 * np.sin(2 * np.pi * t))
    band = np.exp(-((xx - sxp) / (Wp * 0.20)) ** 2) * np.clip(1 - np.abs(yy - Hp * 0.42) / (Hp * 0.95), 0, 1)
    img += (band * 0.04)[..., None] * np.array([0.45, 0.70, 1.0])

    vx = (xx - Wp / 2) / (Wp / 2)
    vy = (yy - Hp / 2) / (Hp / 2)
    img *= np.clip(1 - 0.40 * (vx ** 2 + vy ** 2), 0, 1)[..., None]
    if TRANSPARENT:
        # premultiplied resize, then un-premultiply: no dark fringe on the edges
        grad = np.clip(img, 0, 1) ** 0.93
        pm = np.dstack([grad * alpha[..., None], alpha[..., None]])
        im = Image.fromarray((np.clip(pm, 0, 1) * 255).astype(np.uint8), "RGBA")
        im = im.resize((Wout, Hout), Image.LANCZOS)
        arr = np.asarray(im, dtype=np.float64) / 255.0
        a = arr[..., 3:4]
        rgb = np.where(a > 0.004, arr[..., :3] / np.maximum(a, 0.004), 0.0)
        return Image.fromarray(
            np.dstack([np.clip(rgb, 0, 1) * 255, a * 255]).astype(np.uint8), "RGBA"
        )

    img = img * 0.97 + 0.010
    img = np.clip(img, 0, 1) ** 0.93

    out = (np.clip(img, 0, 1) * 255).astype(np.uint8)
    return Image.fromarray(out).resize((Wout, Hout), Image.LANCZOS)


def main():
    args = sys.argv[1:]
    if not args:
        print(__doc__)
        sys.exit(1)
    P, N, UV, F, M, surfaces, leds = build(args[0])
    print("scene:", len(P), "verts", len(F), "tris", len(surfaces), "materials", flush=True)

    if "--still" in args:
        i = args.index("--still")
        t = float(args[i + 1])
        out = args[i + 2] if len(args) > i + 2 else "/tmp/still.png"
        render(P, N, UV, F, M, surfaces, leds, t, ss=SS).save(out)
        print("wrote", out)
        return

    tmp = tempfile.mkdtemp(prefix="motion_")
    for f in range(FRAMES):
        im = render(P, N, UV, F, M, surfaces, leds, f / FRAMES)
        im.save(os.path.join(tmp, f"f{f:04d}.png"))
        if f == 0:
            im.save(OUT_POSTER.split(".")[0] + ".png")
        if f % 10 == 0:
            print("frame", f, flush=True)

    try:
        import imageio_ffmpeg
        ff = imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        ff = "ffmpeg"
    pix = "yuva420p" if TRANSPARENT else "yuv420p"
    cmd = [
        ff, "-y", "-framerate", str(FPS), "-i", os.path.join(tmp, "f%04d.png"),
        "-c:v", "libvpx-vp9", "-b:v", "0", "-crf", "30", "-pix_fmt", pix,
        "-row-mt", "1", "-tile-columns", "2", "-an",
    ]
    if TRANSPARENT:
        # VP9 keeps the alpha channel as its own stream; the hint below is what
        # browsers/WebView look at to composite it transparently
        cmd += ["-auto-alt-ref", "0", "-metadata:s:v:0", "alpha_mode=1"]
    cmd += [OUT_WEBM]
    subprocess.run(cmd, check=True)
    print("wrote", OUT_WEBM, os.path.getsize(OUT_WEBM), "bytes")


if __name__ == "__main__":
    main()
