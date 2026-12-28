#!/usr/bin/env python3
"""Procedural texture pack for the D-Link DSL-2640U model.

The glTF that came with the task ships blank placeholder images — the real look is
generated in code (src/model/textures.ts). This module reproduces that artwork with
Pillow so both the app mesh baker and the motion renderer can use it:

    shell      1024²   dark green ABS with blotches, grain and dust, tileable
    top        2048 x 1310  the recessed top panel with the embossed D-Link wordmark
    front      4096 x 346   glossy black bezel + pearl indicator strip + printing
    front_em   4096 x 346   emissive map: only the lit indicator windows glow
    rubber     512²    antenna jacket rubber

texture_for(material_name) returns the right array for a glTF material name.
"""
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

FONT = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
FONT_SERIF = "/usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf"

# --- geometry taken from src/model/spec.ts --------------------------------------
BEZEL_X0, BEZEL_X1, BEZEL_H = -6.6, 7.6, 1.2
STRIP = dict(x0=-6.4, x1=7.4, h=0.72, y_rel=-0.14)
LED_COLOR = (70, 255, 122)
LEDS = [
    ("power", 0.140, "Power", True),
    ("dsl", 0.225, "DSL", True),
    ("internet", 0.310, "Internet", True),
    ("lan1", 0.385, "LAN 1", False),
    ("lan2", 0.455, "LAN 2", False),
    ("lan3", 0.520, "LAN 3", False),
    ("lan4", 0.585, "LAN 4", False),
    ("wlan", 0.655, "WLAN", True),
    ("status", 0.775, "Status", True),
]
TOP_PANEL = dict(w=13.6, d=8.7)


def _fbm(size, seed, octaves):
    rng = np.random.default_rng(seed)
    acc = np.zeros((size, size), dtype=np.float32)
    for cells, amp in octaves:
        lat = rng.random((cells + 1, cells + 1)).astype(np.float32) * 2 - 1
        lat[-1, :] = lat[0, :]
        lat[:, -1] = lat[:, 0]
        img = Image.fromarray(((lat + 1) * 127.5).astype(np.uint8)).resize((size, size), Image.BICUBIC)
        acc += (np.asarray(img, dtype=np.float32) / 127.5 - 1.0) * amp
    return acc


def _dust(img_rgb, count, seed, alpha=(0.05, 0.22)):
    rng = np.random.default_rng(seed)
    h, w, _ = img_rgb.shape
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for _ in range(count):
        r = float(rng.uniform(0.5, 2.2))
        a = int(255 * rng.uniform(*alpha))
        x = float(rng.uniform(0, w - 4))
        y = float(rng.uniform(0, h - 4))
        d.ellipse([x, y, x + r, y + r], fill=(170, 176, 168, a))
    return np.asarray(Image.alpha_composite(Image.fromarray(img_rgb).convert("RGBA"), layer).convert("RGB"),
                      dtype=np.float32) / 255.0


def shell(size=1024):
    blot = _fbm(size, 11, [(4, 0.55), (12, 0.4), (40, 0.25)])
    grain = _fbm(size, 12, [(256, 0.55), (512, 0.5)])
    k = 1.0 + blot * 0.12 + grain * 0.05
    base = np.stack([29.0 * k, 37.0 * k, 31.0 * k], axis=-1)
    img = np.clip(base, 0, 255).astype(np.uint8)
    return _dust(img, 2600, 7)


def top_panel(w=2048, h=None):
    if h is None:
        h = int(round(w * TOP_PANEL["d"] / TOP_PANEL["w"]))
    blot = _fbm(1024, 31, [(3, 0.5), (9, 0.4), (30, 0.3)])
    grain = _fbm(1024, 32, [(256, 0.6), (512, 0.5)])
    b = np.asarray(Image.fromarray(((blot + 1) * 127.5).astype(np.uint8)).resize((w, h), Image.BICUBIC),
                   dtype=np.float32) / 127.5 - 1
    g = np.asarray(Image.fromarray(((grain + 1) * 127.5).astype(np.uint8)).resize((w, h), Image.BICUBIC),
                   dtype=np.float32) / 127.5 - 1
    k = 1.1 + b * 0.14 + g * 0.06
    img = np.clip(np.stack([31.0 * k, 39.0 * k, 33.0 * k], axis=-1), 0, 255).astype(np.uint8)

    # embossed wordmark: a lighter relief with a soft dark drop
    mask = Image.new("L", (w, h), 0)
    md = ImageDraw.Draw(mask)
    font = ImageFont.truetype(FONT_SERIF, int(h * 0.24))
    text = "D-Link"
    tw = md.textlength(text, font=font)
    md.text(((w - tw) / 2, h * 0.5), text, font=font, fill=255, anchor="ls")
    soft = mask.filter(ImageFilter.GaussianBlur(3))
    m = np.asarray(soft, dtype=np.float32) / 255.0
    f = img.astype(np.float32)
    f = f * (1.0 + 0.30 * m[..., None])
    f = f + (m[..., None] * np.array([16.0, 18.0, 16.0]))
    shadow = np.asarray(mask.filter(ImageFilter.GaussianBlur(6)).transform(
        (w, h), Image.AFFINE, (1, 0, 3, 0, 1, 4)), dtype=np.float32) / 255.0
    f = f * (1.0 - 0.25 * shadow[..., None] * (1 - m[..., None]))
    return _dust(np.clip(f, 0, 255).astype(np.uint8), 2600, 21, alpha=(0.05, 0.24))


