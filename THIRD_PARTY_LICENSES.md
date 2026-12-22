# Third-Party Licenses & Open-Source Notices

OneVPN bundles and links against the following open-source libraries and assets.
Before publishing or distributing release APKs, ensure all license requirements below
(especially GPL-2.0 copyleft obligations for the OpenVPN engine) are satisfied.

## 1. OpenVPN Engine — GPL-2.0 (Copyleft)

- **Library**: `com.github.nizwar:openvpn_library` (pinned commit `b556517829`)
- **Upstream**: Fork of `ics-openvpn` (Arne Schwabe), bundling OpenVPN 2.7 (`libovpnexec.so`), OpenSSL 3.5, and supporting native libraries.
- **License**: GNU General Public License v2.0 (GPL-2.0) with OpenSSL linking exception (as published by upstream OpenVPN / ics-openvpn).
- **Obligations**:
  - Linking `openvpn_library` into the APK subjects distribution of the combined application to GPL-2.0 terms.
  - You must provide the complete corresponding source code of OneVPN and the exact commit of `openvpn_library` (or a written offer per GPL-2.0 Section 3), preserve copyright notices, and include a copy of the GPL-2.0 license text with distributed binaries.
  - Note: `app/build.gradle.kts` currently strips `/META-INF/LICENSE*` and `/META-INF/NOTICE*` during APK packaging; make sure GPL-2.0 and Apache-2.0 license texts are accessible to users (e.g., via the repository and/or an in-app Open-Source Licenses screen) when distributing releases.

## 2. WireGuard Android Tunnel — Apache-2.0

- **Library**: `com.wireguard.android:tunnel` (`1.0.20251231`)
- **Upstream**: https://git.zx2c4.com/wireguard-android
- **License**: Apache License 2.0

## 3. Networking, Serialization, Coroutines & AndroidX — Apache-2.0

- **OkHttp**: `com.squareup.okhttp3:okhttp:4.12.0` — Apache License 2.0
- **Kotlin / Kotlinx Coroutines / Kotlinx Serialization**: Apache License 2.0
- **AndroidX / Jetpack Compose / Material3 / AppCompat / Core KTX / Lifecycle**: Apache License 2.0
- **Desugar JDK Libs**: `com.android.tools:desugar_jdk_libs:2.1.5` — GNU GPL v2 with Classpath Exception

## 4. Bundled Fonts — SIL Open Font License 1.1

- **Inter**, **Manrope**, **JetBrains Mono** (under `app/src/main/res/font/`) — SIL Open Font License 1.1 (OFL-1.1)
