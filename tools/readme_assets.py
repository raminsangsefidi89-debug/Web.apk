#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""سازندهٔ تصاویر SVG برای ریدمی‌ها (سبک Liquid Glass).

    python3 tools/readme_assets.py            # همهٔ تصاویر را از نو می‌سازد
    python3 tools/readme_assets.py --png DIR  # علاوه بر SVG، پیش‌نمای PNG هم بسازد

قوانین تصاویر در AGENTS.md آمده است: ADB در ماژول tools/adb_readme_assets.py تولید می‌شود و هر تصویر پروژه داخل «<project>/docs/» و
تصاویر مشترک ریدمی اصلی داخل «docs/» ذخیره می‌شود.
"""
import base64
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import outline_svg  # noqa: E402  (تبدیل متن SVG به مسیر برداری)

if outline_svg.FONTS is None:
    outline_svg.FONTS = outline_svg.FontSet()
DOCS = os.path.join(ROOT, "docs")
PDOCS = os.path.join(ROOT, "پروژه", "modem-glass", "docs")
ADOCS = os.path.join(ROOT, "پروژه", "adb-clip-sync", "docs")

# DejaVu Sans is available in the build sandbox and supports Persian; the
# generic fallback keeps the SVG usable in GitHub's browser renderer.
FONT = "DejaVu Sans,sans-serif"

INK = "#F2F6FB"
INK2 = "#9EA9B8"
INK3 = "#6C7888"
ACC = "#37B6FF"
ACC2 = "#7C6BFF"
AMBER = "#FFB347"
GREEN = "#34D399"
RED = "#FF5A5F"


def b64(path):
    with open(path, "rb") as fh:
        return base64.b64encode(fh.read()).decode("ascii")


MODEM = b64(os.path.join(PDOCS, "3d-view.jpg"))
FACE = b64(os.path.join(ROOT, "پروژه", "modem-glass", "app", "src", "main", "res",
                        "drawable-nodpi", "creator_face.jpg"))

# ---------------------------------------------------------------- primitives


EXTRA = []


def glow(cx, cy, rx, ry, color, op=0.55):
    """هالهٔ نرم با گرادیان شعاعی (سازگار با همهٔ رندررها، بدون فیلتر)."""
    gid = "g%d" % len(EXTRA)
    EXTRA.append('<radialGradient id="%s" cx="0.5" cy="0.5" r="0.5">'
                 '<stop offset="0" stop-color="%s" stop-opacity="%s"/>'
                 '<stop offset="0.48" stop-color="%s" stop-opacity="%s"/>'
                 '<stop offset="1" stop-color="%s" stop-opacity="0"/>'
                 '</radialGradient>' % (gid, color, op, color, round(op * 0.4, 3), color))
    return ('<ellipse cx="%s" cy="%s" rx="%s" ry="%s" fill="url(#%s)"/>'
            % (cx, cy, rx, ry, gid))


def esc(s):
    return (s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))


def text(x, y, s, size=16, fill=INK, weight=600, anchor="end", rtl=True,
         opacity=1.0, spacing=0):
    """متن SVG با معنای هندسی: end = لبهٔ راست، start = لبهٔ چپ، middle = مرکز.

    این فایل‌ها بعد از ساخت با tools/outline_svg.py به مسیر برداری تبدیل می‌شوند؛
    بنابراین خروجی نهایی به فونت سیستم کاربر وابسته نیست و متن همیشه سر جای خودش
    (داخل کارت و دکمه‌ها) می‌نشیند.
    """
    d = 'direction="rtl"' if rtl else 'direction="ltr"'
    ls = ' letter-spacing="%s"' % spacing if spacing else ""
    return ('<text x="%s" y="%s" font-family="%s" font-size="%s" font-weight="%s" '
            'fill="%s" fill-opacity="%s" text-anchor="%s" %s%s>%s</text>'
            % (x, y, FONT, size, weight, fill, opacity, anchor, d, ls, esc(s)))


def text_multi(x, y, lines, size=15, fill=INK2, weight=500, lh=None, anchor="end"):
    lh = lh or size * 1.7
    out = []
    for i, line in enumerate(lines):
        out.append(text(x, y + i * lh, line, size, fill, weight, anchor))
    return "".join(out)


def glass(x, y, w, h, r=26, accent=None, op=1.0, shadow=True, clean=False):
    """یک سطح شیشه‌ای: تینت، rim، براقی بالا و هالهٔ رنگی اختیاری.

    ``clean`` برای نوتیف استفاده می‌شود: sheen بدون path معیوب و بدون
    stroke داخلی که می‌توانست مانند خط میانی یا scrollbar دیده شود.
    """
    g = ['<g opacity="%s">' % op]
    if shadow:
        g.append('<rect x="%s" y="%s" width="%s" height="%s" rx="%s" fill="url(#glassFill)" '
                 'stroke="url(#glassRim)" stroke-width="1.2" filter="url(#cardShadow)"/>'
                 % (x, y, w, h, r))
    else:
        g.append('<rect x="%s" y="%s" width="%s" height="%s" rx="%s" fill="url(#glassFill)" '
                 'stroke="url(#glassRim)" stroke-width="1.2"/>' % (x, y, w, h, r))
    # براقی بالای کارت
    if clean:
        g.append('<rect x="%s" y="%s" width="%s" height="%s" rx="%s" '
                 'fill="url(#glassSheen)" opacity="0.35"/>'
                 % (x, y, w, min(h * 0.38, 90), r))
    else:
        g.append('<path d="M %s,%s a %s,%s 0 0 1 %s,0 h %s a %s,%s 0 0 1 %s,%s v %s h %s z" '
                 'fill="url(#glassSheen)" opacity="0.55"/>'
                 % (x + r, y, r, r, r, w - 2 * r, r, r, r, r, min(h * 0.42, 90), w))
    if accent:
        g.append(glow(x + w * 0.18, y + h * 0.12, w * 0.62, h * 0.62, accent, 0.26))
        if not clean:
            g.append('<rect x="%s" y="%s" width="%s" height="%s" rx="%s" fill="none" '
                     'stroke="%s" stroke-opacity="0.22" stroke-width="1"/>' % (x, y, w, h, r, accent))
    g.append("</g>")
    return "".join(g)


def orb(cx, cy, r, color, opacity=0.85):
    return ('<circle cx="%s" cy="%s" r="%s" fill="%s" opacity="%s"/>'
            '<circle cx="%s" cy="%s" r="%s" fill="url(#orbGloss)" opacity="0.75"/>'
            % (cx, cy, r, color, opacity, cx, cy, r))


def chip(x, y, label, color=ACC, h=32, size=13, pad=15, rtl=True, solid=False):
    """چیپ شیشه‌ای. x = لبهٔ راست. عرض تخمینی برمی‌گرداند."""
    w = pad * 2 + len(label) * size * 0.56
    fill = color if solid else "url(#chipFill)"
    fo = "0.22" if not solid else "0.95"
    stroke = color if solid else color
    out = ['<g>',
           '<rect x="%s" y="%s" width="%s" height="%s" rx="%s" fill="%s" fill-opacity="%s" '
           'stroke="%s" stroke-opacity="%s" stroke-width="1.1"/>'
           % (x - w, y, w, h, h / 2, color, "0.14" if not solid else "0.16", stroke,
              "0.45" if not solid else "0.6"),
           text(x - pad, y + h * 0.66, label, size,
                INK if not solid else "#04121C", 600, "end", rtl),
           "</g>"]
    return "".join(out), w


def chip_s(*a, **k):
    return chip(*a, **k)[0]


def chip_row(x_right, y, labels, color=ACC, gap=10, h=32, size=13):
    out, x = [], x_right
    for lb in labels:
        s, w = chip(x, y, lb, color, h, size)
        out.append(s)
        x -= w + gap
    return "".join(out)


ICONS = {
    "download": "M12 3v11m0 0-4-4m4 4 4-4M5 20h14",
    "refresh": "M20.5 12a8.5 8.5 0 1 1-2.5-6M20.5 4.5V10h-5.5",
    "devices": "M3 5h12v9H3zM8 20h5M10.5 14v6M18 8h3v11h-3",
    "router": "M4 14h16v5H4zM8 14V9M16 14V9M8 6.5 16 9M8 9l8-2.5",
    "cube": "M12 3l8 4.5v9L12 21l-8-4.5v-9zM12 12l8-4.5M12 12v9M12 12 4 7.5",
    "lock": "M6 11h12v9H6zM9 11V8a3 3 0 0 1 6 0v3M12 15v2",
    "block": "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM6 6l12 12",
    "gauge": "M4 17a8 8 0 1 1 16 0M12 17l4-5",
    "terminal": "M4 5h16v14H4zM8 10l3 2-3 2M13 14h4",
    "wifi": "M2.5 9a15 15 0 0 1 19 0M5.8 12.6a10.5 10.5 0 0 1 12.4 0M9 16a5.5 5.5 0 0 1 6 0M12 19.6h.01",
    "qr": "M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h2v2h-2zM18 14h2v2h-2zM14 18h2v2h-2zM18 18h2v2h-2z",
    "shield": "M12 3l8 3v6c0 5-4 8.2-8 9-4-.8-8-4-8-9V6z",
    "info": "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 8h.01M11.4 12h1.2v5h1",
    "bell": "M6 16V11a6 6 0 1 1 12 0v5l2 2H4zM10 21h4",
    "person": "M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21c0-4 3.6-6.5 8-6.5s8 2.5 8 6.5",
    "check": "M4.5 12.5 9.5 17.5 19.5 6.5",
    "globe": "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c2.6 3 2.6 15 0 18M12 3c-2.6 3-2.6 15 0 18",
    "speed": "M12 20a8 8 0 1 0-8-8M12 20l6.5-6.5M9 12h3",
    "car": "M4 15l1.6-5.2A2.4 2.4 0 0 1 7.9 8h8.2a2.4 2.4 0 0 1 2.3 1.8L20 15v4h-3v-2H7v2H4z",
    "play": "M8 5l11 7-11 7z",
    "arrow": "M20 12H5m0 0 5-5m-5 5 5 5",
}


def icon(x, y, size, name, color=INK, sw=1.7, fill=False):
    s = size / 24.0
    d = ICONS[name]
    paint = ('fill="%s"' % color) if fill else 'fill="none" stroke="%s" stroke-width="%s" stroke-linecap="round" stroke-linejoin="round"' % (color, sw)
    return ('<g transform="translate(%s,%s) scale(%s)"><path d="%s" %s/></g>'
            % (x, y, s, d, paint))


def icon_badge(cx, cy, r, name, color=ACC, size=None, bg_op=0.16):
    size = size or r * 1.1
    return ("".join([
        '<circle cx="%s" cy="%s" r="%s" fill="%s" fill-opacity="%s"/>' % (cx, cy, r, color, bg_op),
        '<circle cx="%s" cy="%s" r="%s" fill="none" stroke="%s" stroke-opacity="0.35"/>' % (cx, cy, r, color),
        icon(cx - size / 2, cy - size / 2, size, name, color, 1.7),
    ]))


def line(x1, y1, x2, y2, color=INK3, op=0.25, w=1, dash=None):
    d = ' stroke-dasharray="%s"' % dash if dash else ""
    return ('<line x1="%s" y1="%s" x2="%s" y2="%s" stroke="%s" stroke-opacity="%s" '
            'stroke-width="%s"%s/>' % (x1, y1, x2, y2, color, op, w, d))


DEFS = f"""<defs>
  <linearGradient id="bgGrad" x1="0" y1="0" x2="0" y2="1">
    <stop offset="0" stop-color="#080C13"/><stop offset="0.55" stop-color="#05070A"/>
    <stop offset="1" stop-color="#04060A"/>
  </linearGradient>
  <linearGradient id="glassFill" x1="0" y1="0" x2="0.35" y2="1">
    <stop offset="0" stop-color="#ffffff" stop-opacity="0.135"/>
    <stop offset="0.45" stop-color="#ffffff" stop-opacity="0.055"/>
    <stop offset="1" stop-color="#ffffff" stop-opacity="0.022"/>
  </linearGradient>
  <linearGradient id="chipFill" x1="0" y1="0" x2="0" y2="1">
    <stop offset="0" stop-color="#ffffff" stop-opacity="0.14"/>
    <stop offset="1" stop-color="#ffffff" stop-opacity="0.05"/>
  </linearGradient>
  <linearGradient id="glassRim" x1="0" y1="0" x2="1" y2="1">
    <stop offset="0" stop-color="#ffffff" stop-opacity="0.62"/>
    <stop offset="0.42" stop-color="#ffffff" stop-opacity="0.14"/>
    <stop offset="1" stop-color="#ffffff" stop-opacity="0.05"/>
  </linearGradient>
  <linearGradient id="glassSheen" x1="0" y1="0" x2="0" y2="1">
    <stop offset="0" stop-color="#ffffff" stop-opacity="0.30"/>
    <stop offset="1" stop-color="#ffffff" stop-opacity="0"/>
  </linearGradient>
  <radialGradient id="orbGloss" cx="0.35" cy="0.28" r="0.75">
    <stop offset="0" stop-color="#ffffff" stop-opacity="0.55"/>
    <stop offset="0.55" stop-color="#ffffff" stop-opacity="0.06"/>
    <stop offset="1" stop-color="#ffffff" stop-opacity="0"/>
  </radialGradient>
  <radialGradient id="accentGlow" cx="0.5" cy="0.5" r="0.5">
    <stop offset="0" stop-color="{ACC}" stop-opacity="0.55"/>
    <stop offset="0.55" stop-color="{ACC2}" stop-opacity="0.18"/>
    <stop offset="1" stop-color="{ACC2}" stop-opacity="0"/>
  </radialGradient>
  <filter id="cardShadow" x="-25%" y="-25%" width="150%" height="160%">
    <feDropShadow dx="0" dy="14" stdDeviation="20" flood-color="#000000" flood-opacity="0.55"/>
  </filter>
  <filter id="soft" x="-40%" y="-40%" width="180%" height="180%">
    <feGaussianBlur stdDeviation="26"/>
  </filter>
  <filter id="blur60" x="-50%" y="-50%" width="200%" height="200%">
    <feGaussianBlur stdDeviation="60"/>
  </filter>
  <filter id="glow" x="-60%" y="-60%" width="220%" height="220%">
    <feGaussianBlur stdDeviation="14" result="b"/>
    <feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge>
  </filter>
  <clipPath id="mc"><rect x="0" y="0" width="2000" height="2000"/></clipPath>
