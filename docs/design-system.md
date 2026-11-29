# OneVPN Design System

This system applies the UI UX Pro Max design-system guidance: define primitive values first, map them to semantic roles, and reuse those roles consistently across components. The product is an Android VPN utility, so clarity, state visibility, and reachable controls take priority over decorative dashboard patterns.

## Product direction

**Signal / quiet confidence.** A graphite foundation, precise mint status color, restrained cyan action color, compact technical labels, and generous breathing room. The interface should feel like a dependable network instrument rather than a generic SaaS dashboard.

## Color tokens

| Token | Value | Role |
|---|---|---|
| background | #080D13 | App canvas |
| surface | #111A23 | Primary panels |
| surface elevated | #182631 | Selected / raised surface |
| border | #263744 | Dividers and outlines |
| action / signal | #5DE4D0 | Primary action and focus |
| secondary signal | #39A8C7 | Secondary network accent |
| connected | #55D6A2 | Connected state only |
| warning | #FFC46B | Connecting / latency warning |
| error | #FF7777 | Failure state |
| text primary | #F2F7F8 | Main content |
| text secondary | #A1B1BB | Supporting content |
| text muted | #687985 | Metadata |

## Typography

Use the platform sans-serif for high legibility. Headlines use 25–34sp, section titles 14–19sp, body copy 12–15sp, and technical metadata 8–11sp with increased tracking. Keep labels short and uppercase only for compact metadata.

## Layout and shape

- Base spacing rhythm: 4 / 8 / 12 / 16 / 22 / 28.
- Main page horizontal inset: 18–22dp.
- Panel radius: 16–24dp; input radius: 14dp; compact control radius: 12dp.
- Borders are subtle and functional. Avoid broad shadows and decorative gradients.
- Touch targets should be at least 44dp where practical.
- Use scrollable content rather than fixed-height screens so small devices and large text remain usable.

## Component states

- Primary action: mint fill, dark foreground; disabled controls use muted contrast.
- Connection state: connected = green, connecting = amber, disconnected = neutral/mint action.
- Latency: under 120ms = green, 120–259ms = amber, 260ms+ = red; unknown is neutral.
- Selected server: clear outline and check indicator, not color alone.
- Errors: concise message with recovery context, not a hidden toast-only state.

## Motion

Use short state transitions (200–300ms) for selection and connection control changes. The connection ring pulse is reserved for active/connecting states and should not be used as a background decoration.

## Feature integration boundaries

Implemented with existing application capabilities:
- Live OpenVPN stage and traffic telemetry.
- GitHub-backed server synchronization.
- TCP latency measurement and fastest-server connection.
- Persistent favorites and recent server history using SharedPreferences.
- Existing encrypted credential storage.
- Android system VPN settings shortcut and engine diagnostic log.

Not represented as app-level toggles because the current OpenVPN Flutter integration does not expose the required controls:
- Per-app split tunneling.
- Arbitrary custom DNS override.
- A selectable protocol override independent of the downloaded .ovpn profile.
- A native kill-switch toggle. Android's Always-on VPN / block-without-VPN settings remain the supported system-level path.

These boundaries are intentional: a visible control must map to a real platform capability.