# ------------------------------------------------------------------ front panel
FW, FH = 4096, int(round(4096 * BEZEL_H / (BEZEL_X1 - BEZEL_X0)))
PXCM = FW / (BEZEL_X1 - BEZEL_X0)


def fx(x):
    return (x - BEZEL_X0) * PXCM


def fy(y_rel):
    return (BEZEL_H / 2 - y_rel) * PXCM


def led_x(n):
    return STRIP["x0"] + n * (STRIP["x1"] - STRIP["x0"])


def _icon(draw, ident, cx, cy, s, color, lw):
    w = max(1, int(round(lw)))
    if ident == "power":
        draw.arc([cx - s * .36, cy + s * .03 - s * .36, cx + s * .36, cy + s * .03 + s * .36],
                 start=-52, end=232, fill=color, width=w)
        draw.line([cx, cy - s * .46, cx, cy - s * .06], fill=color, width=w)
    elif ident == "dsl":
        draw.arc([cx - s * .36, cy - s * .36, cx + s * .36, cy + s * .36],
                 start=-70, end=235, fill=color, width=w)
        draw.line([cx + s * .05, cy - s * .10, cx + s * .05, cy + s * .06, cx + s * .14, cy + s * .06],
                  fill=color, width=w)
    elif ident == "internet":
        draw.ellipse([cx - s * .34, cy - s * .34, cx + s * .34, cy + s * .34], outline=color, width=w)
        draw.ellipse([cx - s * .16, cy - s * .34, cx + s * .16, cy + s * .34], outline=color, width=w)
        draw.line([cx - s * .34, cy, cx + s * .34, cy], fill=color, width=w)
    elif ident.startswith("lan"):
        num = ident[3:]
        fnt = ImageFont.truetype(FONT, int(s * 0.52))
        draw.text((cx - s * .30, cy + s * .02), num, font=fnt, fill=color, anchor="rm")
        draw.rounded_rectangle([cx + s * .02, cy - s * .27, cx + s * .54, cy + s * .13],
                               radius=s * .07, outline=color, width=w)
        draw.line([cx + s * .28, cy + s * .13, cx + s * .28, cy + s * .26], fill=color, width=w)
    elif ident == "wlan":
        draw.ellipse([cx - s * .05, cy + s * .15, cx + s * .05, cy + s * .25], fill=color)
        draw.line([cx, cy + s * .2, cx, cy - s * .08], fill=color, width=w)
        for k in (0.20, 0.34):
            draw.arc([cx - s * k, cy - s * .02 - s * k, cx + s * k, cy - s * .02 + s * k],
                     start=200, end=340, fill=color, width=w)
    elif ident == "status":
        draw.ellipse([cx - s * .34, cy - s * .34, cx + s * .34, cy + s * .34], outline=color, width=w)
        draw.ellipse([cx - s * .10, cy - s * .10, cx + s * .10, cy + s * .10], fill=color)


