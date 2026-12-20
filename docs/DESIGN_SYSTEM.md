# OneVPN Design System

Version 1. Native Android, Jetpack Compose, Material 3 underneath.
Code: `ui/Theme.kt` (palette, type), `ui/Tokens.kt` (space, radius, motion, gradients).
Inputs to this document: Phase 1 audit (`PHASE1_ANALYSIS.md`), the ui-ux-pro-max search for "vpn security privacy mobile app dark premium", and the frontend-design skill.

## 0. Direction

Product: a VPN whose whole job is one decision, connect or not. Audience: people on phones, often on bad networks, often one-handed. Trust matters more than flash.

Look: midnight navy, one electric accent, light used like a status lamp. The connect dial is the memorable thing. Everything else stays quiet so the dial and the connected state read at a glance.

What changed from the old UI, and why:
- Mono type everywhere read as a terminal tool. Now Manrope for headings, Inter for text and numbers. Mono only for hostnames, IPs and logs.
- Accent is a gradient pair (cyan to electric blue by default), not a single flat color. It gives rings, progress and primary buttons depth without adding a second hue to the UI.
- No ALL-CAPS tracked labels as a default device. Labels are sentence case. Caps stay only where the string is a status word (see 2).
- Light theme was failing contrast for four of six accents. Fixed (see 1.4).

One deliberate exception to the ui-ux-pro-max rule "no emoji as icons": country flags stay emoji, by product decision. They identify a country, never act as controls or status, and always sit next to the country name.

## 1. Color

### 1.1 Roles

Every color is a role on `Palette`. Screens read roles through `Ov.*`. No raw hex in screens.

| Role | Use |
|---|---|
| bg | Screen background |
| surface | Cards, panels, nav bar |
| raised | Inputs, chips, pressed rows, nested panels |
| line | Dividers and decorative card borders (about 1.4:1, never carries meaning alone) |
| text | Primary text |
| dim | Secondary text |
| faint | Tertiary text, hints, inactive icons. Also the border color of interactive controls |
| accent | Primary actions, selection, links, progress |
| accent2 | Gradient partner of accent. Fills and glows only, never text |
| onAccent | Text and icons on any accent, emerald, amber or alert fill |
| emerald | Connected, success |
| amber | Connecting, warning, favorites |
| alert | Error, destructive |
| scrim | Dimmer behind sheets and dialogs |

### 1.2 Values

Dark navy (default dark):

| Role | Hex |
|---|---|
| bg | #060B18 |
| surface | #0C1424 |
| raised | #131D36 |
| line | #22304F |
| text | #E8F0FF |
| dim | #93A4C8 |
| faint | #7A8CB2 |
| onAccent | #04101C |
| emerald | #34D399 |
| amber | #FBBF24 |
| alert | #FB7185 |
| scrim | #02050D at 80% |

AMOLED: bg #000000, surface #0B0B0D, raised #16161A, line #26262C, dim #A0A0AA, faint #85858F, scrim black at 90%. Other roles as navy.

Light: bg #F3F6FC, surface #FFFFFF, raised #E9EFFA, line #D3DCEE, text #0B1426, dim #445271, faint #54638A, onAccent #FFFFFF, emerald #047857, amber #B45309, alert #BE123C, scrim #0B1426 at 60%.

### 1.3 Accents

Six user-selectable accents. Default is cyan. Stored keys unchanged from the previous release, so saved settings keep working.

| Key | Dark accent | Dark accent2 | Light accent | Light accent2 |
|---|---|---|---|---|
| cyan | #22D3EE | #3B82F6 | #0E7490 | #1D4ED8 |
| blue | #60A5FA | #22D3EE | #1D4ED8 | #0E7490 |
| violet | #A78BFA | #60A5FA | #6D28D9 | #1D4ED8 |
| pink | #F472B6 | #A78BFA | #BE185D | #6D28D9 |
| amber | #FBBF24 | #FB923C | #B45309 | #C2410C |
| lime | #B8F04A | #34D399 | #4D7C0F | #047857 |

