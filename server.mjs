import http from 'node:http';
import net from 'node:net';
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import dns from 'node:dns/promises';

const PORT = 3000;
const ROOT = process.cwd();

const TOR_EXIT_NODES = [
  { id: 'tor_open_auto', name: 'Tor Auto Circuit', countryCode: 'AUTO', countryName: 'Global Auto', city: 'Multi-Hop Onion' },
  { id: 'tor_open_de', name: 'Tor Exit — Germany', countryCode: 'DE', countryName: 'Germany', city: 'Frankfurt Exit' },
  { id: 'tor_open_nl', name: 'Tor Exit — Netherlands', countryCode: 'NL', countryName: 'Netherlands', city: 'Amsterdam Exit' },
  { id: 'tor_open_us', name: 'Tor Exit — United States', countryCode: 'US', countryName: 'United States', city: 'New York Exit' },
  { id: 'tor_open_gb', name: 'Tor Exit — United Kingdom', countryCode: 'GB', countryName: 'United Kingdom', city: 'London Exit' },
  { id: 'tor_open_ch', name: 'Tor Exit — Switzerland', countryCode: 'CH', countryName: 'Switzerland', city: 'Zurich Exit' },
  { id: 'tor_open_se', name: 'Tor Exit — Sweden', countryCode: 'SE', countryName: 'Sweden', city: 'Stockholm Exit' },
  { id: 'tor_open_ca', name: 'Tor Exit — Canada', countryCode: 'CA', countryName: 'Canada', city: 'Toronto Exit' },
  { id: 'tor_open_fr', name: 'Tor Exit — France', countryCode: 'FR', countryName: 'France', city: 'Paris Exit' },
];

const TOR_DIRECTORY_ANCHORS = [
  { name: 'moria1 (MIT)', host: '128.31.0.34', port: 9101 },
  { name: 'tor26', host: '86.59.21.38', port: 443 },
  { name: 'dannenberg', host: '193.23.244.244', port: 443 },
  { name: 'maatuska', host: '171.25.193.9', port: 443 },
  { name: 'longclaw', host: '199.58.81.140', port: 443 },
];

function inferCountryCodeFromFilename(fileName) {
  const upper = fileName.toUpperCase();
  const match = upper.match(/\b(US|UK|GB|DE|NL|FR|CA|JP|SG|CH|SE|PL|AU|IN|BR|FI|NO|RO|ES|IT)\b/);
  if (!match) return 'XX';
  return match[1] === 'UK' ? 'GB' : match[1];
}

function parseOvpnSummary(fileName, content) {
  let remoteHost = '';
  let remotePort = 1194;
  let proto = 'UDP';
  let cipher = 'AES-256-GCM';
  let auth = 'SHA256';
  let requiresAuth = false;

  for (const rawLine of content.split(/\r?\n/)) {
    const line = rawLine.trim();
    if (!line || line.startsWith('#') || line.startsWith(';')) continue;
    const parts = line.split(/\s+/);
    const key = parts[0].toLowerCase();
    if (key === 'remote' && !remoteHost) {
      remoteHost = parts[1] || '';
      remotePort = Number.parseInt(parts[2] || '1194', 10) || 1194;
      if (parts[3]) proto = parts[3].toUpperCase();
    } else if (key === 'proto' && parts[1]) {
      proto = parts[1].toUpperCase();
    } else if ((key === 'cipher' || key === 'data-ciphers') && parts[1]) {
      cipher = parts[1];
    } else if (key === 'auth' && parts[1]) {
      auth = parts[1];
    } else if (key === 'auth-user-pass') {
      requiresAuth = true;
    }
  }

  const countryCode = inferCountryCodeFromFilename(fileName);
  const displayName = fileName.replace(/\.ovpn$/i, '');
  return {
    id: `ovpn_${fileName}`,
    name: displayName,
    fileName,
    countryCode,
    remoteHost,
    remotePort,
    proto,
    cipher,
    auth,
    requiresAuth,
  };
}

function listOvpnProfiles() {
  const dir = join(ROOT, 'config');
  if (!existsSync(dir)) return [];
  return readdirSync(dir)
    .filter((f) => f.toLowerCase().endsWith('.ovpn'))
    .sort()
    .map((fileName) => {
      const content = readFileSync(join(dir, fileName), 'utf8');
      return parseOvpnSummary(fileName, content);
    });
}

function probeTcp(host, port, timeoutMs = 2000) {
  return new Promise((resolve) => {
    if (!host || !port) {
      resolve({ reachable: false, latencyMs: -1, error: 'Missing host/port' });
      return;
    }
    const start = Date.now();
    const socket = net.createConnection({ host, port });
    let settled = false;

    const finish = (reachable, error) => {
      if (settled) return;
      settled = true;
      socket.destroy();
      resolve({
        reachable,
        latencyMs: reachable ? Math.max(1, Date.now() - start) : -1,
        error: error || null,
      });
    };

    socket.setTimeout(timeoutMs);
    socket.once('connect', () => finish(true, null));
    socket.once('timeout', () => finish(false, 'Timeout'));
    socket.once('error', (err) => finish(false, err.code || err.message || 'Unreachable'));
  });
}

async function probeAllOvpnProfiles() {
  const profiles = listOvpnProfiles();
  const results = await Promise.all(
    profiles.map(async (p) => {
      const probe = await probeTcp(p.remoteHost, p.remotePort, 2000);
      return { ...p, ...probe };
    })
  );
  return results;
}

async function probeTorAnchors() {
  const results = await Promise.all(
    TOR_DIRECTORY_ANCHORS.map(async (a) => {
      const probe = await probeTcp(a.host, a.port, 2000);
      return { ...a, ...probe };
    })
  );
  const reachable = results.filter((r) => r.reachable).map((r) => r.latencyMs);
  const medianLatencyMs =
    reachable.length > 0
      ? reachable.sort((a, b) => a - b)[Math.floor(reachable.length / 2)]
      : -1;
  return {
    reachableCount: reachable.length,
    totalAnchors: results.length,
    medianLatencyMs,
    anchors: results,
    nodes: TOR_EXIT_NODES.map((n) => ({ ...n, latencyMs: medianLatencyMs })),
  };
}

async function checkLiveConnectivity() {
  const dnsStart = Date.now();
  let dnsResolved = false;
  try {
    const addrs = await dns.resolve4('one.one.one.one');
    dnsResolved = addrs.length > 0;
  } catch {
    dnsResolved = false;
  }
  const dnsLatencyMs = Math.max(1, Date.now() - dnsStart);

  try {
    const res = await fetch('https://ipwho.is/', { signal: AbortSignal.timeout(5000) });
    if (res.ok) {
      const data = await res.json();
      if (data.ip) {
        return {
          ok: true,
          ip: data.ip,
          country: data.country || data.country_code || 'Unknown',
          countryCode: data.country_code || 'XX',
          city: data.city || '',
          isp: data.connection?.isp || data.isp || 'Direct Egress',
          dnsResolved,
          dnsLatencyMs,
        };
      }
    }
  } catch {
    // Fallback below
  }

  try {
    const res = await fetch('https://api64.ipify.org?format=json', { signal: AbortSignal.timeout(5000) });
    if (res.ok) {
      const data = await res.json();
      return {
        ok: Boolean(data.ip),
        ip: data.ip || 'Unavailable',
        country: 'Verified',
        countryCode: 'XX',
        city: '',
        isp: 'ipify.org',
        dnsResolved,
        dnsLatencyMs,
      };
    }
  } catch {
    // Sandbox egress offline or blocked
  }

  return {
    ok: false,
    ip: 'Unavailable',
    country: 'Offline',
    countryCode: 'XX',
    city: '',
    isp: '',
    dnsResolved,
    dnsLatencyMs,
  };
}

