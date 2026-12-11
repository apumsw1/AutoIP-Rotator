import type {
  DnsStatusInfo,
  IpVerificationInfo,
  ProbeHealthResult,
  TunnelVerificationChecks,
  VpnServerProfile,
} from '../types/vpn';
import {
  countryNameFromCode,
  getServerProtocol,
  isOpenSourceTorServer,
} from '../types/vpn';
import { generateWireGuardKeyPair } from '../utils/wireguard';

export function normalizeAndValidateWorkerUrl(rawUrl: string): string {
  const trimmed = rawUrl.trim().replace(/\/+$/, '');
  if (!trimmed) {
    throw new Error('Cloudflare Worker URL is required.');
  }
  const parsed = new URL(trimmed);
  if (parsed.protocol !== 'https:') {
    throw new Error('Worker API URL must use HTTPS.');
  }
  if (!parsed.hostname) {
    throw new Error('Invalid Worker host.');
  }
  return trimmed;
}

export async function fetchDefaultWorkerConfig(): Promise<{
  defaultWorkerUrl: string;
  hasServerToken: boolean;
}> {
  const res = await fetch('/api/config/defaults');
  if (!res.ok) return { defaultWorkerUrl: '', hasServerToken: false };
  return (await res.json()) as { defaultWorkerUrl: string; hasServerToken: boolean };
}

export async function verifyPublicIp(): Promise<{
  ipInfo: IpVerificationInfo;
  dns: DnsStatusInfo;
}> {
  const res = await fetch('/api/ip-verify');
  const body = (await res.json()) as {
    ok: boolean;
    ipInfo?: IpVerificationInfo;
    dns?: DnsStatusInfo;
    error?: string;
  };
  if (!res.ok || !body.ok || !body.ipInfo) {
    throw new Error(body.error || 'Public IP verification failed.');
  }
  return {
    ipInfo: body.ipInfo,
    dns: body.dns || { dnsOk: false, dnsLatencyMs: -1, resolvedIps: [] },
  };
}

export async function probeServerLatencies(
  servers: VpnServerProfile[]
): Promise<Record<string, ProbeHealthResult>> {
  if (servers.length === 0) return {};
  const payload = servers.map((s) => ({
    id: s.id,
    endpoint: s.endpoint,
    protocol: getServerProtocol(s),
  }));
  const res = await fetch('/api/probe', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ servers: payload }),
  });
  const body = (await res.json()) as {
    ok: boolean;
    results?: ProbeHealthResult[];
    error?: string;
  };
  if (!res.ok || !body.ok || !Array.isArray(body.results)) {
    throw new Error(body.error || 'Server latency probe failed.');
  }
  const map: Record<string, ProbeHealthResult> = {};
  for (const item of body.results) {
    map[item.id] = item;
  }
  return map;
}

export async function verifyTunnelConnectivity(server: VpnServerProfile): Promise<{
  checks: TunnelVerificationChecks;
  ipInfo: IpVerificationInfo;
}> {
  const res = await fetch('/api/verify-tunnel', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      protocol: getServerProtocol(server),
      endpoint: server.endpoint,
    }),
  });
  const body = (await res.json()) as {
    ok: boolean;
    checks?: TunnelVerificationChecks;
    ipInfo?: IpVerificationInfo;
    error?: string;
  };
  if (!res.ok || !body.ok || !body.ipInfo || !body.checks) {
    throw new Error(body.error || 'Tunnel connectivity verification failed.');
  }
  return { checks: body.checks, ipInfo: body.ipInfo };
}

export function selectBestServer(
  servers: VpnServerProfile[],
  preferredCountryCode: string,
  failedNodeCooldown: Record<string, number> = {}
): VpnServerProfile | null {
  if (servers.length === 0) return null;
  const now = Date.now();
  const COOLDOWN_MS = 2 * 60 * 1000;

  const normalizedPref = preferredCountryCode.trim().toUpperCase();
  const countryPool =
    !normalizedPref || normalizedPref === 'AUTO'
      ? servers
      : servers.filter((s) => s.countryCode.toUpperCase() === normalizedPref);
  const baseCandidates = countryPool.length > 0 ? countryPool : servers;

  const healthyCandidates = baseCandidates.filter((s) => {
    const failedAt = failedNodeCooldown[s.id];
    return !failedAt || now - failedAt > COOLDOWN_MS;
  });
  const candidates = healthyCandidates.length > 0 ? healthyCandidates : baseCandidates;

  const sorted = [...candidates].sort((a, b) => {
    const aWgHealthy = !isOpenSourceTorServer(a) && a.latencyMs >= 0 ? 0 : 1;
    const bWgHealthy = !isOpenSourceTorServer(b) && b.latencyMs >= 0 ? 0 : 1;
    if (aWgHealthy !== bWgHealthy) return aWgHealthy - bWgHealthy;

    const aScore = a.latencyMs < 0 ? Number.MAX_SAFE_INTEGER / 2 : a.latencyMs + a.loadPercent * 2;
    const bScore = b.latencyMs < 0 ? Number.MAX_SAFE_INTEGER / 2 : b.latencyMs + b.loadPercent * 2;
    if (aScore !== bScore) return aScore - bScore;

    const aAuto = a.countryCode.toUpperCase() === 'AUTO' ? 0 : 1;
    const bAuto = b.countryCode.toUpperCase() === 'AUTO' ? 0 : 1;
    if (aAuto !== bAuto) return aAuto - bAuto;

    if (a.favorite !== b.favorite) return a.favorite ? -1 : 1;
    return a.loadPercent - b.loadPercent;
  });

  return sorted[0] ?? null;
}

