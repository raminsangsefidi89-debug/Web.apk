#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""ابزار چیدمان متن فارسی (RTL) در SVG.

مشکل: در SVG، مقدار `text-anchor` نسبت به «ابتدا/انتهای منطقی» متن معنا می‌شود.
برای متنی که `direction="rtl"` دارد، مرورگرها (Chrome/Firefox/Safari) و
librsvg «end» را لبهٔ چپ متن و «start» را لبهٔ راست متن می‌گیرند؛ ولی بعضی
رندرکننده‌ها (resvg) آن را صرفاً لبهٔ هندسی راست/چپ می‌گیرند. نتیجه این‌که یک
تصویر در گیت‌هاب و در پیش‌نمای محلی دو جای مختلف می‌نشیند و متن‌ها از کادر
بیرون می‌زنند.

راه‌حل: متن‌های فارسی را با `text-anchor="middle"` و مرکز محاسبه‌شده می‌نویسیم.
«middle» به جهت متن وابسته نیست، پس همهٔ رندرکننده‌ها یک نتیجه می‌دهند.

    python3 tools/rtl_text.py docs modem-glass/docs     # اصلاح فایل‌های موجود
    from rtl_text import measure                         # استفاده در سازنده‌ها
"""
import glob
import os
import re
import sys

# فونت‌هایی که برای اندازه‌گیری عرض متن استفاده می‌شوند (Vazirmatn).
FONT_DIRS = [
    os.path.expanduser("~/.fonts"),
    os.path.expanduser("~/.local/share/fonts"),
    "/usr/share/fonts/truetype/vazirmatn",
    "/usr/local/share/fonts",
]
WEIGHT_FILE = {
    100: "Thin", 200: "ExtraLight", 300: "Light", 400: "Regular", 500: "Medium",
    600: "SemiBold", 700: "Bold", 800: "ExtraBold", 900: "Black",
}

_hb = None
_faces = {}


def _font_path(weight):
    name = "Vazirmatn-%s.ttf" % WEIGHT_FILE.get(int(weight), "Regular")
    for d in FONT_DIRS:
        p = os.path.join(d, name)
        if os.path.exists(p):
            return p
    return None


def _face(weight):
    global _hb
    weight = int(weight)
    if weight in _faces:
        return _faces[weight]
    try:
        if _hb is None:
            import uharfbuzz as hb
            _hb = hb
        path = _font_path(weight)
        if not path:
            _faces[weight] = None
            return None
        blob = _hb.Blob.from_file_path(path)
        face = _hb.Face(blob)
        face = _hb.Font(face)
        _faces[weight] = face
    except Exception:
        _faces[weight] = None
    return _faces[weight]


def _estimate(s, size):
    """تخمین عرض متن وقتی فونت در دسترس نیست (خطای حدود ±۱۰٪)."""
    em = 0.0
    for ch in s:
        o = ord(ch)
        if ch == "\u200c":            # نیم‌فاصله
            em += 0.0
        elif ch == " ":
            em += 0.26
        elif 0x6F0 <= o <= 0x6F9 or 0x660 <= o <= 0x669:
            em += 0.55                      # ارقام
        elif 0x600 <= o <= 0x6FF or 0xFB50 <= o <= 0xFEFF:
            em += 0.52                      # حروف فارسی/عربی
        elif ch.isupper():
            em += 0.68
        elif ch.isalpha():
            em += 0.54
        else:
            em += 0.30
    return em * size


def measure(s, size, weight=600, spacing=0.0):
    """عرض متن (به پیکسل) با همان فونت و اندازهٔ SVG."""
    font = _face(weight)
    if font is None:
        return _estimate(s, size) + max(0, len(s) - 1) * spacing
    try:
        upem = font.face.upem
        font.scale = (upem, upem)
        buf = _hb.Buffer()
        buf.add_str(s)
        buf.guess_segment_properties()
        _hb.shape(font, buf)
        adv = sum(p.x_advance for p in buf.glyph_positions)
        w = adv / float(upem) * float(size)
        return w + max(0, len(s) - 1) * float(spacing)
    except Exception:
        return _estimate(s, size) + max(0, len(s) - 1) * spacing


# --------------------------------------------------------------- svg rewriting
TEXT_RE = re.compile(r"<text\b([^>]*)>(.*?)</text>", re.S)
ATTR_RE = re.compile(r'([a-zA-Z:_-]+)\s*=\s*"([^"]*)"')


def _unescape(s):
    return (s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", '"')
             .replace("&apos;", "'").replace("&amp;", "&"))


def _reshape(tag_attrs, content):
    """دمدل متن RTL را به anchor=middle با مرکز درست تبدیل می‌کند."""
    anchor = tag_attrs.get("text-anchor", "start")
    if tag_attrs.get("direction") != "rtl" or anchor not in ("start", "end"):
        return None
    try:
        x = float(tag_attrs["x"])
        size = float(tag_attrs.get("font-size", 16))
        weight = float(tag_attrs.get("font-weight", 400))
        spacing = float(tag_attrs.get("letter-spacing", 0) or 0)
    except (KeyError, ValueError):
        return None
    w = measure(_unescape(content), size, weight, spacing)
    new_x = x - w / 2.0 if anchor == "end" else x + w / 2.0
    out = {}
    for k, v in tag_attrs.items():
        if k == "text-anchor":
            out[k] = "middle"
        elif k == "x" and "x" in tag_attrs:
            out[k] = ("%.2f" % new_x).rstrip("0").rstrip(".")
        else:
            out[k] = v
    return out


def fix_text(svg):
    """همهٔ <text direction="rtl"> داخل یک رشتهٔ SVG را اصلاح می‌کند."""
    def repl(m):
        attrs = dict(ATTR_RE.findall(m.group(1)))
        new = _reshape(attrs, m.group(2))
        if new is None:
            return m.group(0)
        head = "".join(' %s="%s"' % (k, v) for k, v in new.items())
        return "<text%s>%s</text>" % (head, m.group(2))
    return TEXT_RE.sub(repl, svg)


def fix_file(path):
    with open(path, encoding="utf-8") as fh:
        src = fh.read()
    out = fix_text(src)
    changed = out != src
    if changed:
        with open(path, "w", encoding="utf-8") as fh:
            fh.write(out)
    return changed


def main(argv):
    targets = argv[1:] or ["docs", "modem-glass/docs"]
    files = []
    for t in targets:
        if os.path.isdir(t):
            files += sorted(glob.glob(os.path.join(t, "*.svg")))
        else:
            files += sorted(glob.glob(t))
    n = 0
    for f in files:
        if fix_file(f):
            n += 1
            print("fixed", f)
    print("%d/%d file(s) updated" % (n, len(files)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