Gradient rule: `accent` to `accent2`, diagonal. Use it on the connect dial ring, the primary button fill, progress arcs and the selected nav indicator. One gradient per screen region.

### 1.4 Contrast, measured (WCAG relative luminance, computed by script)

Targets: 4.5:1 for text, 3:1 for icons and control boundaries.

| Pair | Ratio |
|---|---|
| navy text on bg / raised | 17.16 / 14.59 |
| navy dim on bg | 7.85 |
| navy faint on bg / surface / raised | 5.82 / 5.45 / 4.95 |
| AMOLED faint on bg / surface / raised | 5.75 / 5.38 / 4.94 |
| light faint on bg / surface / raised | 5.50 / 5.95 / 5.16 |
| light cyan accent on bg / surface | 4.95 / 5.36 |
| light white on cyan fill | 5.36 |
| light amber text on bg | 4.64 |
| light emerald on bg | 5.07 |
| light alert on bg | 5.81 |
| navy onAccent on cyan / blue / violet / pink / amber / lime | 10.6 / 7.5 / 7.0 / 7.2 / 11.5 / 14.2 |

Fixed in this release (old value, ratio, then new):
- navy faint on raised: 4.10, now 4.95
- AMOLED faint on bg / surface / raised: 4.29 / 4.01 / 3.68, now 5.75 / 5.38 / 4.94
- light cyan on bg: 3.40, now 4.95. Light amber 2.94 and light lime 2.85 as text, now 4.64 and 4.61
- white on light cyan / amber / lime fills: 3.68 / 3.19 / 3.09, now 5.36 / 5.02 / 4.99
- light emerald as text 3.48, now 5.07. Light alert 4.34, now 5.81. Light pink 4.25, now 5.58

