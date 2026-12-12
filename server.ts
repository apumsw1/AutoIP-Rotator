import express from 'express';
import fs from 'node:fs/promises';
import path from 'node:path';
import net from 'node:net';
import dns from 'node:dns/promises';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = 3000;
const HOST = '0.0.0.0';
const CONFIG_DIR = path.resolve(__dirname, 'config');

interface ParsedOvpnSummary {
  id: string;
  name: string;
  fileName: string;
  countryCode: string;
  countryName: string;
  remoteHost: string;
  remotePort: number;
  proto: string;
  cipher: string;
  auth: string;
  requiresAuth: boolean;
  hasCaCert: boolean;
  hasClientCert: boolean;
  hasClientKey: boolean;
  hasTlsAuth: boolean;
  certExpiredWarning: string | null;
  parseError: string | null;
  unsupportedDirectives: string[];
  rawConfig: string;
  isBundled: boolean;
}

const KNOWN_DIRECTIVES = new Set([
  'client', 'tls-client', 'dev', 'dev-type', 'proto', 'remote',
  'resolv-retry', 'nobind', 'persist-key', 'persist-tun', 'auth-user-pass',
  'verb', 'mute', 'cipher', 'data-ciphers', 'data-ciphers-fallback', 'auth',
  'fast-io', 'pull', 'route-delay', 'redirect-gateway', 'route', 'route-nopull',
  'dhcp-option', 'keepalive', 'ping', 'ping-restart', 'ping-exit', 'tun-mtu',
  'mssfix', 'fragment', 'comp-lzo', 'compress', 'allow-compression',
  'remote-cert-tls', 'ns-cert-type', 'verify-x509-name', 'key-direction',
  'reneg-sec', 'hand-window', 'connect-timeout', 'setenv', 'push-peer-info',
  'explicit-exit-notify', 'auth-nocache', 'float', 'sndbuf', 'rcvbuf',
  'txqueuelen', 'script-security', 'mute-replay-warnings',
]);

const REGION_DISPLAY = new Intl.DisplayNames(['en'], { type: 'region' });

function countryNameFromCode(code: string): string {
  const clean = code.trim().toUpperCase();
  if (clean === 'AUTO') return 'Global Auto';
  if (clean === 'UK') return 'United Kingdom';
  if (!/^[A-Z]{2}$/.test(clean)) return clean || 'Global';
  try {
    return REGION_DISPLAY.of(clean) || clean;
  } catch {
    return clean;
  }
}

function detectCountryCode(fileName: string): string {
  const match = fileName
    .toLowerCase()
    .match(/(?:^|[-_])(ca|de|fr|uk|gb|us|nl|sg|jp|ch|se|pl|au|in)\d*(?:[-_.]|$)/);
  const code = match?.[1]?.toUpperCase();
  if (code === 'UK') return 'GB';
  return code || 'XX';
}

function checkCertificateExpiry(label: string, pem: string): string | null {
  if (!pem.includes('BEGIN CERTIFICATE')) return null;
  try {
    const cert = new crypto.X509Certificate(pem);
    const now = Date.now();
    const notAfter = new Date(cert.validTo).getTime();
    const notBefore = new Date(cert.validFrom).getTime();
    if (!Number.isNaN(notAfter) && now > notAfter) {
      return `${label} certificate expired on ${cert.validTo}`;
    }
    if (!Number.isNaN(notBefore) && now < notBefore) {
      return `${label} certificate not valid until ${cert.validFrom}`;
    }
    return null;
  } catch {
    return `${label} certificate could not be parsed`;
  }
}