</defs>"""


def aurora(w, h, blobs=((0.80, 0.16, ACC, 0.42), (0.26, 0.78, ACC2, 0.36), (0.52, 0.02, AMBER, 0.14))):
    out = ['<rect width="%s" height="%s" fill="url(#bgGrad)"/>' % (w, h)]
    for cx, cy, color, op in blobs:
        out.append(glow(w * cx, h * cy, w * 0.42, h * 0.62, color, op))
    out.append(glow(w * 0.5, h * 1.06, w * 0.55, h * 0.34, ACC2, 0.22))
    return "".join(out)


def doc(w, h, body, extra_defs=""):
    extra = extra_defs + "".join(EXTRA)
    EXTRA.clear()
    return ('<svg xmlns="http://www.w3.org/2000/svg" width="%s" height="%s" '
            'viewBox="0 0 %s %s">%s%s%s</svg>' % (w, h, w, h, DEFS, extra, body))


def save(path, content):
    """ذخیرهٔ SVG — متن‌ها همین‌جا به مسیر برداری تبدیل می‌شوند (tools/outline_svg.py)."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if path.endswith(".svg") and "<text" in content:
        content, _ = outline_svg.outline_svg(content)
        assert "<text" not in content, path
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(content)
    print("wrote", os.path.relpath(path, ROOT), len(content) // 1024, "KB")


def image(href, x, y, w, h, rx=0, slice=True, mime="image/jpeg"):
    clip = ""
    if rx:
        cid = "cl%d" % abs(hash((x, y, w, h, rx)))
        clip = ('<clipPath id="%s"><rect x="%s" y="%s" width="%s" height="%s" rx="%s"/></clipPath>'
                % (cid, x, y, w, h, rx))
        use = ' clip-path="url(#%s)"' % cid
    else:
        use = ""
    par = ' preserveAspectRatio="xMidYMid slice"' if slice else ""
    return (clip + '<g%s><image x="%s" y="%s" width="%s" height="%s"%s href="data:%s;base64,%s"/></g>'
            % (use, x, y, w, h, par, mime, href))


# ---------------------------------------------------------------- hub assets

def hub_hero():
    w, h = 1200, 440
    b = [aurora(w, h)]
    # بلوک متنی
    pill = chip_s(1160, 46, "۴ پروژهٔ نرم‌افزاری", GREEN, 38, 14)
    b.append(pill)
    b.append(text(1160, 168, "پروژه‌های رامین", 52, INK, 800))
    b.append(text(1160, 214, "اندروید و ویندوز — یک‌جا، با یک کلیک دانلود", 19, INK2, 500))
    b.append(chip_row(1160, 250, ["Liquid Glass", "اندروید", "دانلود مستقیم", "بدون تبلیغ"],
                      ACC, 10, 34, 13))
    b.append(text(1160, 336, "هر پروژه در پوشهٔ خودش، با ریدمی کامل، تصاویر و ریلیز مرتب",
                  14, INK3, 500))
    b.append(line(700, 360, 1160, 360, INK3, 0.18))

    # کارت‌های شیشه‌ای تزئینی سمت چپ
    b.append('<g transform="rotate(-6 300 220)">')
    b.append(glass(120, 130, 300, 160, 28, ACC))
    b.append(icon_badge(170, 180, 26, "router", ACC, 26))
    b.append(text(390, 190, "مودم من", 22, INK, 700))
    b.append(text(390, 216, "DL2640 — v1.4.0", 13, INK2, 500, rtl=False))
    for i, x in enumerate((196, 228, 260, 300, 332)):
        on = i != 3
        b.append('<circle cx="%s" cy="258" r="8" fill="%s" opacity="%s"/>'
                 % (x, AMBER if on else "#3A3527", 1 if on else 0.6))
        if on:
            b.append('<circle cx="%s" cy="258" r="14" fill="%s" opacity="0.20" filter="url(#soft)"/>'
                     % (x, AMBER))
    b.append("</g>")

    b.append('<g transform="rotate(5 360 300)">')
    b.append(glass(230, 240, 300, 150, 28, GREEN))
    b.append(icon_badge(280, 288, 26, "car", GREEN, 26))
    b.append(text(500, 298, "ماشین‌ساز سه‌بعدی", 22, INK, 700))
    b.append(text(500, 324, "Car Builder — Godot 4", 13, INK2, 500, rtl=False))
    b.append(chip_s(500, 344, "v2.0.1", GREEN, 26, 12))
    b.append("</g>")

    b.append('<g transform="rotate(-3 300 420)">')
    b.append(glass(120, 372, 360, 58, 22, GREEN))
    b.append(icon_badge(166, 401, 18, "devices", GREEN, 18))
    b.append(text(390, 408, "ADB Clipboard Sync — Windows", 15, INK, 700, rtl=False))
    b.append("</g>")
    save(os.path.join(DOCS, "hero.svg"), doc(w, h, "".join(b)))


def divider():
    w, h = 1200, 64
    b = ['<rect width="%s" height="%s" fill="none"/>' % (w, h),
         '<rect x="60" y="31" width="440" height="1.4" fill="url(#fadeL)"/>',
         '<rect x="700" y="31" width="440" height="1.4" fill="url(#fadeR)"/>',
         glow(600, 32, 190, 34, ACC, 0.35),
         orb(600, 32, 13, "#9FD9FF", 0.55),
         '<circle cx="600" cy="32" r="13" fill="none" stroke="#ffffff" stroke-opacity="0.5"/>',
         '<circle cx="600" cy="32" r="4" fill="#ffffff" fill-opacity="0.85"/>',
         line(300, 32, 560, 32, INK, 0.001)]
    defs = ('<linearGradient id="fadeL" x1="1" y1="0" x2="0" y2="0">'
            '<stop offset="0" stop-color="#ffffff" stop-opacity="0.34"/>'
            '<stop offset="1" stop-color="#ffffff" stop-opacity="0"/></linearGradient>'
            '<linearGradient id="fadeR" x1="0" y1="0" x2="1" y2="0">'
            '<stop offset="0" stop-color="#ffffff" stop-opacity="0.34"/>'
            '<stop offset="1" stop-color="#ffffff" stop-opacity="0"/></linearGradient>')
    save(os.path.join(DOCS, "divider.svg"), doc(w, h, "".join(b), defs))


def button(path, title, subtitle, note="", accent=ACC, icon_name="download", latin=None):
    w, h = 470, 98
    b = [aurora(w, h, ((0.85, 0.1, accent, 0.16),)),
         glass(4, 4, w - 8, h - 8, 24, accent),
         icon_badge(w - 62, h / 2, 27, icon_name, accent, 26),
         text(w - 100, 42, title, 18, INK, 700),
         text(w - 100, 66, subtitle, 12.5, INK2, 500)]
    if latin:
        b.append(text(w - 100, 84, latin, 11, INK3, 500, "end", rtl=False))
    if note:
        b.append(text(26, h / 2 + 5, note, 12, INK2, 500, "start", rtl=True))
    save(path, doc(w, h, "".join(b)))


def car_art(x, y, w, h):
    cid = "carclip"
    b = ['<clipPath id="%s"><rect x="%s" y="%s" width="%s" height="%s" rx="24"/></clipPath>' % (cid, x, y, w, h),
         '<g clip-path="url(#%s)">' % cid,
         '<rect x="%s" y="%s" width="%s" height="%s" fill="#070C13"/>' % (x, y, w, h),
         glow(x + w * 0.74, y + h * 0.24, w * 0.42, h * 0.42, AMBER, 0.26),
         glow(x + w * 0.20, y + h * 0.80, w * 0.40, h * 0.36, GREEN, 0.24),
         '<g transform="translate(%s,%s)">' % (x + w * 0.5 - 170, y + h * 0.5 - 70)]
    # سایهٔ زیر خودرو
    b.append('<ellipse cx="170" cy="150" rx="152" ry="14" fill="#000000" opacity="0.45"/>')
    # بدنه
    b.append('<rect x="22" y="82" width="296" height="56" rx="26" fill="url(#carBody)" stroke="#9FD9FF" stroke-opacity="0.30" stroke-width="1.3"/>')
    # سقف و کابین
    b.append('<path d="M 86,84 L 132,44 Q 140,38 152,38 L 226,38 Q 238,38 246,44 L 286,84 Z" '
             'fill="url(#carBody)" stroke="#9FD9FF" stroke-opacity="0.30" stroke-width="1.3"/>')
    b.append('<path d="M 142,52 Q 148,48 156,48 L 210,48 Q 218,48 224,52 L 246,78 L 124,78 Z" '
             'fill="#8FD3FF" fill-opacity="0.30"/>')
    b.append(line(184, 48, 184, 78, "#9FD9FF", 0.4, 1.2))
    # چرخ‌ها
    for cx in (86, 254):
        b.append('<circle cx="%s" cy="136" r="26" fill="#0B1017" stroke="#8FD3FF" stroke-opacity="0.45" stroke-width="2"/>' % cx)
        b.append('<circle cx="%s" cy="136" r="10" fill="#1B2632" stroke="#8FD3FF" stroke-opacity="0.30"/>' % cx)
    # چراغ جلو
    b.append('<rect x="300" y="98" width="20" height="12" rx="6" fill="%s" opacity="0.95"/>' % AMBER)
    b.append(glow(322, 104, 46, 26, AMBER, 0.45))
    b.append('<rect x="22" y="100" width="14" height="10" rx="5" fill="%s" opacity="0.75"/>' % RED)
    b.append('</g></g>')
    return "".join(b)


def project_card(path, title, latin, lines, chips, image_svg, accent=ACC, action="دانلود نسخه"):
    w, h = 1120, 380
    b = [aurora(w, h, ((0.85, 0.12, accent, 0.26), (0.25, 0.85, ACC2, 0.20))),
         glass(40, 26, w - 80, h - 52, 30, accent),
         image_svg,
         text(w - 84, 106, title, 32, INK, 800),
         text(w - 84, 138, latin, 15, INK3, 500, rtl=False),
         text_multi(w - 84, 180, lines, 15, INK2, 500, 28),
         chip_row(w - 84, 254, chips, accent, 9, 32, 12.5)]
    b.append(glass(w - 84 - 216, h - 84, 216, 48, 24, accent, shadow=False))
    b.append(icon(w - 84 - 40, h - 74, 22, "download", accent, 1.8))
    b.append(text(w - 84 - 54, h - 54, action, 14, INK, 700))
    save(path, doc(w, h, "".join(b),
                   '<linearGradient id="carBody" x1="0" y1="0" x2="1" y2="1">'
                   '<stop offset="0" stop-color="#8FF3C4" stop-opacity="0.9"/>'
                   '<stop offset="0.6" stop-color="#37B88A" stop-opacity="0.65"/>'
                   '<stop offset="1" stop-color="#1E6F58" stop-opacity="0.55"/></linearGradient>'))


# ---------------------------------------------------------------- project hero

def project_hero():
    w, h = 1200, 560
    b = [aurora(w, h)]
    b.append(glow(330, 300, 360, 280, ACC, 0.30))
    b.append(image(MODEM, 40, 110, 540, 400, 26))
    b.append(glass(40, 110, 540, 400, 26, ACC, 0.28, shadow=False))

    b.append(chip_s(1160, 54, "نسخه ۱.۴.۰", GREEN, 38, 14))
    b.append(text(1160, 178, "مودم من", 60, INK, 800))
    b.append(text(1160, 214, "Modem Glass", 22, INK3, 500, rtl=False))
    b.append(text_multi(1160, 262, [
        "مدیریت و نمایش سه‌بعدی مودم D-Link DSL-2640U/N",
        "طراحی شیشه‌ای، چراغ‌های زنده، ورود خودکار به پنل",
    ], 17, INK2, 500, 30))
    b.append(chip_row(1160, 330, ["Kotlin", "اندروید ۸+", "۳۷ قابلیت", "بدون تبلیغ"], ACC, 9, 34, 13))

    stats = [("۳۷", "قابلیت"), ("۱۴ مگابایت", "حجم APK"), ("۳٬۰۲۰", "رأس مدل سه‌بعدی")]
    x = 1160
    for i, (val, lab) in enumerate(stats):
        bx = x - 178
        b.append(glass(bx, 404, 178, 86, 22, (ACC, ACC2, AMBER)[i], shadow=False))
        b.append(text(x - 22, 448, val, 24, INK, 800))
        b.append(text(x - 22, 472, lab, 11.5, INK2, 500))
        x -= 188
    save(os.path.join(PDOCS, "hero.svg"), doc(w, h, "".join(b)))


# ---------------------------------------------------------------- phone screens

PH_W, PH_H = 460, 940


def phone_frame(b):
    b.append(glass(38, 44, 384, 852, 46, None))
    b.append('<rect x="52" y="58" width="356" height="824" rx="36" fill="#05070A"/>')
    b.append('<rect x="52" y="58" width="356" height="824" rx="36" fill="url(#glassSheen)" opacity="0.10"/>')
    b.append('<rect x="185" y="70" width="90" height="9" rx="5" fill="#0C121A"/>')
    # نوار وضعیت
    b.append(text(80, 92, "۹:۴۱", 10, INK2, 600, "start", rtl=False))
    b.append(icon(360, 82, 14, "wifi", INK3, 1.6))
    b.append('<rect x="382" y="83" width="14" height="7" rx="2" fill="none" stroke="%s" stroke-opacity="0.6"/>' % INK3)


def nav_bar(b, active=0):
    items = [("router", "خانه"), ("devices", "دستگاه‌ها"), ("gauge", "ابزارها"), ("globe", "مودم"), ("info", "درباره")]
    b.append(glass(60, 792, 340, 76, 30, ACC))
    xs = [352, 285, 230, 165, 98]
    for i, (ic, lab) in enumerate(items):
        color = ACC if i == active else INK3
        b.append(icon(xs[i] - 10, 806, 20, ic, color, 1.7))
        b.append(text(xs[i], 842, lab, 9.5, INK if i == active else INK3, 600, "middle"))


def scr_home():
    b = [aurora(PH_W, PH_H)]
    phone_frame(b)
    # هدر
    b.append(text(392, 128, "مودم من", 21, INK, 800))
    b.append(icon_badge(80, 120, 17, "refresh", ACC, 17))
    b.append('<circle cx="392" cy="150" r="3.5" fill="%s"/>' % GREEN)
    b.append(text(380, 154, "متصل به مودم", 11, INK2, 500))
    # کارت سه‌بعدی
    b.append(glass(64, 168, 332, 244, 24, ACC))
    b.append(image(MODEM, 64, 176, 332, 210, 20))
    b.append(text(378, 402, "بکشید تا بچرخد · پینچ برای زوم", 10, INK3, 500))
    # KPI ۲×۲
    kpis = [("۷", "دستگاه متصل", ACC), ("۱۶", "مگابیت/ثانیه", ACC2), ("۴ روز", "آپتایم", GREEN), ("۱۹۲٫۱۶۸٫۱٫۱۰۰", "IP شما", AMBER)]
    pos = [(384, 432), (216, 432), (384, 512), (216, 512)]
    for (val, lab, col), (x, y) in zip(kpis, pos):
        bx = x - 160
        b.append(glass(bx, y, 160, 68, 20, col, shadow=False))
        b.append(text(x - 14, y + 32, val, 17 if len(val) < 10 else 13, INK, 800))
        b.append(text(x - 14, y + 52, lab, 10.5, INK2, 500))
    # کارت اطلاعات مودم
    b.append(glass(64, 596, 332, 92, 22, None))
    rows = [("مدل", "DSL-2640U/N"), ("فریم‌ور", "ME_1.05"), ("خط ADSL", "ADSL2+ · ۱۶ مگابیت")]
    for i, (k, v) in enumerate(rows):
        y = 622 + i * 22
        b.append(text(378, y, k, 11, INK3, 500))
        b.append(text(272, y, v, 11, INK, 600))
        if i:
            b.append(line(80, y - 14, 380, y - 14, INK3, 0.12))
    # کارت سازنده
    b.append(glass(64, 700, 332, 74, 22, AMBER))
    b.append(image(FACE, 84, 714, 46, 46, 23))
    b.append('<circle cx="107" cy="737" r="23" fill="none" stroke="#ffffff" stroke-opacity="0.45"/>')
    b.append(text(344, 730, "Ramin sangsefidi", 13, INK, 700, "end", rtl=False))
    b.append(text(344, 750, "سازندهٔ برنامه", 10.5, INK2, 500))
    nav_bar(b, 0)
    save(os.path.join(PDOCS, "screen-home.svg"), doc(PH_W, PH_H, "".join(b)))


def scr_devices():
    b = [aurora(PH_W, PH_H)]
    phone_frame(b)
    b.append(text(392, 128, "دستگاه‌های متصل", 19, INK, 800))
    b.append(icon_badge(80, 120, 17, "refresh", ACC, 16))
    b.append(text(386, 152, "۷ دستگاه در شبکهٔ شما", 11, INK2, 500))
    # نوار پیشرفت
    b.append('<rect x="64" y="166" width="332" height="6" rx="3" fill="#16202B"/>')
    b.append('<rect x="200" y="166" width="196" height="6" rx="3" fill="url(#barG)"/>')
    b.append(text(392, 190, "اسکن شبکه… ۶۲٪", 10, INK3, 500))
    # چیپ‌ها
    b.append(chip_row(392, 200, ["همه ۷", "گوشی ۳", "کامپیوتر ۲", "ناشناس ۲"], ACC, 7, 28, 11))
    # کارت دستگاه‌ها
    devs = [("iPhone رامین", "۱۹۲٫۱۶۸٫۱٫۱۰۰ · Apple", GREEN, "devices"),
            ("لپ‌تاپ Dell", "۱۹۲٫۱۶۸٫۱٫۱۰۱ · Dell", ACC, "devices"),
            ("تلویزیون هوشمند", "۱۹۲٫۱۶۸٫۱٫۱۰۴ · Samsung", ACC2, "globe"),
            ("دستگاه ناشناس", "۱۹۲٫۱۶۸٫۱٫۱۰۷ · نامشخص", RED, "block")]
    y = 244
    for name, sub, col, ic in devs:
        b.append(glass(64, y, 332, 92, 22, col, shadow=False))
        b.append(icon_badge(372, y + 46, 22, ic, col, 21))
        b.append(text(338, y + 38, name, 13.5, INK, 700))
        b.append(text(338, y + 58, sub, 10.5, INK2, 500))
        b.append(chip_s(100, y + 30, "قطع", RED, 26, 11))
        b.append(chip_s(160, y + 30, "پینگ", ACC, 26, 11))
        y += 104
    nav_bar(b, 1)
    defs = ('<linearGradient id="barG" x1="0" y1="0" x2="1" y2="0">'
            '<stop offset="0" stop-color="%s"/><stop offset="1" stop-color="%s"/></linearGradient>' % (ACC, ACC2))
    save(os.path.join(PDOCS, "screen-devices.svg"), doc(PH_W, PH_H, "".join(b), defs))


def scr_tools():
    b = [aurora(PH_W, PH_H)]
    phone_frame(b)
    b.append(text(392, 128, "ابزارها", 20, INK, 800))
    b.append(text(392, 150, "تست سرعت و ابزارهای شبکه", 11, INK2, 500))
    # تست سرعت
    b.append(glass(64, 168, 332, 190, 24, ACC))
    b.append(text(384, 202, "تست سرعت", 13, INK2, 600))
    b.append(text(384, 262, "۱۶٫۴", 44, INK, 800))
    b.append(text(300, 262, "Mbps", 14, INK3, 600, "end", rtl=False))
    b.append(text(384, 288, "دانلود · پینگ ۲۴ میلی‌ثانیه", 10.5, INK2, 500))
    for i in range(24):
        hgt = 8 + (i * 7 % 30)
        b.append('<rect x="%s" y="%s" width="7" height="%s" rx="3.5" fill="%s" opacity="%s"/>'
                 % (86 + i * 12, 336 - hgt, hgt, ACC if i < 17 else INK3, 0.85 if i < 17 else 0.3))
    # شبکهٔ شما
    b.append(glass(64, 374, 332, 128, 22, None))
    b.append(text(384, 402, "شبکهٔ شما", 12.5, INK2, 600))
    net = [("IP محلی", "۱۹۲٫۱۶۸٫۱٫۱۰۰"), ("درگاه", "۱۹۲٫۱۶۸٫۱٫۱"), ("زیرشبکه", "۲۵۵٫۲۵۵٫۲۵۵٫۰")]
    for i, (k, v) in enumerate(net):
        y = 428 + i * 24
        b.append(text(384, y, k, 11, INK3, 500))
        b.append(text(276, y, v, 11, INK, 600))
    # پینگ / DNS
    b.append(glass(64, 518, 332, 110, 22, GREEN))
    b.append(icon_badge(372, 556, 18, "terminal", GREEN, 17))
    b.append(text(344, 550, "پینگ و DNS", 12.5, INK, 700))
    b.append(text(344, 570, "پینگ ۱۹۲٫۱۶۸٫۱٫۱ → ۲ms", 10.5, INK2, 500))
    b.append(text(344, 588, "جستجوی DNS → ۳۸ms", 10.5, INK2, 500))
    # QR
    b.append(glass(64, 644, 332, 132, 22, AMBER))
    b.append(text(384, 674, "اشتراک وای‌فای با QR", 12.5, INK, 700))
    b.append('<rect x="86" y="684" width="76" height="76" rx="10" fill="#F2F6FB"/>')
    import random
    random.seed(7)
    for r in range(8):
        for c in range(8):
            if random.random() > 0.55:
                b.append('<rect x="%s" y="%s" width="7" height="7" rx="1.5" fill="#05070A"/>'
                         % (90 + c * 9, 688 + r * 9))
    b.append(text(384, 730, "مهمان بدون تایپ رمز وصل می‌شود", 10.5, INK2, 500))
    b.append(text(384, 750, "WPA2 · DSL_2640U", 10, INK3, 500, "end", rtl=False))
    nav_bar(b, 2)
    save(os.path.join(PDOCS, "screen-tools.svg"), doc(PH_W, PH_H, "".join(b)))


def scr_router():
    b = [aurora(PH_W, PH_H)]
    phone_frame(b)
    b.append(text(392, 128, "پنل مودم", 20, INK, 800))
    b.append(text(392, 150, "ورود خودکار انجام شد", 11, GREEN, 600))
    # نوار آدرس
    b.append(glass(64, 164, 332, 40, 20, None, shadow=False))
    b.append(icon(376, 174, 18, "lock", GREEN, 1.6))
    b.append(text(362, 189, "192.168.1.1", 11.5, INK, 600, "end", rtl=False))
    # قاب مرورگر
    b.append(glass(64, 216, 332, 322, 24, ACC))
    b.append('<rect x="72" y="224" width="316" height="306" rx="18" fill="#0A0F16"/>')
    b.append('<rect x="72" y="224" width="316" height="40" rx="18" fill="#121A24"/>')
    b.append('<rect x="72" y="252" width="316" height="12" fill="#121A24"/>')
    b.append(text(228, 250, "D-Link DSL-2640U", 10.5, INK, 700, "middle", rtl=False))
    b.append('<circle cx="100" cy="244" r="4" fill="%s"/><circle cx="88" cy="244" r="4" fill="%s"/><circle cx="76" cy="244" r="4" fill="%s"/>' % (RED, AMBER, GREEN))
    # فرم لاگین داخل صفحه
    b.append(text(360, 296, "ورود به تنظیمات", 12, INK2, 600))
    b.append('<rect x="96" y="312" width="272" height="30" rx="9" fill="#0E151E" stroke="#ffffff" stroke-opacity="0.10"/>')
    b.append(text(356, 332, "admin", 11, INK2, 500))
    b.append('<rect x="96" y="352" width="272" height="30" rx="9" fill="#0E151E" stroke="#ffffff" stroke-opacity="0.10"/>')
    b.append(text(356, 372, "••••••", 11, INK2, 500))
    b.append('<rect x="96" y="392" width="272" height="32" rx="10" fill="%s" fill-opacity="0.22" stroke="%s" stroke-opacity="0.5"/>' % (ACC, ACC))
    b.append(text(232, 413, "ورود خودکار", 11, INK, 700, "middle"))
    for i in range(4):
        b.append('<rect x="96" y="%s" width="%s" height="10" rx="5" fill="#ffffff" fill-opacity="0.08"/>'
                 % (444 + i * 20, 250 - i * 26))
    # اعتبارنامه
    b.append(glass(64, 552, 332, 108, 22, None))
    b.append(text(384, 580, "اطلاعات ورود (قابل ویرایش)", 12, INK2, 600))
    b.append('<rect x="80" y="594" width="300" height="26" rx="8" fill="#0E151E" stroke="#ffffff" stroke-opacity="0.10"/>')
    b.append(text(368, 612, "admin", 10.5, INK, 500, "end", rtl=False))
    b.append('<rect x="80" y="626" width="300" height="26" rx="8" fill="#0E151E" stroke="#ffffff" stroke-opacity="0.10"/>')
    b.append(text(368, 644, "••••••", 10.5, INK, 500, "end", rtl=False))
    # میان‌برها
    labels = ["DHCP", "MAC Filter", "Wireless", "System"]
    x = 392
    for i, lb in enumerate(labels):
        s, wd = chip(x, 676, lb, (ACC, AMBER, GREEN, ACC2)[i], 30, 11)
        b.append(s)
        x -= wd + 7
    b.append(glass(64, 720, 332, 56, 20, GREEN, shadow=False))
    b.append(icon(376, 738, 20, "shield", GREEN, 1.7))
    b.append(text(352, 744, "رمز با Android Keystore ذخیره می‌شود", 10.5, INK2, 500))
    nav_bar(b, 3)
    save(os.path.join(PDOCS, "screen-router.svg"), doc(PH_W, PH_H, "".join(b)))


def scr_about():
    b = [aurora(PH_W, PH_H)]
    phone_frame(b)
    b.append(text(392, 128, "درباره", 20, INK, 800))
    b.append(text(392, 150, "سازنده، مشخصات مودم و قابلیت‌ها", 11, INK2, 500))
    # کارت سازنده
    b.append(glass(64, 168, 332, 190, 26, AMBER))
    b.append(image(FACE, 208, 190, 96, 96, 48))
    b.append('<circle cx="256" cy="238" r="48" fill="none" stroke="#ffffff" stroke-opacity="0.5" stroke-width="1.4"/>')
    b.append(glow(256, 238, 78, 78, AMBER, 0.35))
    b.append(text(256, 306, "Ramin sangsefidi", 18, INK, 800, "middle", rtl=False))
    b.append(text(256, 330, "سازندهٔ برنامه", 11.5, AMBER, 600, "middle"))
    # مشخصات
    b.append(text(392, 392, "مشخصات مودم", 13, INK2, 700))
    b.append(glass(64, 404, 332, 168, 22, None))
    specs = [("مدل", "DSL-2640U/N"), ("پورت‌ها", "۱× RJ-11 · ۴× RJ-45"),
             ("استاندارد", "ADSL / ADSL2 / ADSL2+"), ("باند", "۲٫۴ گیگاهرتز · N150"),
             ("آدرس پیش‌فرض", "192.168.1.1"), ("کاربر / رمز", "admin / admin")]
    for i, (k, v) in enumerate(specs):
        y = 432 + i * 24
        b.append(text(384, y, k, 10.5, INK3, 500))
        b.append(text(272, y, v, 10.5, INK, 600))
        if i:
            b.append(line(80, y - 14, 380, y - 14, INK3, 0.10))
    # قابلیت‌ها
    b.append(text(392, 604, "قابلیت‌ها", 13, INK2, 700))
    b.append(glass(64, 616, 332, 152, 22, ACC2))
    feats = ["نمای سه‌بعدی چرخان با چراغ زنده", "فهرست دستگاه‌ها از DHCP مودم",
             "قطع دستگاه با فیلتر MAC", "تست سرعت، پینگ، DNS، QR وای‌فای",
             "هشدار دستگاه جدید در پس‌زمینه"]
    for i, f in enumerate(feats):
        y = 646 + i * 26
        b.append(icon(370, y - 11, 14, "check", GREEN, 2.2))
        b.append(text(354, y, f, 10.5, INK2, 500))
    b.append(text(256, 778, "نسخه ۱.۴.۰ — DL2640", 9.5, INK3, 500, "middle", rtl=False))
    nav_bar(b, 4)
    save(os.path.join(PDOCS, "screen-about.svg"), doc(PH_W, PH_H, "".join(b)))


# ---------------------------------------------------------------- diagrams

def features_grid():
    w, h = 1120, 700
    items = [
        ("cube", "نمای سه‌بعدی چرخان", "مش واقعی مدل، رندر سخت‌افزاری", ACC),
        ("bell", "چراغ‌های کهربایی زنده", "وضعیت Power/DSL/Internet/LAN", AMBER),
        ("lock", "ورود خودکار به پنل", "admin/admin یا رمز ذخیره‌شده", GREEN),
        ("devices", "دستگاه‌های متصل", "جدول DHCP + اسکن محلی", ACC2),
        ("block", "قطع دستگاه", "فیلتر MAC + راهنمای دستی", RED),
        ("gauge", "تست سرعت", "دانلود/آپلود و پینگ", ACC),
        ("terminal", "ابزار شبکه", "پینگ، DNS، اسکن پورت", GREEN),
        ("qr", "QR وای‌فای", "اشتراک مهمان بدون رمز", AMBER),
    ]
    b = [aurora(w, h, ((0.8, 0.1, ACC, 0.28), (0.2, 0.9, ACC2, 0.24)))]
    b.append(text(w - 60, 62, "قابلیت‌ها", 30, INK, 800))
    b.append(text(w - 60, 92, "۸ قابلیت اصلی از ۳۷ قابلیت برنامه", 15, INK2, 500))
    tw, th = 250, 260
    right = w - 56
    xs = [right - tw - (tw + 18) * i for i in range(4)]
    ys = [128, 128 + th + 22]
    for i, (ic, title, sub, col) in enumerate(items):
        x = xs[i % 4]
        y = ys[i // 4]
        b.append(glass(x, y, tw, th, 26, col))
        b.append(icon_badge(x + tw - 54, y + 54, 30, ic, col, 30))
        b.append(text(x + tw - 24, y + 128, title, 16, INK, 700))
        # توضیح دوخطی
        b.append(text(x + tw - 24, y + 156, sub, 11.5, INK2, 500))
        b.append(line(x + 22, y + th - 22, x + tw - 22, y + th - 22, INK3, 0.16))
    save(os.path.join(PDOCS, "features.svg"), doc(w, h, "".join(b)))


def architecture():
    w, h = 1120, 560
    b = [aurora(w, h, ((0.5, 0.05, ACC2, 0.30), (0.15, 0.9, ACC, 0.24)))]
    b.append(text(w - 60, 62, "معماری برنامه", 30, INK, 800))
    b.append(text(w - 60, 92, "چهار لایهٔ روشن، بدون کتابخانهٔ گرافیکی سنگین", 15, INK2, 500))
    layers = [
        ("رابط کاربری", "Screens · Widgets · Modem3DView · AuroraView", ACC),
        ("وضعیت مشترک", "Repo — StateFlow برای وضعیت، دستگاه‌ها و پیام‌ها", ACC2),
        ("دسترسی به مودم", "RouterApi · Html · NetScan · NetTools · SpeedTest", GREEN),
        ("مودم و شبکهٔ محلی", "http://192.168.1.1 · DHCP · MAC Filter · ADSL · LAN", AMBER),
    ]
    y = 122
    for i, (title, sub, col) in enumerate(layers):
        b.append(glass(80, y, 960, 84, 24, col))
        b.append(icon_badge(986, y + 42, 26, ("cube", "shield", "router", "globe")[i], col, 25))
        b.append(text(940, y + 38, title, 17, INK, 700))
        b.append(text(940, y + 62, sub, 11.5, INK2, 500, rtl=i != 0))
        if i < 3:
            b.append(icon(534, y + 88, 26, "arrow", INK2, 2.0))
            b.append(line(80, y + 100, 1040, y + 100, INK3, 0.10))
        y += 104
    b.append(chip_row(w - 80, h - 46, ["Kotlin", "Coroutines", "OkHttp", "WorkManager", "ZXing"], ACC, 9, 32, 12))
    save(os.path.join(PDOCS, "architecture.svg"), doc(w, h, "".join(b)))


def login_flow():
    w, h = 1120, 400
    b = [aurora(w, h, ((0.85, 0.2, GREEN, 0.22), (0.3, 0.85, ACC, 0.26)))]
    b.append(text(w - 60, 58, "سه لایهٔ ورود به مودم", 28, INK, 800))
    b.append(text(w - 60, 88, "برای فریم‌ورهای مختلف DSL-2640U — از اختصاصی تا عمومی", 14, INK2, 500))
    steps = [
        ("۱", "ورود اختصاصی", "POST /cgi-bin/webproc\nobj-action=auth", ACC),
        ("۲", "ورود عمومی فرم", "پیدا کردن فرم لاگین صفحهٔ اصلی\nو ارسال آن", ACC2),
        ("۳", "پنل داخلی + JS", "WebView + تزریق جاوااسکریپت\nو پاسخ خودکار Basic Auth", GREEN),
    ]
    tw = 310
    x = w - 60 - tw
    for i, (num, title, sub, col) in enumerate(steps):
        b.append(glass(x, 130, tw, 200, 26, col))
        b.append('<circle cx="%s" cy="%s" r="22" fill="%s" fill-opacity="0.18" stroke="%s" stroke-opacity="0.5"/>'
                 % (x + tw - 44, 176, col, col))
        b.append(text(x + tw - 44, 184, num, 18, INK, 800, "middle"))
        b.append(text(x + tw - 24, 232, title, 16, INK, 700))
        for j, ln in enumerate(sub.split("\n")):
            b.append(text(x + tw - 24, 258 + j * 20, ln, 11, INK2, 500, rtl=not ln.startswith("POST")))
        if i < 2:
            b.append(icon(x - 26, 222, 20, "arrow", INK3, 1.8))
        x -= tw + 40
    b.append(text(w / 2, 372, "اگر همه ناموفق بود: راهنما و لینک مستقیم پنل نمایش داده می‌شود",
                  12, INK3, 500, "middle"))
    save(os.path.join(PDOCS, "login-flow.svg"), doc(w, h, "".join(b)))


# ---------------------------------------------------------------- main

def main():
    os.makedirs(DOCS, exist_ok=True)
    hub_hero()
    divider()
    button(os.path.join(DOCS, "btn-universal.svg"), "دانلود آخرین نسخه",
           "همهٔ گوشی‌ها", "۱۴ مگابایت", ACC, "download", "v1.4.0 · universal")
    button(os.path.join(DOCS, "btn-arm64.svg"), "نسخهٔ ۶۴ بیتی",
           "اکثر گوشی‌های امروزی", "", ACC2, "download", "arm64-v8a")
    button(os.path.join(DOCS, "btn-arm32.svg"), "نسخهٔ ۳۲ بیتی",
           "گوشی‌های قدیمی‌تر", "", ACC, "download", "armeabi-v7a")
    button(os.path.join(DOCS, "btn-all.svg"), "همهٔ نسخه‌ها",
           "صفحهٔ ریلیزها در گیت‌هاب", "", GREEN, "arrow", "releases")
    button(os.path.join(DOCS, "btn-car.svg"), "دانلود بازی ماشین‌ساز",
           "نسخهٔ پایدار برای اندروید", "۷۵ مگابایت", GREEN, "download", "v2.0.1")

    project_card(os.path.join(DOCS, "card-modem-glass.svg"),
                 "مودم من",
                 "DL2640 · Android · Kotlin · v1.4.0",
                 ["نمای سه‌بعدی بزرگ با چرخش خودکار و چراغ زنده",
                  "رابط انگلیسی، اسکنر MAC با دوربین و بکاپ واقعی",
                  "ورود خودکار به پنل + اجرای اکشن‌های واقعی مودم"],
                 ["Kotlin", "۳۷ قابلیت", "۱۴ مگابایت", "اندروید ۸+"],
                 image(MODEM, 68, 60, 400, 260, 24))
    project_card(os.path.join(DOCS, "card-car-sim.svg"),
                 "ماشین‌ساز سه‌بعدی",
                 "Car Builder · Godot 4 · Android · v2.0.1",
                 ["بازی مونتاژ و شخصی‌سازی خودرو در محیط سه‌بعدی",
                  "ساخته‌شده با موتور Godot 4 و رابط فارسی",
                  "آخرین نسخهٔ پایدار: ۲.۰.۱"],
                 ["Godot 4", "3D", "۷۵ مگابایت", "اندروید"],
                 car_art(68, 60, 400, 260), GREEN)

    project_hero()
    scr_home()
    scr_devices()
    scr_tools()
    scr_router()
    scr_about()
    features_grid()
    architecture()
    login_flow()

    # Focused modules keep each project's artwork reproducible from one entry point.
    import project_readme_assets
    project_readme_assets.generate()
    import adb_readme_assets
    adb_readme_assets.generate()
    # Modem Glass v1.2 uses the English LTR phone mockups in screens_en.py.
    import screens_en
    screens_en.main()

    if "--png" in sys.argv:
        out = sys.argv[sys.argv.index("--png") + 1]
        render_png(out)


def render_png(outdir):
    try:
        import resvg_py
    except ImportError:
        print("resvg_py نصب نیست — پیش‌نمای PNG ساخته نشد")
        return
    os.makedirs(outdir, exist_ok=True)
    fonts = os.path.expanduser("~/.fonts")
    bases = [DOCS, PDOCS, ADOCS,
             os.path.join(ROOT, "پروژه", "arena-web", "docs"),
             os.path.join(ROOT, "پروژه", "car-builder", "docs")]
    for base in bases:
        if not os.path.isdir(base):
            continue
        for name in sorted(os.listdir(base)):
            if not name.endswith(".svg"):
                continue
            p = os.path.join(base, name)
            png = resvg_py.svg_to_bytes(svg_path=p, font_dirs=[fonts], dpi=110)
            # Keep same-named project heroes from overwriting one another.
            rel = os.path.relpath(p, ROOT).replace(os.sep, "__")
            with open(os.path.join(outdir, rel.replace(".svg", ".png")), "wb") as fh:
                fh.write(bytes(png))
            print("png", rel)


if __name__ == "__main__":
    main()
