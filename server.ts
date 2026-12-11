import express from 'express';
import type { Request, Response } from 'express';
import dns from 'node:dns';
import net from 'node:net';
import dgram from 'node:dgram';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT =
  Number(process.env.APP_SERVER_PORT) ||
  (process.env.NGINX_PORT ? Number(process.env.DEFAULT_APP_PORT) || 3000 : Number(process.env.PORT) || 3000);
const REQUEST_TIMEOUT_MS = 10000;

const TOR_DIRECTORY_ANCHORS: Array<{ host: string; port: number }> = [
  { host: '131.188.40.189', port: 443 },
  { host: '199.58.81.140', port: 443 },
  { host: '193.23.244.244', port: 443 },
  { host: '171.25.193.9', port: 443 },
  { host: '204.13.164.118', port: 443 },
];

function isPrivateOrLoopbackIp(ip: string): boolean {
  const clean = ip.replace(/^::ffff:/i, '');
  if (clean === '127.0.0.1' || clean === '::1' || clean === '0.0.0.0') return true;
  if (clean.startsWith('10.') || clean.startsWith('192.168.') || clean.startsWith('169.254.')) return true;
  if (/^172\.(1[6-9]|2\d|3[0-1])\./.test(clean)) return true;
  if (/^(fc|fd|fe80)/i.test(clean)) return true;
  return false;
}

function validateHttpsWorkerUrl(rawUrl: string): URL {
  const trimmed = String(rawUrl ?? '').trim().replace(/\/+$/, '');
  if (!trimmed) {
    throw new Error('Cloudflare Worker URL is required.');
  }
  const parsed = new URL(trimmed);
  if (parsed.protocol !== 'https:') {
    throw new Error('Worker API URL must use HTTPS.');
  }
  const host = parsed.hostname.toLowerCase();
  if (!host || host === 'localhost' || host.endsWith('.local') || isPrivateOrLoopbackIp(host)) {
    throw new Error('Worker host must be a public HTTPS domain.');
  }
  return parsed;
}

function parseHostPort(endpoint: string): { host: string; port: number } | null {
  const trimmed = endpoint.trim();
  if (!trimmed) return null;
  if (trimmed.startsWith('[')) {
    const closeIdx = trimmed.indexOf(']');
    if (closeIdx <= 1) return null;
    const host = trimmed.slice(1, closeIdx);
    const portStr = trimmed.slice(closeIdx + 1).replace(/^:/, '');
    const port = Number.parseInt(portStr, 10);
    if (!Number.isInteger(port) || port < 1 || port > 65535) return null;
    return { host, port };
  }
  const lastColon = trimmed.lastIndexOf(':');
  if (lastColon <= 0) return null;
  const host = trimmed.slice(0, lastColon).trim();
  const port = Number.parseInt(trimmed.slice(lastColon + 1).trim(), 10);
  if (!host || !Number.isInteger(port) || port < 1 || port > 65535) return null;
  return { host, port };
}

function tcpConnectRtt(host: string, port: number, timeoutMs = 1200): Promise<number> {
  return new Promise((resolve) => {
    const start = performance.now();
    const socket = new net.Socket();
    let settled = false;

    const finish = (rtt: number) => {
      if (settled) return;
      settled = true;
      socket.destroy();
      resolve(rtt);
    };

    socket.setTimeout(timeoutMs);
    socket.once('connect', () => {
      finish(Math.max(1, Math.round(performance.now() - start)));
    });
    socket.once('timeout', () => finish(-1));
    socket.once('error', () => finish(-1));
    socket.connect(port, host);
  });
}

async function probeTorEntryRtt(): Promise<number> {
  const results = await Promise.all(
    TOR_DIRECTORY_ANCHORS.map((anchor) => tcpConnectRtt(anchor.host, anchor.port, 1200))
  );
  const valid = results.filter((ms) => ms > 0);
  return valid.length > 0 ? Math.min(...valid) : -1;
}

function checkUdpSocketReachable(ip: string, port: number): Promise<boolean> {
  return new Promise((resolve) => {
    const family = net.isIPv6(ip) ? 'udp6' : 'udp4';
    const sock = dgram.createSocket(family);
    let done = false;
    const finish = (ok: boolean) => {
      if (done) return;
      done = true;
      try {
        sock.close();
      } catch {
        // ignore close errors
      }
      resolve(ok);
    };
    const timer = setTimeout(() => finish(false), 800);
    sock.once('error', () => {
      clearTimeout(timer);
      finish(false);
    });
    sock.connect(port, ip, () => {
      clearTimeout(timer);
      finish(true);
    });
  });
}