def front_panel():
    base = Image.new("RGB", (FW, FH), (6, 7, 7))
    d = ImageDraw.Draw(base)
    for y in range(FH):  # glossy black bezel gradient
        v = 13 * (1 - y / FH) + 5
        d.line([0, y, FW, y], fill=(int(v), int(v * 1.05), int(v)))

    # pearl-white indicator strip
    sx0, sx1 = fx(STRIP["x0"]), fx(STRIP["x1"])
    sy0 = fy(STRIP["y_rel"] + STRIP["h"] / 2)
    sh = STRIP["h"] * PXCM
    strip = Image.new("RGB", (int(sx1 - sx0), int(sh)), (226, 227, 221))
    sd = ImageDraw.Draw(strip)
    for y in range(strip.height):
        t = y / max(1, strip.height - 1)
        v = int(242 * (1 - t) + 195 * t)
        sd.line([0, y, strip.width, y], fill=(v, v + 1, v - 2))
    m = Image.new("L", strip.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, strip.width - 1, strip.height - 1], radius=sh * 0.5, fill=255)
    base.paste(strip, (int(sx0), int(sy0)), m)

    d = ImageDraw.Draw(base)
    ink = (58, 61, 59)
    strip_c = STRIP["y_rel"]

    # "Wireless / ADSL Router" badge
    bx = fx(STRIP["x0"] + 1.0)
    d.text((bx, fy(strip_c + 0.10)), "Wireless", font=ImageFont.truetype(FONT, int(0.19 * PXCM)),
           fill=ink, anchor="mm")
    d.text((bx, fy(strip_c - 0.10)), "ADSL Router", font=ImageFont.truetype(FONT, int(0.11 * PXCM)),
           fill=ink, anchor="mm")
    d.line([fx(STRIP["x0"] + 1.95), fy(strip_c + 0.22), fx(STRIP["x0"] + 1.95), fy(strip_c - 0.22)],
           fill=(120, 124, 121), width=max(1, int(0.012 * PXCM)))

    # model name
    d.text((fx(6.35), fy(strip_c + 0.06)), "DSL-2640U",
           font=ImageFont.truetype(FONT, int(0.14 * PXCM)), fill=(90, 94, 91), anchor="mm")

    # labels printed on the bezel above the strip
    lab_font = ImageFont.truetype(FONT, int(0.17 * PXCM))
    for ident, n, label, _ in LEDS:
        if ident.startswith("lan"):
            continue
        x = led_x(n) + (0.05 if ident == "status" else 0)
        d.text((fx(x), fy(0.42)), label, font=lab_font, fill=(207, 211, 206), anchor="mm")

    # LAN bracket
    lan_ns = [n for ident, n, _, _ in LEDS if ident.startswith("lan")]
    bxL, bxR = led_x(lan_ns[0]) - 0.3, led_x(lan_ns[-1]) + 0.45
    by = 0.4
    lw = max(1, int(0.02 * PXCM))
    d.line([fx(bxL), fy(0.2), fx(bxL), fy(by), fx((bxL + bxR) / 2 - 0.25), fy(by)], fill=(207, 211, 206), width=lw)
    d.line([fx((bxL + bxR) / 2 + 0.25), fy(by), fx(bxR), fy(by), fx(bxR), fy(0.2)], fill=(207, 211, 206), width=lw)
    d.text((fx((bxL + bxR) / 2), fy(by)), "LAN", font=lab_font, fill=(207, 211, 206), anchor="mm")

    # printed (unlit) icons
    isize = 0.42 * PXCM
    for ident, n, _, _ in LEDS:
        cx = fx(led_x(n)) - (0.02 * PXCM if ident.startswith("lan") else 0)
        _icon(d, ident, cx, fy(strip_c), isize, (106, 110, 107), 0.032 * PXCM)

    return np.asarray(base, dtype=np.float32) / 255.0


def front_emissive():
    im = Image.new("RGB", (FW, FH), (0, 0, 0))
    glow = Image.new("RGB", (FW, FH), (0, 0, 0))
    gd = ImageDraw.Draw(glow)
    d = ImageDraw.Draw(im)
    isize = 0.42 * PXCM
    for ident, n, _, on in LEDS:
        if not on:
            continue
        cx = fx(led_x(n)) - (0.02 * PXCM if ident.startswith("lan") else 0)
        cy = fy(STRIP["y_rel"])
        r = 0.62 * PXCM
        gd.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(30, 96, 52))
    glow = glow.filter(ImageFilter.GaussianBlur(int(0.18 * PXCM)))
    im = Image.fromarray(np.maximum(np.asarray(im), (np.asarray(glow) * 0.55).astype(np.uint8)))
    d = ImageDraw.Draw(im)
    for ident, n, _, on in LEDS:
        if not on:
            continue
        cx = fx(led_x(n)) - (0.02 * PXCM if ident.startswith("lan") else 0)
        cy = fy(STRIP["y_rel"])
        _icon(d, ident, cx, cy, isize, (30, 190, 85), 0.05 * PXCM)
        _icon(d, ident, cx, cy, isize, (200, 255, 215), 0.022 * PXCM)
    return np.asarray(im, dtype=np.float32) / 255.0


def rubber(size=512):
    grain = _fbm(size, 44, [(64, 0.5), (256, 0.5)])
    k = 1.0 + grain * 0.25
    base = np.stack([17.0 * k, 18.0 * k, 19.0 * k], axis=-1)
    return np.clip(base, 0, 255).astype(np.uint8) / 255.0


_CACHE = {}


def texture_for(material_name):
    """Return an (RGB float array) for a glTF material name, or None to use its factor."""
    name = str(material_name or "")
    if name in _CACHE:
        return _CACHE[name]
    if name == "Housing_DarkGreenBlack_ABS":
        tex = shell()
    elif name == "TopPanel_MatteWithLogo":
        tex = top_panel()
    elif name in ("Bezel_GlossBlack_PearlStrip", "LED_Emission"):
        tex = front_panel()
    elif name == "Antenna_BlackRubber":
        tex = rubber()
    else:
        tex = None
    _CACHE[name] = tex
    return tex


def emissive_for(material_name):
    if str(material_name or "") != "LED_Emission":
        return None
    if "em" not in _CACHE:
        _CACHE["em"] = front_emissive()
    return _CACHE["em"]


if __name__ == "__main__":
    import os
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "tex_preview")
    os.makedirs(out, exist_ok=True)
    for mat in ("Housing_DarkGreenBlack_ABS", "TopPanel_MatteWithLogo",
                "Bezel_GlossBlack_PearlStrip", "LED_Emission", "Antenna_BlackRubber"):
        t = texture_for(mat)
        Image.fromarray((np.clip(t, 0, 1) * 255).astype(np.uint8)).save(os.path.join(out, mat + ".png"))
    Image.fromarray((np.clip(front_emissive(), 0, 1) * 255).astype(np.uint8)).save(os.path.join(out, "emissive.png"))
    print("wrote", out)
