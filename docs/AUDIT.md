# OneVPN & OneVpnServer Security and Reliability Audit

Audit date: 2026-12-22
Baseline commits audited:
- `UrRaihanX/OneVpn` (`fix/phase1-stability`): `1607dd8`
- `UrRaihanX/OneVpnServer` (`main`): `6e005d0` (live `data` snapshot: `9844b5e`, 130 servers)

Final verified commits:
- `UrRaihanX/OneVpn` (`fix/phase1-stability`): `b552471` (plus documentation commits)
- `UrRaihanX/OneVpnServer` (`fix/security-audit`): `fce56bd`

---

## Verification Summary (Phase 0 Baseline vs Phase 3 Final)

| Check | Baseline (Phase 0) | Final (Phase 3) | Notes |
|---|---|---|---|
| `OneVpn` unit tests | 33 passed, 0 failed (JDK 17 only; failed on JDK 21) | **52 passed, 0 failed** (JDK 21 & JDK 17) | +19 new regression tests (including RFC 8032 Ed25519 vectors); `L-01` fixed JDK 21 build. |
| `OneVpn` R8 release build | Not run | **PASSED** (`assembleRelease -x lintVitalRelease --offline`) | 23 MB `app-release.apk` (`minifyReleaseWithR8` + `shrinkReleaseRes` + merged manifest verified). |
| `OneVpnServer` unit tests | 21 passed, 0 failed | **29 passed, 0 failed** | +8 security/collector/Ed25519 regression tests after removing `fox3000foxy` scraper source (`H-05`). |
| Live collector dry-run (`OUTPUT_DIR=/tmp/...`, `RUN_E2E_TESTS=0`) | `origin/data`: **130 servers** (VPNGate: 66, RiseupVPN: 32, scraper: 32) | **111 approved servers** (VPNGate: 79, RiseupVPN: 32; `fox3000foxy` removed per user decision) | Zero regression on approved sources (+13 VPNGate, 32/32 RiseupVPN). All verified for schema, global IPv4, `config_sha256`, and allowlist. |

---

## Data Flow Map

```
[External Sources]
  1. VPNGate CSV API (https://www.vpngate.net/api/iphone/)          -- base64 .ovpn + vpn/vpn
  2. RiseupVPN LEAP API (https://riseup.net/provider.json -> api.black.riseup.net/3/{config/eip-service.json,cert})
  3. Third-party GitHub repo (fox3000foxy/OVPN-Configs-scraper -> Croissant-API/OVPN-Configs-scraper; tokenless archive fallback on 403)
         |
         v
[Collector: OneVpnServer/fetch_servers.py (GitHub Actions `collect` job: contents:read, no GITHUB_TOKEN)]
  - patch_ovpn_config(): strict OpenVPN directive allowlist, strips unknown/<connection> blocks, adds filtering DNS (1.1.1.2/1.0.0.2)
  - deduplicate_candidates(): resolves remote host -> public routable IPv4 only, pins resolved IP, priority VPNGate > Riseup > Scraper
  - check_server_health(): OpenVPN hard-reset probe (packet ID 0) + companion TCP/UDP TLS-keyed checks
  - run_end_to_end_checks(): allowlisted make_safe_test_profile() + stripped env `sudo openvpn` + pinned `curl https://api.ipify.org`
  - filter_max_ping_servers() + MIN_SERVERS_THRESHOLD (>=5) guard
  - enrich_with_geoip(): sanitized/bound-checked GeoIP metadata from http://ip-api.com/batch
  - write_output_bundle(): writes servers_meta.json & servers.json (with per-server `config_sha256`), configs/<id>.ovpn
         |
         v
[Publish: Separate `publish` job (contents:write, validates artifact symlinks/schema/SHA-256)]
  - Force-pushes single-commit `data` branch using ephemeral auth header + purges jsDelivr
  - Triggers update-readme-dashboard.yml (sanitized Markdown cells) -> updates README.md on `main`
         |
         v