Notes: the electric accent2 stop (#3B82F6) is 5.34:1 on bg and is used for gradients only, never text. The previous light blue (#2563EB) was 4.48:1 on raised, just under 4.5, so blue moved to #1D4ED8 (5.81).

Rules:
- Meaning is never carried by color alone. Connected also shows a check and the word "Protected".
- Controls that need to be found (inputs, switches off-state, outlined buttons) use `faint` for the boundary, not `line`.

## 2. Typography

Families:
- Manrope (SemiBold 600, Bold 700, ExtraBold 800): display, headlines, titles.
- Inter (Regular, Medium, SemiBold): body, labels, buttons, numbers with tabular figures.
- JetBrains Mono: hostnames, IPs, logs only.
- Both new families are SIL OFL. Licenses in `assets/fonts/`. Inter has no Bengali glyphs. Bengali text falls back to the system font, which is the intended behavior. Do not try to size-match them.

Scale (sp / line height):

| Style | Font | Size | Line | Use |
|---|---|---|---|---|
| displayLarge | Manrope 800 | 44 / 50 | | Reserved. Onboarding hero |
| displayMedium | Manrope 800 | 36 / 42 | | Connection state headline on Home |
| displaySmall | Manrope 700 | 30 / 36 | | Large figures |
| headlineLarge | Manrope 700 | 28 / 34 | | Screen titles on tab roots |
| headlineMedium | Manrope 700 | 24 / 30 | | Sheet titles, section heroes |
| headlineSmall | Manrope 700 | 20 / 26 | | Dialog titles, lock screen |
| titleLarge | Manrope 700 | 18 / 24 | | Settings page titles |
| titleMedium | Manrope 600 | 16 / 22 | | Row titles, country names |
| titleSmall | Manrope 600 | 14 / 20 | | Compact row titles |
| bodyLarge | Inter 400 | 16 / 24 | | Long text |
| bodyMedium | Inter 400 | 14 / 20 | | Default body, row subtitles |
| bodySmall | Inter 400 | 12 / 16 | | Hints, captions. Smallest body size allowed |
| labelLarge | Inter 600 | 14 / 20 | | Buttons, tabs |
| labelMedium | Inter 500 | 12 / 16 | | Chips, badges |
| labelSmall | Inter 500 | 11 / 16 | | Nav labels, stat captions |
| numericLarge | Manrope 700, tnum | 32 / 38 | | Session timer |
| numericMedium | Inter 600, tnum | 18 / 24 | | Speeds, totals |
| numericSmall | Inter 500, tnum | 13 / 18 | | Ping, table cells |

Rules:
- Sentence case. Status words ("Protected", "Connecting") are title case, not tracked caps.
- Line length under 60 characters of body text. Settings hints wrap at screen width, which already satisfies this on phones.
- Numbers that change (timer, speed, ping) use the numeric styles so digits do not jitter.
- Respect system font scale. No fixed-height text containers. The old fixed 18 dp status detail line is a bug and gets fixed in Phase 3.

## 3. Spacing and layout

Base unit 4 dp. Tokens in `Space`.

| Token | dp | Use |
|---|---|---|
| xxs | 2 | Hairline nudges |
| xs | 4 | Icon to label inside a chip |
| sm | 8 | Inside compact components, chip gaps |
| md | 12 | Between related rows |
| lg | 16 | Card padding, default gap |
| xl | 20 | Screen gutter |
| xxl | 24 | Between sections |
| xxxl | 32 | Above a major block |
| huge | 48 | Hero breathing room |

Rules:
- Gutter 20 dp on phones. On width 600 dp and up, content is capped at 560 dp and centered.
- Vertical rhythm between groups: 24, inside a group: 12, inside a row: 4 to 8.
- Respect system bars and the gesture area. Scroll content gets bottom inset equal to the nav bar height.
- Home must work at 360 x 640 dp with nothing important below the fold: dial, state, one primary action, the server pill.
- Landscape: Home becomes two columns (dial left, details right).

Corner radii, tokens in `Corner` and `OvShape`:

| Token | dp | Use |
|---|---|---|
| sm | 8 | Badges, small chips |
| md | 12 | Inputs, buttons, list rows |
| lg | 16 | Cards, panels |
| xl | 24 | Sheets (top corners), dialogs, hero cards |
| pill | full | Switches, segmented controls, status pill |

Old radii 6, 10, 13, 14, 20 are retired. A nested shape steps down one level from its parent.

## 4. Buttons and cards

Buttons (min height 48 dp, min width 48 dp, radius md):

| Type | Fill | Text | Use |
|---|---|---|---|
| Primary | accent gradient | onAccent | One per screen region |
| Secondary | raised, faint border | text | Alternative actions |
| Tertiary | none | accent | Inline actions, dismiss |
| Destructive | alert | onAccent | Disconnect while connected, reset, delete |
| Icon | none, 48 dp hit area | text or dim | Toolbars |

States: pressed scales to 0.97 with `Motion.press` and darkens 10%. Disabled is 38% alpha with no press response. Focus shows a 2 dp accent ring (keyboard and switch access).

Cards:

| Type | Fill | Border | Radius |
|---|---|---|---|
| Panel | surface | line 1 dp | lg |
| Interactive card | surface, raised when pressed | line 1 dp | lg |
| Selected card | accent at 12% over surface | accent at 50% | lg |
| Hero card (connected summary) | surface plus soft glow of emerald | emerald at 50% | xl |
| Error card | alert at 12% | alert at 50% | lg |

No shadows on dark. Depth comes from the surface tiers and glow (see 9).

## 5. Navigation

- Bottom navigation, 4 tabs: Home, Locations, Activity, Settings. Four is under the 5-item limit. Labels always visible.
- Selected: accent icon and label, soft pill indicator behind the icon (accent at 12%), indicator slides between tabs with `Motion.settle`.
- Connected state shows a small emerald dot on the Home icon.
- Tab roots use headlineLarge titles. Pages deeper than a tab root use a back arrow, titleLarge title, and system back pops one level.
- Re-tapping the active tab returns it to its root and scrolls to top.
- Back from a non-Home tab goes to Home, then exits.
- Transitions: tab to tab is a fade-through of 240 ms. Deeper pages slide horizontally by 24 dp plus fade. Reduced motion: instant cross-fade at 90 ms.

## 6. Inputs and toggles

Text field: height 56 dp, radius md, fill raised, border faint at rest, accent 2 dp on focus, alert on error. Visible label above or as floating label, never placeholder-only. Error text sits under the field, in alert, with an icon. Hint text in faint.

Search field: radius pill, leading search icon, clear button with 48 dp hit area.

Switch: pill track 52 x 32 dp. Off: raised track, faint border, faint thumb. On: accent track, onAccent thumb. Thumb moves with `Motion.settle`. Whole row is the touch target (min 56 dp high), with `Role.Switch` semantics.

Segmented control (for transport ALL, UDP, TCP): pill container, sliding selected pill, minimum 48 dp high.

Choice row: radio at the end, whole row selectable, selected row gets the selected-card tint.

Chips: height 36 dp visual, 48 dp hit area, radius md, selected uses accent 12% fill and accent border.

## 7. Dialogs and bottom sheets

Bottom sheet:
- Used for choices, server details, statistics, lists with more than 3 options.
- Top corners xl, surface fill, drag handle 32 x 4 dp in faint, scrim over content.
- Enters with `Motion.sheet` spring, leaves with 150 ms exit easing. Dragging down dismisses. A visible close or action button is always present, since drag alone is not accessible.
- Max height 90% of screen, content scrolls inside.

Dialog:
- Used only for confirmations and short inputs (PIN, rename, custom value).
- Radius xl, surface fill, max width 360 dp, title headlineSmall, body bodyMedium dim.
- Buttons right-aligned: tertiary cancel, primary confirm. Destructive confirm uses the destructive style and names the action ("Reset settings", not "OK").
- Enter: fade plus scale from 0.94, 220 ms. Exit: fade, 120 ms.

Snackbar: above the nav bar, radius md, raised fill, one action max, 4 s.

## 8. Icons

- Set: Material Icons Rounded for new work. Filled variants of the existing set stay until each screen is reworked in Phase 3. One style per hierarchy level: nav bar uses filled when selected and outlined when not, everything else uses a single style.
- Sizes (`IconSize`): 16 inline with text, 20 in rows and chips, 24 default and toolbars, 32 empty states.
- Stroke and visual weight stay consistent inside one layer. No mixing hand-drawn and library icons at the same level, except the shield, which is the brand mark and is drawn.
- Meaningful icons: 3:1 against their background and an accessible name. Decorative icons next to text: `contentDescription = null`.
- Icon buttons: 48 dp hit area even when the glyph is 24.
- Flags: emoji, rendered in a fixed 32 dp box, 24 sp, always with the country name beside them. Never in nav, never as a status indicator.

## 9. Elevation and shadow

Dark UIs do not show drop shadows, so depth is tonal.

| Level | Surface | Use |
|---|---|---|
| 0 | bg (with backdrop gradient) | Screen |
| 1 | surface + 1 dp line border | Cards, nav bar |
| 2 | raised | Inputs, chips, nested content, pressed rows |
| 3 | surface + scrim behind + xl radius | Sheets and dialogs |

Glow (`Modifier.softGlow`): a radial gradient behind an element, color from the palette, alpha 20 to 35%. Allowed on: the connect dial, the connected hero card, the primary button when idle. One glow in view at a time, so it stays meaningful.

Light theme: depth uses the 1 dp line border plus a faint shadow (elevation 1 dp), no glow, flat backdrop.

## 10. Motion principles

Tokens in `Motion`. All motion goes through `LocalAnimations`, which is off when the in-app Animations switch is off or Android "Remove animations" is on.

Principles:
1. Motion explains a change. If it does not show what happened or where something went, cut it.
2. Respond to touch inside 100 ms. Press feedback is immediate and uses a spring, not a tween.
3. Exits are faster than enters (about 60%).
4. Spring for things the user moves or selects. Tween with easing for things the system moves.
5. Animate transform and alpha, not layout size where possible. Use `graphicsLayer` in Compose to avoid recomposition.
6. No looping motion except while something is genuinely in progress (connecting rings). Idle screens are still.
7. One hero moment: the connect transition. Everything else is subtle.
8. Reduced motion means a crossfade at 90 ms or no animation, never a slower animation.

Durations: instant 90, fast 150, base 240, slow 360, hero 600 ms. List stagger 30 ms per item, capped at about 300 ms total.

Springs: press (damping 0.7, medium stiffness), settle (low bounce, medium-low), sheet (no bounce, medium-low).

Connect choreography (applied in Phase 4):
- Press: dial scales to 0.96, haptic tick.
- Connecting: three rings expand outward at 2.4 s per cycle, sweep arc rotates, status text crossfades.
- Connected: rings collapse in 360 ms, emerald halo blooms in 600 ms, check draws in, heavy haptic.
- Disconnect: halo fades in 240 ms, ring color returns to dim.

## 11. Components inventory (as built)

Shared, in `ui/Components.kt`: PrimaryButton, SecondaryButton, OvChip, SegmentedControl, StatBlock, StatusPill, FlagBox, ErrorCard, EmptyState, Skeleton, SkeletonRows, ConfirmDialog use.
Dial and graphs, in `ui/Widgets.kt`: ConnectDial, SpeedGraph, SignalBars.
Settings building blocks, in `ui/SettingsComponents.kt`: PageHeader, SectionLabel, Panel, RowDivider, CategoryCard, NavRow, SwitchRow, ChoiceRow, ValueRow, StatRow, ActionRow, PillButton, CollapsibleSection, ReconnectBanner.
Screens: HomeScreen, LocationsScreen (country list, then servers), ActivityScreen, SettingsScreen and its pages, LockScreen (PIN keypad), Onboarding and SplashOverlay.
Sheets and dialogs: StatsSheet, ServerDetailsSheet (`ui/Sheets.kt`), AppDialog, AppSheet, ChoiceDialog, ConfirmDialog (`ui/SettingsDialogs.kt`).

Helpers: `motionMs`, `rememberPressScale`, `Color.onTint()` (light theme labels on their own tint), `OvLayout` (content width caps).

## 12. Implementation status

Written and compiled in CI on the kotlin-rewrite branch:
- Phase 2: palette roles, accent gradient pairs, contrast fixes, Manrope and Inter, type scale, numeric styles, `Tokens.kt`.
- Phase 3: new Home, Locations, Activity, Lock, Onboarding, Splash, stats and server detail sheets, dialog and sheet styling. Settings pages use the shared components and tokens for spacing, radius, touch height and motion. Their page layouts were not redesigned one by one.
- Phase 4: connect bloom and haptic, wrong-PIN shake, list reorder motion, tab slide, settings page slide, quick return to idle on disconnect. Sheets and dialogs keep the Material 3 motion. All of it follows the Animations setting and Android "Remove animations".
- Phase 5: audit in `docs/PHASE5_AUDIT.md`; light-theme tint label contrast fixed.
- Wide windows: main content and intro pages are capped at 840 dp and 560 dp and centred.
- Unit tests (run in CI before the release build): contrast ratios for every theme and accent, English and Bengali string parity, formatting helpers.

Not verified, because nothing here has run on a device: TalkBack order, 200% font scale, Bengali text next to Inter, landscape and tablet screenshots, animation feel, frame timing.
