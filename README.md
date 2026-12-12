# ULTRA VPN (React + Express)

**ULTRA VPN** is a React 19, Vite, Tailwind CSS v4, and Express TypeScript application rewritten from the native Android VPN client, preserving the 3D red/green interface and core multi-protocol management logic.

## Features

- **3D Red / Green Animated UI**:
  - Default 3D soft-red hacker interface transitioning via an expanding radial wave from the central 3D shield button to 3D emerald green once endpoint & connectivity verification succeeds.
  - Three-column live Data Usage Panel (`UPLOAD`, `DOWNLOAD`, `USED` persisted in `localStorage`) and 5-tab navigation (`Logs`, `Info`, `Ultra VPN`, `About`, `More`).
- **Private Server (OpenVPN `.ovpn` Failover)**:
  - Express backend parses all `*.ovpn` profiles from `config/` (excluding plaintext credential files), checks embedded X.509 certificate validity, and supports uploading custom `.ovpn` profiles, multi-select failover lists, and live TCP reachability probing.
  - WebCrypto AES-GCM credential vault stores OpenVPN credentials securely in the browser without exposing plaintext passwords.
- **Public Server (Tor Anchors & WireGuard Tools)**:
  - Probes Tor directory authority anchors (`GET /api/tor/anchors`) and WireGuard UDP DNS reachability (`POST /api/probe`).
  - Includes WireGuard `.conf` import/validation, Node.js X25519 keypair generation (`POST /api/wireguard/keygen`), and Cloudflare Worker management API health/server sync (`POST /api/worker/health`, `POST /api/worker/servers`).
- **Live IP & DNS Verification**:
  - Real DNS resolution and public HTTPS egress IP checks via `GET /api/verify`.

## Running Locally

```bash
npm install
npm run dev
```

The Express + Vite server listens on `0.0.0.0:3000`.

## Known Web Sandbox Limitations

Browsers and containerized Node.js environments cannot open raw OS kernel TUN/TAP interfaces or system-wide `VpnService` routes. Endpoint probing, DNS/IP verification, X25519 key generation, and `.ovpn` inspection run live on the Express server, while device-wide packet tunneling requires a native OS VPN client.