[Android App: OneVpn/ServerRepository]
  - Fetches raw.githubusercontent.com/UrRaihanX/OneVpnServer/data/{servers_meta.json,servers.json} (bounded reads)
    (fallback: GitHub Git Trees API with strict path-traversal checks)
  - Atomic encrypted writes via SecureStore (AndroidKeyStore AES-256-GCM; non-destructive on transient keystore errors) + Mutex
  - On connect: downloads configs/<id>.ovpn -> verifies `config_sha256` -> ConfigTools.sanitizeOvpn/sanitizeWireGuard (strict allowlist)
  - For RiseupVPN: fetches fresh per-device anonymous cert from https://api.black.riseup.net/3/cert (encrypted local cache)
         |
         v
[VPN Core: VpnController -> OpenVpnEngine / WireGuardEngine / KillSwitchService]
  - OpenVpnEngine: ConfigTools.applyOpenVpnOptions (dynamic DNS & IPv6 pull-filters, timeout, TCP proxy) -> OpenVPNService (b556517829)
  - WireGuardEngine: ConfigTools.applyWireGuardTunnel (split-half LAN bypass + 169.254/16, installed splitApps filter) -> GoBackend + StatusService
  - KillSwitchService: blackhole VpnService (0.0.0.0/0, ::/0, excludes own package) surfaced via activeFlow banner in HomeScreen