function renderHtml(initialProfiles) {
  const initialDataJson = JSON.stringify({
    ovpnProfiles: initialProfiles,
    torNodes: TOR_EXIT_NODES,
  }).replace(/</g, '\\u003c');

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <title>ULTRA VPN — 3D Native Control Deck</title>
  <link rel="preconnect" href="https://fonts.googleapis.com" />
  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin />
  <link href="https://fonts.googleapis.com/css2?family=JetBrains+Mono:wght@400;600;700&family=Space+Grotesk:wght@500;700;800&display=swap" rel="stylesheet" />
  <style>
    :root {
      color-scheme: dark;
      --bg-top: #180207;
      --bg-mid: #3a0712;
      --bg-bot: #0b0103;
      --panel-top: #4b0d1b;
      --panel-bot: #1b0308;
      --slab: #28050d;
      --border-hi: #ff8aa0;
      --border-dim: rgba(255, 86, 117, 0.34);
      --accent: #ff1e42;
      --accent-glow: #ff6982;
      --text: #fff0f3;
      --muted: #df9aa8;
      --amber: #ffae42;
      --font-sans: 'Space Grotesk', system-ui, -apple-system, sans-serif;
      --font-mono: 'JetBrains Mono', ui-monospace, monospace;
    }

    body[data-theme="obsidian"] {
      --bg-top: #0c0104;
      --bg-mid: #24040b;
      --bg-bot: #050002;
      --panel-top: #310711;
      --panel-bot: #110205;
      --slab: #1a0308;
      --border-hi: #ff6b86;
      --border-dim: rgba(255, 68, 102, 0.28);
      --accent: #e51438;
      --accent-glow: #ff4d6d;
    }

    * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; }

    html, body {
      margin: 0;
      min-height: 100%;
      background: linear-gradient(180deg, var(--bg-top) 0%, var(--bg-mid) 45%, var(--bg-bot) 100%);
      color: var(--text);
      font-family: var(--font-sans);
      overflow-x: hidden;
    }

    #scene3d {
      position: fixed;
      inset: 0;
      width: 100%;
      height: 100%;
      z-index: 0;
      pointer-events: none;
    }

    .app-shell {
      position: relative;
      z-index: 1;
      width: 100%;
      max-width: 470px;
      margin: 0 auto;
      min-height: 100vh;
      padding: 16px 14px 96px;
      display: flex;
      flex-direction: column;
      gap: 12px;
      perspective: 1200px;
    }

    /* True 3D Extruded Panel with Perspective Tilt */
    .panel-3d {
      position: relative;
      background: linear-gradient(180deg, var(--panel-top) 0%, var(--panel-bot) 100%);
      border: 1.5px solid var(--border-dim);
      border-top-color: rgba(255, 165, 182, 0.55);
      border-radius: 16px;
      padding: 13px 14px;
      transform-style: preserve-3d;
      transition: transform 0.18s ease-out, box-shadow 0.25s ease, border-color 0.25s ease;
      box-shadow:
        0 6px 0 var(--slab),
        0 14px 28px rgba(0, 0, 0, 0.68),
        0 0 22px rgba(255, 30, 66, 0.16),
        inset 0 1px 0 rgba(255, 210, 220, 0.26);
    }

    .panel-3d.active-glow {
      border-color: var(--border-hi);
      background: linear-gradient(180deg, #651124 0%, #24040b 100%);
      box-shadow:
        0 6px 0 #3f0713,
        0 16px 34px rgba(255, 30, 66, 0.34),
        0 0 26px rgba(255, 105, 130, 0.28),
        inset 0 1.5px 0 rgba(255, 224, 232, 0.42);
    }

    .panel-3d.interactive {
      cursor: pointer;
    }

    .panel-3d.interactive:active {
      transform: translateY(4px) scale(0.985) !important;
      box-shadow:
        0 2px 0 var(--slab),
        0 6px 14px rgba(0, 0, 0, 0.6),
        inset 0 1px 0 rgba(255, 210, 220, 0.2);
    }

    /* Header */
    .top-bar {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 10px;
    }

    .brand {
      font-size: 24px;
      font-weight: 800;
      letter-spacing: 2.2px;
      text-shadow: 0 2px 14px rgba(255, 30, 66, 0.55);
      line-height: 1.1;
    }

    .status-line {
      font-family: var(--font-mono);
      font-size: 11px;
      color: var(--accent-glow);
      margin-top: 3px;
    }

    .icon-btn-3d {
      width: 44px;
      height: 44px;
      padding: 0;
      display: grid;
      place-items: center;
      border-radius: 13px;
      color: var(--accent-glow);
      font-size: 18px;
    }

    /* 2-Type Selector: PUBLIC SERVICE | PRIVATE SERVER */
    .two-type-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
    }

    .type-btn {
      display: flex;
      align-items: center;
      gap: 9px;
      padding: 11px 11px;
      text-align: left;
      color: var(--text);
    }

    .type-icon {
      width: 30px;
      height: 30px;
      border-radius: 9px;
      display: grid;
      place-items: center;
      background: rgba(255, 30, 66, 0.16);
      border: 1px solid rgba(255, 138, 160, 0.35);
      font-size: 15px;
      flex-shrink: 0;
    }

    .type-title {
      font-size: 11.5px;
      font-weight: 800;
      letter-spacing: 0.7px;
      line-height: 1.15;
    }

    .type-sub {
      font-family: var(--font-mono);
      font-size: 9.5px;
      color: var(--muted);
      margin-top: 2px;
    }

    .type-btn.active-glow .type-sub {
      color: var(--accent-glow);
    }

    .submode-strip {
      display: flex;
      gap: 6px;
      padding: 7px 8px;
      align-items: center;
    }

    .seg-btn {
      flex: 1;
      background: rgba(12, 1, 4, 0.72);
      border: 1px solid rgba(255, 105, 130, 0.25);
      border-radius: 9px;
      color: var(--muted);
      font-family: var(--font-mono);
      font-size: 10px;
      font-weight: 700;
      padding: 7px 6px;
      cursor: pointer;
      transition: all 0.2s ease;
    }

    .seg-btn.active {
      background: linear-gradient(180deg, rgba(255, 30, 66, 0.38), rgba(145, 10, 32, 0.65));
      border-color: var(--border-hi);
      color: #fff;
      box-shadow: 0 0 12px rgba(255, 30, 66, 0.35);
    }

    /* True 3D Gyroscope Orbital Stage + Glossy Crimson Dome Button */
    .stage-3d {
      position: relative;
      height: 248px;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      transform-style: preserve-3d;
      perspective: 900px;
      margin: 2px 0;
    }

    .ground-shadow {
      position: absolute;
      bottom: 18px;
      width: 175px;
      height: 30px;
      border-radius: 50%;
      background: radial-gradient(ellipse at center, rgba(0, 0, 0, 0.85) 0%, rgba(255, 20, 60, 0.18) 55%, transparent 75%);
      transform: rotateX(70deg) translateZ(-40px);
      pointer-events: none;
    }

    .gyro-ring {
      position: absolute;
      border-radius: 50%;
      pointer-events: none;
      transform-style: preserve-3d;
    }

    .gyro-outer {
      width: 214px;
      height: 214px;
      border: 3px dashed rgba(255, 86, 117, 0.62);
      box-shadow: 0 0 24px rgba(255, 30, 66, 0.28);
      animation: spinZ 12s linear infinite;
    }

    .gyro-tilt-1 {
      width: 224px;
      height: 224px;
      border: 2px solid rgba(255, 150, 170, 0.45);
      transform: rotateX(68deg) rotateY(16deg);
      animation: orbitTiltA 7s linear infinite;
    }

    .gyro-tilt-2 {
      width: 196px;
      height: 196px;
      border: 2px solid rgba(255, 50, 88, 0.55);
      transform: rotateX(-64deg) rotateY(28deg);
      animation: orbitTiltB 9s linear infinite;
    }

    .stage-3d.is-busy .gyro-outer { animation-duration: 2.2s; border-color: #ff99ab; }
    .stage-3d.is-verified .gyro-outer { border-color: #ff7e95; box-shadow: 0 0 38px rgba(255, 30, 66, 0.65); }

    @keyframes spinZ {
      from { transform: rotateZ(0deg); }
      to { transform: rotateZ(360deg); }
    }

    @keyframes orbitTiltA {
      from { transform: rotateX(68deg) rotateY(16deg) rotateZ(0deg); }
      to { transform: rotateX(68deg) rotateY(16deg) rotateZ(360deg); }
    }

    @keyframes orbitTiltB {
      from { transform: rotateX(-64deg) rotateY(28deg) rotateZ(360deg); }
      to { transform: rotateX(-64deg) rotateY(28deg) rotateZ(0deg); }
    }

    .dome-pedestal {
      position: absolute;
      width: 162px;
      height: 162px;
      border-radius: 50%;
      background: linear-gradient(180deg, #560b1a 0%, #170206 100%);
      transform: translateY(9px) translateZ(-12px);
      box-shadow: 0 18px 34px rgba(0, 0, 0, 0.85);
      border: 1.5px solid #2b040c;
    }

    .connect-dome {
      position: relative;
      width: 158px;
      height: 158px;
      border-radius: 50%;
      border: 3px solid var(--border-hi);
      background:
        radial-gradient(circle at 36% 24%, rgba(255, 224, 232, 0.42) 0%, transparent 38%),
        radial-gradient(circle at 42% 35%, #8d132b 0%, #4d0917 48%, #210308 82%, #0e0103 100%);
      box-shadow:
        0 10px 0 #34050e,
        0 20px 42px rgba(255, 24, 62, 0.46),
        inset 0 -10px 20px rgba(0, 0, 0, 0.7),
        inset 0 4px 10px rgba(255, 195, 208, 0.35);
      color: var(--text);
      cursor: pointer;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 4px;
      transform: translateZ(18px);
      transition: transform 0.14s ease, box-shadow 0.2s ease, background 0.3s ease;
    }

    .stage-3d.is-verified .connect-dome {
      background:
        radial-gradient(circle at 36% 24%, rgba(255, 245, 248, 0.55) 0%, transparent 40%),
        radial-gradient(circle at 42% 35%, #ff637f 0%, #d40f32 52%, #680416 88%, #2b0108 100%);
      box-shadow:
        0 10px 0 #590414,
        0 0 54px rgba(255, 36, 74, 0.78),
        inset 0 -10px 20px rgba(0, 0, 0, 0.5),
        inset 0 4px 12px rgba(255, 255, 255, 0.45);
    }

    .connect-dome:active {
      transform: translateY(7px) translateZ(6px) scale(0.96);
      box-shadow:
        0 3px 0 #34050e,
        0 8px 18px rgba(255, 24, 62, 0.35),
        inset 0 4px 14px rgba(0, 0, 0, 0.65);
    }

    .dome-shield {
      font-size: 28px;
      filter: drop-shadow(0 2px 8px rgba(255, 90, 120, 0.7));
    }

    .dome-label {
      font-size: 14.5px;
      font-weight: 800;
      letter-spacing: 1px;
    }

    .dome-sub {
      font-family: var(--font-mono);
      font-size: 8.5px;
      letter-spacing: 0.7px;
      color: #ffd3dc;
    }

    .honest-banner {
      font-size: 11.5px;
      line-height: 1.45;
      text-align: center;
      color: var(--muted);
      padding: 0 8px;
    }

    .honest-banner strong { color: var(--text); }

    /* Telemetry 4-Column Bar */
    .telemetry-grid {
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 4px;
      text-align: center;
    }

    .metric-cell {
      border-right: 1px solid rgba(255, 105, 130, 0.24);
      padding: 2px 4px;
    }

    .metric-cell:last-child { border-right: none; }

    .metric-val {
      font-family: var(--font-mono);
      font-size: 11.5px;
      font-weight: 700;
      color: var(--text);
    }

    .metric-lbl {
      font-family: var(--font-mono);
      font-size: 8.5px;
      letter-spacing: 0.7px;
      color: var(--accent-glow);
      margin-top: 3px;
    }

    /* Key-Value & List Rows */
    .card-head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      margin-bottom: 8px;
      gap: 8px;
    }

    .card-title {
      font-size: 12.5px;
      font-weight: 800;
      letter-spacing: 0.8px;
    }

    .mono-small {
      font-family: var(--font-mono);
      font-size: 10px;
      color: var(--accent-glow);
    }

    .ip-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      background: rgba(11, 1, 4, 0.78);
      border: 1px solid rgba(255, 95, 125, 0.25);
      border-radius: 10px;
      padding: 7px 10px;
      font-family: var(--font-mono);
      font-size: 11px;
      margin-top: 6px;
    }

    .ip-row.hi { border-color: rgba(255, 138, 160, 0.62); }
    .ip-row .k { color: var(--muted); }
    .ip-row .v { color: var(--text); font-weight: 600; text-align: right; }
    .ip-row.hi .v { color: var(--accent-glow); }

    .btn-3d {
      background: linear-gradient(180deg, #ff3557 0%, #b50c29 100%);
      border: 1px solid var(--border-hi);
      color: #fff;
      border-radius: 10px;
      padding: 7px 11px;
      font-family: var(--font-mono);
      font-size: 10.5px;
      font-weight: 700;
      cursor: pointer;
      box-shadow: 0 3px 0 #5b0414, 0 6px 14px rgba(255, 30, 66, 0.3);
      transition: transform 0.1s ease;
    }

    .btn-3d:active { transform: translateY(2px); box-shadow: 0 1px 0 #5b0414; }
    .btn-3d:disabled { opacity: 0.55; cursor: not-allowed; }

    .btn-ghost {
      background: rgba(15, 2, 5, 0.72);
      border: 1px solid rgba(255, 105, 130, 0.35);
      color: var(--accent-glow);
      border-radius: 9px;
      padding: 6px 10px;
      font-family: var(--font-mono);
      font-size: 10px;
      font-weight: 700;
      cursor: pointer;
    }

    /* Server Rows */
    .search-box {
      width: 100%;
      background: rgba(10, 1, 3, 0.85);
      border: 1.5px solid rgba(255, 105, 130, 0.35);
      border-radius: 12px;
      padding: 10px 12px;
      color: var(--text);
      font-family: var(--font-mono);
      font-size: 12px;
      outline: none;
    }

    .search-box:focus { border-color: var(--border-hi); }

    .server-list {
      display: flex;
      flex-direction: column;
      gap: 8px;
    }

    .server-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 10px;
      padding: 10px 11px;
    }

    .server-left {
      display: flex;
      align-items: center;
      gap: 9px;
      min-width: 0;
      flex: 1;
    }

    .flag { font-size: 20px; flex-shrink: 0; }
    .srv-name { font-size: 13px; font-weight: 700; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .srv-meta { font-family: var(--font-mono); font-size: 9.5px; color: var(--muted); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .srv-rtt { font-family: var(--font-mono); font-size: 10.5px; font-weight: 700; text-align: right; flex-shrink: 0; }
    .srv-rtt.ok { color: var(--accent-glow); }
    .srv-rtt.off { color: var(--muted); }

    .rot-chips {
      display: flex;
      flex-wrap: wrap;
      gap: 6px;
      margin-top: 8px;
    }

    .rot-chip {
      background: rgba(12, 1, 4, 0.8);
      border: 1px solid rgba(255, 105, 130, 0.28);
      border-radius: 8px;
      padding: 5px 9px;
      font-family: var(--font-mono);
      font-size: 10px;
      color: var(--muted);
      cursor: pointer;
    }

    .rot-chip.active {
      background: rgba(255, 30, 66, 0.34);
      border-color: var(--border-hi);
      color: #fff;
      font-weight: 700;
    }

    /* Toggle Switch */
    .setting-row {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 10px;
      padding: 8px 0;
      border-bottom: 1px solid rgba(255, 105, 130, 0.14);
    }

    .setting-row:last-child { border-bottom: none; padding-bottom: 0; }
    .setting-title { font-size: 12.5px; font-weight: 700; }
    .setting-sub { font-family: var(--font-mono); font-size: 9.5px; color: var(--muted); margin-top: 2px; }

    .switch {
      width: 44px;
      height: 24px;
      border-radius: 999px;
      background: #23040a;
      border: 1.5px solid rgba(255, 105, 130, 0.4);
      position: relative;
      cursor: pointer;
      flex-shrink: 0;
      transition: background 0.2s ease;
    }

    .switch.on {
      background: var(--accent);
      border-color: var(--border-hi);
      box-shadow: 0 0 12px rgba(255, 30, 66, 0.5);
    }

    .switch::after {
      content: '';
      position: absolute;
      top: 2px;
      left: 2px;
      width: 17px;
      height: 17px;
      border-radius: 50%;
      background: #fff;
      transition: transform 0.2s ease;
    }

    .switch.on::after { transform: translateX(20px); }

    /* Bottom 3D Navigation Dock */
    .bottom-dock {
      position: fixed;
      bottom: 10px;
      left: 50%;
      transform: translateX(-50%);
      width: calc(100% - 24px);
      max-width: 446px;
      z-index: 20;
      padding: 6px;
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 6px;
    }

    .nav-item {
      background: transparent;
      border: 1px solid transparent;
      border-radius: 12px;
      padding: 7px 4px;
      color: var(--muted);
      font-family: var(--font-sans);
      font-size: 10.5px;
      font-weight: 700;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 2px;
      cursor: pointer;
      transition: all 0.2s ease;
    }

    .nav-item.active {
      background: rgba(255, 30, 66, 0.24);
      border-color: rgba(255, 138, 160, 0.72);
      color: var(--text);
      box-shadow: inset 0 1px 0 rgba(255, 220, 228, 0.25);
    }

    .nav-icon { font-size: 16px; }
    .hidden { display: none !important; }
  </style>
</head>
<body data-theme="crimson">
  <canvas id="scene3d"></canvas>

  <main class="app-shell" id="appShell">
    <!-- HEADER -->
    <header class="top-bar">
      <div>
        <div class="brand">ULTRA VPN</div>
        <div class="status-line" id="headerStatus">READY • REAL 3D NATIVE DECK</div>
      </div>
      <button class="panel-3d interactive icon-btn-3d" id="openSettingsQuick" title="Settings" type="button">⚙</button>
    </header>

    <!-- DASHBOARD VIEW -->
    <section id="viewDashboard" style="display:flex;flex-direction:column;gap:12px;">
      <!-- 2-TYPE OPTION: PUBLIC SERVICE | PRIVATE SERVER -->
      <div class="two-type-grid">
        <button class="panel-3d interactive type-btn active-glow" id="btnTypePublic" type="button">
          <div class="type-icon">🌐</div>
          <div>
            <div class="type-title">PUBLIC SERVICE</div>
            <div class="type-sub" id="pubBtnSub">Tor (9) • WG (0)</div>
          </div>
        </button>
        <button class="panel-3d interactive type-btn" id="btnTypePrivate" type="button">
          <div class="type-icon">🔒</div>
          <div>
            <div class="type-title">PRIVATE SERVER</div>
            <div class="type-sub" id="privBtnSub">10 / 10 .ovpn</div>
          </div>
        </button>
      </div>

      <!-- ACTIVE TYPE SUB-OPTION STRIP -->
      <div class="panel-3d submode-strip" id="publicSubStrip">
        <button class="seg-btn active" data-pubmode="TOR" type="button">TOR ONION</button>
        <button class="seg-btn" data-pubmode="WIREGUARD" type="button">WIREGUARD</button>
        <button class="seg-btn" data-pubmode="FASTEST" type="button">FASTEST</button>
      </div>
      <div class="panel-3d submode-strip interactive hidden" id="privateSubStrip">
        <span class="mono-small" id="privateStripLabel" style="flex:1;color:var(--text);">PRIVATE .OVPN POOL: 10 SELECTED</span>
        <span class="mono-small" style="font-weight:700;">PICK .OVPN →</span>
      </div>

      <!-- 3D CONNECT DOME + GYROSCOPE ORBITAL RINGS -->
      <div class="stage-3d" id="stage3d">
        <div class="ground-shadow"></div>
        <div class="gyro-ring gyro-outer"></div>
        <div class="gyro-ring gyro-tilt-1"></div>
        <div class="gyro-ring gyro-tilt-2"></div>
        <div class="dome-pedestal"></div>
        <button class="connect-dome" id="connectDome" type="button">
          <span class="dome-shield">🛡</span>
          <span class="dome-label" id="domeLabel">CONNECT</span>
          <span class="dome-sub" id="domeSub">PROBE &amp; VERIFY</span>
        </button>
      </div>
      <div class="honest-banner" id="honestBanner">
        Web preview runs live TCP reachability &amp; DNS/IP checks. Install the native Android APK (<strong>./gradlew assembleDebug</strong> or GitHub Actions <strong>AutoIP-Rotator-Debug-APK</strong>) for kernel <strong>VpnService</strong> tunneling.
      </div>

      <!-- 4-COLUMN TELEMETRY BAR -->
      <div class="panel-3d">
        <div class="telemetry-grid">
          <div class="metric-cell">
            <div class="metric-val" id="mDuration">00:00:00</div>
            <div class="metric-lbl">UPTIME</div>
          </div>
          <div class="metric-cell">
            <div class="metric-val" id="mLatency">—</div>
            <div class="metric-lbl">RTT MS</div>
          </div>
          <div class="metric-cell">
            <div class="metric-val" id="mMode">TOR</div>
            <div class="metric-lbl">ENGINE</div>
          </div>
          <div class="metric-cell">
            <div class="metric-val" id="mPoolCount">9 EXITS</div>
            <div class="metric-lbl">NODES</div>
          </div>
        </div>
      </div>

      <!-- SELECTED SERVER & LOCATION -->
      <div class="panel-3d interactive" id="selectedServerCard">
        <div class="card-head" style="margin-bottom:0;">
          <div style="display:flex;align-items:center;gap:10px;min-width:0;flex:1;">
            <span class="flag" id="selFlag">⚡</span>
            <div style="min-width:0;">
              <div class="mono-small" id="selTypeBadge">PUBLIC SERVICE • TOR ONION</div>
              <div class="srv-name" id="selName">Tor Auto Circuit</div>
              <div class="srv-meta" id="selLoc">Global Auto • Multi-Hop Onion</div>
            </div>
          </div>
          <span class="mono-small" style="font-weight:700;">CHANGE ⇄</span>
        </div>
      </div>

      <!-- PUBLIC IP VERIFICATION -->
      <div class="panel-3d">
        <div class="card-head">
          <span class="card-title">PUBLIC IP VERIFICATION</span>
          <button class="btn-3d" id="btnCheckIp" type="button">CHECK IP</button>
        </div>
        <div class="ip-row hi"><span class="k">Current Public IP</span><span class="v" id="ipCurrent">Tap CHECK IP</span></div>
        <div class="ip-row"><span class="k">Original IP (Baseline)</span><span class="v" id="ipOriginal">Pending</span></div>
        <div class="ip-row"><span class="k">DNS Resolver Check</span><span class="v" id="ipDns">—</span></div>
      </div>

      <!-- IP ROTATION STATUS -->
      <div class="panel-3d">
        <div class="card-head">
          <div>
            <div class="card-title">IP ROTATION ENGINE</div>
            <div class="mono-small" id="rotStatusLine">Auto OFF • Interval 30s</div>
          </div>
          <button class="btn-3d" id="btnRotatePreview" type="button">NEXT NODE</button>
        </div>
        <div class="rot-chips" id="rotIntervalChips"></div>
      </div>
    </section>

    <!-- SERVERS VIEW -->
    <section id="viewServers" class="hidden" style="display:flex;flex-direction:column;gap:10px;">
      <div class="card-head">
        <div>
          <div class="card-title" style="font-size:17px;">SERVER SELECTION</div>
          <div class="mono-small" id="serversSubtitle">Live TCP + Tor Authority Probe</div>
        </div>
        <button class="btn-3d" id="btnProbeAll" type="button">PROBE REAL MS</button>
      </div>

      <input type="search" class="search-box" id="serverSearch" placeholder="Search country, city, endpoint, or .ovpn..." />

      <div class="two-type-grid">
        <button class="panel-3d interactive type-btn active-glow" id="srvTabPublic" type="button">
          <div class="type-icon">🌐</div>
          <div>
            <div class="type-title">PUBLIC SERVICE</div>
            <div class="type-sub">Tor + WireGuard</div>
          </div>
        </button>
        <button class="panel-3d interactive type-btn" id="srvTabPrivate" type="button">
          <div class="type-icon">🔒</div>
          <div>
            <div class="type-title">PRIVATE SERVER</div>
            <div class="type-sub">.ovpn Failover Pool</div>
          </div>
        </button>
      </div>

      <div id="srvPublicPane" class="server-list"></div>
      <div id="srvPrivatePane" class="hidden" style="display:flex;flex-direction:column;gap:8px;">
        <div class="panel-3d" style="display:flex;gap:8px;">
          <button class="btn-ghost" id="btnSelAllOvpn" style="flex:1;" type="button">SELECT ALL</button>
          <button class="btn-ghost" id="btnClrOvpn" style="flex:1;" type="button">CLEAR</button>
        </div>
        <div id="srvPrivateList" class="server-list"></div>
      </div>
    </section>

    <!-- INFO VIEW -->
    <section id="viewInfo" class="hidden" style="display:flex;flex-direction:column;gap:10px;">
      <div class="panel-3d">
        <div class="card-title">NATIVE ENGINE ARCHITECTURE</div>
        <div class="ip-row hi"><span class="k">App Brand</span><span class="v">ULTRA VPN (Kotlin + Compose)</span></div>
        <div class="ip-row"><span class="k">Public Service Engine</span><span class="v">Tor (tun2socks) + WireGuard Go</span></div>
        <div class="ip-row"><span class="k">Private Server Engine</span><span class="v">OpenVPN 3 (VpnService TUN)</span></div>
        <div class="ip-row"><span class="k">IPv6 Leak Protection</span><span class="v">::/0 TUN Blackhole Route</span></div>
        <div class="ip-row"><span class="k">Credential Storage</span><span class="v">Android Keystore AES-256-GCM</span></div>
        <div class="ip-row"><span class="k">APK Artifact</span><span class="v">AutoIP-Rotator-Debug-APK</span></div>
      </div>

      <div class="panel-3d">
        <div class="card-head">
          <span class="card-title">TOR DIRECTORY REACHABILITY</span>
          <button class="btn-3d" id="btnProbeTorInfo" type="button">TEST TOR</button>
        </div>
        <div id="torAnchorRows">
          <div class="srv-meta" style="margin-top:4px;">Tap TEST TOR to measure live TCP RTT to official Tor directory anchors.</div>
        </div>
      </div>
    </section>

    <!-- SETTINGS VIEW -->
    <section id="viewSettings" class="hidden" style="display:flex;flex-direction:column;gap:10px;">
      <div class="card-title" style="font-size:17px;">SETTINGS</div>

      <div class="panel-3d">
        <div class="card-title" style="color:var(--accent-glow);margin-bottom:6px;">GENERAL SETTINGS</div>
        <div class="setting-row">
          <div>
            <div class="setting-title">3D Red Theme Variant</div>
            <div class="setting-sub">Switch Crimson 3D or Obsidian Red 3D</div>
          </div>
          <button class="btn-ghost" id="btnToggleTheme" type="button">CRIMSON 3D</button>
        </div>
        <div class="setting-row">
          <div>
            <div class="setting-title">3D Motion &amp; Orbital Waves</div>
            <div class="setting-sub">Perspective grid + gyroscope ring rotation</div>
          </div>
          <div class="switch on" data-setting="animations"></div>
        </div>
        <div class="setting-row">
          <div>
            <div class="setting-title">Haptic Feedback</div>
            <div class="setting-sub">Tactile response on 3D dome press</div>
          </div>
          <div class="switch on" data-setting="haptics"></div>
        </div>
      </div>

      <div class="panel-3d">
        <div class="card-title" style="color:var(--accent-glow);margin-bottom:6px;">VPN &amp; IPv6 SETTINGS</div>
        <div class="setting-row">
          <div>
            <div class="setting-title">Block IPv6 Leaks (::/0)</div>
            <div class="setting-sub">Capture ::/0 in Android VPN TUN</div>
          </div>
          <div class="switch on" data-setting="blockIpv6"></div>
        </div>
        <div class="setting-row">
          <div>
            <div class="setting-title">Auto Reconnect</div>
            <div class="setting-sub">Recover dropped tunnel automatically</div>
          </div>
          <div class="switch" data-setting="autoReconnect"></div>
        </div>
        <div class="setting-row">
          <div>
            <div class="setting-title">Always-On Kill Switch Hint</div>
            <div class="setting-sub">Uses Android System VPN Lockdown</div>
          </div>
          <div class="switch on" data-setting="killSwitch"></div>
        </div>
      </div>

      <div class="panel-3d">
        <div class="card-title" style="color:var(--accent-glow);margin-bottom:6px;">IP ROTATION &amp; BACKGROUND</div>
        <div class="setting-row">
          <div>
            <div class="setting-title">Automatic IP Rotation</div>
            <div class="setting-sub">Rotate Tor circuits or .ovpn peers on timer</div>
          </div>
          <div class="switch" data-setting="autoRotate"></div>
        </div>
        <div class="setting-row">
          <div>
            <div class="setting-title">Start VPN on Device Boot</div>
            <div class="setting-sub">RECEIVE_BOOT_COMPLETED foreground hook</div>
          </div>
          <div class="switch" data-setting="startOnBoot"></div>
        </div>
      </div>
    </section>
  </main>

  <!-- 3D BOTTOM NAVIGATION -->
  <nav class="panel-3d bottom-dock">
    <button class="nav-item active" data-tab="dashboard" type="button"><span class="nav-icon">🛡</span>Dashboard</button>
    <button class="nav-item" data-tab="servers" type="button"><span class="nav-icon">🌐</span>Servers</button>
    <button class="nav-item" data-tab="info" type="button"><span class="nav-icon">📊</span>Info</button>
    <button class="nav-item" data-tab="settings" type="button"><span class="nav-icon">⚙</span>Settings</button>
  </nav>

  <script>
    const BOOT = ${initialDataJson};
    const FLAG_MAP = {
      AUTO: '⚡', US: '🇺🇸', GB: '🇬🇧', UK: '🇬🇧', DE: '🇩🇪', NL: '🇳🇱',
      FR: '🇫🇷', CA: '🇨🇦', CH: '🇨🇭', SE: '🇸🇪', JP: '🇯🇵', SG: '🇸🇬',
      PL: '🇵🇱', AU: '🇦🇺', IN: '🇮🇳', XX: '🌐'
    };
    const ROT_OPTIONS = [
      { s: 5, l: '5s' }, { s: 10, l: '10s' }, { s: 15, l: '15s' },
      { s: 30, l: '30s' }, { s: 60, l: '1m' }, { s: 120, l: '2m' }, { s: 300, l: '5m' },
      { s: 0, l: 'Unlimited' }
    ];

    const state = {
      tab: 'dashboard',
      category: 'PUBLIC', // 'PUBLIC' | 'PRIVATE'
      publicMode: 'TOR',  // 'TOR' | 'WIREGUARD' | 'FASTEST'
      selectedTorId: 'tor_open_auto',
      torNodes: BOOT.torNodes.slice(),
      ovpnProfiles: BOOT.ovpnProfiles.map((p) => ({ ...p, selected: true, reachable: null, latencyMs: -1 })),
      rotationSec: 30,
      autoRotate: false,
      theme: 'crimson',
      animations: true,
      probing: false,
      probeVerified: false,
      lastRttMs: -1,
      sessionStartMs: null,
      wavePulse: 0,
      settings: { animations: true, haptics: true, blockIpv6: true, autoReconnect: false, killSwitch: true, autoRotate: false, startOnBoot: false }
    };

    try {
      const saved = JSON.parse(localStorage.getItem('ultra_vpn_3d_prefs') || '{}');
      if (saved.category === 'PUBLIC' || saved.category === 'PRIVATE') state.category = saved.category;
      if (saved.publicMode) state.publicMode = saved.publicMode;
      if (saved.selectedTorId) state.selectedTorId = saved.selectedTorId;
      if (typeof saved.rotationSec === 'number') state.rotationSec = saved.rotationSec;
      if (saved.theme) state.theme = saved.theme;
      if (saved.settings) state.settings = { ...state.settings, ...saved.settings };
    } catch {}

    function savePrefs() {
      try {
        localStorage.setItem('ultra_vpn_3d_prefs', JSON.stringify({
          category: state.category,
          publicMode: state.publicMode,
          selectedTorId: state.selectedTorId,
          rotationSec: state.rotationSec,
          theme: state.theme,
          settings: state.settings
        }));
      } catch {}
    }

    // 3D WebGL-style Perspective Terrain & Particle Canvas
    (function init3dCanvas() {
      const canvas = document.getElementById('scene3d');
      const ctx = canvas.getContext('2d');
      let w = 0, h = 0, zOffset = 0;
      const particles = Array.from({ length: 48 }, () => ({
        x: (Math.random() - 0.5) * 1800,
        y: (Math.random() - 0.5) * 900,
        z: Math.random() * 1100 + 80
      }));

      function resize() {
        w = canvas.width = window.innerWidth;
        h = canvas.height = window.innerHeight;
      }
      window.addEventListener('resize', resize);
      resize();

      function frame() {
        ctx.clearRect(0, 0, w, h);
        const cx = w * 0.5;
        const horizon = h * 0.34;
        const activeBoost = state.probeVerified ? 1.45 : 1.0;

        // Volumetric Crimson Radial Spotlight
        const grad = ctx.createRadialGradient(cx, h * 0.38, 10, cx, h * 0.38, Math.max(w, h) * 0.72);
        grad.addColorStop(0, state.probeVerified ? 'rgba(255, 42, 82, 0.34)' : 'rgba(255, 25, 60, 0.22)');
        grad.addColorStop(0.55, 'rgba(90, 5, 22, 0.14)');
        grad.addColorStop(1, 'rgba(0, 0, 0, 0)');
        ctx.fillStyle = grad;
        ctx.fillRect(0, 0, w, h);

        if (state.settings.animations) {
          zOffset = (zOffset + 1.4 * activeBoost) % 60;
        }

        // Receding 3D Perspective Grid Floor
        ctx.lineWidth = 1;
        ctx.strokeStyle = state.probeVerified ? 'rgba(255, 110, 138, 0.24)' : 'rgba(255, 65, 100, 0.14)';
        for (let i = -8; i <= 8; i++) {
          ctx.beginPath();
          ctx.moveTo(cx + i * (w * 0.045), horizon);
          ctx.lineTo(cx + i * (w * 0.28), h);
          ctx.stroke();
        }
        for (let d = 1; d <= 14; d++) {
          const depth = (d * 60 - zOffset) / 840;
          if (depth <= 0.02) continue;
          const y = horizon + Math.pow(depth, 1.85) * (h - horizon);
          ctx.beginPath();
          ctx.moveTo(0, y);
          ctx.lineTo(w, y);
          ctx.stroke();
        }

        // 3D Depth Projected Floating Crimson Particles
        for (const p of particles) {
          if (state.settings.animations) {
            p.z -= 2.6 * activeBoost;
            if (p.z < 40) {
              p.z = 1150;
              p.x = (Math.random() - 0.5) * 1800;
              p.y = (Math.random() - 0.5) * 900;
            }
          }
          const scale = 280 / p.z;
          const sx = cx + p.x * scale;
          const sy = horizon + p.y * scale;
          const r = Math.max(0.8, 3.2 * scale);
          ctx.fillStyle = 'rgba(255, 115, 140, ' + Math.min(0.8, scale * 0.7).toFixed(2) + ')';
          ctx.beginPath();
          ctx.arc(sx, sy, r, 0, Math.PI * 2);
          ctx.fill();
        }

        // Expanding 3D Shockwave Ring
        if (state.wavePulse > 0.01) {
          const prog = 1 - state.wavePulse;
          const rad = Math.hypot(w, h) * 0.7 * prog;
          ctx.strokeStyle = 'rgba(255, 90, 120, ' + (state.wavePulse * 0.75).toFixed(2) + ')';
          ctx.lineWidth = Math.max(1.5, 8 * state.wavePulse);
          ctx.beginPath();
          ctx.arc(cx, h * 0.38, rad, 0, Math.PI * 2);
          ctx.stroke();
          state.wavePulse *= 0.94;
        }

        requestAnimationFrame(frame);
      }
      requestAnimationFrame(frame);
    })();

    // Subtle interactive 3D pointer tilt on the main dome & cards
    document.addEventListener('pointermove', (e) => {
      if (!state.settings.animations) return;
      const nx = (e.clientX / window.innerWidth - 0.5) * 2;
      const ny = (e.clientY / window.innerHeight - 0.5) * 2;
      const stage = document.getElementById('stage3d');
      if (stage) {
        stage.style.transform = 'rotateY(' + (nx * 7).toFixed(2) + 'deg) rotateX(' + (-ny * 6).toFixed(2) + 'deg)';
      }
    });

    function selectedOvpnList() {
      return state.ovpnProfiles.filter((p) => p.selected);
    }

    function currentTorNode() {
      return state.torNodes.find((n) => n.id === state.selectedTorId) || state.torNodes[0];
    }

    function renderAll() {
      document.body.dataset.theme = state.theme;
      document.getElementById('btnToggleTheme').textContent = state.theme === 'crimson' ? 'CRIMSON 3D' : 'OBSIDIAN RED 3D';

      // Nav tabs
      document.querySelectorAll('.nav-item').forEach((el) => {
        el.classList.toggle('active', el.dataset.tab === state.tab);
      });
      document.getElementById('viewDashboard').classList.toggle('hidden', state.tab !== 'dashboard');
      document.getElementById('viewServers').classList.toggle('hidden', state.tab !== 'servers');
      document.getElementById('viewInfo').classList.toggle('hidden', state.tab !== 'info');
      document.getElementById('viewSettings').classList.toggle('hidden', state.tab !== 'settings');

      // 2-Type Selector states
      const isPub = state.category === 'PUBLIC';
      document.getElementById('btnTypePublic').classList.toggle('active-glow', isPub);
      document.getElementById('btnTypePrivate').classList.toggle('active-glow', !isPub);
      document.getElementById('srvTabPublic').classList.toggle('active-glow', isPub);
      document.getElementById('srvTabPrivate').classList.toggle('active-glow', !isPub);

      document.getElementById('publicSubStrip').classList.toggle('hidden', !isPub);
      document.getElementById('privateSubStrip').classList.toggle('hidden', isPub);
      document.getElementById('srvPublicPane').classList.toggle('hidden', !isPub);
      document.getElementById('srvPrivatePane').classList.toggle('hidden', isPub);

      const selOvpn = selectedOvpnList();
      document.getElementById('pubBtnSub').textContent = 'Tor (' + state.torNodes.length + ') • WG (0)';
      document.getElementById('privBtnSub').textContent = selOvpn.length + ' / ' + state.ovpnProfiles.length + ' .ovpn';
      document.getElementById('privateStripLabel').textContent = 'PRIVATE .OVPN POOL: ' + selOvpn.length + ' ACTIVE OF ' + state.ovpnProfiles.length;

      document.querySelectorAll('[data-pubmode]').forEach((b) => {
        b.classList.toggle('active', b.dataset.pubmode === state.publicMode);
      });

      // Selected server display
      const tor = currentTorNode();
      if (isPub) {
        if (state.publicMode === 'WIREGUARD') {
          document.getElementById('selFlag').textContent = '🛡';
          document.getElementById('selTypeBadge').textContent = 'PUBLIC SERVICE • WIREGUARD';
          document.getElementById('selName').textContent = 'No WireGuard .conf imported';
          document.getElementById('selLoc').textContent = 'Import .conf or scan QR in Android APK';
          document.getElementById('mMode').textContent = 'WG';
          document.getElementById('mPoolCount').textContent = '0 .CONF';
        } else {
          document.getElementById('selFlag').textContent = FLAG_MAP[tor.countryCode] || '🌐';
          document.getElementById('selTypeBadge').textContent = 'PUBLIC SERVICE • ' + (state.publicMode === 'FASTEST' ? 'FASTEST TOR' : 'TOR ONION');
          document.getElementById('selName').textContent = tor.name;
          document.getElementById('selLoc').textContent = tor.city + ' • ' + tor.countryName;
          document.getElementById('mMode').textContent = 'TOR';
          document.getElementById('mPoolCount').textContent = state.torNodes.length + ' EXITS';
        }
      } else {
        const first = selOvpn[0];
        document.getElementById('selFlag').textContent = first ? (FLAG_MAP[first.countryCode] || '🔒') : '🔒';
        document.getElementById('selTypeBadge').textContent = 'PRIVATE SERVER • OPENVPN 3';
        document.getElementById('selName').textContent = first ? first.name : 'No .ovpn selected';
        document.getElementById('selLoc').textContent = first ? (first.proto + ' ' + first.remoteHost + ':' + first.remotePort) : 'Tap to pick .ovpn profiles';
        document.getElementById('mMode').textContent = 'OVPN';
        document.getElementById('mPoolCount').textContent = selOvpn.length + ' .OVPN';
      }

      document.getElementById('mLatency').textContent = state.lastRttMs > 0 ? state.lastRttMs + ' ms' : '—';

      // Dome status
      const stage = document.getElementById('stage3d');
      stage.classList.toggle('is-busy', state.probing);
      stage.classList.toggle('is-verified', state.probeVerified && !state.probing);
      document.getElementById('domeLabel').textContent = state.probing ? 'PROBING' : (state.probeVerified ? 'VERIFIED' : 'CONNECT');
      document.getElementById('domeSub').textContent = state.probing
        ? 'CHECKING REAL NODES'
        : (state.probeVerified ? 'TAP TO RE-VERIFY' : 'PROBE & VERIFY');

      // Rotation chips & text
      const rotLabel = ROT_OPTIONS.find((o) => o.s === state.rotationSec)?.l || (state.rotationSec === 0 ? 'Unlimited' : state.rotationSec + 's');
      const rotText = (state.settings.autoRotate ? 'Auto ON' : 'Auto OFF') + ' • Interval ' + rotLabel + (state.rotationSec === 0 ? ' (No Auto Timer)' : '');
      document.getElementById('rotStatusLine').textContent = rotText;
      const chipWrap = document.getElementById('rotIntervalChips');
      chipWrap.innerHTML = '';
      for (const opt of ROT_OPTIONS) {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'rot-chip' + (state.rotationSec === opt.s ? ' active' : '');
        btn.textContent = opt.l;
        btn.onclick = () => { state.rotationSec = opt.s; savePrefs(); renderAll(); };
        chipWrap.appendChild(btn);
      }

      // Settings switches
      document.querySelectorAll('.switch[data-setting]').forEach((sw) => {
        sw.classList.toggle('on', Boolean(state.settings[sw.dataset.setting]));
      });

      renderServersList();
    }

    function renderServersList() {
      const q = (document.getElementById('serverSearch').value || '').trim().toLowerCase();
      const pubPane = document.getElementById('srvPublicPane');
      const privPane = document.getElementById('srvPrivateList');
      pubPane.innerHTML = '';
      privPane.innerHTML = '';

      // Public: Tor exits + honest WireGuard note
      const wgNotice = document.createElement('div');
      wgNotice.className = 'panel-3d';
      wgNotice.innerHTML = '<div class="card-title" style="color:var(--accent-glow);">WIREGUARD (.CONF / CLOUDFLARE WORKER)</div>' +
        '<div class="srv-meta" style="margin-top:4px;white-space:normal;">0 WireGuard servers configured. Real peers are imported via .conf, QR scan, or your Cloudflare Worker inside the Android APK.</div>';
      pubPane.appendChild(wgNotice);

      for (const node of state.torNodes) {
        if (q && !(node.name + node.countryName + node.countryCode + node.city).toLowerCase().includes(q)) continue;
        const row = document.createElement('div');
        const active = node.id === state.selectedTorId;
        row.className = 'panel-3d interactive server-row' + (active ? ' active-glow' : '');
        const rttTxt = node.latencyMs > 0 ? node.latencyMs + ' ms' : 'TOR CIRCUIT';
        row.innerHTML =
          '<div class="server-left">' +
            '<span class="flag">' + (FLAG_MAP[node.countryCode] || '🌐') + '</span>' +
            '<div style="min-width:0;">' +
              '<div class="srv-name">' + escapeHtml(node.name) + '</div>' +
              '<div class="srv-meta">' + escapeHtml(node.city + ' • ' + node.countryName) + '</div>' +
            '</div>' +
          '</div>' +
          '<div class="srv-rtt ' + (node.latencyMs > 0 ? 'ok' : 'off') + '">' + rttTxt + '</div>';
        row.onclick = () => {
          state.category = 'PUBLIC';
          state.publicMode = 'TOR';
          state.selectedTorId = node.id;
          state.wavePulse = 1;
          savePrefs();
          renderAll();
        };
        pubPane.appendChild(row);
      }

      // Private: real .ovpn files
      for (const prof of state.ovpnProfiles) {
        if (q && !(prof.name + prof.fileName + prof.remoteHost + prof.countryCode).toLowerCase().includes(q)) continue;
        const row = document.createElement('div');
        row.className = 'panel-3d interactive server-row' + (prof.selected ? ' active-glow' : '');
        let rttLabel = 'UNPROBED';
        let rttCls = 'off';
        if (prof.reachable === true) {
          rttLabel = prof.latencyMs + ' ms';
          rttCls = 'ok';
        } else if (prof.reachable === false) {
          rttLabel = prof.error || 'OFFLINE';
        }
        row.innerHTML =
          '<div class="server-left">' +
            '<span style="font-size:16px;color:var(--accent-glow);">' + (prof.selected ? '☑' : '☐') + '</span>' +
            '<span class="flag">' + (FLAG_MAP[prof.countryCode] || '🌐') + '</span>' +
            '<div style="min-width:0;">' +
              '<div class="srv-name">' + escapeHtml(prof.name) + '</div>' +
              '<div class="srv-meta">' + escapeHtml(prof.proto + ' ' + prof.remoteHost + ':' + prof.remotePort + ' • ' + prof.cipher) + '</div>' +
            '</div>' +
          '</div>' +
          '<div class="srv-rtt ' + rttCls + '">' + escapeHtml(rttLabel) + '</div>';
        row.onclick = () => {
          prof.selected = !prof.selected;
          state.category = 'PRIVATE';
          savePrefs();
          renderAll();
        };
        privPane.appendChild(row);
      }
    }

    function escapeHtml(s) {
      return String(s).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
    }

    async function verifyPublicIp() {
      const curEl = document.getElementById('ipCurrent');
      const orgEl = document.getElementById('ipOriginal');
      const dnsEl = document.getElementById('ipDns');
      curEl.textContent = 'Checking...';
      try {
        const res = await fetch('/api/verify-ip');
        const data = await res.json();
        curEl.textContent = data.ip + (data.country ? ' (' + data.country + ')' : '');
        if (orgEl.textContent === 'Pending' && data.ip && data.ip !== 'Unavailable') {
          orgEl.textContent = data.ip;
        }
        dnsEl.textContent = data.dnsResolved ? ('Resolved (' + data.dnsLatencyMs + ' ms)') : 'Blocked / Offline';
      } catch {
        curEl.textContent = 'Check failed';
      }
    }

    async function probeTorAndOvpn() {
      state.probing = true;
      state.wavePulse = 1;
      renderAll();
      try {
        const [torRes, ovpnRes] = await Promise.all([
          fetch('/api/probe-tor').then((r) => r.json()),
          fetch('/api/probe-ovpn').then((r) => r.json()),
        ]);

        if (Array.isArray(torRes.nodes)) {
          state.torNodes = torRes.nodes;
        }
        if (Array.isArray(ovpnRes.profiles)) {
          const prevSel = new Map(state.ovpnProfiles.map((p) => [p.id, p.selected]));
          state.ovpnProfiles = ovpnRes.profiles.map((p) => ({
            ...p,
            selected: prevSel.has(p.id) ? prevSel.get(p.id) : true,
          }));
        }

        // Update Tor anchors table in Info tab
        const anchorBox = document.getElementById('torAnchorRows');
        if (Array.isArray(torRes.anchors)) {
          anchorBox.innerHTML = torRes.anchors.map((a) =>
            '<div class="ip-row ' + (a.reachable ? 'hi' : '') + '">' +
              '<span class="k">' + escapeHtml(a.name) + '</span>' +
              '<span class="v">' + (a.reachable ? a.latencyMs + ' ms' : escapeHtml(a.error || 'Offline')) + '</span>' +
            '</div>'
          ).join('');
        }

        const isPub = state.category === 'PUBLIC';
        if (isPub) {
          state.lastRttMs = torRes.medianLatencyMs > 0 ? torRes.medianLatencyMs : -1;
          state.probeVerified = torRes.reachableCount > 0;
          document.getElementById('headerStatus').textContent = state.probeVerified
            ? ('SANDBOX VERIFIED • ' + torRes.reachableCount + '/' + torRes.totalAnchors + ' TOR ANCHORS')
            : 'PUBLIC PROBE COMPLETED • CHECK SANDBOX NETWORK';
        } else {
          const reachOvpn = state.ovpnProfiles.filter((p) => p.selected && p.reachable);
          state.lastRttMs = reachOvpn.length > 0 ? Math.min(...reachOvpn.map((p) => p.latencyMs)) : -1;
          state.probeVerified = reachOvpn.length > 0;
          document.getElementById('headerStatus').textContent =
            reachOvpn.length + ' / ' + selectedOvpnList().length + ' .OVPN SERVERS REACHABLE';
        }
        if (!state.sessionStartMs) state.sessionStartMs = Date.now();
      } catch {
        document.getElementById('headerStatus').textContent = 'PROBE ERROR';
      } finally {
        state.probing = false;
        renderAll();
      }
    }

    // Timer for Uptime counter once verified
    setInterval(() => {
      if (!state.sessionStartMs) return;
      const s = Math.floor((Date.now() - state.sessionStartMs) / 1000);
      const hh = String(Math.floor(s / 3600)).padStart(2, '0');
      const mm = String(Math.floor((s % 3600) / 60)).padStart(2, '0');
      const ss = String(s % 60).padStart(2, '0');
      document.getElementById('mDuration').textContent = hh + ':' + mm + ':' + ss;
    }, 1000);

    // Event bindings
    document.querySelectorAll('.nav-item').forEach((btn) => {
      btn.onclick = () => { state.tab = btn.dataset.tab; renderAll(); };
    });
    document.getElementById('openSettingsQuick').onclick = () => { state.tab = 'settings'; renderAll(); };
    document.getElementById('selectedServerCard').onclick = () => { state.tab = 'servers'; renderAll(); };
    document.getElementById('privateSubStrip').onclick = () => { state.tab = 'servers'; renderAll(); };

    const setCat = (cat) => {
      state.category = cat;
      state.wavePulse = 1;
      savePrefs();
      renderAll();
    };
    document.getElementById('btnTypePublic').onclick = () => setCat('PUBLIC');
    document.getElementById('btnTypePrivate').onclick = () => setCat('PRIVATE');
    document.getElementById('srvTabPublic').onclick = () => setCat('PUBLIC');
    document.getElementById('srvTabPrivate').onclick = () => setCat('PRIVATE');

    document.querySelectorAll('[data-pubmode]').forEach((b) => {
      b.onclick = () => { state.publicMode = b.dataset.pubmode; savePrefs(); renderAll(); };
    });

    document.getElementById('connectDome').onclick = async () => {
      if (state.probing) return;
      await Promise.all([probeTorAndOvpn(), verifyPublicIp()]);
    };
    document.getElementById('btnCheckIp').onclick = verifyPublicIp;
    document.getElementById('btnProbeAll').onclick = probeTorAndOvpn;
    document.getElementById('btnProbeTorInfo').onclick = probeTorAndOvpn;

    document.getElementById('btnRotatePreview').onclick = () => {
      state.wavePulse = 1;
      if (state.category === 'PUBLIC') {
        const idx = state.torNodes.findIndex((n) => n.id === state.selectedTorId);
        const next = state.torNodes[(idx + 1) % state.torNodes.length];
        state.selectedTorId = next.id;
        document.getElementById('headerStatus').textContent = 'NEXT TOR EXIT: ' + next.countryCode;
      } else {
        const sel = selectedOvpnList();
        if (sel.length > 1) {
          const first = state.ovpnProfiles.shift();
          state.ovpnProfiles.push(first);
        }
        document.getElementById('headerStatus').textContent = 'CYCLED .OVPN FAILOVER QUEUE';
      }
      savePrefs();
      renderAll();
    };

    document.getElementById('btnSelAllOvpn').onclick = () => {
      state.ovpnProfiles.forEach((p) => { p.selected = true; });
      renderAll();
    };
    document.getElementById('btnClrOvpn').onclick = () => {
      state.ovpnProfiles.forEach((p) => { p.selected = false; });
      renderAll();
    };
    document.getElementById('serverSearch').oninput = renderServersList;

    document.getElementById('btnToggleTheme').onclick = () => {
      state.theme = state.theme === 'crimson' ? 'obsidian' : 'crimson';
      savePrefs();
      renderAll();
    };

    document.querySelectorAll('.switch[data-setting]').forEach((sw) => {
      sw.onclick = () => {
        const k = sw.dataset.setting;
        state.settings[k] = !state.settings[k];
        savePrefs();
        renderAll();
      };
    });

    renderAll();
  </script>
</body>
</html>`;
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || '/', `http://127.0.0.1:${PORT}`);
  if (url.pathname === '/api/health') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ ok: true, project: 'ULTRA VPN Native Android', profiles: listOvpnProfiles().length }));
    return;
  }
  if (url.pathname === '/api/profiles') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ profiles: listOvpnProfiles(), torNodes: TOR_EXIT_NODES }));
    return;
  }
  if (url.pathname === '/api/probe-ovpn') {
    const probed = await probeAllOvpnProfiles();
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ profiles: probed }));
    return;
  }
  if (url.pathname === '/api/probe-tor') {
    const tor = await probeTorAnchors();
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(tor));
    return;
  }
  if (url.pathname === '/api/verify-ip') {
    const info = await checkLiveConnectivity();
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify(info));
    return;
  }
  res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
  res.end(renderHtml(listOvpnProfiles()));
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`ULTRA VPN 3D Workspace listening on http://0.0.0.0:${PORT}`);
});
