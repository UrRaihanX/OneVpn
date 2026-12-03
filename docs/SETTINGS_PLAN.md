# OneVPN Settings: Phase 1 (inspection and design)

Branch: kotlin-rewrite. Nothing is committed yet. Code was not compiled (JitPack is blocked in this sandbox, so the OpenVPN engine cannot resolve here). Build check has to run on your CI.

## 1. What the repo already has

- UI: Jetpack Compose, Material 3, one Activity (`MainActivity : ComponentActivity`), 4 tabs. Settings = hub + 4 sub pages (Protocol, DNS, Split tunneling, Appearance) + "apply on reconnect" banner.
- DI: manual. `OneVpnApp` holds singletons: `Settings`, `HistoryStore`, `ServerRepository`, `VpnController`. No Hilt, no DataStore, no AppCompat.
- Prefs: `data/Settings.kt`. SharedPreferences, exposes one `StateFlow<Prefs>`.
- Engines: `OpenVpnEngine` (ics-openvpn fork, owns its own VpnService and notification). `WireGuardEngine` (GoBackend, notification from `StatusService`). Both behind `VpnController`.
- Services/manifest today: `StatusService`, `OpenVPNService` (merged), INTERNET, ACCESS_NETWORK_STATE, FOREGROUND_SERVICE(+SYSTEM_EXEMPTED), POST_NOTIFICATIONS.

Already built, keep as is:

| Spec item | Status |
|---|---|
| VPN protocol + transport filter | done (two prefs: vpnPreference, transportPreference) |
| Auto-reconnect | partial: only while app is on screen, 3 tries, no NetworkCallback |
| Custom DNS (presets + custom IPv4/IPv6 validation) | done, both engines |
| Split tunneling (bypass / only selected) | done, both engines, app picker exists |
| Theme System/Dark/Light (+AMOLED), accent, animations | done |
| Import .ovpn/.conf with sanitizer | done (picker uses `*/*`, needs extension check) |
| Server sync, cache, ping | done (`ServerRepository`) |

Everything else in the spec is new.

## 2. Where I deviate from the spec, and why

