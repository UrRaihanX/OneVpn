# OneVPN On-Device Manual Test Checklist

Run these numbered checks on your Android phone after installing the updated `OneVPN.apk` built from `fix/phase1-stability`.

> **Before starting**: Turn off Android Private DNS temporarily (`Settings -> Network & internet -> Private DNS -> Off`) during DNS leak tests so you measure the VPN's DNS directly. Re-enable afterward if you prefer Private DNS.

---

## 1. Fresh Install, Server Sync & Protocol Connections

1. **Install & permissions**:
   - Install `OneVPN.apk` and open OneVPN.
   - Complete onboarding; allow Notification permission when prompted (optional, recommended for Kill Switch/status notifications).
   - Open the **Locations** tab and pull down to refresh. Verify the server list syncs cleanly and latency values appear after sync finishes (`L-04`).
2. **OpenVPN TCP (VPNGate)**:
   - Filter by **OpenVPN** + **TCP**, pick a **VPNGate** server, tap to connect, and accept Android's VPN permission dialog.
   - Verify status reaches **Protected**, session timer ticks, and download/upload counters increase when loading a webpage.
   - Tap **Disconnect** and confirm clean return to **Not protected**.
3. **OpenVPN UDP (VPNGate)**:
   - Filter by **OpenVPN** + **UDP**, connect to a **VPNGate** UDP server, confirm traffic flows, then disconnect.
4. **RiseupVPN (Per-Device Certificate — `H-06`)**:
   - Pick a **Riseup** server (TCP or UDP) and tap connect.
   - Open **Settings -> Tools -> Logs Viewer** and verify the connection succeeds without errors. Because OneVPN fetches a fresh per-device anonymous certificate directly from `https://api.black.riseup.net/3/cert`, Riseup continues working even if the published `data` branch cert expires.
5. **WireGuard (Imported `.conf` — `M-03`)**:
   - In **Settings -> Profiles -> Import**, import a valid WireGuard `.conf` file.
   - Connect to the imported WireGuard profile, confirm **Protected** + live speed graph + notification, then disconnect.
   - *(Optional security check)*: Import a `.conf` containing `PostUp = id` or `ExcludedApplications = com.android.chrome` and confirm OneVPN strips those directives and routes Chrome through the tunnel when Split Tunneling is OFF.

---

## 2. DNS Leak Test (`H-01`)

6. **DNS Leak Protection ON (default)**:
   - Open **Settings -> Security -> DNS**, ensure **DNS Leak Protection** is **ON** and Custom DNS is **Off** (or set to Cloudflare/Quad9).
   - Connect to an OpenVPN server.
   - Open **Activity** tab -> verify IPv6 shows `—` before running the test (`L-03`) -> tap **Run IP & DNS Test**.
   - Confirm **Public IP** shows the VPN server's IP and **DNS Leak Test** reports **No Leak** with Cloudflare (`1.1.1.1`/`1.0.0.1`) or your chosen resolver (not your ISP's DNS).
   - Also open `https://dnsleaktest.com` (Extended test) or `https://ipleak.net` in your browser and confirm no local ISP resolver appears.
7. **DNS Leak Protection OFF + No Custom DNS (Server-Pushed DNS)**:
   - Disconnect, turn **DNS Leak Protection OFF** and set Custom DNS to **Off**.
   - Reconnect to an OpenVPN server and run **Activity -> Run IP & DNS Test** and `https://dnsleaktest.com`.
   - Confirm DNS still resolves through the VPN server's pushed DNS (and does **not** fall back to your mobile/Wi-Fi ISP DNS).
   - Turn **DNS Leak Protection** back **ON** afterward.

---

## 3. IPv6 Leak Test (`M-03`, `M-04`)

8. **Dual-stack Wi-Fi / Mobile IPv6 check**:
   - Ensure **Block IPv6** is **ON** in Settings (default).
   - Connect to an OpenVPN server (and repeat with a WireGuard profile if available).
   - Run **Activity -> Run IP & DNS Test** and visit `https://test-ipv6.com` or `https://ipleak.net` in your browser.
   - Confirm **IPv6 Leak Protection** shows **Blocked** and no real ISP IPv6 address is exposed.
   - *(Note on WebRTC)*: Android's `VpnService` cannot disable WebRTC inside browsers. Verify on `https://ipleak.net` that your public IP matches the VPN IP; if you want local LAN mDNS/WebRTC candidates disabled as well, configure that in your browser settings.

---