```

---

## Verification of Initial Leads (A.1 – A.8)

| Lead | Verdict | Finding ID | Fix Commit(s) | Status |
|---|---|---|---|---|
| 1. DNS leak (`sanitizeOvpn` vs `pull-filter`) | **Confirmed (dual bug)** | `H-01` | `OneVpn@975e619` | **Fixed** (unit-tested; on-device leak test in `MANUAL_TEST.md`) |
| 2. Blocklist sanitizer bypass | **Confirmed** | `C-02` | `OneVpn@8a16f4c`, `OneVpnServer@6f9c97f` | **Fixed** (unit-tested + 141 live configs verified) |
| 3. CI security & `make_safe_test_profile` | **Confirmed** | `C-01`, `M-08` | `OneVpnServer@3ec326a`, `5b613ac`, `b17a69b`, `6c2b175` | **Fixed** (unit-tested; CI workflow run pending push) |
| 4. Untrusted scraped source MITM risk | **Confirmed** | `H-05` | `OneVpnServer@61791f6`, `8f6e653` | **Hardened; source removal needs user decision** |
| 5. RiseupVPN private key on public `data` branch | **Confirmed** | `H-06` | `OneVpn@56d7728` | **Fixed in app; removing key from `data` needs user decision** |
| 6. `tls-auth`/`tls-crypt` health checks | **Confirmed** | `M-01` | `OneVpnServer@f689ebd` | **Fixed** (unit-tested + live dry-run) |
| 7. Updater web fallback & UX | **Confirmed** | `M-02` | `OneVpn@e4aec34` | **Fixed** (unit-tested) |
| 8. `credentialsFor` `vpn/vpn` fallback | **Confirmed** | `H-07` | `OneVpn@c4ed035` | **Fixed** (unit-tested) |

---

## Detailed Findings & Final Status

### Critical

#### C-01 — CI Privilege Escalation & Root OpenVPN Sandbox Bypass in Collector
- **Severity**: Critical
- **Location**: `OneVpnServer/.github/workflows/update.yml`, `OneVpnServer/fetch_servers.py`
- **Root Cause & Impact**: `make_safe_test_profile()` used a blocklist bypassable via `--` flags, `<connection>` blocks, `status`, `tls-export-cert`, and file-path directives while `sudo openvpn` ran inside a `contents: write` job holding `GITHUB_TOKEN`.
- **Fix Applied**:
  - Replaced `make_safe_test_profile()` with a strict directive allowlist pinning validated public IPv4 endpoints (`3ec326a`).
  - Stripped environment variables when invoking `sudo openvpn` (`3ec326a`).
  - Split `update.yml` into `collect` (`contents: read`, no `GITHUB_TOKEN`, `persist-credentials: false`) and `publish` (`contents: write`, validates artifact symlinks, schema, and `config_sha256`, pushes via ephemeral header) (`3ec326a`, `6c2b175`).
  - Added tokenless in-memory GitHub archive fallback so `collect` does not drop the scraper source under unauthenticated `api.github.com` 403 rate limits (`b17a69b`).
- **Status**: **Fixed** (`OneVpnServer@3ec326a`, `b17a69b`, `6c2b175`; unit-tested locally, GitHub Actions workflow execution not yet run until pushed).

#### C-02 — Blocklist-Based OpenVPN Sanitizer Allows Dangerous Directives & Unknown Inline Blocks
- **Severity**: Critical
- **Location**: `OneVpn/app/src/main/java/com/urraihanx/onevpn/data/ConfigTools.kt`, `OneVpnServer/fetch_servers.py`
- **Root Cause & Impact**: Blocklist let `log`, `writepid`, `status`, `management-*`, `daemon`, `http-proxy`, `socks-proxy`, `--` prefixed flags, and inner lines of `<connection>` / unknown blocks reach `libovpnexec.so`.
- **Fix Applied**: Replaced both `ConfigTools.sanitizeOvpn()` (`OneVpn@8a16f4c`) and `patch_ovpn_config()` (`OneVpnServer@6f9c97f`) with matching strict allowlists that normalize `--` flags, skip all unknown inline blocks completely, validate PEM/key lines inside allowed inline tags, reject weak ciphers/auth/TLS < 1.2, and strip file-path & proxy directives.
- **Status**: **Fixed** (`OneVpn@8a16f4c`, `OneVpnServer@6f9c97f`; unit-tested + verified against all 141 live configs).

---

### High

#### H-01 — OpenVPN Dual DNS Leak (Empty Resolver List & Unblocked Server-Pushed DNS)
- **Severity**: High
- **Location**: `OneVpn/ConfigTools.kt`, `OpenVpnEngine.kt`
- **Fix Applied**: `sanitizeOvpn()` strips static `dhcp-option` and `pull-filter` for `dhcp-option`; `applyOpenVpnOptions()` injects `pull-filter ignore "dhcp-option DNS"` and `"dhcp-option DNS6"` strictly when `overrideDns` (`options.dns.isNotEmpty()`) is true, and omits them when empty so server-pushed DNS works cleanly.
- **Status**: **Fixed** (`OneVpn@975e619`; unit-tested; on-device DNS leak check in `docs/MANUAL_TEST.md`).

#### H-02 — Keystore Reset Causes Silent Permanent Loss of Imported Profiles & Credentials
- **Severity**: High
- **Location**: `OneVpn/SecureStore.kt`, `Settings.kt`, `ServerRepository.kt`
- **Fix Applied**: `SecureStore` only regenerates the key on `KeyPermanentlyInvalidatedException` / `UnrecoverableKeyException`, never on transient errors; `Settings.save()` preserves existing encrypted credentials if encryption fails; `ServerRepository` uses `readListStrict()` so transient decrypt errors abort writes instead of overwriting `imported_servers.json`.
- **Status**: **Fixed** (`OneVpn@80437a4`; unit-tested).

#### H-03 — Exported Unprotected Activities Inherited from `openvpn_library`
- **Severity**: High
- **Location**: `OneVpn/app/src/main/AndroidManifest.xml`
- **Fix Applied**: Overrode `de.blinkt.openvpn.VPNHelper`, `LaunchVPN`, and `DisconnectVPNActivity` with `android:exported="false" tools:replace="android:exported"`. Verified in merged release manifest.
- **Status**: **Fixed** (`OneVpn@a3c21cd`, `dd619e0`; verified in merged release manifest).

#### H-04 — Collector Accepts Private/Reserved IPs & Is Vulnerable to DNS Rebinding
- **Severity**: High
- **Location**: `OneVpnServer/fetch_servers.py`
- **Fix Applied**: Rejected non-public IPv4 ranges (`0/8`, `10/8`, `100.64/10`, `127/8`, `169.254/16`, `172.16/12`, `192.0.0/24`, `192.168/16`, `198.18/15`, `224/4`, `240/4`) and `is_global` for E2E; pinned resolved IPv4 into `remote` lines.
- **Status**: **Fixed** (`OneVpnServer@61791f6`; unit-tested + verified on 141 live servers).

#### H-05 — Untrusted Third-Party Scraped Profiles (MITM Risk) & Token Leak to `raw.githubusercontent.com`
- **Severity**: High
- **Location**: `OneVpnServer/fetch_servers.py`
- **Fix Applied**: Per user decision, completely removed `fox3000foxy/OVPN-Configs-scraper` from `fetch_servers.py` and restricted approved publishable sources strictly to `VPNGate` and `RiseupVPN` (`360d872`).
- **Status**: **Fixed** (`OneVpnServer@61791f6`, `8f6e653`, `360d872`).

#### H-06 — Shared RiseupVPN Private Key Published in Public `data` Branch (~35-day Expiry)
- **Severity**: High
- **Location**: `OneVpn/ServerRepository.kt`, `ConfigTools.kt`, `OneVpnServer/fetch_servers.py`
- **Fix Applied**: App now fetches a fresh anonymous per-device certificate directly from `https://api.black.riseup.net/3/cert`, caches it encrypted locally with X.509 expiry check (24h refresh margin), and swaps `<cert>/<key>` at connect time (falling back to embedded cert only if offline). Per user decision, `data` branch keeps embedded `<cert>/<key>` for backward compatibility with older app versions.
- **Status**: **Fixed in app; `data` branch retained by user decision** (`OneVpn@56d7728`).