interface RawWorkerServer {
  id?: string;
  name?: string;
  countryCode?: string;
  countryName?: string;
  city?: string;
  endpoint?: string;
  publicKey?: string;
  serverPublicKey?: string;
  clientPrivateKey?: string;
  clientAddress?: string;
  presharedKey?: string;
  dns?: string;
  allowedIps?: string;
  mtu?: number;
  persistentKeepalive?: number;
  latencyMs?: number;
  loadPercent?: number;
}

export async function fetchWorkerServers(
  workerUrl: string,
  bearerToken: string,
  userId: string
): Promise<VpnServerProfile[]> {
  const cleanBase = normalizeAndValidateWorkerUrl(workerUrl);
  const res = await fetch('/api/worker/servers', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ workerUrl: cleanBase, bearerToken }),
  });
  const body = (await res.json()) as {
    ok: boolean;
    data?: { servers?: RawWorkerServer[] };
    error?: string;
  };
  if (!res.ok || !body.ok) {
    throw new Error(body.error || 'Worker sync failed.');
  }

  const rawList = Array.isArray(body.data?.servers) ? body.data.servers : [];
  const results: VpnServerProfile[] = [];

  for (let i = 0; i < rawList.length; i++) {
    const item = rawList[i];
    const endpoint = String(item.endpoint || '').trim();
    const publicKey = String(item.publicKey || item.serverPublicKey || '').trim();
    if (!endpoint || !publicKey) continue;

    const countryCode = String(item.countryCode || 'US')
      .trim()
      .toUpperCase()
      .slice(0, 2);
    const countryName = String(item.countryName || '').trim() || countryNameFromCode(countryCode);
    const rawId = String(item.id || `${countryCode.toLowerCase()}_${i + 1}`);
    const serverId = rawId.replace(/[^a-zA-Z0-9_-]/g, '_');

    let clientPrivateKey = String(item.clientPrivateKey || '').trim();
    let clientAddress = String(item.clientAddress || '').trim();
    let dns = String(item.dns || '1.1.1.1, 1.0.0.1').trim();
    let mtu = Math.min(1500, Math.max(1200, Number(item.mtu ?? 1280)));
    let allowedIps = String(item.allowedIps || '0.0.0.0/0, ::/0').trim();

    if (!clientPrivateKey) {
      const generated = generateWireGuardKeyPair();
      clientPrivateKey = generated.privateKey;
      try {
        const regRes = await fetch('/api/worker/peers/register', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            workerUrl: cleanBase,
            bearerToken,
            serverId,
            clientPublicKey: generated.publicKey,
          }),
        });
        if (regRes.ok) {
          const regBody = (await regRes.json()) as {
            ok: boolean;
            data?: {
              clientAddress?: string;
              dns?: string;
              mtu?: number;
              allowedIps?: string;
            };
          };
          if (regBody.ok && regBody.data) {
            if (regBody.data.clientAddress) clientAddress = regBody.data.clientAddress;
            if (regBody.data.dns) dns = regBody.data.dns;
            if (typeof regBody.data.mtu === 'number') {
              mtu = Math.min(1500, Math.max(1200, regBody.data.mtu));
            }
            if (regBody.data.allowedIps) allowedIps = regBody.data.allowedIps;
          }
        }
      } catch {
        // Use fallback client address if peer registration is optional
      }
    }

    if (!clientAddress) {
      clientAddress = '10.8.0.2/32';
    }

    results.push({
      id: serverId,
      userId,
      name: String(item.name || `${countryName} Node`).slice(0, 100),
      countryCode,
      countryName: countryName.slice(0, 80),
      city: String(item.city || '').slice(0, 80),
      endpoint: endpoint.slice(0, 200),
      serverPublicKey: publicKey.slice(0, 64),
      clientAddress: clientAddress.slice(0, 120),
      clientPrivateKey: clientPrivateKey.slice(0, 64),
      presharedKey: item.presharedKey ? String(item.presharedKey).slice(0, 64) : null,
      dns: dns.slice(0, 120),
      allowedIps: allowedIps.slice(0, 120),
      mtu,
      persistentKeepalive: Math.min(120, Math.max(0, Number(item.persistentKeepalive ?? 25))),
      latencyMs: Math.min(60000, Math.max(-1, Number(item.latencyMs ?? -1))),
      loadPercent: Math.min(100, Math.max(0, Number(item.loadPercent ?? 0))),
      source: 'worker',
      favorite: false,
    });
  }

  return results;
}

export async function rotateWorkerPeerKey(params: {
  workerUrl: string;
  bearerToken: string;
  serverId: string;
  oldPublicKey?: string;
  newPublicKey: string;
}): Promise<string | null> {
  const cleanBase = normalizeAndValidateWorkerUrl(params.workerUrl);
  const res = await fetch('/api/worker/peers/rotate', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      workerUrl: cleanBase,
      bearerToken: params.bearerToken,
      serverId: params.serverId,
      oldPublicKey: params.oldPublicKey,
      newPublicKey: params.newPublicKey,
    }),
  });
  if (!res.ok) return null;
  const body = (await res.json()) as {
    ok: boolean;
    data?: { clientAddress?: string };
  };
  return body.data?.clientAddress || null;
}
