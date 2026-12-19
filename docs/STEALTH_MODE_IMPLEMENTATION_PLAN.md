# Stealth Mode implementation plan

## Audit baseline

Base branch: `kotlin-rewrite`
Base commit: `91b17454f53f87ffb3196af6d566eb542629ab80`
Feature branch: `feature/stealth-mode`

The Android app is Kotlin + Jetpack Compose/Material 3. VPN orchestration is in
`vpn/VpnController.kt`, OpenVPN is wrapped by `vpn/OpenVpnEngine.kt`, and
WireGuard uses the official userspace GoBackend. Settings are persisted by
`data/Settings.kt` using SharedPreferences and exposed as StateFlow. Server
records are parsed/cached by `data/ServerRepository.kt`; server selection is
handled by `data/ServerPicker.kt`. OpenVPN profiles are sanitized and modified
by `data/ConfigTools.kt`.

## Critical findings

- Current server model has no declared obfuscation capability, transport endpoint,
  or capability version.
- Existing OpenVPN integration supports the regular OpenVPN profile path. No
  verified Obfs4/Shadowsocks/Xray client transport is present in the pinned
  `com.github.nizwar:openvpn_library:ccd61bc39b` dependency.
- A TCP/UDP choice or an HTTP/SOCKS proxy setting is not, by itself, VPN
  obfuscation. It must not be labelled Stealth.
- The app consumes server metadata from `UrRaihanX/OneVpnServer` branch
  `data`. Server-side capability declarations and a real compatible listener
  are prerequisites for an end-to-end working stealth connection.

## Implementation sequence

1. Extend server metadata with explicit capability declarations. Unknown/missing
   capability must mean unsupported. Never infer support from port or protocol.
2. Add persisted Stealth preferences: enabled, transport selection, smart
   fallback.
3. Add a capability-aware server picker that only returns servers advertising
   the selected transport and a valid endpoint/config.
4. Add a transport adapter at the VPN connection boundary. Keep normal OpenVPN
   and WireGuard paths unchanged. Do not advertise a transport until the
   Android client implementation and server listener are both verified.
5. Add bounded fallback attempts across explicitly declared compatible
   endpoints/transports. Do not fallback to a normal connection while Stealth
   remains requested unless the user explicitly permits that policy.
6. Add Settings UI following existing Material 3 components and theme tokens.
7. Add unit tests for capability parsing, server filtering, transport selection,
   fallback ordering, and persisted settings. Run Gradle unit tests and release
   build; physical-device/server integration tests require a deployed test VPS.

## Server-side prerequisites

Choose and deploy one supported transport on a VPS (for example, an Obfs4
bridge or a Shadowsocks-compatible transport) and expose its endpoint through
the server metadata. The exact client implementation must match that server
software and protocol. Document listener ports, certificates/keys, health
checks, firewall rules, and rotation. Never publish private keys or credentials
in the public server metadata repository.

## Current verification status

Repository tree and the core Android integration files were inspected. Feature
branch creation succeeded. No runtime, Gradle, emulator, device, or VPS test has
been run in this environment. End-to-end Stealth functionality cannot be claimed
until a compatible client transport and server listener are selected, deployed,
and tested together.