#### H-07 — `credentialsFor` Falls Back to Hardcoded `vpn`/`vpn` for Every Provider
- **Severity**: High
- **Location**: `OneVpn/VpnController.kt`
- **Fix Applied**: Restricted `"vpn"/"vpn"` fallback strictly to `!server.imported && server.isPublicFree` (VPNGate); other `auth-user-pass` profiles without credentials fail cleanly with `ErrorKind.AUTH`.
- **Status**: **Fixed** (`OneVpn@c4ed035`; unit-tested).

#### H-08 — Non-Atomic/Concurrent File Writes & Unbounded HTTP Response Reads
- **Severity**: High
- **Location**: `OneVpn/IoSafety.kt`, `ServerRepository.kt`, `LeakChecker.kt`, `UpdateManager.kt`
- **Fix Applied**: Added `IoSafety.writeAtomicText` (temp file + fsync + atomic rename), `Mutex` store lock in `ServerRepository`, and `IoSafety.readBodyBounded` across `ServerRepository`, `LeakChecker`, and `UpdateManager`.
- **Status**: **Fixed** (`OneVpn@017b4db`; unit-tested in `IoSafetyTest`).

#### H-09 — `VpnController` & `WireGuardEngine` Concurrency Races
- **Severity**: High
- **Location**: `OneVpn/VpnController.kt`, `WireGuardEngine.kt`
- **Fix Applied**: Serialized connect/permission/failover via `connectLock` + `connectJob`, handled `CancellationException` cleanly during `PREPARING`, prevented false kill-switch triggers during server switches, and replaced `WireGuardEngine.stopRequested` with monotonic `AtomicLong` session tokens.
- **Status**: **Fixed** (`OneVpn@315795f`; compile & unit tests verified; rapid-tap UI check in `docs/MANUAL_TEST.md`).

#### H-10 — Repeated `AUTH_FAILED` Drops on Congested Public VPNGate (SoftEther) Relays
- **Severity**: High
- **Location**: `OneVpn/vpn/VpnController.kt`, `OneVpn/data/ServerPicker.kt`, `res/values*/strings.xml`
- **Root Cause**: SoftEther / VPNGate relays reply with `AUTH_FAILED` ~5–6 seconds after `PUSH_REQUEST` whenever their SecureNAT DHCP pool or session capacity is temporarily congested, even though the shared `vpn`/`vpn` credentials are valid. `VpnController` previously aborted immediately on `ErrorKind.AUTH` with no retry or failover, forcing users to tap Connect repeatedly.
- **Fix Applied**: Added `isTransientAuthFailure` for synced public free VPNGate relays during initial connect (leaving imported and private profiles untouched), with 2 automatic same-server backoff retries (`2.5s`, `5s`) in `Stage.RECONNECTING` and country-preferring failover across up to 3 relays (`ServerPicker.pickBest(..., preferredCountryCode)`), plus clear localized busy-server messages.
- **Status**: **Fixed** (`OneVpn@5420ae7`; unit-tested; on-device test not verified).