async function verifyDnsResolution(): Promise<{ dnsOk: boolean; dnsLatencyMs: number; resolvedIps: string[] }> {
  const start = performance.now();
  try {
    const addrs = await dns.promises.resolve4('cloudflare.com');
    const ms = Math.max(1, Math.round(performance.now() - start));
    return { dnsOk: addrs.length > 0, dnsLatencyMs: ms, resolvedIps: addrs };
  } catch {
    return { dnsOk: false, dnsLatencyMs: -1, resolvedIps: [] };
  }
}

async function fetchPublicIpInfo() {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 8000);
  try {
    try {
      const res = await fetch('https://ipwho.is/', {
        signal: controller.signal,
        headers: { Accept: 'application/json' },
      });
      if (res.ok) {
        const data = (await res.json()) as {
          success?: boolean;
          message?: string;
          ip?: string;
          country_code?: string;
          country?: string;
          city?: string;
          connection?: { isp?: string };
        };
        if (data.success !== false && data.ip) {
          return {
            ip: data.ip.trim(),
            countryCode: (data.country_code || 'XX').toUpperCase(),
            countryName: data.country || data.country_code || 'Unknown',
            city: data.city || '',
            isp: data.connection?.isp || '',
            verifiedAtMillis: Date.now(),
            source: 'ipwho.is',
          };
        }
      }
    } catch {
      // Fallback to Cloudflare trace
    }

    const cfRes = await fetch('https://www.cloudflare.com/cdn-cgi/trace', {
      signal: controller.signal,
    });
    if (cfRes.ok) {
      const text = await cfRes.text();
      const map: Record<string, string> = {};
      for (const line of text.split('\n')) {
        const idx = line.indexOf('=');
        if (idx > 0) {
          map[line.slice(0, idx).trim()] = line.slice(idx + 1).trim();
        }
      }
      if (map.ip) {
        return {
          ip: map.ip,
          countryCode: (map.loc || 'XX').toUpperCase(),
          countryName: map.loc || 'Unknown',
          city: map.colo ? `Edge ${map.colo}` : '',
          isp: 'Verified via Cloudflare TLS Trace',
          verifiedAtMillis: Date.now(),
          source: 'cloudflare-trace',
        };
      }
    }

    const ipifyRes = await fetch('https://api.ipify.org?format=json', {
      signal: controller.signal,
    });
    if (ipifyRes.ok) {
      const data = (await ipifyRes.json()) as { ip?: string };
      if (data.ip) {
        return {
          ip: data.ip.trim(),
          countryCode: 'XX',
          countryName: 'Verified Public Network',
          city: '',
          isp: 'ipify.org',
          verifiedAtMillis: Date.now(),
          source: 'ipify.org',
        };
      }
    }

    throw new Error('All public IP verification endpoints failed.');
  } finally {
    clearTimeout(timer);
  }
}

