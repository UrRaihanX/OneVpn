# OneVPN Phase 1: Repository Analysis

Branch: kotlin-rewrite. Commit analyzed: 4f3472f ("Redesign Settings: six categories, premium components, motion, bottom sheets"). Git tree clean. No app code touched.

## 0. Skill check

All four requested skills are listed as installed in this session: ui-ux-pro-max, frontend-design, emil-design-eng, impeccable. I have not loaded or run any of them yet. Each gets loaded (SKILL.md read) right before its phase.

## 1. Hard blockers (read first)

| Blocker | Evidence | Effect |
|---|---|---|
| No Android SDK | ANDROID_HOME empty, no sdkmanager, no adb | Cannot run Gradle assemble here |
| JitPack blocked | HTTP 403 from proxy | OpenVPN engine (com.github.nizwar:openvpn_library) cannot resolve |
| dl.google.com blocked | HTTP 403 from proxy | Android Gradle Plugin and SDK cannot download |
| No device or emulator | none | Cannot test navigation, animation, VPN, screen sizes |

Consequence: I can write code, but I cannot compile it, run it, or produce an APK in this sandbox. Phase 7 cannot be honestly completed here. The only real build path is the existing GitHub Actions workflow (build-apk.yml, runs on push to kotlin-rewrite). Any "build passed" claim from me would be false until CI runs.

## 2. Stack and architecture

- Kotlin 2.0.21, AGP 8.7.3, Compose BOM 2024.12.01, Material 3, compileSdk/targetSdk 35, minSdk 24.
- Pure Compose. One Activity (MainActivity : AppCompatActivity). No XML layouts. No Navigation library. No Hilt, no DataStore.
- Manual DI via OneVpnApp singletons: Settings, HistoryStore, ServerRepository, VpnController.
- Prefs: SharedPreferences exposed as one StateFlow<Prefs>.
- About 8.7k Kotlin lines, 8 UI files plus 5 settings files.
- 340 strings in values/ and values-bn/, matching counts. Almost no hardcoded UI text left (2 hits). Many English literals still exist in code via other patterns (see section 5).
- Only dependency additions beyond Compose: appcompat, biometric, coroutines, serialization, okhttp, OpenVPN lib, WireGuard tunnel.

## 3. VPN layer (do not touch)

- VpnController (508 lines): state machine, permission flow, timeout, auto-reconnect, kill switch, network events. Publishes VpnUiState.
- VpnEngine interface: start(server, config, user, pass, TunnelOptions), stop(), events flow. Stage enum: IDLE, PREPARING, CONNECTING, AUTHENTICATING, RECONNECTING, CONNECTED, DISCONNECTING.
- OpenVpnEngine (ics-openvpn fork, owns its own OpenVPNService). WireGuardEngine (GoBackend + StatusService).
- KillSwitchService, NetworkWatcher, StatusAlerts, OneVpnTileService, BootCompletedReceiver.
- UI and VPN are already separated: UI reads VpnUiState and calls controller methods through MainViewModel. This boundary is good. The redesign stays above it.

## 4. Existing screens and what state each is in

| Screen requested | Exists? | File | Notes |
|---|---|---|---|
| Splash | NO | none | Only a static window background (themes.xml). No SplashScreen API use |
| Onboarding | NO | none | Nothing. VPN permission and notification permission are asked cold |
| Home / disconnected / connecting / connected | Yes, one screen | HomeScreen.kt | Dial changes by Stage. Good base |
| Server selection | Yes | LocationsScreen.kt | Country accordion with server rows inside |
| Country selection | Merged | LocationsScreen.kt | CountryCard accordion, not a separate screen |
| City selection | Merged | LocationsScreen.kt | City is the row title inside the accordion |
| Search and filtering | Yes | LocationsScreen.kt | Search, ALL/UDP/TCP, type chips, favorites |
| Server details | NO | none | No detail sheet. Row tap connects immediately |
| Connection statistics | Partial | HomeScreen.kt TrafficPanel, ActivityScreen.kt | Live speed graph plus history list |
| VPN settings | Yes | SettingsScreen.kt | Hub plus Connection, Security, Network, Data, App pages |
| Protocol selection | Yes | SettingsScreen.kt / SettingsNetwork.kt | Two-field model (vpnPreference, transportPreference) |
| DNS settings | Yes | SettingsNetwork.kt DnsPage | |
| Security and privacy | Yes | SettingsScreen.kt SecurityPage | Kill switch, app lock, leak protection |
| App preferences | Yes | SettingsSystem.kt AppPage | Theme, accent, language, animations |
| About | Yes | SettingsSystem.kt AboutPage | Plus Logs page |
| Lock screen | Yes | LockScreen.kt | Plain Material fields, visually the weakest screen |
| Dialogs and sheets | Yes | SettingsDialogs.kt | AppDialog, AppSheet, ChoiceDialog, PinDialogs |

