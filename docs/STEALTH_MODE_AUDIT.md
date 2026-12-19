# OneVPN Stealth Mode: Repository Audit and Implementation Gate

## Scope

Audited the `kotlin-rewrite` branch of `UrRaihanX/OneVpn` and the public server-data repository structure available at the time of review. This document records what the Android client can currently do and what is still required before a real obfuscation transport can be shipped.

## Confirmed client architecture

- Android client: Kotlin, Jetpack Compose, Material 3.
- VPN engines: an ics-openvpn-based OpenVPN engine and the official WireGuard userspace backend.
- Connection orchestration: `VpnController`.
- Persistent preferences: `Settings` / `Prefs` backed by SharedPreferences.
- Server discovery and profile download: `ServerRepository`.
- OpenVPN profile normalization: `ConfigTools.sanitizeOvpn()`.
- Current proxy support: OpenVPN HTTP proxy and SOCKS5 proxy directives, applied only for TCP profiles.

## Findings that affect Stealth Mode

1. The current server model does not declare obfuscation transport capabilities or transport-specific endpoint credentials.
2. The server repository currently discovers ordinary `.ovpn` and WireGuard `.conf` profiles. The visible server-data tree contains profile files; it does not establish that an obfuscation daemon is deployed.
3. Existing HTTP/SOCKS5 proxy support is not itself an obfuscation implementation. A SOCKS5 endpoint is only a proxy interface; it does not start or configure a Shadowsocks, obfs4, or other obfuscation client.
4. OpenVPN TCP, including TCP port 443, is not by itself traffic obfuscation.
5. `ConfigTools.sanitizeOvpn()` intentionally removes plugin and script directives. Reusing an OpenVPN plugin-based obfuscator would require a reviewed, narrowly scoped change and a compatible native plugin binary for every supported Android ABI.
6. The current connection flow downloads a profile, then starts the selected VPN engine. There is no transport-adapter lifecycle, local loopback endpoint management, or transport health check in that flow.

## Safe implementation decision

Do not expose a Stealth toggle that silently falls back to ordinary OpenVPN while claiming traffic is obfuscated. Do not advertise Shadowsocks or obfs4 as supported until both sides are provisioned and the Android client has a real transport implementation.

The app can safely add capability-aware UI and fallback after the transport adapter and server metadata contract are defined. Until then, the current repository does not contain enough verified infrastructure to implement a truthful end-to-end Stealth Mode.

## Required server metadata contract

Publish explicit fields for each server in `servers_meta.json` or `servers.json`. Suggested shape:

```json
{
  "id": "stable-server-id",
  "config_path": "configs/example.ovpn",
  "stealth": {
    "enabled": true,
    "transports": [
      {
        "type": "shadowsocks",
        "endpoint": "stealth.example.net",
        "port": 443,
        "cipher": "chacha20-ietf-poly1305",
        "secret_ref": "onevpn-server-secret-id"
      }
    ]
  }
}
```

This is a schema proposal, not an assertion that any current server supports it. Do not publish transport secrets in a public server metadata repository. The app must obtain client credentials through an authenticated, protected provisioning channel, or use a design that does not expose shared secrets.

## Server-side prerequisites

For each supported transport, the operator must:
- Deploy and maintain the corresponding server-side transport daemon or compatible service.
- Configure the VPN server to accept traffic from that transport.
- Open only the required firewall ports and restrict management interfaces.
- Provide a health-check endpoint or verifiable connection result.
- Define credential rotation and revocation.
- Test from real Android networks, including mobile data and restrictive Wi-Fi.

## Client-side prerequisites

Before a user-facing feature is enabled:
- Implement a transport adapter with start, readiness, stop, and failure reporting.
- Bundle or otherwise securely provision a maintained Android-compatible client implementation for each supported ABI.
- Bind the OpenVPN profile to the adapter's loopback endpoint only after readiness succeeds.
- Stop the adapter on disconnect, failed startup, process restart, and cancellation.
- Persist the user's stealth and fallback preferences.
- Implement fallback as an explicit retry to a separately verified normal profile. Never label that connection as stealth.
- Add unit tests for metadata parsing, compatibility, adapter lifecycle, fallback decisions, and persistence.
- Run Android debug/release builds and end-to-end tests against a provisioned server.

## Current status

- Repository audit: completed for the client files listed above.
- Separate branch: `feat/stealth-obfuscation`, created from `kotlin-rewrite`.
- Client transport adapter: not implemented.
- Server transport: not verified or provisioned.
- Android build and end-to-end tests: not run.
- Production readiness: not established.

## Next required input

The implementation can proceed to a real end-to-end transport only after the target server environment is known and accessible. The current public server-data repository alone is not a server runtime or VPS deployment target.
