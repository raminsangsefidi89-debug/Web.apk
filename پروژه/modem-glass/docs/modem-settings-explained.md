# Every modem setting change: what it is and what it does

This list is built from **this** modem's own panel — **D-Link DSL-2640U/N, SW `RU_2.05`
(29 November 2010)**, LAN `192.168.1.1/24`, MAC `1c-7e-e5-b7-5e-9e` — not from generic internet
advice. Each item has four parts: **what it is** (what the setting does), **now** (what it was in
your panel), **change** (what to do), **effect / risk** (exactly what changes and what may break).

One honest line first: of these twelve items, **none makes your ADSL line faster**. Line speed is
decided by the line and the ISP (16382 / 1018 kbps here). What these change is **security**,
**connection stability**, and **whether this app works correctly**.

## Effect table at a glance

| Change | Security | Stability / speed | App behaviour |
| --- | --- | --- | --- |
| Close the WAN service columns | ⬆⬆ high | — | no effect |
| Turn TR-069 off | ⬆ medium | ⬆ low | no effect |
| WPA2-PSK + AES instead of Mixed/TKIP | ⬆⬆ high | ⬆ low | no effect |
| Channel 12 → 1/6/11 and the real country | ⬆ low | ⬆⬆ high over Wi-Fi | no effect |
| Turn IGMP Snooping on | — | ⬆ medium (with many devices) | no effect |
| DHCP lease 24 h → 1–2 h | — | ⬆ low | ⬆⬆ high (device list) |
| Turn time synchronisation on | ⬆ low | ⬆ low | ⬆ medium (logs/alerts) |
| SRA on, and the old modulations off | — | ⬆⬆ high (fewer drops) | — |
| Keep HTTP open on LAN | ⬇ (required) | — | ⬆⬆ critical |
| Keep `192.168.1.0/24` and DHCP on | — | — | ⬆⬆ critical |
| Leave the modem address empty in the app | — | — | ⬆⬆ critical |
| Run the audit again after the changes | ⬆ | ⬆ | ⬆ |

---

## Part 1 — turn these off

### 1) WAN services in `Access Control → Services`

- **What it is:** each row is one management service on the modem with two columns, **LAN** and
  **WAN**. A WAN column means “reachable from the internet side”. In your panel **every** row
  (TELNET, SSH, FTP, TFTP, SNMP, HTTP, ICMP, …) was **Enabled** on WAN too.
- **Effect:** the door from outside closes; nobody on the ISP/internet side can reach the modem's
  telnet/SSH/FTP/SNMP or guess the admin password. LAN access — the path this app uses — stays
  untouched.
- **Risk:** no app feature is lost. You only lose “remote management”, which on this modem is not
  practically usable anyway.
- **An important fact:** this modem's IPv4 WAN address is **`100.111.51.119`**, inside **CGNAT**
  (gateway `100.111.0.1`). So the open internet cannot reach you; the real exposure is the
  neighbours on the same ISP network and malware inside your own LAN. This step is extra
  hardening rather than an emergency fix — but it costs nothing.

### 2) `TR-069 Client → Enable`

- **What it is:** the protocol an ISP uses to configure and update the modem remotely (ACS). In
  your panel it was **Enable**, with Connection Request credentials — but the **ACS URL was empty**.
- **Effect:** the modem stops calling a server that does not exist, and the Connection Request
  door (which has known holes in old D-Link firmware) closes. A little wasted CPU and traffic goes
  away too.
- **Risk:** if your ISP really uses ACS for configuration or diagnostics, that path is cut. With an
  empty URL that is effectively impossible; if the ISP ever says “we cannot help you remotely”,
  turn this one option back on.

### 3) `Wireless → Security`: from **Mixed WPA/WPA2-PSK + TKIP+AES** to **WPA2-PSK + AES**

- **What it is:** two separate choices — authentication mode (WPA or WPA2) and encryption (TKIP or
  AES). Mixed means “whatever the client asks for”; TKIP+AES means “either algorithm is allowed”.
- **Effect:** TKIP is obsolete (Beck–Tews attacks) and caps throughput at 54 Mbit; in mixed mode
  the whole network degrades to the weakest mode. With AES only you get real WPA2 security, less
  per-packet overhead and steadier Wi-Fi latency.
- **Risk:** a very old device (pre-2006) may fail to connect. If you own one, either give it its own
  guest network or put Mixed back.
- **Honest note:** your line is 16 Mbit, so TKIP was never your download bottleneck; the benefit
  here is **security**, not speed.

### 4) `Wireless → Advanced`: channel **12** and country **UZBEKISTAN**

- **What it is:** the channel is the Wi-Fi operating frequency; the country sets the allowed
  channel table and transmit power limits.
- **Effect:** channel 12 is not supported at all by many phones and laptops (US-region drivers and
  some Android builds), and a wrong country means power and channel limits do not match reality.
  With `1/6/11` and the right country every client can join, overlapping-channel interference is
  lower, and retries/drops fall.
