# Phase 5: UI audit

Method: source scan of `app/src/main` plus WCAG contrast computed by script. Nothing here was run on a device or emulator. The sandbox has no Android SDK, so TalkBack order, frame timing and tablet layout are not verified. CI only proves the code compiles and packages.

## Score (native Android audit, 0 to 4 per dimension)

| Dimension | Score | Key finding |
|---|---|---|
| Accessibility | 3 | Tint-on-tint label contrast failed in the light theme (fixed). Not verified with TalkBack. |
| Performance | 3 | Lists are lazy with stable keys. Not profiled. |
| Appearance and theming | 3 | Semantic roles everywhere. Two intentional raw colors in the splash. No Dynamic Color by design. |
| Platform conformance | 3 | Material 3 nav bar, sheets, dialogs, system back. Predictive back flag was missing (fixed). |
| Adaptivity | 2 | Phone layout plus landscape on Home. No wide-screen handling. |
| Total | 14/20 | Good |

## Findings

P0: none.

P1
- Light theme, text on a tint of its own color. Measured 3.3 to 4.4 against the 4.5 target for cyan, pink, amber, lime, emerald and alert on soft and medium tints (33 failing combinations out of 162 checked). Dark themes passed except violet at 0.20 on raised (4.38, used for the nav indicator only, not text).
  Fixed: `Color.onTint()` in `Tokens.kt` darkens the label 35% toward the text color in the light theme. Worst case after the fix is 6.0:1. Applied to `StatusPill`, `ProtocolBadge`, `PillButton`.

P2
- Accent swatch row was 44 dp. Now 48 dp. (fixed)
- `enableOnBackInvokedCallback` was not set, so the Android 13+ back-preview animation did not run. Now set. The app uses only Compose `BackHandler`, no `onBackPressed` overrides. (fixed)
- Wide screens (tablet, unfolded foldable, desktop mode): content stretches to full width. Not fixed. Needs a max content width or a two-pane Locations. Proposed next.
- No Dynamic Color. Kept on purpose: the product has its own accent palette and user-selectable accents.

P3
- Log viewer text was 11 sp, now 12 sp. (fixed)
- Splash uses two raw colors (`0xFF060B18`, `0xFFE8F0FF`). Intentional: it must match the window background before the theme loads and stay dark in every theme.

## Checked and fine
- No raw hex in screens apart from the splash.
- No hardcoded English strings in `Text(...)` or `contentDescription`. Strings exist in `values` and `values-bn`.
- Every `IconButton` has a description. Decorative icons use `null` and sit beside text.
- Animations follow the user toggle and system "Remove animations" through `LocalAnimations`. Haptics are separate from motion.
- Edge-to-edge is on; Lock and Onboarding apply system bar insets.

## Not verified
- TalkBack reading order and focus after navigation.
- Large font scale (200%) clipping.
- Frame timing on a real device, startup time.
- Bengali text rendering with the system fallback font next to Inter.
- Landscape and tablet screenshots.

## Phase 6: VPN layer
Diff from before Phase 2 to now touches no file in `vpn/` or `system/`. Outside `ui/`, `res/` and `docs/` only these changed: `data/Settings.kt` (new `onboardingDone` pref with legacy-install detection), `MainActivity.kt` (splash and onboarding wiring), `AndroidManifest.xml` (back callback flag), the CI workflow (action version), and the font license files.
