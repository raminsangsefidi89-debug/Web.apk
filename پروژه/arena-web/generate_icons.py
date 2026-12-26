#!/usr/bin/env python3
"""تولید آیکون R سه‌بعدی طلایی — Adaptive Icon + Legacy PNG
- پس‌زمینه تیره گرادیانی
- R فقط داخل ناحیه امن مرکزی ۶۶dp از ۱۰۸dp (تا بریده نشود)
- افکت 3D: سایه، لبه تیره طلایی، گرادیان طلایی، هایلایت
"""
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import os

BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "app", "src", "main", "res")
FONT_PATH = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

def load_font(size):
    return ImageFont.truetype(FONT_PATH, size)

def make_background(size):
    """پس‌زمینه تیره گرادیان شعاعی"""
    img = Image.new("RGB", (size, size), "#0B0B10")
    draw = ImageDraw.Draw(img)
    cx, cy = size // 2, size // 2
    max_r = int(size * 0.75)
    # حلقه‌های گرادیان از مرکز به بیرون
    steps = 60
    for i in range(steps, 0, -1):
        r = int(max_r * i / steps)
        t = i / steps  # 1=مرکز، 0=لبه
        # مرکز #1A1A24 -> لبه #050508
        cr = int(0x05 + (0x1A - 0x05) * t)
        cg = int(0x05 + (0x1A - 0x05) * t)
        cb = int(0x08 + (0x24 - 0x08) * t)
        draw.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(cr, cg, cb))
    # وینیت لبه
    return img

def make_gold_gradient(size, w, h):
    """گرادیان طلایی عمودی برای متن"""
    grad = Image.new("RGB", (w, h))
    draw = ImageDraw.Draw(grad)
    stops = [
        (0.0, (255, 243, 196)),   # #FFF3C4
        (0.35, (255, 215, 0)),    # #FFD700
        (0.70, (212, 160, 23)),   # #D4A017
        (1.0, (138, 109, 27)),    # #8A6D1B
    ]
    for y in range(h):
        t = y / max(1, h - 1)
        # interpolate
        for i in range(len(stops) - 1):
            t0, c0 = stops[i]
            t1, c1 = stops[i + 1]
            if t0 <= t <= t1:
                f = (t - t0) / (t1 - t0) if t1 > t0 else 0
                r = int(c0[0] + (c1[0] - c0[0]) * f)
                g = int(c0[1] + (c1[1] - c0[1]) * f)
                b = int(c0[2] + (c1[2] - c0[2]) * f)
                break
        draw.line([(0, y), (w, y)], fill=(r, g, b))
    return grad

def draw_golden_R(canvas_size, r_fraction=0.61):
    """رسم R طلایی سه‌بعدی روی بوم شفاف — برگرداندن تصویر RGBA"""
    img = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    # اندازه فونت: R باید داخل 61% مرکزی بماند
    font_size = int(canvas_size * r_fraction * 0.95)
    font = load_font(font_size)
    # اندازه متن
    tmp = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    d = ImageDraw.Draw(tmp)
    bbox = d.textbbox((0, 0), "R", font=font)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    cx, cy = canvas_size // 2, canvas_size // 2
    x = cx - tw // 2 - bbox[0]
    y = cy - th // 2 - bbox[1]

    # 1) درخشش (glow) — متن طلایی تار
    glow = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.text((x, y), "R", font=font, fill=(255, 215, 0, 90))
    glow = glow.filter(ImageFilter.GaussianBlur(radius=canvas_size * 0.03))
    img = Image.alpha_composite(img, glow)

    # 2) سایه تیره
    shadow = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    off = max(2, canvas_size // 72)
    sd.text((x + off, y + off * 2), "R", font=font, fill=(0, 0, 0, 140))
    shadow = shadow.filter(ImageFilter.GaussianBlur(radius=canvas_size * 0.012))
    img = Image.alpha_composite(img, shadow)

    # 3) لبه تیره طلایی (3D depth) — چند لایه offset
    for i in range(4, 0, -1):
        layer = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
        ld = ImageDraw.Draw(layer)
        ld.text((x + i, y + i), "R", font=font, fill=(138, 109, 27, 255))
        img = Image.alpha_composite(img, layer)

    # 4) متن اصلی با گرادیان طلایی (ماسک متن)
    mask = Image.new("L", (canvas_size, canvas_size), 0)
    md = ImageDraw.Draw(mask)
    md.text((x, y), "R", font=font, fill=255)
    grad = make_gold_gradient(canvas_size, canvas_size, canvas_size).convert("RGBA")
    img.paste(grad, (0, 0), mask)

    # 5) هایلایت سفید در نیمه بالا (براقیت 3D)
    hl = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    hd = ImageDraw.Draw(hl)
    hd.text((x - 1, y - 2), "R", font=font, fill=(255, 255, 255, 70))
    # فقط نیمه بالا را نگه دار
    for yy in range(canvas_size // 2, canvas_size):
        for xx in range(canvas_size):
            hl.putpixel((xx, yy), (0, 0, 0, 0))
    img = Image.alpha_composite(img, hl)

    return img

def save_legacy():
    densities = [
        ("mdpi", 48),
        ("hdpi", 72),
        ("xhdpi", 96),
        ("xxhdpi", 144),
        ("xxxhdpi", 192),
    ]
    for name, size in densities:
        bg = make_background(size).convert("RGBA")
        # R در 60% مرکزی
        r_img = draw_golden_R(size, r_fraction=0.60)
        out = Image.alpha_composite(bg, r_img)
        out_dir = os.path.join(BASE, f"mipmap-{name}")
        os.makedirs(out_dir, exist_ok=True)
        out.convert("RGB").save(os.path.join(out_dir, "ic_launcher.png"))
        # round: ماسک دایره‌ای
        mask = Image.new("L", (size, size), 0)
        md = ImageDraw.Draw(mask)
        md.ellipse([0, 0, size, size], fill=255)
        rounded = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        rounded.paste(out, (0, 0), mask)
        rounded.convert("RGB").save(os.path.join(out_dir, "ic_launcher_round.png"))
        print(f"legacy {name} {size}px OK")

def save_foreground():
    # Adaptive foreground: 108dp -> mdpi 108, hdpi 162, xhdpi 216, xxhdpi 324, xxxhdpi 432
    densities = [
        ("mdpi", 108),
        ("hdpi", 162),
        ("xhdpi", 216),
        ("xxhdpi", 324),
        ("xxxhdpi", 432),
    ]
    for name, size in densities:
        # R داخل 61% (66/108) — ناحیه امن
        r_img = draw_golden_R(size, r_fraction=0.61)
        out_dir = os.path.join(BASE, f"drawable-{name}")
        os.makedirs(out_dir, exist_ok=True)
        r_img.save(os.path.join(out_dir, "ic_launcher_foreground.png"))
        print(f"foreground {name} {size}px OK")

if __name__ == "__main__":
    save_legacy()
    save_foreground()
    print("DONE")