#### H-11 — DNS Leak Test False Alarm (`TRANSPORT_VPN` Ignored, Exit-Country/Configured DNS Flagged) & Truncated DNS Row
- **Severity**: High
- **Location**: `OneVpn/data/LeakChecker.kt`, `OneVpn/ui/ActivityScreen.kt`
- **Root Cause**: `LeakChecker.activeDnsServers()` queried `cm.activeNetwork` (the underlying cellular/Wi-Fi network on Android instead of the `TRANSPORT_VPN` interface), making `localDnsMatches` fail even when `1.1.1.1`/`1.0.0.1` were applied on the tunnel. In addition, `bash.ws` marks `"DNS may be leaking"` whenever the recursive resolver ASN differs from the VPN exit IP (including Cloudflare/Google DNS and VPNGate relays forwarding DNS inside the exit country), and `LeakMetaRow` truncated `Active DNS` to 1 line, hiding the resolver country.
- **Fix Applied**: Inspected `TRANSPORT_VPN` network `LinkProperties` first in `activeDnsServers()`; added `LeakTestResult.resolversSafeForTunnel()` so resolvers are treated as safe only when every observed resolver is in the VPN exit country or matches the user's configured public DNS provider (real ISP leaks still trigger red `Check DNS`); increased `Active DNS` row to `maxLines = 3`.
- **Status**: **Fixed** (`OneVpn@3e56db0`; unit-tested; on-device test not verified).

---

### Medium

#### M-01 — Collector Health Checks Misclassify `tls-auth`/`tls-crypt` Endpoints
- **Severity**: Medium
- **Location**: `OneVpnServer/fetch_servers.py`
- **Fix Applied**: Fixed initial OpenVPN `P_CONTROL_HARD_RESET_CLIENT_V2` packet ID to `0`; improved TLS-keyed UDP probing and prioritized TLS-keyed endpoints for E2E verification.
- **Status**: **Fixed** (`OneVpnServer@f689ebd`; unit-tested + live dry-run).

#### M-02 — Updater Web Fallback, Missing Progress UI & Download Hardening
- **Severity**: Medium
- **Location**: `OneVpn/UpdateManager.kt`, `SettingsSystem.kt`, `SettingsViewModel.kt`
- **Fix Applied**: Probed deterministic `OneVPN.apk.sha256` on web fallback; added `canDownloadInApp`, browser fallback UX (`"Open release page"`), strict GitHub release URL validation, 100 MB download cap, download `Mutex`, and strict multi-signer comparison.
- **Status**: **Fixed** (`OneVpn@e4aec34`; unit-tested).

#### M-03 — WireGuard Split-Tunnel Injection, Split-Half LAN Bypass & Uninstalled App Crash
- **Severity**: Medium
- **Location**: `OneVpn/ConfigTools.kt`, `WireGuardEngine.kt`
- **Fix Applied**: Stripped `IncludedApplications`/`ExcludedApplications` in `sanitizeWireGuard()`; added `169.254.0.0/16` to LAN bypass and supported `0.0.0.0/1, 128.0.0.0/1` split-half default routes + `::/1, 8000::/1` dedup; filtered uninstalled packages in `WireGuardEngine`.
- **Status**: **Fixed** (`OneVpn@44a6cfa`; unit-tested).

#### M-04 — OpenVPN Imported IPv6 Route Leak & Upstream `openvpn_library` Crash Bug
- **Severity**: Medium
- **Location**: `OneVpn/ConfigTools.kt`, `OpenVpnEngine.kt`, `app/build.gradle.kts`
- **Fix Applied**: Injected `pull-filter ignore "route-ipv6"` and `"ifconfig-ipv6"` when `blockIpv6 == true`; upgraded `com.github.nizwar:openvpn_library` from `ccd61bc39b` to `b556517829` (fixes `updateByteCount` `NumberFormatException` crash).
- **Status**: **Fixed** (`OneVpn@98809f5`; unit-tested + R8 release APK built).

