#!/usr/bin/env python3
"""English phone mockups for the Modem Glass README (LTR layout, v1.2 UI).

Generates:
  پروژه/modem-glass/docs/screen-home.svg
  پروژه/modem-glass/docs/screen-devices.svg
  پروژه/modem-glass/docs/screen-tools.svg
  پروژه/modem-glass/docs/screen-router.svg
  پروژه/modem-glass/docs/screen-connection.svg
  پروژه/modem-glass/docs/screen-about.svg
  پروژه/modem-glass/docs/features.svg
"""
import os
import sys
import base64

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PROJ = os.path.join(ROOT, "پروژه", "modem-glass")
PDOCS = os.path.join(PROJ, "docs")
FACE = os.path.join(PROJ, "app/src/main/res/drawable-nodpi/creator_face.jpg")
MODEM = os.path.join(PDOCS, "3d-view.jpg")

INK = "#F6F8FB"
INK2 = "#A4ACB7"
INK3 = "#6E747C"
ACC = "#E9EEF5"
ACC2 = "#97A1AE"
AMBER = "#FFB347"
GREEN = "#34D399"
RED = "#FF5A5F"
PH_W, PH_H = 460, 940


def b64(path):
    with open(path, "rb") as f:
        return base64.b64encode(f.read()).decode()


def esc(s):
    return (s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))


def text(x, y, s, size=13, fill=INK, weight=600, anchor="start", opacity=1.0, ls=0):
    return ('<text x="%.1f" y="%.1f" font-family="Inter, DejaVu Sans, sans-serif" font-size="%.1f" '
            'font-weight="%d" direction="ltr" fill="%s" fill-opacity="%.2f" text-anchor="%s" letter-spacing="%.2f">%s</text>'
            % (x, y, size, weight, fill, opacity, anchor, ls, esc(s)))


def glass(x, y, w, h, r=22, accent=None, op=0.55):
    stroke = accent or "#FFFFFF"
    sop = 0.30 if accent else 0.12
    fill = "url(#glassFill)"
    return ('<g><rect x="%(x)s" y="%(y)s" width="%(w)s" height="%(h)s" rx="%(r)s" fill="%(f)s" fill-opacity="%(op).2f" '
            'stroke="%(s)s" stroke-opacity="%(so).2f"/>'
            '<rect x="%(x)s" y="%(y)s" width="%(w)s" height="%(h)s" rx="%(r)s" fill="url(#glassSheen)" opacity="0.10"/>'
            '</g>') % dict(x=x, y=y, w=w, h=h, r=r, f=fill, op=op, s=stroke, so=sop)


def pill(x, y, w, h, color, op=0.9):
    return ('<rect x="%.1f" y="%.1f" width="%.1f" height="%.1f" rx="%.1f" fill="%s" fill-opacity="%.2f"/>'
            % (x, y, w, h, h / 2, color, op))


def ring(cx, cy, r, color, op=0.5, w=1.4):
    return ('<circle cx="%.1f" cy="%.1f" r="%.1f" fill="none" stroke="%s" stroke-opacity="%.2f" stroke-width="%.1f"/>'
            % (cx, cy, r, color, op, w))


def dot(cx, cy, r, color):
    return '<circle cx="%.1f" cy="%.1f" r="%.1f" fill="%s"/>' % (cx, cy, r, color)


def image(path, x, y, w, h, rx=0, data=None):
    href = data or ("data:image/jpeg;base64," + b64(path))
    return ('<image x="%.1f" y="%.1f" width="%.1f" height="%.1f" rx="%d" preserveAspectRatio="xMidYMid slice" href="%s"/>'
            % (x, y, w, h, rx, href))


def bar(x, y, w, h, pct, color=ACC):
    return ('<rect x="%.1f" y="%.1f" width="%.1f" height="%.1f" rx="%.1f" fill="#16202B"/>' % (x, y, w, h, h / 2) +
            '<rect x="%.1f" y="%.1f" width="%.1f" height="%.1f" rx="%.1f" fill="%s"/>' % (x, y, w * pct, h, h / 2, color))