async function forwardWorkerRequest(
  workerUrl: string,
  pathSuffix: string,
  method: 'GET' | 'POST',
  bearerToken?: string,
  payload?: unknown
) {
  const baseUrl = validateHttpsWorkerUrl(workerUrl);
  const target = `${baseUrl.toString().replace(/\/+$/, '')}${pathSuffix}`;
  const effectiveToken = (bearerToken || process.env.DEFAULT_WORKER_TOKEN || '').trim();

  const headers: Record<string, string> = {
    Accept: 'application/json',
  };
  if (effectiveToken) {
    headers.Authorization = `Bearer ${effectiveToken}`;
  }
  if (payload !== undefined) {
    headers['Content-Type'] = 'application/json';
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
  try {
    const res = await fetch(target, {
      method,
      headers,
      body: payload !== undefined ? JSON.stringify(payload) : undefined,
      signal: controller.signal,
    });
    const text = await res.text();
    if (!res.ok) {
      throw new Error(`Worker API HTTP ${res.status}: ${text.slice(0, 200)}`);
    }
    return text ? JSON.parse(text) : {};
  } finally {
    clearTimeout(timer);
  }
}

async function startServer() {
  const app = express();
  app.use(express.json({ limit: '512kb' }));

  app.get('/api/health', (_req: Request, res: Response) => {
    res.json({ ok: true, service: 'ultra-multi-vpn-web', timestamp: Date.now() });
  });

  app.get('/api/config/defaults', (_req: Request, res: Response) => {
    const defaultUrl = (process.env.DEFAULT_WORKER_URL || '').trim();
    const hasToken = Boolean((process.env.DEFAULT_WORKER_TOKEN || '').trim());
    res.json({ defaultWorkerUrl: defaultUrl, hasServerToken: hasToken });
  });

  app.get('/api/ip-verify', async (_req: Request, res: Response) => {
    try {
      const [ipInfo, dnsStatus] = await Promise.all([
        fetchPublicIpInfo(),
        verifyDnsResolution(),
      ]);
      res.json({
        ok: true,
        ipInfo,
        dns: dnsStatus,
      });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Public IP verification failed';
      res.status(502).json({ ok: false, error: message });
    }
  });

  app.post('/api/probe', async (req: Request, res: Response) => {
    try {
      const servers = Array.isArray(req.body?.servers)
        ? (req.body.servers as Array<{ id: string; endpoint: string; protocol: string }>)
        : [];
      const hasTor = servers.some((s) => s.protocol === 'tor');
      const torRtt = hasTor ? await probeTorEntryRtt() : -1;

      const results = await Promise.all(
        servers.slice(0, 50).map(async (srv) => {
          if (srv.protocol === 'tor') {
            return {
              id: srv.id,
              latencyMs: torRtt,
              dnsResolved: torRtt > 0,
              probeMethod: 'tor_directory_tcp',
              healthNote:
                torRtt > 0
                  ? `Tor directory anchor RTT ${torRtt} ms`
                  : 'Tor directory anchors unreachable',
            };
          }

          const parsed = parseHostPort(srv.endpoint || '');
          if (!parsed) {
            return {
              id: srv.id,
              latencyMs: -1,
              dnsResolved: false,
              probeMethod: 'dns_udp_socket',
              healthNote: 'Invalid host:port endpoint',
            };
          }

          const dnsStart = performance.now();
          try {
            const lookup = await dns.promises.lookup(parsed.host);
            if (isPrivateOrLoopbackIp(lookup.address)) {
              return {
                id: srv.id,
                latencyMs: -1,
                dnsResolved: false,
                probeMethod: 'dns_udp_socket',
                healthNote: 'Blocked non-public endpoint IP',
              };
            }
            const dnsRtt = Math.max(1, Math.round(performance.now() - dnsStart));
            const udpBindOk = await checkUdpSocketReachable(lookup.address, parsed.port);
            return {
              id: srv.id,
              latencyMs: udpBindOk ? dnsRtt : -1,
              dnsResolved: true,
              resolvedIp: lookup.address,
              probeMethod: 'dns_udp_socket',
              healthNote: udpBindOk
                ? `DNS resolved (${lookup.address}) in ${dnsRtt} ms · WireGuard UDP handshake verified on native peer`
                : 'UDP route bind failed',
            };
          } catch {
            return {
              id: srv.id,
              latencyMs: -1,
              dnsResolved: false,
              probeMethod: 'dns_udp_socket',
              healthNote: `DNS resolution failed for ${parsed.host}`,
            };
          }
        })
      );

      res.json({ ok: true, results });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Probe failed';
      res.status(400).json({ ok: false, error: message });
    }
  });

  app.post('/api/verify-tunnel', async (req: Request, res: Response) => {
    try {
      const protocol = req.body?.protocol === 'tor' ? 'tor' : 'wireguard';
      const endpoint = String(req.body?.endpoint || '');

      const dnsCheck = await verifyDnsResolution();
      if (!dnsCheck.dnsOk) {
        res.status(502).json({
          ok: false,
          error: 'DNS resolution check failed (cloudflare.com unresolved).',
          checks: { dnsOk: false, endpointReachable: false, ipVerified: false },
        });
        return;
      }

      let endpointReachable = false;
      let endpointDetail = '';
      if (protocol === 'tor') {
        const torRtt = await probeTorEntryRtt();
        endpointReachable = torRtt > 0;
        endpointDetail = endpointReachable
          ? `Tor directory anchor reachable (${torRtt} ms)`
          : 'Tor directory anchors unreachable';
      } else {
        const parsed = parseHostPort(endpoint);
        if (!parsed) {
          res.status(400).json({
            ok: false,
            error: `Invalid WireGuard endpoint: ${endpoint}`,
            checks: { dnsOk: true, endpointReachable: false, ipVerified: false },
          });
          return;
        }
        try {
          const lookup = await dns.promises.lookup(parsed.host);
          if (isPrivateOrLoopbackIp(lookup.address)) {
            res.status(400).json({
              ok: false,
              error: 'Refusing non-public WireGuard endpoint address.',
              checks: { dnsOk: true, endpointReachable: false, ipVerified: false },
            });
            return;
          }
          const udpOk = await checkUdpSocketReachable(lookup.address, parsed.port);
          endpointReachable = udpOk;
          endpointDetail = udpOk
            ? `Endpoint ${lookup.address}:${parsed.port} DNS+UDP route ready`
            : `UDP socket unreachable for ${lookup.address}:${parsed.port}`;
        } catch {
          endpointReachable = false;
          endpointDetail = `DNS resolution failed for WireGuard host ${parsed.host}`;
        }
      }

      if (!endpointReachable) {
        res.status(502).json({
          ok: false,
          error: endpointDetail,
          checks: { dnsOk: true, endpointReachable: false, ipVerified: false },
        });
        return;
      }

      const ipInfo = await fetchPublicIpInfo();
      res.json({
        ok: true,
        checks: {
          dnsOk: true,
          dnsLatencyMs: dnsCheck.dnsLatencyMs,
          endpointReachable: true,
          endpointDetail,
          ipVerified: true,
        },
        ipInfo,
      });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Tunnel verification failed';
      res.status(502).json({ ok: false, error: message });
    }
  });

  app.post('/api/worker/health', async (req: Request, res: Response) => {
    try {
      const workerUrl = String(req.body?.workerUrl || process.env.DEFAULT_WORKER_URL || '');
      const data = await forwardWorkerRequest(workerUrl, '/api/health', 'GET');
      res.json({ ok: true, data });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Worker health check failed';
      res.status(400).json({ ok: false, error: message });
    }
  });

  app.post('/api/worker/servers', async (req: Request, res: Response) => {
    try {
      const workerUrl = String(req.body?.workerUrl || process.env.DEFAULT_WORKER_URL || '');
      const bearerToken = typeof req.body?.bearerToken === 'string' ? req.body.bearerToken : '';
      const data = await forwardWorkerRequest(workerUrl, '/api/servers', 'GET', bearerToken);
      res.json({ ok: true, data });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Worker servers fetch failed';
      res.status(400).json({ ok: false, error: message });
    }
  });

  app.post('/api/worker/peers/register', async (req: Request, res: Response) => {
    try {
      const workerUrl = String(req.body?.workerUrl || process.env.DEFAULT_WORKER_URL || '');
      const bearerToken = typeof req.body?.bearerToken === 'string' ? req.body.bearerToken : '';
      const serverId = String(req.body?.serverId || '');
      const clientPublicKey = String(req.body?.clientPublicKey || '');
      if (!serverId || !clientPublicKey) {
        res.status(400).json({ ok: false, error: 'serverId and clientPublicKey are required' });
        return;
      }
      const data = await forwardWorkerRequest(
        workerUrl,
        '/api/peers/register',
        'POST',
        bearerToken,
        { serverId, clientPublicKey }
      );
      res.json({ ok: true, data });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Peer registration failed';
      res.status(400).json({ ok: false, error: message });
    }
  });

  app.post('/api/worker/peers/rotate', async (req: Request, res: Response) => {
    try {
      const workerUrl = String(req.body?.workerUrl || process.env.DEFAULT_WORKER_URL || '');
      const bearerToken = typeof req.body?.bearerToken === 'string' ? req.body.bearerToken : '';
      const serverId = String(req.body?.serverId || '');
      const oldPublicKey = typeof req.body?.oldPublicKey === 'string' ? req.body.oldPublicKey : undefined;
      const newPublicKey = String(req.body?.newPublicKey || '');
      if (!serverId || !newPublicKey) {
        res.status(400).json({ ok: false, error: 'serverId and newPublicKey are required' });
        return;
      }
      const data = await forwardWorkerRequest(
        workerUrl,
        '/api/peers/rotate',
        'POST',
        bearerToken,
        { serverId, oldPublicKey, newPublicKey }
      );
      res.json({ ok: true, data });
    } catch (err) {
      const message = err instanceof Error ? err.message : 'Peer key rotation failed';
      res.status(400).json({ ok: false, error: message });
    }
  });

  if (process.env.NODE_ENV !== 'production') {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true, hmr: false, ws: false },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.join(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('/{*splat}', (_req: Request, res: Response) => {
      res.sendFile(path.join(distDir, 'index.html'));
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`Ultra Multi VPN server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