- **Risk:** if 1/6/11 are crowded in your area, channel 12 might have been quieter. Scan Wi-Fi
  first and pick the **quietest** of 1/6/11; do not blindly pick 11. Also turn `WPS` off if it is
  on — it is a bad combination with WPA2+AES.

## Part 2 — turn on or fix

### 5) `Setup → LAN → IGMP Snooping`

- **What it is:** the modem's internal switch learns which client port wants multicast (IPTV, for
  example) and sends the stream only there instead of broadcasting it to everyone.
- **Now:** it was **off**.
- **Effect:** multicast traffic stops filling the air: lower latency, fewer stutters in video calls
  and games, less battery drain on phones. With five devices the gain is small; with ten it is
  visible.
- **Risk:** on some old firmware turning it on breaks IPTV. If your network TV stops working, put
  this one option back.

### 6) `Setup → LAN → Leased Time` from **24 hours** to **1–2 hours**

- **What it is:** how long the modem “reserves” an IP for a device. Until it expires the device
  stays in the panel's DHCP table even after it has left.
- **Effect:** the panel table matches reality, guest IPs are freed sooner, and the device list no
  longer counts six devices when one is present.
- **Risk:** slightly more DHCP renewals (negligible) and fixed devices may change IP sooner; if you
  port-forward to a device or have a fixed rule for it, give it **Static DHCP**.
- **Why 24 hours is not “wrong” either:** since 1.8.0 the app never uses a DHCP lease as proof of
  presence, but a shorter lease makes the panel's own table more honest.

### 7) `Tools → Internet Time` (time synchronisation)

- **What it is:** taking the time from an NTP server. In your panel this section was **disabled**.
- **Effect:** the modem clock becomes correct, so timestamps in the System Log and firewall log
  mean something — the same logs used during troubleshooting. Scheduled restarts and TLS
  certificate checks also behave.
- **Risk:** practically zero; it only needs DNS. If you want, set the server manually to
  `pool.ntp.org` or `ntp.day.ir`.

### 8) `Advanced → DSL`: **SRA on** + **G.dmt / G.lite / T.413 / AnnexL off**

- **What it is:** SRA (Seamless Rate Adaptation) lets the line rate follow noise changes **without
  dropping the link**. The others are old/low-speed modulations (G.dmt = ADSL, G.lite = ADSL Lite
  1.5 Mbit, T.413 and AnnexL low-quality upstream modes) that the modem can fall back to and halve
  your speed.
- **Effect:** your line syncs at **ADSL2+ AnnexM** with 18256/1952 attainable, and upstream is
  noisy (upstream SNR 25.3 dB but **1,618,537 bit errors** and **2,306,119 UAS seconds**). On such
  a line, SRA plus no legacy fallback means **fewer drops and more stability**, not more speed.
- **Risk:** if the line degrades for a moment, the modem has no slow fallback and might not sync at
  all. If the DSL lamp does not stay solid after this change, put G.dmt back.
- **In one sentence:** the error and UAS numbers are so high that the real problem is the ISP or
  the wire pair; this setting reduces the symptoms, not the cause. Call the ISP and quote these
  numbers.

## Part 3 — required for the app itself (not security)

### 9) **HTTP must stay open on LAN**

- **What it is:** the app talks to the modem's own web page (`cgi-bin/webproc`, login with
  `obj-action=auth`).
- **Effect:** if someone closes HTTP on LAN “for security”, **every** panel feature dies — backup,
  audit, automatic login.
- **The right rule:** HTTP **on for LAN**, **off for WAN**; every other service off on both sides.
- **Risk:** HTTP is unencrypted; acceptable on a home network, not on public Wi-Fi.

### 10) Keep the **`192.168.1.0/24`** network and **DHCP on**

- **What it is:** the internal network address and the service that hands out IPs.
- **Effect:** automatic gateway detection and the ARP scan rely on this structure; with DHCP off
  and manual IPs, “who is connected right now” becomes incomplete.
- **Risk:** if you change the subnet the app re-detects the gateway (it is not hardcoded), but it
  assumes a `/24` mask, which is correct for a home network.

### 11) **Leave the modem address empty in the app settings**

- **What it is:** the manual panel address field.
- **Effect:** the app takes the real gateway from Android itself; when the modem or the network
  changes it finds the new one and does not raise a false “panel not reachable”.
- **Risk:** with two routers in series the wrong gateway might be chosen; then type `192.168.1.1`
  by hand.

### 12) After the changes: **Tools → Modem settings audit**

- **What it is:** the app's own tool that reads the same panel pages and reports the state of each
  condition.
- **Effect:** practical confirmation instead of guessing — you immediately see which item is still
  “bad” (WAN service open, TR-069 on, TKIP, channel/country, IGMP off, 24-hour lease, time off).