Not requested but present: Activity tab, Lock screen, Trusted Wi-Fi, Proxy, Split tunneling, Logs, Update dialog.

## 5. Design system as it exists today

Good:
- Central Palette (Theme.kt) with 13 roles, light, navy dark and AMOLED variants, 6 accent options, animated palette cross-fade.
- LocalAnimations flag respects both the in-app toggle and Android "Remove animations". Reduced motion is already handled.
- Settings pass has reusable components in SettingsComponents.kt (Panel, CategoryCard, NavRow, PremiumSwitch, ChoiceRow, PillButton, Reveal...).
- ConnectDial is custom Canvas with rings, halo, sweep arc, shield. Strong asset.

Problems found:
1. Everything is JetBrains Mono for headings and labels. Reads as terminal or hacker tool, not Proton or Nord. Body text falls back to system font. No real type scale (only 9 styles, 2 families mixed ad hoc).
2. No spacing tokens. Raw dp values scattered. Radii inconsistent: 6, 10, 12, 13, 14, 16, 20 dp. 13 dp is an outlier.
3. No elevation or glow tokens. Glow only exists inside ConnectDial.
4. No gradient tokens. Backgrounds are flat. The brief asks for elegant gradients and glow.
5. Palette has no raised/glass surface tiers beyond surface/raised, no on-color for emerald/amber/alert, no state container colors (errors build alpha 0.12f inline).
6. Icons: 26 unique Icons.Filled only. Mixed weights are not an issue yet, but no Outlined or Rounded set, and the shield/globe are hand-drawn Canvas while everything else is Material.
7. Flags are emoji text. Render differently per OEM and look cheap at large size.
8. Duplicate local components: Stat is defined separately in ActivityScreen.kt and SpeedStat in HomeScreen.kt. SmallChip, TransportTabs are private to LocationsScreen. ErrorBanner is private to HomeScreen.
9. ServerCard (HomeScreen.kt) uses AnimatedContent keyed on server id but ignores the lambda parameter. It still animates on change, but with the default crossfade only. Card plus clickable modifier is used for tappable cards. Whether the ripple clips to the card shape is unverified, needs a device.
10. HomeScreen is one long scrolling Column. Dial (250 dp), timer, server card, Smart Fastest button, traffic panel all stack. On short phones the traffic panel and error banner will sit below the fold. Not measured on a device.
11. Home "Smart Fastest" is a full-width OutlinedButton with an inline label join, visually a second competing primary action.
12. The user-visible English strings in code still exist outside stringResource: StatusHeader titles ("NOT PROTECTED", "CONNECTING"...), detail text, "No server selected", "Collecting samples…", LocationsScreen header and empty states, "Favorites", "Collapse/Expand", ActivityScreen "Activity", "DOWNLOADED", "SESSIONS", the Hint text, TypeFilter labels. These never reach the Bengali file. This is a real bug for a bn/en app.
13. Tab switch is a plain fade. Settings has its own horizontal page transition. Locations to Home on connect is also just a fade. No shared element or direction cue.
14. Bottom bar is stock Material NavigationBar with an indicator pill. No animated indicator, no badge for connected state.
15. Location list uses LazyColumn items without entrance animation or animateItem. Accordion applies animateContentSize on the card and expandVertically inside it. They may fight each other. Unverified, needs a device.
16. SessionTimer and ActivityScreen both run their own 1 s loops. Home timer recomposes only the text, fine. Activity loops only while connected, fine.
17. ErrorBanner can sit below the fold on Home because it is the last item in a scrolling column.
18. Lock screen: default OutlinedTextField PIN entry, not a keypad. No branding, no animation on wrong PIN.
19. Theme.OneVPN extends Theme.AppCompat.NoActionBar. No Android 12 SplashScreen API, so cold start shows a flat navy window, then content.
20. Contrast, computed (WCAG): faint text is 4.82:1 on navy bg, 4.51:1 on navy surface, 5.01:1 and 5.42:1 on light, but only 4.29:1 on AMOLED black. AMOLED faint fails AA 4.5:1 for small text. dim text passes easily (7.85:1 on navy). Accent and status colors not measured yet.
21. Touch targets: ChoiceRow, NavRow and others appear to be at least 48 dp but the favorite star IconButton in a ServerRow plus a delete button both sit in a 4 dp end padding row. Needs on-device check.

