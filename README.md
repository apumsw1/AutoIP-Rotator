# ULTRA VPN

**ULTRA VPN** is a native Kotlin & Jetpack Compose Android VPN application with three native tunnel engines, hardware-backed Android Keystore credential storage, strict connectivity verification, and a 3D animated red/green interface.

## Core Engines & Architecture

- **Private Server — Native OpenVPN 3 (`io.github.tim06:openvpn:1.1.3`)**
  - Automatically bundles `*.ovpn` profiles from `config/` at build time via Gradle's `syncConfigOvpnAssets` task (excluding plaintext credential files) plus user-imported `.ovpn` files.
  - Multi-selection checkboxes, `SELECT ALL`, `CLEAR`, endpoint availability check, certificate expiry inspection, and sequential failover across selected nodes.
  - Credentials are stored exclusively in **Android Keystore (`EncryptedSharedPreferences` AES-256-GCM)** via the `OpenVPN Keystore Credentials` dialog or importing `openbook id pass.txt`.
- **Public Server — Native Tor + tun2socks (`info.guardianproject:tor-android` + `com.ooimi.library:tun2socks`)**
  - Runs an isolated Tor daemon with `SocksPort` and `DNSPort`, a concurrent `LocalTorSocksBridge`, and `tun2socks` packet forwarding over `VpnService`.
  - Requires Tor `PROGRESS=100`, `circuit-established=1`, live `tun2socks` process, and verified HTTPS exit connectivity before marking `CONNECTED`.
- **Public Server — Native WireGuard (`com.wireguard.android:tunnel`)**
  - Uses `GoBackend` kernel-grade WireGuard tunnels imported from `.conf` files, QR codes (`CameraX` + ML Kit), or a deployed Cloudflare Worker + Node Agent control plane.
  - Verifies a real Noise peer handshake (`latestHandshakeEpochMillis > 0`), positive RX counters, DNS resolution, and HTTPS traffic before turning green.
- **UI & Telemetry**
  - Approved 3D red hacker theme (`#210509`–`#310910`) with a radial energy wave originating from the central 3D shield CONNECT button that transitions the full screen to 3D green (`#052113`) only once tunnel + internet verification succeed.
  - Strictly three-column Data Usage Panel (`UPLOAD`, `DOWNLOAD`, `USED` persisted locally across sessions).
  - 5-section Settings (`APP SETTINGS`, `BACKGROUND OPERATION`, `CONNECTION SETTINGS`, `DATA SETTINGS`, `SECURITY SETTINGS`).

## Security Notice

Repository file `config/openbook id pass.txt` is **not** embedded into the Android APK or hardcoded in Kotlin sources. Because plaintext credentials committed to Git history should be treated as exposed, rotate those OpenVPN credentials on your provider or remove the file from Git history.

## Building & CI

```bash
./gradlew --no-daemon testDebugUnitTest clean assembleDebug
```

Debug APKs are built to `app/build/outputs/apk/debug/app-debug.apk` locally and uploaded automatically as the `ultra-vpn-debug-apk` artifact via `.github/workflows/android-build.yml`.
