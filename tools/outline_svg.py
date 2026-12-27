#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""تبدیل متن SVG به مسیر برداری (outline).

چرا: متن SVG همیشه با فونتِ رندرکننده کشیده می‌شود و چون فونت Vazirmatn روی
سیستم کاربر نصب نیست، هر مرورگر فونت جانشین با عرض متفاوت می‌گیرد. نتیجه:
متن فارسی یا از کادر بیرون می‌زند یا وسط کادر نمی‌نشیند (و `text-anchor` برای
متن RTL در مرورگرها و رندرکننده‌ها دو معنای متفاوت دارد).

راه‌حل: هر متن یک‌بار با Vazirmatn شکل‌دهی (HarfBuzz) و به مسیر برداری تبدیل
می‌شود. خروجی دیگر به فونت سیستم وابسته نیست و در همهٔ مرورگرها دقیقاً یک‌جور
دیده می‌شود.

    python3 tools/outline_svg.py docs modem-glass/docs adb-clip-sync/docs

قواعد هندسی که رعایت می‌شود (همان چیزی که طرح با آن ساخته شده):
    text-anchor="end"    → لبهٔ راستِ متن روی x
    text-anchor="start"  → لبهٔ چپِ متن روی x
    text-anchor="middle" → مرکزِ متن روی x