function parseOvpnContent(fileName: string, rawConfig: string): ParsedOvpnSummary {
  const trimmed = rawConfig.trim();
  const id = `bundled_${fileName}`;
  if (!trimmed) {
    return {
      id,
      name: fileName.replace(/\.ovpn$/i, ''),
      fileName,
      countryCode: 'XX',
      countryName: 'Unknown',
      remoteHost: '',
      remotePort: 0,
      proto: 'TCP',
      cipher: '',
      auth: '',
      requiresAuth: false,
      hasCaCert: false,
      hasClientCert: false,
      hasClientKey: false,
      hasTlsAuth: false,
      certExpiredWarning: null,
      parseError: 'Configuration file is empty.',
      unsupportedDirectives: [],
      rawConfig,
      isBundled: true,
    };
  }

  let remoteHost = '';
  let remotePort = 1194;
  let proto = 'udp';
  let cipher = 'AES-256-GCM';
  let auth = 'SHA256';
  let requiresAuth = false;
  const unsupported = new Set<string>();
  let inBlock: string | null = null;
  const blocks: Record<string, string[]> = {};

  for (const rawLine of trimmed.split(/\r?\n/)) {
    const clean = rawLine.trim();
    if (!clean || clean.startsWith('#') || clean.startsWith(';')) continue;
    if (!inBlock && clean.startsWith('<') && clean.endsWith('>') && !clean.startsWith('</')) {
      inBlock = clean.slice(1, -1).toLowerCase();
      blocks[inBlock] = [];
      continue;
    }
    if (inBlock) {
      if (clean.toLowerCase() === `</${inBlock}>`) {
        inBlock = null;
      } else {
        blocks[inBlock].push(rawLine);
      }
      continue;
    }

    const parts = clean.split(/\s+/);
    const directive = parts[0].toLowerCase();
    if (!KNOWN_DIRECTIVES.has(directive)) {
      unsupported.add(directive);
    }
    switch (directive) {
      case 'remote':
        remoteHost = parts[1] || '';
        remotePort = Number(parts[2]) || 1194;
        if (parts[3]) proto = parts[3].toLowerCase();
        break;
      case 'proto':
        if (parts[1]) proto = parts[1].toLowerCase();
        break;
      case 'cipher':
      case 'data-ciphers':
        if (parts[1]) cipher = parts[1];
        break;
      case 'auth':
        if (parts[1]) auth = parts[1];
        break;
      case 'auth-user-pass':
        requiresAuth = true;
        break;
    }
  }

  const caPem = (blocks['ca'] || []).join('\n');
  const certPem = (blocks['cert'] || []).join('\n');
  const keyPem = (blocks['key'] || []).join('\n');
  const hasCa = caPem.includes('BEGIN CERTIFICATE');
  const hasCert = certPem.includes('BEGIN CERTIFICATE');
  const hasKey = keyPem.includes('BEGIN') && keyPem.includes('PRIVATE KEY');
  const hasTlsAuth = Boolean(blocks['tls-auth'] || blocks['tls-crypt']);

  const certWarning = [
    checkCertificateExpiry('CA', caPem),
    checkCertificateExpiry('Client', certPem),
  ]
    .filter(Boolean)
    .join('; ') || null;

  let parseError: string | null = null;
  if (!remoteHost) parseError = "Missing 'remote' directive.";
  else if (remotePort < 1 || remotePort > 65535) parseError = `Invalid remote port: ${remotePort}`;
  else if (!hasCa && !/\bca\s+/i.test(trimmed)) parseError = 'Missing CA certificate (<ca>).';

  const countryCode = detectCountryCode(fileName);
  const countryName = countryNameFromCode(countryCode);
  const baseLabel = fileName
    .replace(/\.ovpn$/i, '')
    .replace(/^vpnbook-/i, 'Node ')
    .replace(/-/g, ' ')
    .toUpperCase();

  return {
    id,
    name: countryCode !== 'XX' ? `${countryName} · ${baseLabel}` : baseLabel,
    fileName,
    countryCode,
    countryName,
    remoteHost,
    remotePort,
    proto: proto.toUpperCase(),
    cipher,
    auth,
    requiresAuth,
    hasCaCert: hasCa,
    hasClientCert: hasCert,
    hasClientKey: hasKey,
    hasTlsAuth,
    certExpiredWarning: certWarning,
    parseError,
    unsupportedDirectives: Array.from(unsupported),
    rawConfig,
    isBundled: true,
  };
}

function tcpProbe(host: string, port: number, timeoutMs = 2400): Promise<number> {
  return new Promise((resolve) => {
    if (!host || port < 1 || port > 65535) {
      resolve(-1);
      return;
    }
    const start = performance.now();
    const socket = new net.Socket();
    let settled = false;
    const finish = (ms: number) => {
      if (settled) return;
      settled = true;
      socket.destroy();
      resolve(ms);
    };
    socket.setTimeout(timeoutMs);
    socket.once('connect', () => finish(Math.max(1, Math.round(performance.now() - start))));
    socket.once('timeout', () => finish(-1));
    socket.once('error', () => finish(-1));
    socket.connect(port, host);
  });
}

