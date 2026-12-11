# Ultra Multi VPN (AutoIP-Rotator) — React + Express Web Edition

Ultra Multi VPN is a React + TypeScript + Express web rewrite of the **AutoIP-Rotator** (`apumsw1/AutoIP-Rotator`) application, preserving its WireGuard & Tor node management, Cloudflare Worker API integration, Curve25519 key rotation, QR/`jsqr` configuration import, and live telemetry UI.

## Features

- **Dual Persistence Modes**: Works immediately in **Local Device Mode** (`localStorage`) with zero login required, and optionally syncs server profiles, preferences, and audit logs across devices via **Google Sign-In + Firebase Firestore**.
- **Tunnel Dashboard**:
  - 1-tap **Auto Fastest** & quick country selector strip (`AUTO`, `SG`, `US`, `DE`, `NL`, `GB`, `JP`, `CA`, `FR`, `CH`, `SE`)
  - Interactive power orb with strict tunnel verification (`/api/verify-tunnel`) before reporting `CONNECTED`
  - Live `<canvas>` packet oscilloscope, session duration timer, and RX/TX counters
  - Live IP & Geo trace (`ipwho.is` + Cloudflare `cdn-cgi/trace` + `ipify.org` fallback + real DNS resolution check)
  - 1-click WireGuard `.conf` export for native desktop/mobile WireGuard clients
- **Nodes & Auto Server Selection**:
  - Built-in Open-Source Tor Exit catalog + custom WireGuard servers (`worker`, `qr`, `manual`)
  - Protocol-aware probing (`/api/probe` TCP RTT for Tor directory anchors; DNS + UDP socket probe for WireGuard endpoints)
  - Cooldown penalty tracking for failed nodes and preservation of manual selections
  - Curve25519 keypair generation & rotation (`tweetnacl`)
- **QR Scanner & `.conf` Importer**:
  - Live webcam QR scanning and QR image file decoding (`jsqr`)
  - WireGuard `.conf` upload/paste with strict `[Interface]` and `[Peer]` validation
- **Settings & Cloudflare Worker Console**:
  - Server-side SSRF-guarded Cloudflare Worker proxy (`/api/worker/*`)
  - In-memory Bearer token handling (never stored in Firestore)
  - Security & connection audit stream (`connected`, `disconnected`, `ip_verified`, `key_rotated`)

## Browser Runtime Boundary

Because web browsers cannot open raw kernel TUN interfaces (`tun0`) or run native WireGuard/Tor daemons directly in-tab, Ultra Multi VPN performs live server-side DNS/UDP/TCP probing, public IP & DNS verification, Curve25519 key management, Cloudflare Worker provisioning, and 1-click `.conf` downloads for use in native WireGuard clients.

## Scripts

```bash
npm install
npm run dev      # Starts Express + Vite dev server on http://0.0.0.0:3000
npm run build    # Builds Vite frontend bundle into dist/
npm start        # Runs Express production server on port 3000
npm run lint     # Runs ESLint (TypeScript + firestore.rules security checks)
```