`direction="rtl"` فقط برای تعیین جهت پایهٔ حافظه (bidi) استفاده می‌شود.
"""
import glob
import os
import re
import sys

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

ARABIC_RANGES = (
    (0x0600, 0x06FF), (0x0750, 0x077F), (0x08A0, 0x08FF),
    (0xFB50, 0xFDFF), (0xFE70, 0xFEFF),
)


def _is_arabic(ch):
    o = ord(ch)
    return any(a <= o <= b for a, b in ARABIC_RANGES)


# --------------------------------------------------------------------- fonts
class FontSet:
    def __init__(self):
        import uharfbuzz as hb
        from fontTools.ttLib import TTFont
        self.hb = hb
        self.ttlib = TTFont
        self.cache = {}

    def _path(self, weight):
        name = "Vazirmatn-%s.ttf" % WEIGHT_FILE.get(int(weight), "Regular")
        for d in FONT_DIRS:
            p = os.path.join(d, name)
            if os.path.exists(p):
                return p
        return None

    def get(self, weight):
        weight = int(weight)
        if weight in self.cache:
            return self.cache[weight]
        path = self._path(weight)
        if not path:
            raise SystemExit(
                "فونت Vazirmatn پیدا نشد. Vazirmatn-<weight>.ttf را در ~/.fonts بگذارید\n"
                "(https://github.com/rastikerdar/vazirmatn)")
        blob = self.hb.Blob.from_file_path(path)
        face = self.hb.Face(blob)
        hb_font = self.hb.Font(face)
        hb_font.scale = (face.upem, face.upem)
        tt = self.ttlib(path)
        self.cache[weight] = dict(font=hb_font, upem=face.upem, tt=tt,
                                  glyphs=tt.getGlyphSet(),
                                  order=tt.getGlyphOrder())
        return self.cache[weight]


FONTS = None


def _shape_run(text, weight, rtl):
    f = FONTS.get(weight)
    hb = FONTS.hb
    buf = hb.Buffer()
    buf.add_str(text)
    buf.direction = "rtl" if rtl else "ltr"
    buf.script = "Arab" if rtl else "Latn"
    buf.language = "fa" if rtl else "en"
    hb.shape(f["font"], buf)
    out = []
    order = f["order"]
    for info, pos in zip(buf.glyph_infos, buf.glyph_positions):
        out.append(dict(name=order[info.codepoint],
                        adv=pos.x_advance, dx=pos.x_offset, dy=pos.y_offset))
    return out


def layout(text, size, weight=500, spacing=0.0, base_dir=None):
    """متن را به قطعه‌های هم‌جهت می‌شکند و گلایف‌های هر قطعه را برمی‌گرداند."""
    from bidi.algorithm import get_display
    if base_dir is None:
        base_dir = "R" if any(_is_arabic(c) for c in text) else "L"
    visual = get_display(text, base_dir=base_dir)
    # تقسیم رشتهٔ بصری به قطعه‌های عربی / غیرعربی
    runs, cur, cur_arabic = [], "", None
    for ch in visual:
        a = _is_arabic(ch)
        if cur and a != cur_arabic:
            runs.append((cur, cur_arabic))
            cur = ""
        cur_arabic = a
        cur += ch
    if cur:
        runs.append((cur, cur_arabic))

    scale = size / 1000.0  # در ادامه با upem جایگزین می‌شود
    out = []
    for run_text, is_ar in runs:
        f = FONTS.get(weight)
        scale = size / float(f["upem"])
        logical = run_text[::-1] if is_ar else run_text
        # HarfBuzz برای جهت rtl هم گلایف‌ها را به ترتیب بصری (چپ‌به‌راست) و با
        # advance مثبت برمی‌گرداند؛ پس فقط کافی است پشت‌سرهم چیده شوند.
        glyphs = _shape_run(logical, weight, rtl=is_ar)
        placed = []
        for g in glyphs:
            placed.append(dict(name=g["name"],
                               dx=g["dx"] * scale,
                               dy=g["dy"] * scale,
                               adv=g["adv"] * scale))
        out.append(placed)
    return out


def text_width(text, weight=400, size=16, spacing=0.0, base_dir=None):
    """عرض دقیق متن با همین فونت (برای بازبینی جا شدن متن در کادر)."""
    runs = layout(text, size, weight, spacing, base_dir)
    return sum(g["adv"] for run in runs for g in run) + max(0, len(text) - 1) * spacing


# --------------------------------------------------------------------- svg i/o
GLYPH_CACHE = {}


def glyph_path(weight, name):
    key = (int(weight), name)
    if key in GLYPH_CACHE:
        return GLYPH_CACHE[key]
    from fontTools.pens.svgPathPen import SVGPathPen
    f = FONTS.get(weight)
    pen = SVGPathPen(f["glyphs"])
    f["glyphs"][name].draw(pen)
    d = pen.getCommands()
    GLYPH_CACHE[key] = d
    return d


def _num(v):
    s = ("%.2f" % v).rstrip("0").rstrip(".")
    return s if s not in ("", "-0") else "0"


def text_to_group(attrs, content, defs_out):
    """یک <text> را به <g> از <use>های مسیر تبدیل می‌کند."""
    try:
        x = float(attrs.get("x", 0))
        y = float(attrs.get("y", 0))
        size = float(attrs.get("font-size", 16))
        weight = int(float(attrs.get("font-weight", 400)))
        spacing = float(attrs.get("letter-spacing", 0) or 0)
    except ValueError:
        return None
    anchor = attrs.get("text-anchor", "start")
    direction = attrs.get("direction")
    base_dir = "R" if direction == "rtl" else ("L" if direction == "ltr" else None)
    fill = attrs.get("fill", "#000000")
    opacity = attrs.get("fill-opacity", "1")
    text = content
    if not text.strip():
        return None
    runs = layout(text, size, weight, spacing, base_dir)
    width = sum(g["adv"] for run in runs for g in run) + max(0, len(text) - 1) * spacing

    cursor = {"end": x - width, "start": x, "middle": x - width / 2.0}.get(anchor, x)
    f = FONTS.get(weight)
    upem = float(f["upem"])
    scale = size / upem

    uses = []
    for run in runs:
        for g in run:
            px = cursor + g["dx"]
            py = y - g["dy"]
            gid = "g%d_%s" % (weight, g["name"])
            if g["name"] not in GLYPH_CACHE:
                pass
            d = glyph_path(weight, g["name"])
            if gid not in defs_out:
                defs_out[gid] = d
            uses.append('<use href="#%s" transform="translate(%s,%s) scale(%s,-%s)"/>'
                        % (gid, _num(px), _num(py), ("%.6f" % scale).rstrip("0").rstrip("."),
                           ("%.6f" % scale).rstrip("0").rstrip(".")))
            cursor += g["adv"] + spacing
    if not uses:
        return None
    op = "" if opacity in ("1", "1.0", 1) else ' fill-opacity="%s"' % opacity
    return '<g fill="%s"%s>%s</g>' % (fill, op, "".join(uses))


TEXT_RE = re.compile(r"<text\b([^>]*)>(.*?)</text>", re.S)
ATTR_RE = re.compile(r'([a-zA-Z:_-]+)\s*=\s*"([^"]*)"')


def _unescape(s):
    return (s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", '"')
             .replace("&apos;", "'").replace("&amp;", "&"))


def outline_svg(svg):
    defs = {}
    def repl(m):
        attrs = dict(ATTR_RE.findall(m.group(1)))
        return text_to_group(attrs, _unescape(m.group(2)), defs) or m.group(0)

    body = TEXT_RE.sub(repl, svg)
    if not defs:
        return body, 0
    glyph_defs = "".join('<path id="%s" d="%s"/>' % (k, v) for k, v in sorted(defs.items()))
    block = "<defs>%s</defs>" % glyph_defs
    # بعد از تگ باز ریشه اضافه می‌کنیم
    m = re.search(r"(<svg\b[^>]*>)", body)
    body = body[:m.end()] + block + body[m.end():]
    return body, len(defs)


def main(argv):
    global FONTS
    FONTS = FontSet()
    targets = argv[1:] or ["docs", "modem-glass/docs", "adb-clip-sync/docs"]
    files = []
    for t in targets:
        files += sorted(glob.glob(os.path.join(t, "*.svg"))) if os.path.isdir(t) else sorted(glob.glob(t))
    for f in files:
        src = open(f, encoding="utf-8").read()
        if "<text" not in src:
            continue
        out, nglyphs = outline_svg(src)
        assert "<text" not in out, f
        open(f, "w", encoding="utf-8").write(out)
        print("outlined %-42s glyphs=%d size=%dKB" % (f, nglyphs, len(out) // 1024))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