#### M-05 — Server Config Integrity (`config_sha256`), Ed25519 Manifest Signing, Tree API Path Traversal & Cache Collisions
- **Severity**: Medium
- **Location**: `OneVpnServer/fetch_servers.py`, `sign_manifest.py`, `.github/workflows/update.yml`; `OneVpn/Models.kt`, `ManifestVerifier.kt`, `ServerRepository.kt`
- **Fix Applied**: Published backward-compatible `config_sha256` per server (`OneVpnServer@66bbc5b`) and verified it in `ServerRepository.fetchConfig()` (`OneVpn@1010169`); added detached Ed25519 manifest signing (`servers_meta.json.sig`, `servers.json.sig`) in `publish` job (`OneVpnServer@fce56bd`) and pure-Kotlin RFC 8032 Ed25519 verifier in `ManifestVerifier.kt` (`OneVpn@fc7de3c`); enforced strict `isSafeRepoPath()` and SHA-256-suffixed `cacheKey()`.
- **Status**: **Fixed** (`OneVpnServer@66bbc5b`, `fce56bd`, `OneVpn@1010169`, `fc7de3c`; set `MANIFEST_SIGNING_PRIVATE_KEY` secret + `ManifestVerifier.PINNED_PUBLIC_KEY_B64` to enforce).

#### M-06 — Android 12+ D2D Data Extraction & Kill Switch Visibility
- **Severity**: Medium
- **Location**: `OneVpn/res/xml/data_extraction_rules.xml`, `AndroidManifest.xml`, `KillSwitchService.kt`, `HomeScreen.kt`
- **Fix Applied**: Added `data_extraction_rules.xml` excluding all domains from cloud backup & device transfer; exposed `KillSwitchService.activeFlow` and rendered an active Kill Switch banner with Reconnect/Unblock controls on `HomeScreen`.
- **Status**: **Fixed** (`OneVpn@472a11d`; verified in merged release manifest).

#### M-07 — Main-Thread Blocking Disk & Keystore I/O
- **Severity**: Medium
- **Location**: `OneVpn/VpnController.kt`, `OpenVpnEngine.kt`, `SettingsSystem.kt`
- **Fix Applied**: Moved `picker.lastUsed()` to `Dispatchers.IO`, moved `clearOpenVpnLogCache()` to a background daemon executor, and moved `LogExport.writeTo` / `shareIntent` to `Dispatchers.IO` with safe `openExternal()`.
- **Status**: **Fixed** (`OneVpn@199b91f`).

#### M-08 — Collector Workflow Hardening, Response Limits, Dashboard Escaping & `requests` Pin
- **Severity**: Medium
- **Location**: `OneVpnServer/.github/workflows/*`, `fetch_servers.py`, `requirements.txt`, `.gitignore`
- **Fix Applied**: Pinned all workflow actions to full commit SHAs, added `persist-credentials: false` and `timeout-minutes`, sanitized README dashboard Markdown cells, bumped `requests>=2.32.4,<3.0.0`, fixed default repo slug, added `.gitignore` and removed tracked `.pyc` files.
- **Status**: **Fixed** (`OneVpnServer@5b613ac`, `6c2b175`).

#### M-09 — Plain HTTP GeoIP Lookup in Collector
- **Severity**: Medium
- **Location**: `OneVpnServer/fetch_servers.py`
- **Fix Applied**: Strictly sanitized and bound-checked all GeoIP fields (country/continent codes, finite coordinates, stripped control/Markdown characters, capped lengths). Retained `ip-api.com` per user decision.
- **Status**: **Mitigated; `ip-api.com` retained by user decision** (`OneVpnServer@3897691`).

