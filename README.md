# ULTRA VPN — Native Android Application

**ULTRA VPN** is a native Kotlin & Jetpack Compose Android VPN application built on real Android `VpnService` tunnels, with a glossy **RED 3D** user interface, dedicated Server Selection screen, 4-group Settings screen, verified DNS/IP checks, IPv6 leak blocking, and live IP rotation.

## Features

- **Pure RED 3D UI (`Theme.kt`, `Ultra3dComponents.kt`, `UltraVpnHomeScreen.kt`)**:
  - Deep crimson and obsidian-red metallic 3D cards, specular bevels, press bounce animations, and glowing active state halos when `CONNECTED`.
  - Glossy circular 3D Connect control displaying exact real states (`CONNECT`, `CONNECTING`, `CONNECTED`, `DISCONNECTING`, `ERROR`).
  - Live dashboard showing Connection Status, Selected Server & Location (Country/City), Current Public IP, Original IP Before Connection, New VPN IP After Connection, Connection Duration (`HH:MM:SS`), Upload/Download Speed, Persisted Data Used, IP Rotation Status + `ROTATE NOW`, and quick Settings access.
- **Native Multi-Engine VPN Stack**:
  - **OpenVPN 3 Native Core** (`io.github.tim06:openvpn`): Parses bundled `.ovpn` files from `config/` (excluding plaintext credentials) and user-imported `.ovpn` profiles, with multi-select failover and AES-256-GCM Android Keystore credential storage (`CredentialManager`).
  - **WireGuard Kernel Tunnel** (`com.wireguard.android:tunnel`): Real `.conf` import, CameraX + ML Kit QR scanning, Curve25519 key generation, and optional Cloudflare Worker peer provisioning.
  - **Tor Onion + `tun2socks`** (`info.guardianproject:tor-android` + `com.ooimi.library:tun2socks`): Real Tor daemon routed over local SOCKS5 + DNS bridge (`LocalTorSocksBridge`).
- **Live IP Rotation & IPv6 Leak Protection**:
  - Supports automatic rotation intervals (`5s`, `10s`, `15s`, `30s`, `1m`, `2m`, `5m`) and manual `ROTATE NOW` triggers across Tor exit circuits, `.ovpn` pools, and WireGuard peers, recording verified `RotationEvent` history.
  - Configurable IPv6 leak blocking (`::/0` captured in TUN) vs Dual-Stack routing, `Builder.setBlocking(true)` kill switch, custom DNS, and boot-completed startup support.
- **Dedicated Server Selection (`ServersScreen.kt`) & 4-Group Settings (`SettingsScreen.kt`)**:
  - Server search, protocol filtering (`All`, `Tor`, `WireGuard`, `.ovpn`), real availability & RTT probing (no invented servers or fake latency values).
  - Settings organized into **General**, **VPN**, **IP Rotation**, and **Background** sections.

## Build & CI

Configured via `.github/workflows/android-build.yml` (JDK 21, Android SDK 36, Build Tools 35.0.0):

```bash
./gradlew --no-daemon testDebugUnitTest
./gradlew --no-daemon lintDebug
./gradlew --no-daemon clean assembleDebug
```

Debug APK output path: `app/build/outputs/apk/debug/app-debug.apk` (GitHub Actions artifact: `AutoIP-Rotator-Debug-APK`).
