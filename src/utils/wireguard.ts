import nacl from 'tweetnacl';
import type { ServerSource, VpnServerProfile } from '../types/vpn';
import { countryNameFromCode } from '../types/vpn';

export interface GeneratedWireGuardKeys {
  privateKey: string;
  publicKey: string;
}

export interface ParsedWireGuardConfig {
  privateKey: string;
  clientAddress: string;
  dns: string;
  mtu: number;
  serverPublicKey: string;
  presharedKey: string | null;
  endpoint: string;
  allowedIps: string;
  persistentKeepalive: number;
}

function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary);
}

export function isValidWireGuardKey(key: string): boolean {
  const trimmed = key.trim();
  if (trimmed.length < 40 || trimmed.length > 64) return false;
  try {
    const raw = atob(trimmed);
    return raw.length === 32;
  } catch {
    return false;
  }
}

export function generateWireGuardKeyPair(): GeneratedWireGuardKeys {
  const kp = nacl.box.keyPair();
  return {
    privateKey: bytesToBase64(kp.secretKey),
    publicKey: bytesToBase64(kp.publicKey),
  };
}

function isValidEndpoint(endpoint: string): boolean {
  const trimmed = endpoint.trim();
  if (trimmed.startsWith('[')) {
    const close = trimmed.indexOf(']');
    if (close <= 1) return false;
    const host = trimmed.slice(1, close);
    const portStr = trimmed.slice(close + 1).replace(/^:/, '');
    const port = Number.parseInt(portStr, 10);
    return Boolean(host) && Number.isInteger(port) && port >= 1 && port <= 65535;
  }
  const idx = trimmed.lastIndexOf(':');
  if (idx <= 0) return false;
  const host = trimmed.slice(0, idx).trim();
  const port = Number.parseInt(trimmed.slice(idx + 1).trim(), 10);
  return Boolean(host) && Number.isInteger(port) && port >= 1 && port <= 65535;
}

export function parseWireGuardConfig(
  rawText: string
): { ok: true; config: ParsedWireGuardConfig } | { ok: false; error: string } {
  const trimmed = rawText.trim();
  if (!trimmed) {
    return { ok: false, error: 'WireGuard configuration is empty.' };
  }

  let section = '';
  let privateKey = '';
  let address = '';
  let dns = '1.1.1.1, 1.0.0.1';
  let mtu = 1280;
  let publicKey = '';
  let presharedKey: string | null = null;
  let endpoint = '';
  let allowedIps = '0.0.0.0/0, ::/0';
  let keepalive = 25;

  for (const rawLine of trimmed.split(/\r?\n/)) {
    const line = rawLine.split('#')[0].trim();
    if (!line) continue;
    if (/^\[interface\]$/i.test(line)) {
      section = 'interface';
      continue;
    }
    if (/^\[peer\]$/i.test(line)) {
      section = 'peer';
      continue;
    }
    const eqIdx = line.indexOf('=');
    if (eqIdx === -1) continue;
    const key = line.slice(0, eqIdx).trim().toLowerCase();
    const value = line.slice(eqIdx + 1).trim();

    if (section === 'interface') {
      if (key === 'privatekey') privateKey = value;
      else if (key === 'address') address = value;
      else if (key === 'dns' && value) dns = value;
      else if (key === 'mtu') {
        const parsedMtu = Number.parseInt(value, 10);
        if (Number.isFinite(parsedMtu)) {
          mtu = Math.min(1500, Math.max(1200, parsedMtu));
        }
      }
    } else if (section === 'peer') {
      if (key === 'publickey') publicKey = value;
      else if (key === 'presharedkey' && value) presharedKey = value;
      else if (key === 'endpoint') endpoint = value;
      else if (key === 'allowedips' && value) allowedIps = value;
      else if (key === 'persistentkeepalive') {
        const parsedKa = Number.parseInt(value, 10);
        if (Number.isFinite(parsedKa)) {
          keepalive = Math.min(120, Math.max(0, parsedKa));
        }
      }
    }
  }

  if (!isValidWireGuardKey(privateKey)) {
    return { ok: false, error: 'Invalid or missing WireGuard PrivateKey (must be 32-byte base64).' };
  }
  if (!address) {
    return { ok: false, error: 'Interface Address is required (e.g. 10.8.0.2/32).' };
  }
  if (!isValidWireGuardKey(publicKey)) {
    return { ok: false, error: 'Invalid or missing Peer PublicKey (must be 32-byte base64).' };
  }
  if (presharedKey && !isValidWireGuardKey(presharedKey)) {
    return { ok: false, error: 'Invalid WireGuard PresharedKey (must be 32-byte base64).' };
  }
  if (!isValidEndpoint(endpoint)) {
    return { ok: false, error: 'Peer Endpoint must include valid host:port.' };
  }

  return {
    ok: true,
    config: {
      privateKey,
      clientAddress: address,
      dns,
      mtu,
      serverPublicKey: publicKey,
      presharedKey,
      endpoint,
      allowedIps,
      persistentKeepalive: keepalive,
    },
  };
}

export function wireGuardConfigToProfile(params: {
  parsed: ParsedWireGuardConfig;
  userId: string;
  name: string;
  countryCode: string;
  city: string;
  source: ServerSource;
}): VpnServerProfile {
  const normalizedCode = (params.countryCode.trim().toUpperCase() || 'US').slice(0, 2);
  const hostOnly = params.parsed.endpoint.replace(/:\d+$/, '');
  const resolvedName =
    params.name.trim() || `${countryNameFromCode(normalizedCode)} Node (${hostOnly})`;

  return {
    id: `wg_${Date.now()}_${Math.random().toString(36).slice(2, 8)}`,
    userId: params.userId,
    name: resolvedName.slice(0, 100),
    countryCode: normalizedCode,
    countryName: countryNameFromCode(normalizedCode),
    city: params.city.trim().slice(0, 80),
    endpoint: params.parsed.endpoint.slice(0, 200),
    serverPublicKey: params.parsed.serverPublicKey.slice(0, 64),
    clientAddress: params.parsed.clientAddress.slice(0, 120),
    clientPrivateKey: params.parsed.privateKey.slice(0, 64),
    presharedKey: params.parsed.presharedKey ? params.parsed.presharedKey.slice(0, 64) : null,
    dns: params.parsed.dns.slice(0, 120),
    allowedIps: params.parsed.allowedIps.slice(0, 120),
    mtu: params.parsed.mtu,
    persistentKeepalive: params.parsed.persistentKeepalive,
    latencyMs: -1,
    loadPercent: 0,
    source: params.source,
    favorite: false,
  };
}