def frame(body, w=PH_W, h=PH_H):
    return ('<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" viewBox="0 0 %d %d">'
            '<defs>'
            '<linearGradient id="bg" x1="0" y1="0" x2="0.4" y2="1">'
            '<stop offset="0" stop-color="#05070A"/><stop offset="1" stop-color="#080C13"/></linearGradient>'
            '<radialGradient id="a1" cx="0.82" cy="0.12" r="0.55">'
            '<stop offset="0" stop-color="%s" stop-opacity="0.36"/><stop offset="1" stop-color="%s" stop-opacity="0"/></radialGradient>'
            '<radialGradient id="a2" cx="0.18" cy="0.86" r="0.6">'
            '<stop offset="0" stop-color="%s" stop-opacity="0.30"/><stop offset="1" stop-color="%s" stop-opacity="0"/></radialGradient>'
            '<radialGradient id="a3" cx="0.5" cy="0.02" r="0.5">'
            '<stop offset="0" stop-color="%s" stop-opacity="0.14"/><stop offset="1" stop-color="%s" stop-opacity="0"/></radialGradient>'
            '<linearGradient id="glassFill" x1="0" y1="0" x2="0.3" y2="1">'
            '<stop offset="0" stop-color="#FFFFFF" stop-opacity="0.10"/><stop offset="1" stop-color="#FFFFFF" stop-opacity="0.03"/></linearGradient>'
            '<linearGradient id="glassSheen" x1="0" y1="0" x2="0.6" y2="1">'
            '<stop offset="0" stop-color="#FFFFFF" stop-opacity="0.55"/><stop offset="0.4" stop-color="#FFFFFF" stop-opacity="0.04"/>'
            '<stop offset="1" stop-color="#FFFFFF" stop-opacity="0"/></linearGradient>'
            '<linearGradient id="barG" x1="0" y1="0" x2="1" y2="0">'
            '<stop offset="0" stop-color="%s"/><stop offset="1" stop-color="%s"/></linearGradient>'
            '</defs>'
            '<rect width="%d" height="%d" fill="url(#bg)"/>'
            '<rect width="%d" height="%d" fill="url(#a1)"/><rect width="%d" height="%d" fill="url(#a2)"/>'
            '<rect width="%d" height="%d" fill="url(#a3)"/>'
            '%s</svg>') % (w, h, w, h, ACC, ACC, ACC2, ACC2, AMBER, AMBER, ACC, ACC2, w, h, w, h, w, h, w, h, body)


def phone(b):
    b.append(glass(38, 44, 384, 852, 46, None))
    b.append('<rect x="52" y="58" width="356" height="824" rx="36" fill="#05070A"/>')
    b.append('<rect x="52" y="58" width="356" height="824" rx="36" fill="url(#glassSheen)" opacity="0.10"/>')
    b.append('<rect x="185" y="70" width="90" height="9" rx="5" fill="#0C121A"/>')
    b.append(text(74, 96, "9:41", 10, INK2, 600))
    b.append(ring(370, 92, 5, INK3, 0.8, 1.2))
    b.append('<rect x="382" y="88" width="16" height="8" rx="2" fill="none" stroke="%s" stroke-opacity="0.6"/>' % INK3)


def nav(b, active=0):
    items = ["Home", "Devices", "Tools", "Panel", "About"]
    b.append(glass(60, 792, 340, 76, 30, ACC))
    xs = [98, 165, 230, 295, 362]
    for i, lab in enumerate(items):
        color = ACC if i == active else INK3
        b.append(dot(xs[i], 820, 4.5, color))
        b.append(text(xs[i], 842, lab, 9, INK if i == active else INK3, 600, "middle"))
    if active is not None:
        b.append('<rect x="%d" y="806" width="%d" height="3" rx="1.5" fill="%s"/>' % (xs[active] - 14, 28, ACC))


def header(b, title, sub, badge=None):
    b.append(text(74, 126, title, 21, INK, 800))
    b.append(text(74, 148, sub, 11, INK2, 500))
    if badge:
        label, color = badge
        b.append(pill(300, 112, 92, 24, color, 0.16))
        b.append(dot(314, 124, 3.5, color))
        b.append(text(324, 128, label, 9.5, INK, 600))