1. **Storage: keep SharedPreferences, not DataStore.** The boot receiver, tile and connect path need synchronous reads, and `Prefs` is already consumed everywhere. Migrating buys nothing. The spec allows "the project's existing preference layer".
2. **Protocol selector:** keep the two-field model. A single 4-way enum would lose "OpenVPN, any transport". UI can still show the 4 spec choices as a mapping.
3. **Quick connect moves out of `MainViewModel`** into a new `ServerPicker` in the data layer. Tile, boot, untrusted Wi-Fi and auto-reconnect all need it and cannot use a ViewModel. It must honor the protocol prefs on every path.
4. **Fastest vs Low Ping.** `Server` has no speed or load field, so they cannot differ on real data. Assumption: Low Ping = single lowest ping. Fastest = probe top 5 three times, pick lowest median (more stable). Tell me if you want something else.
5. **Live speed:** use engine byte counters (already in `VpnUiState`), not `TrafficStats` (that counts all device traffic, not the tunnel). OpenVPN: `OpenVPNService.setShowByteCountInNotification(boolean)` exists. WireGuard: `StatusService` line toggled.
6. **App-level kill switch.** Verified in the engine source: `mPersistTun` keeps the tun open while OpenVPN reconnects. WireGuard has no equivalent, and neither engine exposes `allowBypass(false)` control. Plan: `mPersistTun` for OpenVPN + a small `KillSwitchService` (own VpnService, routes 0.0.0.0/0 and ::/0, reads nothing) started on an unexpected drop and stopped on user disconnect or successful reconnect. Honest limit: only system Always-on + "Block connections without VPN" is fully leak-proof. The helper text will say so.
7. **Proxy.** Works for OpenVPN only, and only over TCP. Injected as `http-proxy` / `socks-proxy` lines into the config before parsing (the engine's parser handles both, `ConfigParser.java`). WireGuard is UDP and cannot use a proxy. UI disables the section with a reason when WG or UDP is selected.
8. **Auto-connect on untrusted Wi-Fi** needs the SSID, which needs ACCESS_FINE_LOCATION, and background use likely needs ACCESS_BACKGROUND_LOCATION. Fine for a sideloaded APK, bad for Play. Needs on-device testing. Boot and Wi-Fi triggers also only work if VPN permission was already granted once (no UI can be shown from a receiver).
9. **DNS precedence** (three overlapping settings): Custom DNS > Threat protection > Leak protection fallback > server-pushed. Threat protection = AdGuard `94.140.14.14/94.140.15.15`. Leak protection = if nothing above is set, force a public resolver through the tunnel instead of letting Android use the underlying network DNS. Trade-off: drops server-pushed DNS. Private DNS (DoT) set in system settings can still bypass; the app cannot control that.
10. **Language is the biggest hidden cost.** The UI text is hardcoded in Composables (title/subtitle strings), there is no `strings.xml`, and `resourceConfigurations += "en"` in `app/build.gradle.kts` would strip Bengali even if added. Needs: extract all strings, add `values-bn`, widen the resource filter to `en, bn`, add `locales_config.xml`.
11. **AppCompat is required** for `setApplicationLocales` below Android 13 and for `BiometricPrompt` (needs a `FragmentActivity`). `MainActivity` becomes `AppCompatActivity` and `Theme.OneVPN` must move to an AppCompat parent (currently `android:Theme.Material`, which would crash).
12. **Auto-update check.** The repo has no tags and CI only uploads an artifact, so `releases/latest` will 404 until you publish a GitHub Release. I could not call the API from this sandbox to confirm. Plan: handle 404 as "no release published", compare semver of tag vs `BuildConfig.VERSION_NAME`, open the asset URL in the browser (no REQUEST_INSTALL_PACKAGES).
13. **Reset settings** must ask for the PIN/biometric first when App Lock is on, otherwise reset is a lock bypass.
14. **App Lock edge:** the VPN permission dialog and file pickers stop/start the Activity. Without a skip flag the app relocks mid-flow.
15. **Privacy Policy text** will describe only what the code does (no accounts, no analytics deps, servers fetched from GitHub). It is a plain-language summary, not legal text.

Unverified: I read the engine source from the library default branch (b556517). The pinned commit `ccd61bc39b` could not be fetched by short SHA, so field names should be re-checked against the pinned build.

## 3. Engine facts verified in source

`VpnProfile` fields that exist: `mAllowLocalLAN`, `mPersistTun`, `mBlockUnusedAddressFamilies` (IPv6 block), `mTunMtu` (written as `tun-mtu`), `mMssFix`, `mOverrideDNS/mDNS1/mDNS2`, `mAllowedAppsVpn(+AreDisallowed)`, `mAllowAppVpnBypass`. No handshake-timeout field, so connection timeout stays an app-level timer (already exists, hardcoded 25 s in `VpnController`).

WireGuard (via config text, same pattern as `ConfigTools.applyWireGuardOptions`): `MTU =` for MTU, AllowedIPs edits for LAN bypass and IPv6 handling.

## 4. Manifest additions

Permissions: `RECEIVE_BOOT_COMPLETED`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, `ACCESS_FINE_LOCATION` (+ `ACCESS_BACKGROUND_LOCATION`, only for untrusted Wi-Fi), `USE_BIOMETRIC`, `VIBRATE`.

Components:
- `BootCompletedReceiver` (BOOT_COMPLETED, exported)
- `OneVpnTileService` (BIND_QUICK_SETTINGS_TILE, QS_TILE filter, label + icon)
- `KillSwitchService` (BIND_VPN_SERVICE, foregroundServiceType systemExempted)
- `NetworkWatcher` (registered from the app process, not a manifest component)
- `FileProvider` + `res/xml/file_paths.xml` (log export)
- `android:localeConfig="@xml/locales_config"` + `res/xml/locales_config.xml`
- appcompat `AppLocalesMetadataHolderService` with autoStoreLocales

## 5. Gradle

- `androidx.appcompat:appcompat:1.7.0`
- `androidx.biometric:biometric:1.1.0`
- `resourceConfigurations += setOf("en", "bn")`
- No DataStore. PIN stored as PBKDF2 hash + salt (no extra dependency, no deprecated security-crypto).
- Confirm latest stable versions before merging; I did not check them online.

## 6. Prefs design (extends existing `Prefs` and `Settings`)

New fields, all persisted in `onevpn_settings`:

- Connection: `autoConnectOnLaunch`, `autoConnectOnBoot`, `autoConnectUntrustedWifi`, `trustedSsids: Set<String>`, `connectTimeoutSec` (15/25/40, default 25), `serverSelection` (FASTEST/LOW_PING), `autoReconnect` (exists; now also fires on network change, even in background)
- Security: `killSwitch`, `threatProtection`, `dnsLeakProtection`, `blockIpv6`, `appLockEnabled`, `appLockBiometric`, `pinHash`, `pinSalt`
- Network: `allowLan`, `mtuMode` (AUTO/CUSTOM) + `mtuValue` (1280..1500), `proxyType` (NONE/HTTP/SOCKS5), `proxyHost`, `proxyPort`, `proxyUser`, `proxyPass`
- System: `liveSpeedNotification`, `statusAlerts`, `autoRefreshServers`
- App: `hapticsEnabled`, `soundEnabled`, `language` (SYSTEM/EN/BN), `autoUpdateCheck`, `lastUpdateCheckMillis`
- Diagnostics: `verboseLogging`

`TunnelOptions` grows to carry: dns (already resolved by precedence), allowLan, mtu, blockIpv6, persistTun, proxy. Both engines read only from it.

`Settings` additions: `resetToDefaults()` (clears everything except `selectedId`, `favorites`, `lastSyncMillis`, history), synchronous `snapshot()` for receivers and the tile.

ViewModel: new `SettingsViewModel` (split from the 354-line `MainViewModel`). Holds `Prefs` flow, one setter per setting, `pendingReconnect` logic (existing banner), permission-state flows (battery, notifications, tile, location), update-check and cache-clear results as one-shot events.

## 7. Phase 2 to 4 order

2. `AppLog` ring buffer + string extraction + 6-section UI.
3. `ServerPicker`, `NetworkWatcher`, `KillSwitchService`, boot receiver, tile, app lock, updater, engine options.
4. Checklist per setting. Needs your CI build to confirm compilation.