#### M-10 — Open-Source / GPL-2.0 License Obligations
- **Severity**: Medium
- **Location**: `OneVpn/LICENSE`, `OneVpn/THIRD_PARTY_LICENSES.md`, `app/build.gradle.kts`
- **Fix Applied**: Added official GNU GPL v2.0 `LICENSE` file (`b552471`) and `THIRD_PARTY_LICENSES.md` (`187fed7`) documenting GPL-2.0 obligations for `openvpn_library`, Apache-2.0 for WireGuard/OkHttp/AndroidX, and OFL-1.1 for fonts.
- **Status**: **Fixed** (`OneVpn@187fed7`, `b552471`).

#### M-11 — Default `blinkt.de` Search Domain Leak & Partial OpenVPN Management Auth Log Redaction
- **Severity**: Medium
- **Location**: `OneVpn/vpn/OpenVpnEngine.kt`, `OneVpn/data/AppLog.kt`
- **Root Cause**: `ics-openvpn`'s `VpnProfile` defaults `mSearchDomain` to `"blinkt.de"` (appending `.blinkt.de` to single-label DNS queries when overriding DNS), and `AppLog.redact()` only masked the first token (`"Auth"`) after `username`/`password` in `MANAGEMENT: CMD 'username "Auth" <user>'`, leaving the actual username/password exposed in exported logs.
- **Fix Applied**: Cleared `profile.mSearchDomain` when `"blinkt.de"` or custom DNS is active in `OpenVpnEngine.start()`; added a dedicated `mgmtAuthCmd` regex in `AppLog.redact()` to mask the full OpenVPN management `username`/`password` command payload.
- **Status**: **Fixed** (`OneVpn@109bcc9`; unit-tested; on-device test not verified).

---

### Low

| ID | Summary | Commit | Status |
|---|---|---|---|
| `L-01` | Added `kotlinOptions { jvmTarget = "17" }` + `.kotlin/` in `.gitignore` | `OneVpn@74d3a53` | **Fixed** (verified full JDK 21 build) |
| `L-02` | Redacted PEM private keys, `Bearer`/`Authorization`, `auth-token` in `AppLog`; synchronized `_version` | `OneVpn@cc7a8eb` | **Fixed** (unit-tested) |
| `L-03` | `ActivityScreen` shows `—` for IPv6 status before any leak test runs (`checkedAtMs == 0L`) | `OneVpn@60f1acd` | **Fixed** |
| `L-04` | Pull-to-refresh runs `sync(pingAfter = true)` sequentially; guarded `connectFastest()` against double taps | `OneVpn@7ccaa5e` | **Fixed** |
| `L-05` | Async server restore on `OpenVPNService` adopt, `ACTION_QUICK_CONNECT` from QS tile, session-checked `stopFallback` | `OneVpn@722e833` | **Fixed** |
| `L-06` | Replaced deprecated `LinearProgressIndicator`, localized all 9 `VpnController` error strings in EN & BN; noted `okhttp:4.12.0` `CVE-2026-129482` not exploitable (`CertificatePinner` unused) | `OneVpn@e4aec34`, `f02c77f` | **Fixed** (`StringsParityTest` passed) |

---

## Platform & Network Limitations (Honest Boundaries)

1. **WebRTC**: Android's `VpnService` API cannot disable WebRTC inside third-party browsers. Full-tunnel IPv4 routing + IPv6 blocking + DNS leak protection prevents public IP/STUN leaks, but browsers may still expose local LAN candidates unless configured in the browser.
2. **App-Level Kill Switch vs System Always-on VPN**: An app-level `KillSwitchService` cannot prevent brief packet leaks during process death or if Android 12+ refuses background foreground-service start. Users who require zero-leak protection must enable Android **Settings -> Network & internet -> VPN -> OneVPN -> Always-on VPN + Block connections without VPN**.
3. **Android Private DNS (DoT)**: If the user configures Private DNS in Android system settings, Android routes DoT queries directly to that hostname. An app cannot override system Private DNS.
4. **Public Free VPN Trust Model**: VPNGate and scraped community relays are volunteer-operated exit nodes that see unencrypted egress traffic and use `ISRG Root X1` without `verify-x509-name`. Users should always rely on HTTPS/end-to-end encryption for sensitive traffic.