# ----------------------------------------------------------------- screens
def screen_home():
    b = []
    phone(b)
    header(b, "Modem Glass", "D-Link DSL-2640U · ADSL2+", ("LIVE", GREEN))
    # 3D hero
    b.append(glass(64, 168, 332, 300, 26, ACC))
    if os.path.exists(MODEM):
        b.append(image(MODEM, 66, 172, 328, 292, 24))
    b.append(text(78, 440, "Live 3D model", 10, INK, 600))
    b.append(text(78, 456, "Drag to spin · pinch to zoom", 9, INK2, 500))
    # KPI row
    kpis = [("12.4", "Mbps down", ACC), ("1.1", "Mbps up", GREEN), ("7", "devices", AMBER)]
    for i, (val, lab, col) in enumerate(kpis):
        x = 64 + i * 112
        b.append(glass(x, 482, 104, 66, 18, col, 0.45))
        b.append(text(x + 14, 510, val, 17, INK, 800))
        b.append(text(x + 14, 530, lab, 9.5, INK2, 500))
    # quick actions
    b.append(text(76, 576, "QUICK ACTIONS", 9.5, INK3, 700, ls=1.2))
    acts = [("Open panel", ACC), ("Devices", ACC2), ("Scan MAC", GREEN), ("Backup", AMBER)]
    for i, (lab, col) in enumerate(acts):
        x = 64 + (i % 2) * 170
        y = 590 + (i // 2) * 74
        b.append(glass(x, y, 162, 64, 18, col, 0.45))
        b.append(dot(x + 22, y + 22, 7, col))
        b.append(text(x + 38, y + 42, lab, 11, INK, 600))
    # modem details
    b.append(glass(64, 740, 332, 40, 16, None, 0.4))
    b.append(text(78, 765, "Model DSL-2640U · Firmware ME_1.05", 10, INK2, 500))
    nav(b, 0)
    save(os.path.join(PDOCS, "screen-home.svg"), frame("".join(b)))


def screen_devices():
    b = []
    phone(b)
    header(b, "Connected devices", "Live from the DHCP table", ("7", GREEN))
    b.append(bar(64, 166, 332, 6, 0.72))
    b.append(text(74, 190, "Scanning the network…", 9.5, INK3, 500))
    devs = [("Ramin’s iPhone", "192.168.1.100 · Apple", GREEN),
            ("Dell laptop", "192.168.1.101 · Dell", ACC),
            ("Smart TV", "192.168.1.104 · Samsung", ACC2),
            ("NAS drive", "192.168.1.107 · Synology", AMBER)]
    y = 204
    for name, sub, col in devs:
        b.append(glass(64, y, 332, 86, 20, col, 0.45))
        b.append(ring(100, y + 43, 20, col, 0.55, 1.3))
        b.append(dot(100, y + 43, 6, col))
        b.append(text(136, y + 36, name, 12.5, INK, 700))
        b.append(text(136, y + 56, sub, 9.5, INK2, 500))
        b.append(dot(370, y + 34, 3.5, col))
        y += 96
    b.append(glass(64, y + 4, 332, 60, 18, None, 0.4))
    b.append(text(78, y + 28, "Tap a device to rename, ping or copy its MAC", 9.5, INK2, 500))
    b.append(text(78, y + 46, "Nothing on this screen can cut the phone itself", 9.5, INK3, 500))
    nav(b, 1)
    save(os.path.join(PDOCS, "screen-devices.svg"), frame("".join(b)))


def screen_tools():
    b = []
    phone(b)
    header(b, "Tools", "Diagnostics, OCR, panel actions")
    b.append(glass(64, 168, 332, 150, 24, ACC))
    b.append(text(78, 196, "SPEED TEST", 9.5, INK3, 700, ls=1.2))
    b.append(text(78, 246, "16.4", 40, INK, 800))
    b.append(text(188, 246, "Mbps", 12, INK3, 600))
    b.append(text(78, 268, "Download · ping 24 ms", 9.5, INK2, 500))
    b.append(bar(78, 284, 288, 5, 0.78, ACC))
    b.append(pill(78, 296, 132, 18, ACC, 0.2))
    b.append(text(92, 309, "Run speed test", 9.5, INK, 600))

    rows = [("Auto panel actions", "Reboot, Wi-Fi, WPS, DHCP — in-app", AMBER),
            ("Scan a MAC with the camera", "Live OCR → clipboard", GREEN),
            ("Real backups ≤ 20 MB", "Settings restore in one tap", ACC2),
            ("Wi-Fi QR & diagnostics", "Ping, DNS, ports, sharing", ACC)]
    y = 330
    for title, sub, col in rows:
        b.append(glass(64, y, 332, 72, 20, col, 0.45))
        b.append(ring(104, y + 36, 18, col, 0.5, 1.3))
        b.append(dot(104, y + 36, 5.5, col))
        b.append(text(140, y + 32, title, 11.5, INK, 700))
        b.append(text(140, y + 50, sub, 9.5, INK2, 500))
        y += 82
    nav(b, 2)
    save(os.path.join(PDOCS, "screen-tools.svg"), frame("".join(b)))


def screen_router():
    b = []
    phone(b)
    header(b, "Modem panel", "http://192.168.1.1", ("DARK", ACC2))
    b.append(glass(64, 170, 332, 380, 24, ACC))
    b.append('<rect x="70" y="176" width="320" height="368" rx="20" fill="#0B1018"/>')
    b.append(text(84, 202, "Device Info", 10.5, INK, 700))
    b.append('<rect x="70" y="214" width="320" height="1" fill="#FFFFFF" fill-opacity="0.08"/>')
    rows = [("Device", "DSL-2640U"), ("Firmware", "ME_1.05"), ("Uptime", "4 days 03:12"),
            ("DSL status", "ADSL2+ · 16 Mbps"), ("WAN IP", "5.202.18.44"), ("LAN", "192.168.1.1"),
            ("Wi-Fi", "MODEM-GLASS"), ("Clients", "7")]
    y = 240
    for k, v in rows:
        b.append(text(84, y, k, 9.5, INK3, 500))
        b.append(text(378, y, v, 9.5, INK, 600, "end"))
        y += 38
    b.append(text(84, 540, "Dark color shift is on", 9.5, ACC2, 600))
    b.append(glass(64, 566, 332, 92, 20, AMBER, 0.45))
    b.append(text(78, 594, "Auto-login credentials", 11, INK, 700))
    b.append(text(78, 612, "admin · stored in Android Keystore", 9.5, INK2, 500))
    b.append(pill(78, 624, 120, 18, AMBER, 0.2))
    b.append(text(92, 637, "Save & reload", 9.5, INK, 600))
    b.append(glass(64, 670, 332, 108, 20, ACC, 0.45))
    b.append(text(78, 696, "Panel shortcuts", 11, INK, 700))
    for i, lab in enumerate(["Status page", "DHCP clients", "Wireless settings"]):
        b.append(text(78, 716 + i * 18, lab, 9.5, INK2, 500))
        b.append(text(378, 716 + i * 18, "Open", 9.5, ACC, 600, "end"))
    nav(b, 3)
    save(os.path.join(PDOCS, "screen-router.svg"), frame("".join(b)))



def screen_connection():
    b = []
    phone(b)
    header(b, "Connection", "Live Wi-Fi, radio and DHCP", ("LIVE", GREEN))
    # summary chip
    b.append(glass(64, 166, 332, 46, 18, GREEN, 0.45))
    b.append(dot(84, 189, 5, GREEN))
    b.append(text(98, 193, "Wi-Fi · VPN tun0", 11.5, INK, 700))
    b.append(text(378, 193, "300 Mbps · 802.11n", 9.5, INK2, 500, "end"))
    b.append(text(378, 206, "78% · −61 dBm", 9, GREEN, 600, "end"))

    def group(label, y, rows, col):
        b.append(text(76, y, label, 9.5, INK3, 700, ls=1.2))
        h = 18 + len(rows) * 24
        b.append(glass(64, y + 10, 332, h, 20, col, 0.42))
        yy = y + 32
        for k, v in rows:
            b.append(text(78, yy, k, 9.5, INK3, 500))
            b.append(text(378, yy, v, 9.5, INK, 600, "end"))
            yy += 24
        return y + 10 + h

    y = group("WI-FI", 230, [
        ("Status", "Connected"),
        ("VPN", "Active: tun0"),
        ("Link speed", "300 Mbps"),
    ], ACC)
    y = group("NETWORK", y + 22, [
        ("Network (SSID)", "D-Link_2640U"),
        ("BSSID", "C4:A8:1D:6E:2B:90"),
        ("Link speed", "300 Mbps"),
        ("Signal strength", "78% · −61 dBm"),
        ("Frequency", "2437 MHz · 2.4 GHz"),
        ("Channel", "6 · 20 MHz"),
        ("Standard", "802.11n"),
    ], ACC2)
    y = group("DHCP", y + 22, [
        ("DHCP Server", "192.168.1.1"),
        ("Lease duration", "12 hours"),
        ("Gateway", "192.168.1.1"),
        ("Subnet mask", "255.255.255.0"),
        ("DNS1", "192.168.1.1"),
        ("IP address", "192.168.1.104"),
        ("IPv6", "2a02:8108::/64"),
        ("Public IP", "86.42.117.9"),
    ], AMBER)
    nav(b, 2)
    save(os.path.join(PDOCS, "screen-connection.svg"), frame("".join(b)))

def screen_about():
    b = []
    phone(b)
    header(b, "About", "DL2640 · 1.4.0")
    b.append(glass(64, 168, 332, 232, 26, ACC))
    if os.path.exists(FACE):
        b.append('<circle cx="230" cy="256" r="58" fill="none" stroke="%s" stroke-opacity="0.55" stroke-width="1.5"/>' % INK)
        b.append('<clipPath id="fc"><circle cx="230" cy="256" r="54"/></clipPath>')
        b.append('<g clip-path="url(#fc)">%s</g>' % image(FACE, 176, 202, 108, 108, 54))
    b.append(text(230, 340, "Ramin Sangsefidi", 15, INK, 800, "middle"))
    b.append(text(230, 360, "Designer & developer", 10, INK2, 500, "middle"))
    b.append(text(76, 424, "MODEM", 9.5, INK3, 700, ls=1.2))
    b.append(glass(64, 434, 332, 172, 22, ACC, 0.45))
    rows = [("Model", "D-Link DSL-2640U"), ("Type", "ADSL2+ router"), ("LAN", "4 × 10/100"),
            ("Wireless", "802.11b/g/n + WPS"), ("Firewall", "NAT · SPI · MAC filter"),
            ("Default", "192.168.1.1 · admin/admin")]
    y = 460
    for k, v in rows:
        b.append(text(78, y, k, 9.5, INK3, 500))
        b.append(text(378, y, v, 9.5, INK, 600, "end"))
        y += 25
    b.append(text(76, 636, "PRIVACY", 9.5, INK3, 700, ls=1.2))
    b.append(glass(64, 646, 332, 92, 22, GREEN, 0.45))
    for i, line in enumerate(["Credentials never leave the phone",
                              "AES key lives in the Android Keystore",
                              "Camera frames are never stored"]):
        b.append(text(78, 672 + i * 22, "•  " + line, 9.5, INK2, 500))
    b.append(glass(64, 750, 332, 34, 16, None, 0.4))
    b.append(text(78, 772, "Version 1.4.0 (5) · signed release", 9.5, INK3, 500))
    nav(b, 4)
    save(os.path.join(PDOCS, "screen-about.svg"), frame("".join(b)))


def features_grid():
    """3×3 English feature grid instead of the old Persian 'features' board."""
    cols, rows = 3, 3
    cw, ch = 372, 168
    w = 60 + cols * (cw + 24) - 24 + 60
    h = 120 + rows * (ch + 24) - 24 + 60
    items = [
        ("Live 3D modem", "Clean auto-rotating mesh, drag anywhere", ACC),
        ("Camera → MAC", "OCR reads any MAC and copies it", GREEN),
        ("Auto panel actions", "Reboot, Wi-Fi, WPS, DHCP in-app", AMBER),
        ("Real backups", "Up to 20 MB, kept and restorable", ACC2),
        ("Dark color shift", "Inverts the panel to a dark theme", ACC),
        ("English UI", "Inter type, glass motion, no clutter", GREEN),
        ("Speed & line tools", "Speed test, ping, DNS, ports", AMBER),
        ("Encrypted login", "Keystore-backed credentials", ACC2),
        ("Signed updates", "Data survives app updates", ACC),
    ]
    b = []
    for i, (title, sub, col) in enumerate(items):
        x = 60 + (i % cols) * (cw + 24)
        y = 104 + (i // cols) * (ch + 24)
        b.append(glass(x, y, cw, ch, 24, col, 0.45))
        b.append(ring(x + 46, y + 52, 22, col, 0.55, 1.4))
        b.append(dot(x + 46, y + 52, 7, col))
        b.append(text(x + 82, y + 48, title, 14, INK, 700))
        b.append(text(x + 26, y + 96, sub, 11, INK2, 500))
        b.append(line(x + 26, y + 118, x + cw - 26, y + 118, col, 0.5))
    return (w, h, "".join(b))


def line(x1, y1, x2, y2, color, op):
    return ('<line x1="%.1f" y1="%.1f" x2="%.1f" y2="%.1f" stroke="%s" stroke-opacity="%.2f" stroke-width="1"/>'
            % (x1, y1, x2, y2, color, op))


def save(path, content):
    """ذخیرهٔ SVG — متن‌ها همان‌جا به مسیر برداری تبدیل می‌شوند (tools/outline_svg.py)."""
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import outline_svg
    if outline_svg.FONTS is None:
        outline_svg.FONTS = outline_svg.FontSet()
    if "<text" in content:
        content, _ = outline_svg.outline_svg(content)
        assert "<text" not in content, path
    with open(path, "w", encoding="utf-8") as f:
        f.write(content)
    print("wrote", os.path.relpath(path, ROOT), len(content), "bytes")


def main():
    screen_home()
    screen_devices()
    screen_tools()
    screen_router()
    screen_connection()
    screen_about()
    w, h, body = features_grid()
    save(os.path.join(PDOCS, "features.svg"), frame(body, w, h))


if __name__ == "__main__":
    main()
