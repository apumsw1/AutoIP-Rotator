export type TunnelStatus =
  | 'DISCONNECTED'
  | 'AUTO_SELECTING'
  | 'CONNECTING'
  | 'CONNECTED'
  | 'DISCONNECTING'
  | 'ERROR';

export type TunnelProtocol = 'tor' | 'wireguard';
export type ServerSource = 'open' | 'worker' | 'qr' | 'manual';
export type AuditEventType = 'connected' | 'disconnected' | 'ip_verified' | 'key_rotated';

export interface UserPreferences {
  id: string;
  userId: string;
  displayName: string;
  email: string | null;
  workerBaseUrl: string;
  autoSelectEnabled: boolean;
  preferredCountryCode: string;
  createdAt?: number | null;
  updatedAt?: number | null;
}

export interface VpnServerProfile {
  id: string;
  userId: string;
  name: string;
  countryCode: string;
  countryName: string;
  city: string;
  endpoint: string;
  serverPublicKey: string;
  clientAddress: string;
  clientPrivateKey: string;
  presharedKey?: string | null;
  dns: string;
  allowedIps: string;
  mtu: number;
  persistentKeepalive: number;
  latencyMs: number;
  loadPercent: number;
  source: ServerSource;
  favorite: boolean;
  createdAt?: number | null;
  updatedAt?: number | null;
}

export interface ConnectionAuditLog {
  id: string;
  userId: string;
  serverName: string;
  countryCode: string;
  verifiedIp: string;
  verifiedCountry: string;
  eventType: AuditEventType;
  createdAt?: number | null;
}

export interface IpVerificationInfo {
  ip: string;
  countryCode: string;
  countryName: string;
  city: string;
  isp: string;
  verifiedAtMillis: number;
  source: string;
}

export interface DnsStatusInfo {
  dnsOk: boolean;
  dnsLatencyMs: number;
  resolvedIps: string[];
}

export interface TunnelTrafficStats {
  rxBytes: number;
  txBytes: number;
  rxBytesPerSec: number;
  txBytesPerSec: number;
}

export interface ProbeHealthResult {
  id: string;
  latencyMs: number;
  dnsResolved: boolean;
  resolvedIp?: string;
  probeMethod: 'tor_directory_tcp' | 'dns_udp_socket';
  healthNote: string;
}

export interface TunnelVerificationChecks {
  dnsOk: boolean;
  dnsLatencyMs?: number;
  endpointReachable: boolean;
  endpointDetail?: string;
  ipVerified: boolean;
}

export function isOpenSourceTorServer(server: VpnServerProfile): boolean {
  return server.source === 'open' || server.id.startsWith('tor_open_');
}

export function getServerProtocol(server: VpnServerProfile): TunnelProtocol {
  return isOpenSourceTorServer(server) ? 'tor' : 'wireguard';
}

export function buildWireGuardConfigString(server: VpnServerProfile): string {
  const lines: string[] = [
    '[Interface]',
    `PrivateKey = ${server.clientPrivateKey}`,
    `Address = ${server.clientAddress}`,
  ];
  if (server.dns.trim()) {
    lines.push(`DNS = ${server.dns}`);
  }
  lines.push(`MTU = ${server.mtu}`);
  lines.push('');
  lines.push('[Peer]');
  lines.push(`PublicKey = ${server.serverPublicKey}`);
  if (server.presharedKey && server.presharedKey.trim()) {
    lines.push(`PresharedKey = ${server.presharedKey.trim()}`);
  }
  lines.push(`Endpoint = ${server.endpoint}`);
  lines.push(`AllowedIPs = ${server.allowedIps}`);
  if (server.persistentKeepalive > 0) {
    lines.push(`PersistentKeepalive = ${server.persistentKeepalive}`);
  }
  return lines.join('\n');
}

export function countryCodeToFlag(countryCode: string): string {
  const clean = countryCode.trim().toUpperCase();
  if (clean === 'AUTO' || clean === 'ALL') return '⚡';
  if (clean.length !== 2 || !/^[A-Z]{2}$/.test(clean)) return '🌐';
  const first = clean.codePointAt(0)! - 65 + 0x1f1e6;
  const second = clean.codePointAt(1)! - 65 + 0x1f1e6;
  return String.fromCodePoint(first, second);
}

const REGION_DISPLAY =
  typeof Intl !== 'undefined' && typeof Intl.DisplayNames !== 'undefined'
    ? new Intl.DisplayNames(['en'], { type: 'region' })
    : null;

export function countryNameFromCode(code: string): string {
  const clean = code.trim().toUpperCase();
  if (clean === 'AUTO') return 'Global Auto Fastest';
  if (clean.length !== 2 || !/^[A-Z]{2}$/.test(clean)) return clean || 'Global';
  try {
    return REGION_DISPLAY?.of(clean) || clean;
  } catch {
    return clean;
  }
}

export function formatDuration(totalSeconds: number): string {
  const safe = Math.max(0, Math.floor(totalSeconds));
  const h = Math.floor(safe / 3600);
  const m = Math.floor((safe % 3600) / 60);
  const s = safe % 60;
  return [h, m, s].map((v) => String(v).padStart(2, '0')).join(':');
}

export function formatBytes(bytes: number): string {
  const safe = Math.max(0, bytes);
  if (safe < 1024) return `${safe} B`;
  const kb = safe / 1024;
  if (kb < 1024) return `${kb.toFixed(1)} KB`;
  const mb = kb / 1024;
  if (mb < 1024) return `${mb.toFixed(2)} MB`;
  const gb = mb / 1024;
  return `${gb.toFixed(2)} GB`;
}
