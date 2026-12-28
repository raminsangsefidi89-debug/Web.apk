<img src="docs/hero.svg" alt="DL2640" width="100%">

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.0-7C6BFF?style=flat-square" alt="Kotlin">
  <img src="https://img.shields.io/badge/Android-8%2B%20(minSdk%2026)-34D399?style=flat-square" alt="minSdk 26">
  <img src="https://img.shields.io/badge/APK-universal%20%2B%203%20ABIs-37B6FF?style=flat-square" alt="APK splits">
  <img src="https://img.shields.io/badge/CLI-BCM96338%20over%20telnet-FFB347?style=flat-square" alt="CLI">
</p>

<p align="center">
An Android app for <b>managing the D-Link DSL-2640U/N modem</b> and for talking to its real
Broadcom CLI — glass UI, live lamps, automatic panel login, a telnet/SSH tunnel screen and
61 network tools.
</p>

<p align="center">
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/v1.10.1"><img src="../../docs/btn-universal.svg" width="215" alt="Download"></a>
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/v1.10.1"><img src="../../docs/btn-arm64.svg" width="215" alt="arm64"></a>
  <a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/v1.10.1"><img src="../../docs/btn-arm32.svg" width="215" alt="arm32"></a>
</p>

<img src="../../docs/divider.svg" alt="" width="100%">

## 📸 Screens

<table align="center">
<tr>
<td><img src="docs/screen-home.svg" width="180" alt="home"><br><sub>Home — live model</sub></td>
<td><img src="docs/screen-connection.svg" width="180" alt="connection"><br><sub>Connection — Wi-Fi · DHCP</sub></td>
<td><img src="docs/screen-devices.svg" width="180" alt="devices"><br><sub>Connected devices</sub></td>
</tr>
<tr>
<td><img src="docs/screen-tools.svg" width="180" alt="tools"><br><sub>Network tools</sub></td>
<td><img src="docs/screen-router.svg" width="180" alt="panel"><br><sub>Modem panel</sub></td>
<td><img src="docs/screen-about.svg" width="180" alt="about"><br><sub>About the creator</sub></td>
</tr>
</table>

> Design previews, not photos of a real device: layout, spacing, cards, colours and copy are
> taken from the app's own code. The modem image is a real render of the same mesh and the same
> lighting engine the app uses (`tools/render_model.py`).

<img src="../../docs/divider.svg" alt="" width="100%">

## 🆕 Version 1.10.0 — real devices, real commands, English everywhere

**1) The device list now comes from the modem itself**
- `arp show` over telnet is read first: it is one round-trip and it is the truth about what is
  on the bridge right now. When it answers, the app shows that list instead of sweeping 254
  addresses.
- Names are resolved in this order and every row says where its name came from:
  **DHCP name** (`/etc/udhcpd.conf` static leases + the lease files) → **mDNS/NetBIOS** learned
  on this phone → **vendor (OUI)** → **Unknown device**. A vendor guess is never presented as a
  hostname, and a row you cannot name says so.
- The Devices screen gained a small source label under each vendor line, so “DHCP name” and
  “Vendor (OUI)” are visibly different things.