## 6. Functionality that must stay frozen

- Everything under vpn/ and data/ (except presentation-only helpers).
- VpnUiState fields and VpnController public methods used by UI: connect, disconnect, dismissError, state, permissionRequests, onPermissionResult.
- MainViewModel methods: connect, connectFastest, pingAll, sync, setQuery, setTransport, setType, setFavoritesOnly, toggleCountry, toggleFavorite, importFrom, removeImported, clearHistory.
- AppLock.expectReturn() calls around permission and picker launches. Removing these relocks the app mid-flow.
- Manifest, services, FileProvider, locale config.

## 7. Plan for the next phases, adjusted to reality

The brief assumes a first-draft app. This one is already a reasonably premium Compose app. A blind "redesign every screen" would throw away working, localized, accessible code. I propose to evolve it:

Phase 2 (design system), docs/DESIGN_SYSTEM.md plus tokens in code:
- Replace mono-everywhere with a proper pairing. Bundle or pick one sans (no new dependency: ship a font in res/font) and keep JetBrains Mono only for numbers, IPs, timers.
- Add token objects: Space (4/8/12/16/20/24/32), Radius (8/12/16/24/pill), Elevation/glow, gradient brushes, state container colors.
- Fix palette gaps (onEmerald, onAlert, container tiers, gradient stops). Keep the 6 accents and AMOLED.
- Add a flag rendering decision (keep emoji or drawn badges). Needs your call, see section 8.

Phase 3 (screens):
- New: SplashScreen API theme plus short in-app transition, onboarding (3 pages: promise, permission explanation, quick connect), Server Details bottom sheet (host, protocol, transport, ping, favorite, connect), proper Connection Statistics sheet from Home.
- Rework: Home layout (dial first, status, one primary action, server pill, stats row collapsed), Locations (country list then city/server sheet or two-level list), Activity, Lock screen (keypad).
- Extract shared components to ui/components/ and delete the duplicates.
- Move all remaining literals into strings.xml and values-bn.

Phase 4 (motion): spring on dial press, connect success burst, animated nav indicator, list animateItem entrance, shared-axis tab transitions, sheet spring. Everything gated on LocalAnimations.

Phase 5 (audit): contrast numbers computed in a script, touch target sweep, consistency grep, a second pass.

Phase 6: guard rails above. I will diff against vpn/ and data/ at the end and report any touch.

Phase 7: cannot run here. I can (a) static-check with kotlinc only if I can get a compiler offline (not available now), (b) push to kotlin-rewrite so CI builds the APK, then read the CI result. That needs your OK to push. I will not claim a build passed without a CI run.

## 8. Decisions needed from you

1. Push to kotlin-rewrite so GitHub Actions builds? Without it, nothing I write is ever compiled. Compile errors are likely on a change this large. Safer: small commits per phase, CI after each.
2. Flags: keep emoji, or draw badges (more work, consistent look)?
3. Font: OK to add one bundled sans font file (for example Inter or Manrope, both OFL)? It adds roughly 300 to 800 KB.
4. Onboarding and splash are new screens with new copy. English and Bengali copy by me, you review?

## 9. Honest scope note

The full brief is several thousand lines of UI change with no compiler available here. I can write it, but quality assurance would rest entirely on CI and your phone. I recommend doing it in phases with a CI build after each, not one giant change.
