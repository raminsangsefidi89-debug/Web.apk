# Tunnel to the modem (Tailscale) — step by step

The **D-Link DSL-2640U** has no Tailscale, no SSH and not enough RAM for either. So “tunnel”
always means: **one always-on device on the same home network** that runs Tailscale and announces
“the `192.168.1.0/24` network is behind me”. Your phone, anywhere in the world (with the Tailscale
app), joins that network, and DL2640 talks to the same `192.168.1.1` as if it were at home.

If you have no always-on device, this screen still works fully from inside the house (target =
automatic gateway); it just does not work “from outside”.

## Architecture

```
phone (4G, anywhere)
  └─ Tailscale app (connected)
        └─ WireGuard ──► home device (subnet router: 192.168.1.0/24)
                              └─ LAN ──► 192.168.1.1 : 23 (telnet) / 80 (panel)
```

## Route A — Raspberry Pi or a small Linux PC (recommended)

```bash
# 1) install
curl -fsSL https://tailscale.com/install.sh | sh

# 2) log in and announce the home network
sudo tailscale up --advertise-routes=192.168.1.0/24 --accept-dns=false
# it prints a login link; open it in a browser and sign in with the same account.

# 3) check
tailscale status
ip route            # you should see 192.168.1.0/24 on the local interface
```

Then in the **Tailscale admin console** → *Machines* → that device → *Edit route settings* →
**Approve** `192.168.1.0/24`. Without that approval the route is advertised but traffic is not
routed.

## Route B — an always-on Windows PC

1. Install Tailscale for Windows and sign in.
2. In PowerShell (Administrator):
   ```powershell
   tailscale up --advertise-routes=192.168.1.0/24
   ```
3. Approve the route in the admin console, as above.
4. Note: the PC must not sleep, otherwise the tunnel sleeps with it.

## Route C — an OpenWrt or GL.iNet router

```bash
opkg update && opkg install tailscale   # or on GL.iNet: Applications → Tailscale
tailscale up --advertise-routes=192.168.1.0/24 --accept-routes
```

Approve the route in the admin console, as above. The advantage: it is always on and it has a
cable to the modem.

## Route D — an old Android phone (only if you must)

The official Tailscale Android app **cannot be a subnet router**. The `tailscaled
--tun=userspace-networking` route through Termux does not give transparent “any port” routing
either (SOCKS/HTTP proxying only). Do not count this as a solution; a Raspberry Pi Zero is a
better buy.

## What to do inside the app

1. **Tools → Tunnel & CLI**.
2. Set “target” to `192.168.1.1` — or, with MagicDNS on, the modem's device name. (Leaving it
   empty means the automatic gateway, which is wrong in tunnel mode because the phone's gateway is
   the mobile network.)
3. Press “Test reachability”: you should see **telnet open** (this firmware really does answer on
   port 23). If it is closed, in the modem panel go to
   `Management → Access Control → Services` → the **TELNET** row → **LAN** column = Enabled (the
   **WAN** column must stay off).
4. Press “Connect”, then press **Discover commands** first: it prints this build's own `help`
   output and the usage text of every command family. From then on the buttons remember the
   spelling that actually answered.

## Security — four rules

1. **TELNET on LAN, never on WAN.** With the WAN column open, anyone on the ISP network can reach
   the modem.
2. Telnet is **plain text**; WireGuard is what protects it. So restrict the tunnel with a
   Tailscale **ACL** (only your own devices may reach `192.168.1.0/24`).
3. When you are done, **turn telnet off** in the panel; it does not need to stay open.
4. Change the modem's admin password; `admin/admin` on this firmware means anyone on the LAN owns
   everything.

## Quick troubleshooting

| Symptom | Meaning | What to do |
| --- | --- | --- |
| “Test reachability” shows every port closed | the tunnel is not connected, or telnet is off on LAN | `tailscale ping 192.168.1.1` on the home device; then check the TELNET service row |
| Telnet is open but “Connect” fails | this firmware's login prompt differs | check the password in Settings; if it still fails, send me the raw output |
| Buttons answer `invalid` / `unknown` | this firmware does not have that command | press **Discover commands** or use the free shell; run the right command once and it is remembered |
| The panel opens but no backup arrives | the panel session expired | “Test reachability” first, then “config backup from panel” again |
| The radio test says the session dropped | `wlctl radio off` cut our own link | that is the honest answer; switch Wi-Fi back on from the panel, then use telnet over a cable |
