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
  return Promise.all(
    profiles.map(async (p) => {
      const probe = await probeTcp(p.remoteHost, p.remotePort, 2000);
      return { ...p, ...probe };
    })
  );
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
    // Offline sandbox fallback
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
  <title>ULTRA VPN</title>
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
      padding: 14px 14px 96px;
      display: flex;
      flex-direction: column;
      gap: 12px;
      perspective: 1200px;
    }

    .panel-3d {
      position: relative;
      background: linear-gradient(180deg, var(--panel-top) 0%, var(--panel-bot) 100%);
      border: 1.5px solid var(--border-dim);
      border-top-color: rgba(255, 165, 182, 0.55);
      border-radius: 16px;
      padding: 13px 14px;
      transform-style: preserve-3d;
      transition: transform 0.16s ease-out, box-shadow 0.22s ease, border-color 0.22s ease;
      box-shadow:
        0 5px 0 var(--slab),
        0 14px 28px rgba(0, 0, 0, 0.68),
        0 0 22px rgba(255, 30, 66, 0.16),
        inset 0 1px 0 rgba(255, 210, 220, 0.26);
    }

    .panel-3d.active-glow {
      border-color: var(--border-hi);
      background: linear-gradient(180deg, #651124 0%, #24040b 100%);
      box-shadow:
        0 5px 0 #3f0713,
        0 16px 34px rgba(255, 30, 66, 0.34),
        0 0 26px rgba(255, 105, 130, 0.28),
        inset 0 1.5px 0 rgba(255, 224, 232, 0.42);
    }

    .panel-3d.interactive { cursor: pointer; }
    .panel-3d.interactive:active {
      transform: translateY(4px) scale(0.985) !important;
      box-shadow: 0 1px 0 var(--slab), 0 6px 14px rgba(0, 0, 0, 0.6);
    }

    .top-bar {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 10px;
    }

    .brand {
      font-size: 24px;
      font-weight: 800;
      letter-spacing: 2px;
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
      border-radius: 12px;
      color: var(--accent-glow);
      font-size: 18px;
      flex-shrink: 0;
    }

    .two-type-grid {
      display: grid;
      grid-template-columns: 1fr 1fr;
      gap: 10px;
    }

    .type-btn {
      display: flex;
      align-items: center;
      gap: 9px;
      padding: 11px;
      text-align: left;
      color: var(--text);
    }

    .type-icon {
      width: 28px;
      height: 28px;
      border-radius: 8px;
      display: grid;
      place-items: center;
      background: rgba(255, 30, 66, 0.16);
      border: 1px solid rgba(255, 138, 160, 0.35);
      font-size: 14px;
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

    .type-btn.active-glow .type-sub { color: var(--accent-glow); }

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
      border-radius: 8px;
      color: var(--muted);
      font-family: var(--font-mono);
      font-size: 10px;
      font-weight: 700;
      padding: 6px;
      cursor: pointer;
    }

    .seg-btn.active {
      background: linear-gradient(180deg, rgba(255, 30, 66, 0.38), rgba(145, 10, 32, 0.65));
      border-color: var(--border-hi);
      color: #fff;
      box-shadow: 0 0 12px rgba(255, 30, 66, 0.35);
    }

    /* 3D Gyroscope Orbital Stage + Glossy Crimson Dome */
    .stage-3d {
      position: relative;
      height: 236px;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      transform-style: preserve-3d;
      perspective: 900px;
    }

    .ground-shadow {
      position: absolute;
      bottom: 14px;
      width: 170px;
      height: 28px;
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
      width: 210px;
      height: 210px;
      border: 3px dashed rgba(255, 86, 117, 0.62);
      box-shadow: 0 0 24px rgba(255, 30, 66, 0.28);
      animation: spinZ 12s linear infinite;
    }

    .gyro-tilt-1 {
      width: 220px;
      height: 220px;
      border: 2px solid rgba(255, 150, 170, 0.45);
      transform: rotateX(68deg) rotateY(16deg);
      animation: orbitTiltA 7s linear infinite;
    }

    .gyro-tilt-2 {
      width: 192px;
      height: 192px;
      border: 2px solid rgba(255, 50, 88, 0.55);
      transform: rotateX(-64deg) rotateY(28deg);
      animation: orbitTiltB 9s linear infinite;
    }

    .stage-3d.is-busy .gyro-outer { animation-duration: 2s; border-color: #ff99ab; }
    .stage-3d.is-verified .gyro-outer { border-color: #ff7e95; box-shadow: 0 0 38px rgba(255, 30, 66, 0.65); }

    @keyframes spinZ { from { transform: rotateZ(0deg); } to { transform: rotateZ(360deg); } }
    @keyframes orbitTiltA { from { transform: rotateX(68deg) rotateY(16deg) rotateZ(0deg); } to { transform: rotateX(68deg) rotateY(16deg) rotateZ(360deg); } }
    @keyframes orbitTiltB { from { transform: rotateX(-64deg) rotateY(28deg) rotateZ(360deg); } to { transform: rotateX(-64deg) rotateY(28deg) rotateZ(0deg); } }

    .dome-pedestal {
      position: absolute;
      width: 156px;
      height: 156px;
      border-radius: 50%;
      background: linear-gradient(180deg, #560b1a 0%, #170206 100%);
      transform: translateY(8px) translateZ(-12px);
      box-shadow: 0 18px 34px rgba(0, 0, 0, 0.85);
      border: 1.5px solid #2b040c;
    }

    .connect-dome {
      position: relative;
      width: 152px;
      height: 152px;
      border-radius: 50%;
      border: 3px solid var(--border-hi);
      background:
        radial-gradient(circle at 36% 24%, rgba(255, 224, 232, 0.42) 0%, transparent 38%),
        radial-gradient(circle at 42% 35%, #8d132b 0%, #4d0917 48%, #210308 82%, #0e0103 100%);
      box-shadow:
        0 9px 0 #34050e,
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
        0 9px 0 #590414,
        0 0 54px rgba(255, 36, 74, 0.78),
        inset 0 -10px 20px rgba(0, 0, 0, 0.5),
        inset 0 4px 12px rgba(255, 255, 255, 0.45);
    }

    .connect-dome:active {
      transform: translateY(6px) translateZ(6px) scale(0.95);
      box-shadow: 0 3px 0 #34050e, 0 8px 18px rgba(255, 24, 62, 0.35);
    }

    .dome-shield { font-size: 28px; filter: drop-shadow(0 2px 8px rgba(255, 90, 120, 0.7)); }
    .dome-label { font-size: 14.5px; font-weight: 800; letter-spacing: 0.9px; }
    .dome-sub { font-family: var(--font-mono); font-size: 8.5px; letter-spacing: 0.8px; color: #ffd3dc; }

    .status-detail {
      font-size: 12px;
      text-align: center;
      color: var(--muted);
      padding: 0 10px;
    }

    /* Telemetry 4-Column Bar matching Android DURATION | UPLOAD | DOWNLOAD | USED */
    .telemetry-grid {
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 4px;
      text-align: center;
    }

    .metric-cell { border-right: 1px solid rgba(255, 105, 130, 0.24); padding: 2px 4px; }
    .metric-cell:last-child { border-right: none; }
    .metric-val { font-family: var(--font-mono); font-size: 11.5px; font-weight: 600; color: var(--text); }
    .metric-lbl { font-family: var(--font-mono); font-size: 8.5px; letter-spacing: 0.7px; color: var(--accent-glow); margin-top: 3px; }

    .card-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 8px; gap: 8px; }
    .card-title { font-size: 13px; font-weight: 800; letter-spacing: 0.8px; }
    .mono-small { font-family: var(--font-mono); font-size: 10px; color: var(--accent-glow); }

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

    .btn-ghost.active {
      background: rgba(255, 30, 66, 0.28);
      border-color: var(--border-hi);
      color: #fff;
    }

    .search-box, .input-box {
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

    .search-box:focus, .input-box:focus { border-color: var(--border-hi); }

    .filter-row {
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 6px;
    }

    .server-list { display: flex; flex-direction: column; gap: 8px; }
    .server-row { display: flex; justify-content: space-between; align-items: center; gap: 10px; padding: 10px 11px; }
    .server-left { display: flex; align-items: center; gap: 9px; min-width: 0; flex: 1; }
    .flag { font-size: 20px; flex-shrink: 0; }
    .srv-name { font-size: 13px; font-weight: 700; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .srv-meta { font-family: var(--font-mono); font-size: 9.5px; color: var(--muted); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
    .srv-rtt { font-family: var(--font-mono); font-size: 10.5px; font-weight: 700; text-align: right; flex-shrink: 0; }
    .srv-rtt.ok { color: var(--accent-glow); }
    .srv-rtt.off { color: var(--muted); }

    .rot-chips { display: flex; flex-wrap: wrap; gap: 6px; margin-top: 8px; }
    .rot-chip {
      background: rgba(12, 1, 4, 0.8);
      border: 1px solid rgba(255, 105, 130, 0.28);
      border-radius: 9px;
      padding: 6px 11px;
      font-family: var(--font-mono);
      font-size: 10.5px;
      color: var(--muted);
      cursor: pointer;
    }
    .rot-chip.active {
      background: rgba(255, 30, 66, 0.30);
      border-color: var(--border-hi);
      color: #fff;
      font-weight: 700;
    }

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

    .log-row {
      display: flex;
      gap: 8px;
      background: rgba(11, 1, 4, 0.78);
      border-radius: 8px;
      padding: 7px 9px;
      font-family: var(--font-mono);
      font-size: 10.5px;
      margin-top: 6px;
    }

    /* 5-Tab 3D Bottom Nav Matching Android APK: Logs | Info | Dashboard | Servers | More */
    .bottom-dock {
      position: fixed;
      bottom: 8px;
      left: 50%;
      transform: translateX(-50%);
      width: calc(100% - 24px);
      max-width: 446px;
      z-index: 20;
      padding: 6px;
      display: grid;
      grid-template-columns: repeat(5, 1fr);
      gap: 4px;
    }

    .nav-item {
      background: transparent;
      border: 1px solid transparent;
      border-radius: 12px;
      padding: 6px 2px;
      color: var(--muted);
      font-family: var(--font-sans);
      font-size: 9.5px;
      font-weight: 700;
      display: flex;
      flex-direction: column;
      align-items: center;
      gap: 2px;
      cursor: pointer;
    }

    .nav-item.active {
      background: rgba(255, 30, 66, 0.24);
      border-color: rgba(255, 138, 160, 0.82);
      color: var(--text);
    }

    .nav-icon { font-size: 15px; }
    .hidden { display: none !important; }
  </style>
</head>
<body data-theme="crimson">
  <canvas id="scene3d"></canvas>

  <main class="app-shell">
    <!-- DASHBOARD TAB -->
    <section id="viewDashboard" style="display:flex;flex-direction:column;gap:12px;">
      <header class="top-bar">
        <div>
          <div class="brand">ULTRA VPN</div>
          <div class="status-line" id="headerStatus">DISCONNECTED • Tor Onion</div>
        </div>
        <button class="panel-3d interactive icon-btn-3d" id="openSettingsQuick" title="Settings" type="button">⚙</button>
      </header>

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

      <!-- ACTIVE TYPE SUB-STRIP -->
      <div class="panel-3d submode-strip" id="publicSubStrip">
        <button class="seg-btn active" data-pubmode="TOR" type="button">TOR</button>
        <button class="seg-btn" data-pubmode="WIREGUARD" type="button">WIREGUARD</button>
        <button class="seg-btn" data-pubmode="FASTEST" type="button">FASTEST</button>
      </div>
      <div class="panel-3d submode-strip interactive hidden" id="privateSubStrip">
        <span class="mono-small" id="privateStripLabel" style="flex:1;color:var(--text);">PRIVATE .OVPN POOL: 10 ACTIVE OF 10</span>
        <span class="mono-small" style="font-weight:700;">PICK .OVPN →</span>
      </div>

      <!-- 3D CONNECT DOME -->
      <div class="stage-3d" id="stage3d">
        <div class="ground-shadow"></div>
        <div class="gyro-ring gyro-outer"></div>
        <div class="gyro-ring gyro-tilt-1"></div>
        <div class="gyro-ring gyro-tilt-2"></div>
        <div class="dome-pedestal"></div>
        <button class="connect-dome" id="connectDome" type="button">
          <span class="dome-shield">🛡</span>
          <span class="dome-label" id="domeLabel">CONNECT</span>
          <span class="dome-sub" id="domeSub">TAP TO CONNECT</span>
        </button>
      </div>
      <div class="status-detail" id="statusDetailText">Select Public Service or Private Server and tap Connect.</div>

      <!-- 4-COLUMN TELEMETRY BAR: DURATION | UPLOAD | DOWNLOAD | USED -->
      <div class="panel-3d">
        <div class="telemetry-grid">
          <div class="metric-cell">
            <div class="metric-val" id="mDuration">00:00:00</div>
            <div class="metric-lbl">DURATION</div>
          </div>
          <div class="metric-cell">
            <div class="metric-val" id="mUpload">0 B/s</div>
            <div class="metric-lbl">UPLOAD</div>
          </div>
          <div class="metric-cell">
            <div class="metric-val" id="mDownload">0 B/s</div>
            <div class="metric-lbl">DOWNLOAD</div>
          </div>
          <div class="metric-cell">
            <div class="metric-val" id="mUsed">0 MB</div>
            <div class="metric-lbl">USED</div>
          </div>
        </div>
      </div>

      <!-- SELECTED SERVER & LOCATION -->
      <div class="panel-3d interactive" id="selectedServerCard">
        <div class="card-head" style="margin-bottom:0;">
          <div style="display:flex;align-items:center;gap:10px;min-width:0;flex:1;">
            <span class="flag" id="selFlag">⚡</span>
            <div style="min-width:0;">
              <div class="mono-small">SELECTED SERVER &amp; LOCATION</div>
              <div class="srv-name" id="selName">Tor Auto Circuit</div>
              <div class="srv-meta" id="selLoc">Multi-Hop Onion, Global Auto</div>
            </div>
          </div>
          <span class="mono-small" style="font-weight:700;">CHANGE ⇄</span>
        </div>
      </div>

      <!-- PUBLIC IP VERIFICATION -->
      <div class="panel-3d">
        <div class="card-head">
          <span class="card-title">PUBLIC IP VERIFICATION</span>
          <button class="btn-ghost" id="btnCheckIp" type="button">↻ CHECK IP</button>
        </div>
        <div class="ip-row hi"><span class="k">Current Public IP</span><span class="v" id="ipCurrent">Tap CHECK IP</span></div>
        <div class="ip-row"><span class="k">Original IP (Before VPN)</span><span class="v" id="ipOriginal">Pending check</span></div>
        <div class="ip-row"><span class="k">New VPN IP (After VPN)</span><span class="v" id="ipNewVpn">Connect to assign</span></div>
      </div>

      <!-- IP ROTATION STATUS (with Auto switch + 5s..Unlimited chips) -->
      <div class="panel-3d">
        <div class="card-head">
          <div style="min-width:0;flex:1;">
            <div class="card-title">IP ROTATION STATUS</div>
            <div class="mono-small" id="rotStatusLine">Auto OFF • Interval Unlimited</div>
          </div>
          <button class="btn-3d" id="btnRotatePreview" type="button">ROTATE NOW</button>
        </div>
        <div class="setting-row" style="border-bottom:none;padding:2px 0;">
          <div>
            <div class="setting-title">Auto IP Rotation</div>
            <div class="setting-sub" id="rotSubHint">Unlimited selected — holds IP until manual rotation</div>
          </div>
          <div class="switch" id="dashAutoRotSwitch"></div>
        </div>
        <div class="rot-chips" id="rotIntervalChips"></div>
      </div>
    </section>

    <!-- LOGS TAB -->
    <section id="viewLogs" class="hidden" style="display:flex;flex-direction:column;gap:10px;">
      <div class="card-head">
        <div class="card-title" style="font-size:18px;">TUNNEL ENGINE LOGS</div>
        <button class="btn-ghost" id="btnClearLogs" type="button">CLEAR</button>
      </div>
      <div class="panel-3d" id="logsListContainer">
        <div class="srv-meta">No logs recorded yet.</div>
      </div>
    </section>

    <!-- INFO TAB -->
    <section id="viewInfo" class="hidden" style="display:flex;flex-direction:column;gap:10px;">
      <div class="card-title" style="font-size:18px;">TUNNEL DIAGNOSTICS &amp; IP INFO</div>
      <div class="panel-3d">
        <div class="ip-row hi"><span class="k">Tunnel State</span><span class="v" id="infoState">DISCONNECTED</span></div>
        <div class="ip-row"><span class="k">Active Engine</span><span class="v" id="infoEngine">Tor Onion</span></div>
        <div class="ip-row"><span class="k">Preferred Protocol</span><span class="v" id="infoPrefProto">Auto</span></div>
        <div class="ip-row"><span class="k">Kill Switch</span><span class="v" id="infoKillSwitch">Strict (setBlocking)</span></div>
        <div class="ip-row"><span class="k">IPv6 Handling</span><span class="v" id="infoIpv6">Block IPv6 Leaks</span></div>
        <div class="ip-row"><span class="k">Custom DNS</span><span class="v" id="infoDns">1.1.1.1</span></div>
      </div>
      <div class="panel-3d">
        <div class="card-head">
          <span class="card-title">LIVE IP &amp; DNS VERIFICATION</span>
          <button class="btn-3d" id="btnInfoVerify" type="button">Verify</button>
        </div>
        <div id="infoVerifyBody">
          <div class="srv-meta" style="white-space:normal;">Tap Verify to query real DNS resolution and HTTPS public IP telemetry.</div>
        </div>
      </div>
    </section>

    <!-- SERVERS TAB -->
    <section id="viewServers" class="hidden" style="display:flex;flex-direction:column;gap:10px;">
      <div class="card-head">
        <div>
          <div class="card-title" style="font-size:18px;">SERVER SELECTION</div>
          <div class="mono-small" id="serversSummary">Tor Auto Circuit (Global Auto)</div>
        </div>
        <button class="btn-3d" id="btnProbeAll" type="button">REFRESH</button>
      </div>

      <input type="search" class="search-box" id="serverSearch" placeholder="Search country, city, endpoint, or .ovpn..." />

      <div class="filter-row">
        <button class="btn-ghost active" data-sfilter="ALL" type="button">All</button>
        <button class="btn-ghost" data-sfilter="TOR" type="button">Tor</button>
        <button class="btn-ghost" data-sfilter="WIREGUARD" type="button">WireGuard</button>
        <button class="btn-ghost" data-sfilter="OPENVPN" type="button">.ovpn</button>
      </div>

      <div id="serversListPane" class="server-list"></div>
    </section>

    <!-- MORE TAB -->
    <section id="viewMore" class="hidden" style="display:flex;flex-direction:column;gap:10px;">
      <div class="card-title" style="font-size:18px;">WIREGUARD TOOLS &amp; WORKER API</div>
      <div class="panel-3d">
        <div class="card-title" style="margin-bottom:6px;">ADD WIREGUARD SERVER</div>
        <div class="srv-meta" style="white-space:normal;">Import real WireGuard .conf files, scan WireGuard QR codes, or sync Cloudflare Worker nodes in the native Android APK.</div>
      </div>
      <div class="panel-3d">
        <div class="card-title" style="margin-bottom:6px;color:var(--accent-glow);">ULTRA VPN v3.0.0</div>
        <div class="srv-meta" style="white-space:normal;line-height:1.5;">
          • OpenVPN 3 Native Engine (Private .ovpn failover)<br />
          • WireGuard GoBackend Kernel-Grade UDP Tunnel<br />
          • Tor Onion Network + Local tun2socks Bridge<br />
          • Android Keystore AES-256-GCM Credentials
        </div>
      </div>
    </section>

    <!-- SETTINGS VIEW (Top-Right Gear Icon) -->
    <section id="viewSettings" class="hidden" style="display:flex;flex-direction:column;gap:10px;">
      <div style="display:flex;align-items:center;gap:10px;">
        <button class="panel-3d interactive icon-btn-3d" id="btnSettingsBack" type="button">←</button>
        <div class="card-title" style="font-size:18px;">ULTRA VPN SETTINGS</div>
      </div>

      <!-- 1. GENERAL SETTINGS -->
      <div class="panel-3d">
        <div class="card-title" style="color:var(--accent-glow);margin-bottom:8px;">GENERAL SETTINGS</div>
        <div class="mono-small" style="margin-bottom:6px;">App Theme (Red 3D)</div>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-bottom:10px;">
          <button class="btn-ghost active" data-theme-choice="crimson" type="button">Crimson 3D</button>
          <button class="btn-ghost" data-theme-choice="obsidian" type="button">Obsidian Red 3D</button>
        </div>
        <div class="mono-small" style="margin-bottom:6px;">Language</div>
        <div style="display:grid;grid-template-columns:repeat(3,1fr);gap:8px;margin-bottom:8px;">
          <button class="btn-ghost active" data-lang="en" type="button">English</button>
          <button class="btn-ghost" data-lang="hi" type="button">Hindi</button>
          <button class="btn-ghost" data-lang="es" type="button">Spanish</button>
        </div>
        <div class="setting-row">
          <div><div class="setting-title">Startup Auto Connect</div><div class="setting-sub">Automatically connect VPN on app launch</div></div>
          <div class="switch" data-setting="autoConnectOnLaunch"></div>
        </div>
        <div class="setting-row">
          <div><div class="setting-title">Notifications</div><div class="setting-sub">Show tunnel state &amp; rotation alerts</div></div>
          <div class="switch on" data-setting="notificationsEnabled"></div>
        </div>
        <div class="setting-row">
          <div><div class="setting-title">Haptic Feedback</div><div class="setting-sub">Tactile vibration on 3D controls</div></div>
          <div class="switch on" data-setting="haptics"></div>
        </div>
        <div class="setting-row">
          <div><div class="setting-title">3D Wave &amp; Ring Animations</div><div class="setting-sub">Animated crimson energy rings</div></div>
          <div class="switch on" data-setting="animations"></div>
        </div>
      </div>

      <!-- 2. VPN SETTINGS -->
      <div class="panel-3d">
        <div class="card-title" style="color:var(--accent-glow);margin-bottom:8px;">VPN SETTINGS</div>
        <div class="mono-small" style="margin-bottom:6px;">VPN Protocol Selection</div>
        <div style="display:grid;grid-template-columns:repeat(4,1fr);gap:6px;margin-bottom:8px;">
          <button class="btn-ghost active" data-proto="AUTO" type="button">Auto</button>
          <button class="btn-ghost" data-proto="WIREGUARD" type="button">WireGuard</button>
          <button class="btn-ghost" data-proto="OPENVPN" type="button">OpenVPN</button>
          <button class="btn-ghost" data-proto="TOR" type="button">Tor</button>
        </div>
        <div class="setting-row">
          <div><div class="setting-title">Auto Reconnect</div><div class="setting-sub">Reconnect automatically if tunnel drops</div></div>
          <div class="switch" data-setting="autoReconnect"></div>
        </div>
        <div class="setting-row">
          <div><div class="setting-title">Kill Switch (Builder.setBlocking)</div><div class="setting-sub">Block non-VPN sockets while active</div></div>
          <div class="switch on" data-setting="killSwitch"></div>
        </div>
        <div class="mono-small" style="margin:8px 0 6px;">IPv6 Handling</div>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-bottom:10px;">
          <button class="btn-ghost active" data-ipv6="BLOCK_LEAKS" type="button">Block IPv6 Leaks</button>
          <button class="btn-ghost" data-ipv6="DUAL_STACK" type="button">Dual-Stack</button>
        </div>
        <div class="mono-small" style="margin-bottom:6px;">DNS Settings</div>
        <div style="display:flex;gap:8px;margin-bottom:10px;">
          <input class="input-box" id="dnsInput" value="1.1.1.1" />
          <button class="btn-3d" id="btnApplyDns" type="button">Apply</button>
        </div>
        <div class="mono-small" style="margin-bottom:6px;">Connection Timeout</div>
        <div style="display:grid;grid-template-columns:repeat(4,1fr);gap:6px;">
          <button class="btn-ghost" data-timeout="15" type="button">15s</button>
          <button class="btn-ghost active" data-timeout="30" type="button">30s</button>
          <button class="btn-ghost" data-timeout="45" type="button">45s</button>
          <button class="btn-ghost" data-timeout="60" type="button">60s</button>
        </div>
      </div>

      <!-- 3. IP ROTATION SETTINGS -->
      <div class="panel-3d">
        <div class="card-title" style="color:var(--accent-glow);margin-bottom:8px;">IP ROTATION SETTINGS</div>
        <div class="setting-row">
          <div><div class="setting-title">Enable Automatic IP Rotation</div><div class="setting-sub">Rotate nodes on selected timer while connected</div></div>
          <div class="switch" data-setting="autoRotate"></div>
        </div>
        <div class="mono-small" style="margin-top:8px;">Rotation Interval</div>
        <div class="rot-chips" id="settingsRotChips"></div>
      </div>

      <!-- 4. BACKGROUND SETTINGS -->
      <div class="panel-3d">
        <div class="card-title" style="color:var(--accent-glow);margin-bottom:8px;">BACKGROUND SETTINGS</div>
        <div class="setting-row">
          <div><div class="setting-title">Continue VPN While Screen Is Off</div><div class="setting-sub">Foreground service keeps tunnel alive</div></div>
          <div class="switch on" data-setting="bgService"></div>
        </div>
        <div class="setting-row">
          <div><div class="setting-title">Persistent VPN Notification</div><div class="setting-sub">Required Android status notification</div></div>
          <div class="switch on" data-setting="persistentNotif"></div>
        </div>
        <div class="setting-row">
          <div><div class="setting-title">Reconnect After Network Changes</div><div class="setting-sub">Re-verify &amp; recover on Wi-Fi / Mobile switch</div></div>
          <div class="switch on" data-setting="netChange"></div>
        </div>
        <div class="setting-row">
          <div><div class="setting-title">Start VPN After Device Reboot</div><div class="setting-sub">BOOT_COMPLETED receiver auto-connect</div></div>
          <div class="switch" data-setting="startOnBoot"></div>
        </div>
      </div>
    </section>
  </main>

  <!-- 5-TAB 3D BOTTOM NAVIGATION MATCHING ANDROID APK -->
  <nav class="panel-3d bottom-dock" id="bottomNavBar">
    <button class="nav-item" data-tab="logs" type="button"><span class="nav-icon">☰</span>Logs</button>
    <button class="nav-item" data-tab="info" type="button"><span class="nav-icon">ⓘ</span>Info</button>
    <button class="nav-item active" data-tab="dashboard" type="button"><span class="nav-icon">🛡</span>Dashboard</button>
    <button class="nav-item" data-tab="servers" type="button"><span class="nav-icon">🌐</span>Servers</button>
    <button class="nav-item" data-tab="more" type="button"><span class="nav-icon">⋯</span>More</button>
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
      showSettings: false,
      category: 'PUBLIC',
      publicMode: 'TOR',
      serverFilter: 'ALL',
      selectedTorId: 'tor_open_auto',
      torNodes: BOOT.torNodes.slice(),
      ovpnProfiles: BOOT.ovpnProfiles.map((p) => ({ ...p, selected: true, reachable: null, latencyMs: -1 })),
      rotationSec: 0, // Default Unlimited
      theme: 'crimson',
      language: 'en',
      protocol: 'AUTO',
      ipv6: 'BLOCK_LEAKS',
      customDns: '1.1.1.1',
      timeoutSec: 30,
      probing: false,
      probeVerified: false,
      sessionStartMs: null,
      wavePulse: 0,
      logs: [{ t: new Date().toTimeString().slice(0, 8), lvl: 'INFO', src: 'SYSTEM', msg: 'ULTRA VPN initialized (' + BOOT.ovpnProfiles.length + ' .ovpn profiles).' }],
      settings: {
        autoConnectOnLaunch: false,
        notificationsEnabled: true,
        haptics: true,
        animations: true,
        autoReconnect: false,
        killSwitch: true,
        autoRotate: false,
        bgService: true,
        persistentNotif: true,
        netChange: true,
        startOnBoot: false
      }
    };

    try {
      const saved = JSON.parse(localStorage.getItem('ultra_vpn_synced_v1') || '{}');
      if (saved.category === 'PUBLIC' || saved.category === 'PRIVATE') state.category = saved.category;
      if (saved.publicMode) state.publicMode = saved.publicMode;
      if (saved.selectedTorId) state.selectedTorId = saved.selectedTorId;
      if (typeof saved.rotationSec === 'number') state.rotationSec = saved.rotationSec;
      if (saved.theme) state.theme = saved.theme;
      if (saved.language) state.language = saved.language;
      if (saved.protocol) state.protocol = saved.protocol;
      if (saved.ipv6) state.ipv6 = saved.ipv6;
      if (saved.customDns) state.customDns = saved.customDns;
      if (saved.timeoutSec) state.timeoutSec = saved.timeoutSec;
      if (saved.settings) state.settings = { ...state.settings, ...saved.settings };
    } catch {}

    function savePrefs() {
      try {
        localStorage.setItem('ultra_vpn_synced_v1', JSON.stringify({
          category: state.category,
          publicMode: state.publicMode,
          selectedTorId: state.selectedTorId,
          rotationSec: state.rotationSec,
          theme: state.theme,
          language: state.language,
          protocol: state.protocol,
          ipv6: state.ipv6,
          customDns: state.customDns,
          timeoutSec: state.timeoutSec,
          settings: state.settings
        }));
      } catch {}
    }

    function pushLog(lvl, src, msg) {
      state.logs.unshift({ t: new Date().toTimeString().slice(0, 8), lvl, src, msg });
      if (state.logs.length > 80) state.logs.pop();
    }

    (function init3dCanvas() {
      const canvas = document.getElementById('scene3d');
      const ctx = canvas.getContext('2d');
      let w = 0, h = 0, zOffset = 0;
      const particles = Array.from({ length: 44 }, () => ({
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

        const grad = ctx.createRadialGradient(cx, h * 0.38, 10, cx, h * 0.38, Math.max(w, h) * 0.72);
        grad.addColorStop(0, state.probeVerified ? 'rgba(255, 42, 82, 0.34)' : 'rgba(255, 25, 60, 0.22)');
        grad.addColorStop(0.55, 'rgba(90, 5, 22, 0.14)');
        grad.addColorStop(1, 'rgba(0, 0, 0, 0)');
        ctx.fillStyle = grad;
        ctx.fillRect(0, 0, w, h);

        if (state.settings.animations) zOffset = (zOffset + 1.4 * activeBoost) % 60;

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

        for (const p of particles) {
          if (state.settings.animations) {
            p.z -= 2.4 * activeBoost;
            if (p.z < 40) {
              p.z = 1150;
              p.x = (Math.random() - 0.5) * 1800;
              p.y = (Math.random() - 0.5) * 900;
            }
          }
          const scale = 280 / p.z;
          const sx = cx + p.x * scale;
          const sy = horizon + p.y * scale;
          const r = Math.max(0.8, 3.0 * scale);
          ctx.fillStyle = 'rgba(255, 115, 140, ' + Math.min(0.8, scale * 0.7).toFixed(2) + ')';
          ctx.beginPath();
          ctx.arc(sx, sy, r, 0, Math.PI * 2);
          ctx.fill();
        }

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

    function selectedOvpnList() {
      return state.ovpnProfiles.filter((p) => p.selected);
    }

    function currentTorNode() {
      return state.torNodes.find((n) => n.id === state.selectedTorId) || state.torNodes[0];
    }

    function rotLabelFor(sec) {
      return ROT_OPTIONS.find((o) => o.s === sec)?.l || (sec <= 0 ? 'Unlimited' : sec + 's');
    }

    function renderChipRow(containerId) {
      const wrap = document.getElementById(containerId);
      wrap.innerHTML = '';
      for (const opt of ROT_OPTIONS) {
        const btn = document.createElement('button');
        btn.type = 'button';
        btn.className = 'rot-chip' + (state.rotationSec === opt.s ? ' active' : '');
        btn.textContent = opt.l;
        btn.onclick = () => {
          state.rotationSec = opt.s;
          pushLog('INFO', 'ROTATION', 'Interval changed to ' + opt.l);
          savePrefs();
          renderAll();
        };
        wrap.appendChild(btn);
      }
    }

    function renderAll() {
      document.body.dataset.theme = state.theme;

      document.getElementById('viewDashboard').classList.toggle('hidden', state.showSettings || state.tab !== 'dashboard');
      document.getElementById('viewLogs').classList.toggle('hidden', state.showSettings || state.tab !== 'logs');
      document.getElementById('viewInfo').classList.toggle('hidden', state.showSettings || state.tab !== 'info');
      document.getElementById('viewServers').classList.toggle('hidden', state.showSettings || state.tab !== 'servers');
      document.getElementById('viewMore').classList.toggle('hidden', state.showSettings || state.tab !== 'more');
      document.getElementById('viewSettings').classList.toggle('hidden', !state.showSettings);
      document.getElementById('bottomNavBar').classList.toggle('hidden', state.showSettings);

      document.querySelectorAll('.nav-item').forEach((el) => {
        el.classList.toggle('active', el.dataset.tab === state.tab);
      });

      const isPub = state.category === 'PUBLIC';
      document.getElementById('btnTypePublic').classList.toggle('active-glow', isPub);
      document.getElementById('btnTypePrivate').classList.toggle('active-glow', !isPub);
      document.getElementById('publicSubStrip').classList.toggle('hidden', !isPub);
      document.getElementById('privateSubStrip').classList.toggle('hidden', isPub);

      const selOvpn = selectedOvpnList();
      document.getElementById('pubBtnSub').textContent = 'Tor (' + state.torNodes.length + ') • WG (0)';
      document.getElementById('privBtnSub').textContent = selOvpn.length + ' / ' + state.ovpnProfiles.length + ' .ovpn';
      document.getElementById('privateStripLabel').textContent = 'PRIVATE .OVPN POOL: ' + selOvpn.length + ' ACTIVE OF ' + state.ovpnProfiles.length;

      document.querySelectorAll('[data-pubmode]').forEach((b) => {
        b.classList.toggle('active', b.dataset.pubmode === state.publicMode);
      });

      const tor = currentTorNode();
      const engineName = !isPub ? 'OpenVPN' : (state.publicMode === 'WIREGUARD' ? 'WireGuard' : 'Tor Onion');
      document.getElementById('headerStatus').textContent = (state.probeVerified ? 'VERIFIED' : 'DISCONNECTED') + ' • ' + engineName;
      document.getElementById('infoState').textContent = state.probeVerified ? 'PROBE_VERIFIED' : 'DISCONNECTED';
      document.getElementById('infoEngine').textContent = engineName;
      document.getElementById('infoPrefProto').textContent = state.protocol;
      document.getElementById('infoKillSwitch').textContent = state.settings.killSwitch ? 'Strict (setBlocking)' : 'Standard';
      document.getElementById('infoIpv6').textContent = state.ipv6 === 'BLOCK_LEAKS' ? 'Block IPv6 Leaks' : 'Dual-Stack';
      document.getElementById('infoDns').textContent = state.customDns;
      document.getElementById('dnsInput').value = state.customDns;

      if (isPub) {
        if (state.publicMode === 'WIREGUARD') {
          document.getElementById('selFlag').textContent = '🛡';
          document.getElementById('selName').textContent = 'No WireGuard .conf imported';
          document.getElementById('selLoc').textContent = 'Import .conf or QR in More tab (APK)';
        } else {
          document.getElementById('selFlag').textContent = FLAG_MAP[tor.countryCode] || '🌐';
          document.getElementById('selName').textContent = tor.name;
          document.getElementById('selLoc').textContent = tor.city + ', ' + tor.countryName;
        }
      } else {
        const first = selOvpn[0];
        document.getElementById('selFlag').textContent = first ? (FLAG_MAP[first.countryCode] || '🌐') : '🔒';
        document.getElementById('selName').textContent = first ? first.name : 'No .ovpn selected (' + selOvpn.length + ')';
        document.getElementById('selLoc').textContent = first ? (first.proto + ' ' + first.remoteHost + ':' + first.remotePort) : 'Select profile in Servers';
      }
      document.getElementById('serversSummary').textContent = document.getElementById('selName').textContent + ' (' + document.getElementById('selLoc').textContent + ')';

      const stage = document.getElementById('stage3d');
      stage.classList.toggle('is-busy', state.probing);
      stage.classList.toggle('is-verified', state.probeVerified && !state.probing);
      document.getElementById('domeLabel').textContent = state.probing ? 'CONNECTING' : (state.probeVerified ? 'VERIFIED' : 'CONNECT');
      document.getElementById('domeSub').textContent = state.probing ? 'PLEASE WAIT' : (state.probeVerified ? 'TAP TO RE-CHECK' : 'TAP TO CONNECT');

      const rLbl = rotLabelFor(state.rotationSec);
      document.getElementById('rotStatusLine').textContent = (state.settings.autoRotate ? 'Auto ON' : 'Auto OFF') + ' • Interval ' + rLbl + (state.rotationSec === 0 ? ' • No Auto Switch' : '');
      document.getElementById('rotSubHint').textContent = state.rotationSec === 0
        ? 'Unlimited selected — holds IP until manual rotation'
        : 'Tap an interval below to change rotation timer';

      document.getElementById('dashAutoRotSwitch').classList.toggle('on', Boolean(state.settings.autoRotate));
      renderChipRow('rotIntervalChips');
      renderChipRow('settingsRotChips');

      document.querySelectorAll('.switch[data-setting]').forEach((sw) => {
        sw.classList.toggle('on', Boolean(state.settings[sw.dataset.setting]));
      });
      document.querySelectorAll('[data-theme-choice]').forEach((b) => b.classList.toggle('active', b.dataset.themeChoice === state.theme));
      document.querySelectorAll('[data-lang]').forEach((b) => b.classList.toggle('active', b.dataset.lang === state.language));
      document.querySelectorAll('[data-proto]').forEach((b) => b.classList.toggle('active', b.dataset.proto === state.protocol));
      document.querySelectorAll('[data-ipv6]').forEach((b) => b.classList.toggle('active', b.dataset.ipv6 === state.ipv6));
      document.querySelectorAll('[data-timeout]').forEach((b) => b.classList.toggle('active', Number(b.dataset.timeout) === state.timeoutSec));
      document.querySelectorAll('[data-sfilter]').forEach((b) => b.classList.toggle('active', b.dataset.sfilter === state.serverFilter));

      renderLogs();
      renderServers();
    }

    function renderLogs() {
      const box = document.getElementById('logsListContainer');
      if (state.logs.length === 0) {
        box.innerHTML = '<div class="srv-meta">No logs recorded yet.</div>';
        return;
      }
      box.innerHTML = state.logs.map((l) =>
        '<div class="log-row">' +
          '<span style="color:var(--muted);">' + escapeHtml(l.t) + '</span>' +
          '<span style="color:var(--accent-glow);">[' + escapeHtml(l.lvl) + ']</span>' +
          '<span style="color:var(--text);flex:1;">' + escapeHtml(l.src + ': ' + l.msg) + '</span>' +
        '</div>'
      ).join('');
    }

    function renderServers() {
      const q = (document.getElementById('serverSearch').value || '').trim().toLowerCase();
      const pane = document.getElementById('serversListPane');
      pane.innerHTML = '';

      if (state.serverFilter === 'ALL' || state.serverFilter === 'WIREGUARD') {
        const wg = document.createElement('div');
        wg.className = 'panel-3d';
        wg.innerHTML = '<div class="card-title" style="color:var(--accent-glow);">WIREGUARD NODES (0)</div>' +
          '<div class="srv-meta" style="margin-top:4px;white-space:normal;">No WireGuard server configured. Add a real .conf, scan QR, or sync Cloudflare Worker in the More tab.</div>';
        pane.appendChild(wg);
      }

      if (state.serverFilter === 'ALL' || state.serverFilter === 'TOR') {
        for (const node of state.torNodes) {
          if (q && !(node.name + node.countryName + node.countryCode + node.city).toLowerCase().includes(q)) continue;
          const row = document.createElement('div');
          const active = state.category === 'PUBLIC' && node.id === state.selectedTorId;
          row.className = 'panel-3d interactive server-row' + (active ? ' active-glow' : '');
          const rttTxt = node.latencyMs > 0 ? node.latencyMs + ' ms' : 'TOR CIRCUIT';
          row.innerHTML =
            '<div class="server-left">' +
              '<span class="flag">' + (FLAG_MAP[node.countryCode] || '🌐') + '</span>' +
              '<div style="min-width:0;">' +
                '<div class="srv-name">' + escapeHtml(node.name) + '</div>' +
                '<div class="srv-meta">' + escapeHtml(node.city + ', ' + node.countryName + ' • TOR ONION') + '</div>' +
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
          pane.appendChild(row);
        }
      }

      if (state.serverFilter === 'ALL' || state.serverFilter === 'OPENVPN') {
        const hdr = document.createElement('div');
        hdr.className = 'panel-3d';
        hdr.innerHTML = '<div class="card-head" style="margin-bottom:8px;"><span class="card-title">OPENVPN PROFILES (.OVPN)</span><span class="mono-small">' + selectedOvpnList().length + ' / ' + state.ovpnProfiles.length + ' selected</span></div>' +
          '<div style="display:flex;gap:8px;"><button class="btn-ghost" id="btnAllOvpnDyn" style="flex:1;" type="button">SELECT ALL</button><button class="btn-ghost" id="btnClrOvpnDyn" style="flex:1;" type="button">CLEAR</button></div>';
        pane.appendChild(hdr);
        hdr.querySelector('#btnAllOvpnDyn').onclick = () => { state.ovpnProfiles.forEach((p) => { p.selected = true; }); state.category = 'PRIVATE'; renderAll(); };
        hdr.querySelector('#btnClrOvpnDyn').onclick = () => { state.ovpnProfiles.forEach((p) => { p.selected = false; }); renderAll(); };

        for (const prof of state.ovpnProfiles) {
          if (q && !(prof.name + prof.fileName + prof.remoteHost + prof.countryCode).toLowerCase().includes(q)) continue;
          const row = document.createElement('div');
          row.className = 'panel-3d interactive server-row' + (prof.selected ? ' active-glow' : '');
          const rttLabel = prof.reachable === true ? (prof.latencyMs + ' ms') : (prof.reachable === false ? (prof.error || 'OFFLINE') : 'UNPROBED');
          row.innerHTML =
            '<div class="server-left">' +
              '<span style="font-size:16px;color:var(--accent-glow);">' + (prof.selected ? '☑' : '☐') + '</span>' +
              '<span class="flag">' + (FLAG_MAP[prof.countryCode] || '🌐') + '</span>' +
              '<div style="min-width:0;">' +
                '<div class="srv-name">' + escapeHtml(prof.name) + '</div>' +
                '<div class="srv-meta">' + escapeHtml(prof.proto + ' ' + prof.remoteHost + ':' + prof.remotePort + ' • ' + prof.cipher) + '</div>' +
              '</div>' +
            '</div>' +
            '<div class="srv-rtt ' + (prof.reachable ? 'ok' : 'off') + '">' + escapeHtml(rttLabel) + '</div>';
          row.onclick = () => {
            prof.selected = !prof.selected;
            state.category = 'PRIVATE';
            savePrefs();
            renderAll();
          };
          pane.appendChild(row);
        }
      }
    }

    function escapeHtml(s) {
      return String(s).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
    }

    async function verifyPublicIp() {
      const curEl = document.getElementById('ipCurrent');
      const orgEl = document.getElementById('ipOriginal');
      curEl.textContent = 'Checking...';
      try {
        const res = await fetch('/api/verify-ip');
        const data = await res.json();
        curEl.textContent = data.ip + (data.country ? ' (' + data.country + ')' : '');
        if (orgEl.textContent === 'Pending check' && data.ip && data.ip !== 'Unavailable') {
          orgEl.textContent = data.ip;
        }
        document.getElementById('infoVerifyBody').innerHTML =
          '<div class="ip-row hi"><span class="k">Public IP</span><span class="v">' + escapeHtml(data.ip) + '</span></div>' +
          '<div class="ip-row"><span class="k">Country</span><span class="v">' + escapeHtml(data.country + ' (' + data.countryCode + ')') + '</span></div>' +
          '<div class="ip-row"><span class="k">DNS Status</span><span class="v">' + (data.dnsResolved ? 'Resolved (' + data.dnsLatencyMs + ' ms)' : 'Failed') + '</span></div>';
        pushLog('OK', 'VERIFY', 'IP=' + data.ip + ' • DNS=' + data.dnsLatencyMs + 'ms');
      } catch {
        curEl.textContent = 'Check failed';
        pushLog('ERR', 'VERIFY', 'IP check failed');
      }
      renderLogs();
    }

    async function probeTorAndOvpn() {
      state.probing = true;
      state.wavePulse = 1;
      document.getElementById('statusDetailText').textContent = 'Probing live Tor directory authorities and .ovpn endpoints...';
      renderAll();
      try {
        const [torRes, ovpnRes] = await Promise.all([
          fetch('/api/probe-tor').then((r) => r.json()),
          fetch('/api/probe-ovpn').then((r) => r.json()),
        ]);
        if (Array.isArray(torRes.nodes)) state.torNodes = torRes.nodes;
        if (Array.isArray(ovpnRes.profiles)) {
          const prevSel = new Map(state.ovpnProfiles.map((p) => [p.id, p.selected]));
          state.ovpnProfiles = ovpnRes.profiles.map((p) => ({
            ...p,
            selected: prevSel.has(p.id) ? prevSel.get(p.id) : true,
          }));
        }
        const reachOvpn = state.ovpnProfiles.filter((p) => p.selected && p.reachable);
        state.probeVerified = state.category === 'PUBLIC' ? torRes.reachableCount > 0 : reachOvpn.length > 0;
        if (!state.sessionStartMs) state.sessionStartMs = Date.now();
        document.getElementById('statusDetailText').textContent = state.category === 'PUBLIC'
          ? ('Verified ' + torRes.reachableCount + '/' + torRes.totalAnchors + ' Tor authorities (' + torRes.medianLatencyMs + ' ms). Install APK for Android VpnService TUN.')
          : ('Reachable ' + reachOvpn.length + '/' + selectedOvpnList().length + ' .ovpn hosts. Install APK for OpenVPN TUN.');
        pushLog('OK', 'PROBE', document.getElementById('statusDetailText').textContent);
      } catch {
        document.getElementById('statusDetailText').textContent = 'Probe error.';
        pushLog('ERR', 'PROBE', 'Server probe failed');
      } finally {
        state.probing = false;
        renderAll();
      }
    }

    setInterval(() => {
      if (!state.sessionStartMs) return;
      const s = Math.floor((Date.now() - state.sessionStartMs) / 1000);
      const hh = String(Math.floor(s / 3600)).padStart(2, '0');
      const mm = String(Math.floor((s % 3600) / 60)).padStart(2, '0');
      const ss = String(s % 60).padStart(2, '0');
      document.getElementById('mDuration').textContent = hh + ':' + mm + ':' + ss;
    }, 1000);

    document.querySelectorAll('.nav-item').forEach((btn) => {
      btn.onclick = () => { state.tab = btn.dataset.tab; state.showSettings = false; renderAll(); };
    });
    document.getElementById('openSettingsQuick').onclick = () => { state.showSettings = true; renderAll(); };
    document.getElementById('btnSettingsBack').onclick = () => { state.showSettings = false; renderAll(); };
    document.getElementById('selectedServerCard').onclick = () => { state.tab = 'servers'; renderAll(); };
    document.getElementById('privateSubStrip').onclick = () => { state.tab = 'servers'; renderAll(); };

    const setCat = (cat) => {
      state.category = cat;
      state.wavePulse = 1;
      pushLog('INFO', 'MODE', 'Switched server category to ' + cat);
      savePrefs();
      renderAll();
    };
    document.getElementById('btnTypePublic').onclick = () => setCat('PUBLIC');
    document.getElementById('btnTypePrivate').onclick = () => setCat('PRIVATE');

    document.querySelectorAll('[data-pubmode]').forEach((b) => {
      b.onclick = () => { state.publicMode = b.dataset.pubmode; savePrefs(); renderAll(); };
    });

    document.getElementById('connectDome').onclick = async () => {
      if (state.probing) return;
      await Promise.all([probeTorAndOvpn(), verifyPublicIp()]);
    };
    document.getElementById('btnCheckIp').onclick = verifyPublicIp;
    document.getElementById('btnInfoVerify').onclick = verifyPublicIp;
    document.getElementById('btnProbeAll').onclick = probeTorAndOvpn;
    document.getElementById('btnClearLogs').onclick = () => { state.logs = []; renderLogs(); };
    document.getElementById('serverSearch').oninput = renderServers;

    document.getElementById('dashAutoRotSwitch').onclick = () => {
      state.settings.autoRotate = !state.settings.autoRotate;
      pushLog('INFO', 'ROTATION', 'Auto IP Rotation ' + (state.settings.autoRotate ? 'enabled' : 'disabled'));
      savePrefs();
      renderAll();
    };

    document.getElementById('btnRotatePreview').onclick = () => {
      state.wavePulse = 1;
      if (state.category === 'PUBLIC') {
        const idx = state.torNodes.findIndex((n) => n.id === state.selectedTorId);
        const next = state.torNodes[(idx + 1) % state.torNodes.length];
        state.selectedTorId = next.id;
        pushLog('OK', 'ROTATION', 'Switched Tor exit preference -> ' + next.name);
      } else {
        if (state.ovpnProfiles.length > 1) {
          const first = state.ovpnProfiles.shift();
          state.ovpnProfiles.push(first);
        }
        pushLog('OK', 'ROTATION', 'Cycled .ovpn failover order');
      }
      savePrefs();
      renderAll();
    };

    document.querySelectorAll('[data-sfilter]').forEach((b) => {
      b.onclick = () => { state.serverFilter = b.dataset.sfilter; renderAll(); };
    });
    document.querySelectorAll('[data-theme-choice]').forEach((b) => {
      b.onclick = () => { state.theme = b.dataset.themeChoice; savePrefs(); renderAll(); };
    });
    document.querySelectorAll('[data-lang]').forEach((b) => {
      b.onclick = () => { state.language = b.dataset.lang; savePrefs(); renderAll(); };
    });
    document.querySelectorAll('[data-proto]').forEach((b) => {
      b.onclick = () => { state.protocol = b.dataset.proto; savePrefs(); renderAll(); };
    });
    document.querySelectorAll('[data-ipv6]').forEach((b) => {
      b.onclick = () => { state.ipv6 = b.dataset.ipv6; savePrefs(); renderAll(); };
    });
    document.querySelectorAll('[data-timeout]').forEach((b) => {
      b.onclick = () => { state.timeoutSec = Number(b.dataset.timeout); savePrefs(); renderAll(); };
    });
    document.getElementById('btnApplyDns').onclick = () => {
      state.customDns = document.getElementById('dnsInput').value.trim() || '1.1.1.1';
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