function validateSafeHttpsUrl(rawUrl: string): URL {
  const parsed = new URL(rawUrl.trim());
  if (parsed.protocol !== 'https:') {
    throw new Error('Only HTTPS worker URLs are allowed.');
  }
  const hostname = parsed.hostname.toLowerCase();
  if (
    hostname === 'localhost' ||
    hostname === '127.0.0.1' ||
    hostname === '::1' ||
    hostname.startsWith('10.') ||
    hostname.startsWith('192.168.') ||
    hostname.startsWith('169.254.') ||
    /^172\.(1[6-9]|2\d|3[01])\./.test(hostname)
  ) {
    throw new Error('Private or loopback worker hosts are blocked.');
  }
  return parsed;
}

const TOR_DIRECTORY_ANCHORS = [
  { id: 'tor_open_auto', name: 'Tor Global Onion Circuit (Auto)', countryCode: 'AUTO', countryName: 'Tor Network', host: '128.31.0.34', port: 9101 },
  { id: 'tor_open_de', name: 'Tor Circuit Exit · Germany', countryCode: 'DE', countryName: 'Germany', host: '193.23.244.244', port: 80 },
  { id: 'tor_open_nl', name: 'Tor Circuit Exit · Netherlands', countryCode: 'NL', countryName: 'Netherlands', host: '131.188.40.189', port: 443 },
  { id: 'tor_open_ch', name: 'Tor Circuit Exit · Switzerland', countryCode: 'CH', countryName: 'Switzerland', host: '154.35.175.225', port: 443 },
  { id: 'tor_open_us', name: 'Tor Circuit Exit · United States', countryCode: 'US', countryName: 'United States', host: '171.25.193.9', port: 443 },
  { id: 'tor_open_se', name: 'Tor Circuit Exit · Sweden', countryCode: 'SE', countryName: 'Sweden', host: '199.58.81.140', port: 443 },
];