## 4. Kill Switch & Always-on VPN (`M-06`)

9. **App-Level Kill Switch**:
   - Enable **Settings -> Security -> Kill Switch** and connect to an OpenVPN server.
   - Trigger an unexpected drop (e.g., disable Auto-reconnect temporarily and force the server path to fail, or revoke network until tunnel drops).
   - Confirm:
     - The **Traffic blocked** notification appears with **Reconnect** and **Unblock** actions.
     - On OneVPN's **Home** screen, the amber **Traffic blocked** banner appears with **Unblock** and **Reconnect** buttons (`M-06`).
     - Other apps cannot reach the internet while blocked; tapping **Unblock** restores normal internet access.
10. **System Always-on VPN (Strongest Leak-Proof Mode)**:
    - Go to Android **Settings -> Network & internet -> VPN -> OneVPN (gear icon)**.
    - Enable **Always-on VPN** and **Block connections without VPN**.
    - Disconnect inside OneVPN or turn off the tunnel and verify Android blocks all non-VPN traffic with zero gap.
    - Disable "Block connections without VPN" afterward if you want normal offline/unprotected browsing when VPN is off.

---

## 5. Network Switching, Airplane Mode & Stability (`H-09`, `L-04`, `L-05`)

11. **Wi-Fi <-> Mobile Data Switch**:
    - Enable **Auto-reconnect** in Settings and connect to a server on Wi-Fi.
    - Turn Wi-Fi OFF so the phone switches to Mobile Data; wait ~3–5 seconds.
    - Confirm OneVPN rebuilds the tunnel automatically and returns to **Protected** without hanging.
    - Turn Wi-Fi back ON and confirm it stabilizes again.
12. **Airplane Mode**:
    - While connected, enable **Airplane mode** for 10 seconds, then turn it OFF.
    - Confirm OneVPN waits while offline and reconnects cleanly once network returns (without burning retry loops while offline).
13. **Rapid Taps & Fast Server Switching (`H-09`)**:
    - Tap **Quick Connect** rapidly 3–4 times -> confirm only one probe runs (`L-04`).
    - While connecting to Server A (`Preparing`/`Connecting`), open Locations and immediately tap Server B -> confirm it cancels Server A cleanly and connects to Server B without hanging for 4 seconds or falsely triggering Kill Switch.

---

## 6. Quick Settings Tile, Process Death & Reboot (`L-05`)

14. **Quick Settings Tile (App Closed)**:
    - Add the **OneVPN** tile to Android Quick Settings.
    - Swipe OneVPN away from Recent Apps so the UI is closed.
    - Tap the **OneVPN** Quick Settings tile -> confirm it connects to your last-used/fastest server (or opens OneVPN directly into Quick Connect if VPN permission was not yet granted).
    - Tap the tile again to disconnect and verify the tile updates back to **Tap to connect**.
15. **Process Death & Service Re-adopt (`L-05`)**:
    - Connect to an OpenVPN server, leave the tunnel running, and swipe OneVPN out of Recents (or let background reclaim UI).
    - Re-open OneVPN -> confirm Home screen re-attaches to the active OpenVPN session and displays the connected server name and live traffic.
16. **Device Reboot**:
    - Reboot your phone.
    - If **Always-on VPN** is enabled in Android settings, confirm Android restores the tunnel (or blocks traffic if "Block connections without VPN" is on).
    - Open OneVPN and verify all saved settings, imported profiles, and cached server list are intact (`H-02`, `H-08`).

---

## 7. Split Tunneling, LAN Bypass, Localization & Logs (`M-03`, `L-02`, `L-06`)

17. **Split Tunneling & LAN Bypass**:
    - Enable **Split tunneling -> Bypass VPN** for one browser app, reconnect, and verify that browser shows your real IP while another browser shows the VPN IP.
    - Repeat in **Only selected apps** mode and confirm the inverse.
    - Enable **Allow Local Network** and verify you can reach your local router page (e.g., `http://192.168.1.1`) while external traffic still exits through the VPN.
18. **English / Bengali Parity & Log Redaction**:
    - Switch **Settings -> Language** to **বাংলা** and trigger a connection error (e.g., tap Connect while in Airplane mode) -> confirm the error message appears cleanly in Bengali (`L-06`).
    - Open **Settings -> Tools -> Logs Viewer**, tap **Save .txt** and **Share** -> confirm no UI freeze (`M-07`) and inspect the exported text to verify no private keys, passwords, or tokens appear in plaintext (`L-02`).
