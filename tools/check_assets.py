#!/usr/bin/env python3
"""بازبینی تصاویر SVG مخزن.

قیود:
۱. هیچ `<text>` نمانده باشد (همهٔ متن‌ها باید به مسیر برداری تبدیل شده باشند،
   وگرنه جای متن به فونت سیستم کاربر وابسته می‌شود).
۲. همهٔ گلایف‌ها (`<use href="#...">`) داخل بوم تصویر باشند (متن بیرون‌زده نباشد).
۳. هر `<use>` به یک `<path>` موجود در `<defs>` اشاره کند و مسیرش معتبر باشد.
۴. فایل XML معتبر باشد.

اجرا:  python3 tools/check_assets.py [dir ...]
"""

import glob
import os
import re
import sys
import xml.etree.ElementTree as ET

SVG = "{http://www.w3.org/2000/svg}"
TRANSFORM = re.compile(r"translate\(\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*\)\s*scale\(\s*(-?[\d.]+)\s*,\s*(-?[\d.]+)\s*\)")
DEFAULT_DIRS = ["docs"] + [os.path.join("پروژه", d, "docs") for d in
                           sorted(os.listdir("پروژه"))] if os.path.isdir("پروژه") else ["docs"]
MARGIN = 1.0  # گلایف کمی از جعبه بیرون می‌زند (overshoot) — خطای واقعی نیست


def path_bounds(d, cache={}):
    if d in cache:
        return cache[d]
    from fontTools.svgLib.path import parse_path
    from fontTools.pens.boundsPen import BoundsPen

    bp = BoundsPen(None)
    parse_path(d, bp)
    cache[d] = bp.bounds
    return bp.bounds


def check(path):
    """فهرست ایرادهای یک فایل."""
    problems = []
    try:
        root = ET.parse(path).getroot()
    except ET.ParseError as exc:
        return ["XML نامعتبر: %s" % exc]

    if any(el.tag.endswith("}text") or el.tag == "text" for el in root.iter()):
        problems.append("متن تبدیل‌نشده (<text>) دارد — tools/outline_svg.py را اجرا کنید")

    width = float(re.sub(r"[^\d.]", "", root.get("width", "0") or 0) or 0)
    height = float(re.sub(r"[^\d.]", "", root.get("height", "0") or 0) or 0)
    view = root.get("viewBox")
    if not width or not height:
        if view:
            parts = [float(v) for v in view.replace(",", " ").split()]
            width, height = parts[2], parts[3]
        else:
            return problems

    paths = {}
    for el in root.iter(SVG + "path"):
        if el.get("id"):
            paths[el.get("id")] = el.get("d", "")

    outside = 0
    worst = None
    for el in root.iter(SVG + "use"):
        href = el.get("href") or el.get("{http://www.w3.org/1999/xlink}href") or ""
        gid = href.lstrip("#")
        d = paths.get(gid)
        if d is None:
            problems.append("ارجاع به مسیر ناموجود: %s" % href)
            continue
        m = TRANSFORM.search(el.get("transform", ""))
        if not m:
            problems.append("transform نامعتبر در <use %s>" % href)
            continue
        tx, ty, sx, sy = (float(v) for v in m.groups())
        box = path_bounds(d)
        if box is None:
            continue
        x0, y0 = tx + box[0] * sx, ty + box[1] * sy
        x1, y1 = tx + box[2] * sx, ty + box[3] * sy
        if min(x0, y0) < -MARGIN or max(x1, y1) > max(width, height) + MARGIN or x0 > width + MARGIN or y1 > height + MARGIN:
            outside += 1
            if worst is None:
                worst = (round(x0, 1), round(y0, 1), round(x1, 1), round(y1, 1))
        if x1 < -MARGIN or y1 < -MARGIN:
            outside += 1
    if outside:
        problems.append("%d گلایف بیرون از بوم (نمونه: %s، بوم %gx%g)"
                        % (outside, worst, width, height))
    return problems


def main(argv):
    targets = argv[1:] or DEFAULT_DIRS
    files = []
    for t in targets:
        files += sorted(glob.glob(os.path.join(t, "*.svg"))) if os.path.isdir(t) else sorted(glob.glob(t))
    bad = 0
    for f in files:
        problems = check(f)
        if problems:
            bad += 1
            print("✗", f)
            for p in problems:
                print("   -", p)
    print("\n%d فایل بررسی شد، %d فایل ایراد دارد." % (len(files), bad))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