async function startServer() {
  const app = express();
  app.disable('x-powered-by');
  app.use(express.json({ limit: '512kb' }));

  app.get('/api/health', (_req, res) => {
    res.json({
      ok: true,
      app: 'ULTRA VPN',
      runtime: 'react-express-control-console',
      timestamp: Date.now(),
    });
  });

  // Load ONLY *.ovpn files from ./config (never reads openbook id pass.txt)
  app.get('/api/ovpn/profiles', async (_req, res) => {
    try {
      const entries = await fs.readdir(CONFIG_DIR, { withFileTypes: true }).catch(() => []);
      const ovpnFiles = entries
        .filter((e) => e.isFile() && e.name.toLowerCase().endsWith('.ovpn'))
        .map((e) => e.name)
        .sort();
      const profiles = await Promise.all(
        ovpnFiles.map(async (fileName) => {
          const raw = await fs.readFile(path.join(CONFIG_DIR, fileName), 'utf8');
          return parseOvpnContent(fileName, raw);
        })
      );
      res.json({ profiles });
    } catch (err) {
      res.status(500).json({ error: err instanceof Error ? err.message : 'Failed to read .ovpn profiles' });
    }
  });

  // Probe Tor directory authority anchors
  app.get('/api/tor/anchors', async (_req, res) => {
    const measured = await Promise.all(
      TOR_DIRECTORY_ANCHORS.map(async (node) => ({
        ...node,
        latencyMs: await tcpProbe(node.host, node.port, 2200),
      }))
    );
    res.json({ nodes: measured });
  });

  // Real TCP handshake latency probe / UDP DNS reachability check
  app.post('/api/probe', async (req, res) => {
    const items = Array.isArray(req.body?.endpoints) ? req.body.endpoints : [];
    const limited = items.slice(0, 32);
    const results: Record<string, { latencyMs: number; available: boolean; note: string }> = {};

    await Promise.all(
      limited.map(async (item: { id?: string; host?: string; port?: number; proto?: string }) => {
        const id = String(item?.id || '');
        const host = String(item?.host || '').trim();
        const port = Number(item?.port || 0);
        const proto = String(item?.proto || 'TCP').toUpperCase();
        if (!id || !host || port < 1 || port > 65535) {
          if (id) results[id] = { latencyMs: -1, available: false, note: 'Invalid endpoint' };
          return;
        }
        if (proto.includes('TCP')) {
          const rtt = await tcpProbe(host, port, 2400);
          results[id] = {
            latencyMs: rtt,
            available: rtt > 0,
            note: rtt > 0 ? `TCP ${rtt}ms` : 'Unreachable',
          };
        } else {
          // For UDP / WireGuard, resolve DNS timing only (never claim UDP handshake via TCP!)
          const start = performance.now();
          try {
            await dns.lookup(host);
            const ms = Math.max(1, Math.round(performance.now() - start));
            results[id] = {
              latencyMs: ms,
              available: true,
              note: `DNS resolved (${ms}ms)`,
            };
          } catch {
            results[id] = {
              latencyMs: -1,
              available: false,
              note: 'DNS failed',
            };
          }
        }
      })
    );

    res.json({ results });
  });

  // Real DNS + Public IP telemetry check
  app.get('/api/verify', async (_req, res) => {
    const dnsStart = performance.now();
    let dnsResolved = false;
    let dnsLatencyMs = -1;
    try {
      await dns.resolve4('cloudflare.com');
      dnsResolved = true;
      dnsLatencyMs = Math.max(1, Math.round(performance.now() - dnsStart));
    } catch {
      dnsResolved = false;
    }

    const endpoints = [
      { url: 'https://ipwho.is/', source: 'ipwho.is' },
      { url: 'https://ipinfo.io/json', source: 'ipinfo.io' },
    ];

    for (const ep of endpoints) {
      try {
        const resp = await fetch(ep.url, { signal: AbortSignal.timeout(4500) });
        if (!resp.ok) continue;
        const data = (await resp.json()) as Record<string, unknown>;
        const ip = String(data.ip || '').trim();
        if (!ip) continue;
        res.json({
          ip,
          countryCode: String(data.country_code || data.country || 'XX').toUpperCase().slice(0, 2),
          countryName: String(data.country || countryNameFromCode(String(data.country || 'XX'))),
          city: String(data.city || 'Unknown'),
          isp: String((data.connection as { isp?: string } | undefined)?.isp || data.org || 'Unknown'),
          dnsResolved,
          dnsLatencyMs,
          verifiedAtMillis: Date.now(),
          source: ep.source,
        });
        return;
      } catch {
        // try next fallback endpoint
      }
    }

    res.status(502).json({
      error: dnsResolved
        ? 'DNS resolved, but HTTPS public IP endpoints are unreachable.'
        : 'DNS resolution and HTTPS connectivity failed.',
      dnsResolved,
      dnsLatencyMs,
    });
  });

  // Real WireGuard X25519 keypair generation using Node crypto
  app.post('/api/wireguard/keygen', (_req, res) => {
    try {
      const { publicKey, privateKey } = crypto.generateKeyPairSync('x25519', {
        publicKeyEncoding: { type: 'spki', format: 'der' },
        privateKeyEncoding: { type: 'pkcs8', format: 'der' },
      });
      const rawPub = (publicKey as Buffer).subarray(-32).toString('base64');
      const rawPriv = (privateKey as Buffer).subarray(-32).toString('base64');
      res.json({ publicKey: rawPub, privateKey: rawPriv });
    } catch (err) {
      res.status(500).json({ error: err instanceof Error ? err.message : 'Key generation failed' });
    }
  });

  // Safe HTTPS proxy to user-configured Cloudflare Worker
  app.post('/api/worker/health', async (req, res) => {
    try {
      const base = validateSafeHttpsUrl(String(req.body?.url || ''));
      const target = new URL('/api/health', base);
      const upstream = await fetch(target, { signal: AbortSignal.timeout(5000) });
      const text = await upstream.text();
      res.status(upstream.status).type('application/json').send(text || '{}');
    } catch (err) {
      res.status(400).json({ error: err instanceof Error ? err.message : 'Worker health check failed' });
    }
  });

  app.post('/api/worker/servers', async (req, res) => {
    try {
      const base = validateSafeHttpsUrl(String(req.body?.url || ''));
      const token = String(req.body?.token || '').trim();
      const target = new URL('/api/servers', base);
      const headers: Record<string, string> = {};
      if (token) headers.Authorization = `Bearer ${token}`;
      const upstream = await fetch(target, { headers, signal: AbortSignal.timeout(6000) });
      const text = await upstream.text();
      res.status(upstream.status).type('application/json').send(text || '{}');
    } catch (err) {
      res.status(400).json({ error: err instanceof Error ? err.message : 'Worker sync failed' });
    }
  });

  if (process.env.NODE_ENV !== 'production') {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true, hmr: false },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req, res) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  }

  app.listen(PORT, HOST, () => {
    console.log(`ULTRA VPN server listening on http://${HOST}:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start ULTRA VPN server:', err);
  process.exit(1);
});
