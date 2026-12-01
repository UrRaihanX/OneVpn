# OneVPN (native Android)

Kotlin, Jetpack Compose, Material 3. OpenVPN and WireGuard behind one `VpnController`.

- OpenVPN engine: `com.github.nizwar:openvpn_library:ccd61bc39b` (JitPack, ics-openvpn based, same pin the Flutter app used)
- WireGuard: `com.wireguard.android:tunnel:1.0.20251231` (Maven Central, `GoBackend`)
- Servers: `UrRaihanX/OneVpnServer`, branch `data` (`servers_meta.json`, `servers.json`, `configs/*.ovpn`)
- Build: `./gradlew assembleRelease` (JDK 17). CI: `.github/workflows/build-apk.yml`
- The old Flutter app stays on `main`.