**2) The CLI catalog is only what this firmware really has**
- The router's own `help` lists 40 commands (`adsl atm brctl cat ddns df dumpcfg echo ifconfig
  kill arp defaultgateway dhcpserver dns lan passwd ppp remoteaccess restoredefault route save
  swversion wan ping ps pwd macaddr dumpcfg2 clearpsi siproxd sntp sysinfo tftp wlctl logout
  reboot help`). Nothing outside that list is invented.
- For command families (`adsl`, `wan`, `ppp`, `dhcpserver`, `wlctl`, `siproxd`) the bare command
  runs first: the modem prints its own usage text, and that text becomes tappable chips.
  Whatever spelling actually worked is remembered per button.

**3) Home screen action row — no panel, no browser**
- **DSL stats · ARP devices · Save config · Reboot** run straight from the home screen over the
  telnet session. Reboot asks twice.
- Wi-Fi off deliberately does **not** live there. It sits in the Danger zone of the tunnel
  screen, because switching the radio off cuts the phone's own control link and leaves you
  needing a cable.

**4) Maximum discovery, read-only first**
- One button walks the safe probes: usage text of every command family, `/proc` and `/etc`
  files, `ps`, `df`, `brctl show`, `ifconfig`, `route`, `arp show`, lease files, LED paths
  (`/proc/leds`, `/proc/bcm963xx/leds`, `wlctl led`).
- `wlctl radio off → on` is offered as an explicit, double-confirmed test that restores the radio
  immediately. If the first command kills our own session, the app says exactly that instead of
  pretending the radio came back.
- Anything that does not exist on this build (a lamp-off command, sleep, halt) is reported as
  missing rather than faked.

**5) Everything is English**
- Not a single Persian string is left in the app: 610 string literals were translated, and every
  Persian code comment was removed or rewritten. This README and `docs/` are English too.

**6) Hero image rebuilt**
- The home-screen modem is a background-free cut-out (`assets/modem_hero.webp`, 1000 × 1283)
  rendered with `CENTER_INSIDE` — visible from the first frame, on every screen width, with no
  black box and no transparent-hole artefacts.

## 🆕 Version 1.10.1 — a model you can actually see, and a battery card

**1) The model was invisible, and now it is not**
- Measured cause: the cut-out was almost black (mean luminance 44 of 255, 90th percentile 87).
  On the near-black glass card it read as “no model”, and the WebView of the motion loop was
  drawn on top of the still from the first frame.
- The render now has its own light: a cool radial glow behind the case, a warm floor line under
  the base, and a gamma + gain lift so the shell, the lamp row and the ports all read. The
  picture is decoded from the asset directly — no WebView, no decoder, no timing to lose.

**2) The video loop is gone**
- `modem_motion.webm`, both posters and `MotionHero` were removed, which takes about 1.2 MB out
  of the APK and removes a whole class of “it never started” failures.

**3) Battery section in Settings**
- **Battery saver / Balanced / Maximum**, applied the moment you tap one.
  Saver: no background service, no auto refresh, no animations, still render only.
  Balanced: animations on, the open device list refreshes every 20 s.
  Maximum: refresh every 10 s, background watching allowed, live 3D allowed.
- Separate switches that really do something: **Card animations** (all entrances go through
  `animateIn`, which now honours the setting), **Auto refresh the device list**, and **Live 3D
  model in the hero card** (the real mesh, rotatable by finger — off by default because it costs
  frames and battery).
- The card shows this phone's own **level, charging state and temperature**, read from the
  battery broadcast, never from the modem.

<img src="../../docs/divider.svg" alt="" width="100%">

## ✨ Features

<img src="docs/features.svg" alt="features" width="100%">

| # | Feature | Short description |
|---|---|---|
| 1 | Rotating 3D view | Real mesh, hardware-accelerated Canvas render |
| 2 | Live lamps | Power / DSL / Internet / LAN1-4 / WLAN / Status |
| 3 | Drag, pinch, double-tap | Rotate, zoom, reset |
| 4 | Automatic login | `POST /cgi-bin/webproc` with `obj-action=auth` |
| 5 | Generic form login | Finds the login form on the page and submits it |
| 6 | Panel inside the app | Glass WebView + JS injection + Basic Auth |
| 7 | Device list | Modem ARP table + DHCP names, with name source |
| 8 | Local network scan | TCP sweep + ARP table fallback |
| 9 | Vendor detection | Offline OUI lookup from the MAC |
| 10 | Camera MAC scanner | Live OCR of the label, MAC copied to the clipboard |
| 11 | Ping | Round-trip time per device |
| 12 | DNS lookup | Domain resolution |
| 13 | Port scan | Open ports on a host |
| 14 | Speed test | Download / upload |
| 15 | Your network info | IP, gateway, subnet |
| 16 | DSL line | Sync rate, SNR, attenuation |
| 17 | Modem status | Uptime, firmware, model |
| 18 | Wi-Fi QR | Guest sharing without typing a password |
| 19 | New-device alerts | WorkManager, optional background check every 30 min |
| 20 | Quick Settings tile | Open the panel from the shade |
| 21 | Launcher shortcut | Home-screen shortcut |
| 22 | Secure password storage | Android Keystore + AES-GCM, stays on the phone |
| 23 | Glass UI + animation | Inter font, real translucency, soft card entrances |
| 24 | Panel actions | Discovers the modem's real forms and posts them without a browser |
| 25 | Real backup | Router-downloaded file auto-captured, SHA-256, restore of app settings |
| 26 | Panel dark mode | Colour inversion/hue on the modem page |
| 27 | Stable signature | Signed APK; data survives updates |
| 28 | Real connection details | Wi-Fi/VPN, link speed, signal, frequency, channel, DHCP, public IP |
| 29 | One-time model choice | Default D-Link DSL-2640U, stored permanently, changeable in Settings |
| 30 | No data, no row | Unknown values are removed entirely — no dashes anywhere |
| 31 | Modem picked from Wi-Fi list | Scan nearby networks, refresh, choose — changeable later |
| 32 | MAC read history | Every scanned MAC with its own copy button; best match in gold |
| 33 | Wi-Fi key + real QR | Read the saved key (with root) or type it, then a scannable QR |
| 34 | 20 panel attempts | Up to twenty reloads until the page answers, without freezing the app |
| 35 | Fast device sweep | /24 sweep with 48 parallel connections |
| 36 | Network depth | Wi-Fi security, nearby networks, gateway/phone MAC, MTU, gateway DNS |
| 37 | Optional background watch | Foreground service with a silent notification, 60-second reads, boot restart |
| 38 | Model motion loop | 8-second cinematic loop (960×600 WebM) of the same model |
| 39 | Tunnel & CLI screen | Real telnet (IAC) and SSH (JSch) clients with a learned command catalog |
| 40 | Home-screen modem commands | DSL stats, ARP devices, save config, reboot — telnet only |
| 41 | Maximum discovery | Safe probes of every command family plus the router's own usage text |
| 42 | Honest name sources | DHCP · mDNS/NetBIOS · Vendor (OUI) · Unknown, labelled per device |

<img src="../../docs/divider.svg" alt="" width="100%">

## 🆕 Version 1.9.0 — tunnel and CLI

**Communication buttons without opening the panel.** The Tunnel & CLI screen
(`screens/TunnelActivity`) sends prepared commands over telnet — or SSH where an SSH server
exists — and shows the modem's raw output right there. One honest statement: **the DSL-2640U
itself cannot run Tailscale**; to reach the LAN from outside the house you need a subnet router
on the same network (Raspberry Pi, mini PC, an old phone with Termux, or an OpenWrt router). The
app works the same either way: same target, same buttons.

- **Target, never hardcoded** — empty means the real gateway of the current network. For a
  tunnel you enter the address or MagicDNS name; telnet/SSH/HTTP ports are probed with latency
  shown per port. `100.64.0.0/10` addresses and `tun*`/`wg*`/`tailscale*` interfaces are shown as
  tunnel state.
- **Real telnet client (IAC)** — full option negotiation (`WONT` to `DO`, `DONT` to `WILL`,
  `SB…SE` blocks stripped), automatic `Login/Password`, and “read until the modem goes quiet”
  because this CLI has no stable prompt.
- **SSH with JSch, no native code** — each command runs in an `exec` channel; protocol order
  (auto / telnet only / SSH only) is selectable.
- **Commands learn** — every button has several spellings; the first that returns a real answer
  is remembered and tried first next time.
- **Three danger levels** — read-only runs immediately, control needs one confirmation, and
  destructive commands (reboot, factory reset, `clearpsi`) need two.
- **Free shell behind a switch** — no input box until you turn it on; `help` first, then anything.
- **Backup from the same target** — “config backup from panel” works over the tunnel too.

> Step-by-step tunnel setup (Raspberry Pi / Windows / OpenWrt, route verification and four
> security rules): [`docs/tunnel-setup.md`](docs/tunnel-setup.md)

<img src="../../docs/divider.svg" alt="" width="100%">

## 🆕 Version 1.8.0 — only devices that are here now

- Three layers are checked together: **ICMP ping** + **real TCP connection** to ports (80, 443,
  53, 22, 62078, 445, 8080, 9100) + the **ARP table** — but ARP and DHCP leases only supply the
  name and MAC, never “online”.
- A device that does not answer disappears from the list, even if the modem still holds its
  lease. On the real panel the DHCP table listed six devices while “Station Info” showed one;
  since 1.8.0 the app shows the one.
- Circular avatars with a scanning arc, a pulse at discovery time and a slow light trail while
  the device stays reachable; your own device has the accent ring and comes first.
- Monitoring only while the screen is open by default (20-second scans); the always-on
  background option remains in Settings.
- Modem settings audit (61 tools in total) with a picture of what to change and, for every item,
  what it is, what it was, what to do, the effect and the risk.

![Suggested modem settings](docs/modem-settings-audit.png)

> Every item is explained separately: **what it is, what it currently was, what to do, its
> effect and its risk** → [`docs/modem-settings-explained.md`](docs/modem-settings-explained.md)

## 🆕 Version 1.7.0

- **Notifications with names only** — a device is announced only if it has a real name, and no
  MAC ever appears in a notification.
- **Backup = the file the panel produces** — anything downloaded from the panel page
  (`config.xml`, zip…) is captured instantly in the backup folder.
- **Rounded corners on the site itself** (`clipToOutline` on the WebView, not just the frame).
- **Real gateway detection** with staged animation: default route → link DNS → Wi-Fi DHCP →
  kernel route table → port 80/443 probe. `192.168.1.1` is no longer hardcoded.
- **Panel control without a browser** and, if the modem refuses, an honest “not accepted” state
  with the flat rendering of the panel and an alternative path.
- **Camera MAC scanner rewritten**: only the strict `XX:XX:XX:XX:XX:XX` shape (17 characters =
  12 hex digits + 5 colons), lower case promoted, digit-lookalike letters corrected only inside
  a two-character pair, with a resizable scan frame in the centre of the viewfinder.

<img src="../../docs/divider.svg" alt="" width="100%">

## 🧊 The model — a clean, background-free cut-out

<img src="docs/3d-preview.png" alt="3D model render" width="100%">

- Source of truth: `tools/model/dlink-dsl-2640u.glb` (photo-real D-Link DSL-2640U, 42,217
  triangles, nine materials, full UVs).
- `tools/make_textures.py` builds the real product textures (dark ABS shell with noise, top panel
  with the raised **D-Link** logo, the pearl lamp strip printed Power · DSL · Internet ·
  LAN 1-4 · WLAN · Status, and the lamp light map) because the glTF textures were empty.
- `assets/modem_motion.webm` is rendered with a real alpha channel (VP9 + `yuva420p`,
  `alpha_mode=1`), so the modem sits on the app's own glass gradient with no black rectangle.
- `assets/modem_hero.webp` (new in 1.10.0) is the still cut-out used from the first frame, so the
  card is never empty and never shows a box.
- Motion is harmonic in `t`, so frame 0 and the last frame match and the loop is seamless
  (10 s, 24 fps, 960×600).
- `tools/glb_to_assets.py` bakes the mesh (12,000 triangles, vertex colours) for the live
  fallback view; `tools/make_motion.py` renders the loop.

<img src="../../docs/divider.svg" alt="" width="100%">

## 🏗 Architecture

<img src="docs/architecture.svg" alt="architecture" width="100%">

```
پروژه/modem-glass/
├── app/src/main/java/com/ramin/modemglass/
│   ├── MainActivity.kt          shell: live background + glass bottom bar
│   ├── App.kt                   Prefs / Repo / optional background watch
│   ├── ui/                      AuroraView, GlassDrawable, Modem3DView, MotionHero, Mesh, Widgets
│   ├── data/                    RouterApi, Html, NetScan, NetTools, SpeedTest, Cli, ArpDevices,
│   │                            TelnetClient, SshClient, Tunnel, DeviceWatch, Prefs, Repo
│   └── screens/                 Home / Devices / Tools / Panel / Tunnel / About
├── app/src/main/assets/         modem_mesh.bin + modem_motion.webm + modem_hero.webp + poster
├── tools/model/dlink-dsl-2640u.glb   reference model (source of truth)
├── tools/glb_to_assets.py       glTF → app mesh (colour baking, simplification, lamps)
├── tools/make_textures.py       real product textures (shell, panel, lamp strip)
├── tools/make_motion.py         renders the motion loop + poster
└── docs/                        the pictures used by this file
```

<img src="../../docs/divider.svg" alt="" width="100%">

## 🔌 How it talks to the modem

<img src="docs/login-flow.svg" alt="three login layers" width="100%">

1. **D-Link specific login** — `POST /cgi-bin/webproc` with `obj-action=auth`, `:username`,
   `:password` and the `sessionid` cookie.
2. **Generic form login** — read the landing page, find the login form, submit it (for firmware
   with a different structure).
3. **Embedded panel + JavaScript** — open the panel in-app and fill the form automatically; Basic
   Auth challenges are answered automatically too.

Values (model, firmware, uptime, sync/SNR/attenuation, SSID) are read from the landing page and
known panel pages with text patterns. If a page is not found, the field stays empty and the rest
of the app keeps working.

**Panel actions:** after login the app indexes the panel's real pages and forms and posts exactly
what the modem's own buttons post; if the firmware refuses, the MAC is shown for manual entry.

<img src="../../docs/divider.svg" alt="" width="100%">

## 🔐 Security and privacy

- The modem password is encrypted with a hardware-backed **AndroidKeystore** key (AES/GCM).
- There is no intermediate server: every request goes straight to the gateway on the local LAN.
- `usesCleartextTraffic` is enabled only for the modem's own plain HTTP (it has no TLS).
- The app collects nothing, sends nothing and shows no advertising.

<img src="../../docs/divider.svg" alt="" width="100%">

## 🚀 Install and build

**Install (version 1.10.1):** download `ModemGlass-1.10.1-arm64-v8a.apk` (smaller, for current
phones) or `ModemGlass-1.10.1-universal.apk` completely, then install (Android 8 and newer).

### Direct downloads (Google Drive)

| File | Size | Direct download | File page |
|---|---|---|---|
| universal (recommended) | 45.8 MB | [download](https://drive.google.com/uc?export=download&id=1DmgYjlBREyWwE7-m6XfVZ3m7zkuw2ajr) | [open](https://drive.google.com/file/d/1DmgYjlBREyWwE7-m6XfVZ3m7zkuw2ajr/view) |
| arm64-v8a | 15.6 MB | [download](https://drive.google.com/uc?export=download&id=1-nrAn68owjcEXiPa6tKrY1EicWxeCmQq) | [open](https://drive.google.com/file/d/1-nrAn68owjcEXiPa6tKrY1EicWxeCmQq/view) |
| armeabi-v7a | 11.4 MB | [download](https://drive.google.com/uc?export=download&id=119I1_jAPvug5ijDITHrRAzy_Z0j2OgPL) | [open](https://drive.google.com/file/d/119I1_jAPvug5ijDITHrRAzy_Z0j2OgPL/view) |
| SHA-256 checksums | 1 KB | [download](https://drive.google.com/uc?export=download&id=1ZybhBDQDLMyI0RwWDqlxA0WxSP_FnQu5) | [open](https://drive.google.com/file/d/1ZybhBDQDLMyI0RwWDqlxA0WxSP_FnQu5/view) |

All files are readable by anyone with the link (no sign-in). The previous 1.10.0 files were
removed from Drive.

> If Android says **App not installed / package appears to be invalid**: 1) uninstall the old
> version (older builds were signed with a different key), 2) make sure the download finished,
> 3) allow installing from unknown sources for your browser/file manager. Verify the file with
> `SHA256SUMS.txt`:

```bash
sha256sum -c SHA256SUMS.txt
```

**Build from source** (personal use, per the licence):

```bash
cd پروژه/modem-glass
./gradlew assembleRelease     # output in app/build/outputs/apk/release/
```

Every push to `main` or to `arena/*` builds automatically: GitHub Actions → five APKs (four ABIs
+ universal) → `modemglass-latest` release. Creating a `v*` tag publishes a stable release with
the same files plus `SHA256SUMS.txt`.

Signing uses the secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. The
version number comes from `app/build.gradle.kts`.

### Published releases

| Tag | Files | Status |
|---|---|---|
| `v1.10.1` | five APKs + `SHA256SUMS.txt` + `BUILD.txt` | ✅ stable |
| `v1.10.0` | five APKs + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 archive |
| `v1.9.0` | five APKs + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 archive |
| `v1.8.0` | five APKs + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 archive |
| `v1.7.0` | five APKs + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 archive |
| `v1.6.0` | five APKs + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 archive |
| `v1.5.0` | five APKs + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 archive |
| `v1.4.0` | five APKs + `SHA256SUMS.txt` + `BUILD.txt` | 🗄 archive |
| `v1.3.0` and older | five APKs + checksums | 🗄 archive |
| `modemglass-latest` | automatic builds + checksum | 🔄 rolling |

<img src="../../docs/divider.svg" alt="" width="100%">

## ⚠️ Honest limitations

- The panel structure of old D-Link firmware differs between builds; some values may not be read.
- “Panel actions” depend on the real forms of the firmware; if a page is not discovered, the page
  itself opens in the glass frame.
- The live 3D hero is opt-in: it is a software renderer, so on a weak phone the still render looks better and lasts longer on a charge.
- The modem speaks plain HTTP and has no TLS.
- This firmware's CLI has no lamp-off, sleep or halt command. The app tests the candidate paths
  and reports them as missing rather than pretending they exist.

<img src="../../docs/divider.svg" alt="" width="100%">

## 📚 Sources used

- DSL-2640U manuals (login form `/cgi-bin/webproc`, DHCP Clients page, wrong-password message)
- Model specifications: the product page (DKP-5287) and the D-Link datasheet
  (174 × 119 × 32 mm, N150, four LAN ports)
- Glass design language: [tammo1007/ui-design-minimal](https://github.com/tammo1007/ui-design-minimal),
  [shayann07/liquidglass](https://github.com/shayann07/liquidglass),
  [mkj0kjay/vue-web-liquid-glass](https://github.com/mkj0kjay/vue-web-liquid-glass)
- Algorithms: painter's algorithm with bucket sort, simple Blinn–Phong, rim/fresnel, vertex
  clustering

<img src="../../docs/divider.svg" alt="" width="100%">

## 👤 Author

<p align="center">
<b>Ramin sangsefidi</b><br>
<sub>Creator of the app</sub>
</p>

<img src="../../docs/divider.svg" alt="" width="100%">

## 📜 Licence

Use, copy and share **unchanged** with credit to **Ramin sangsefidi** is allowed; publishing a
modified or derivative work is **not** (CC BY-ND 4.0). Full text: [LICENSE](../../LICENSE) —
repository rules: [AGENTS.md](../../AGENTS.md)

<p align="center">
<a href="https://github.com/raminsangsefidi89-debug/Web.apk/releases/tag/v1.10.1">📦 Release 1.10.0</a> ·
<a href="../../README.md">🏠 Project index</a>
</p>
