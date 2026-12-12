import type { OpenVpnProfileItem, VpnServerProfile } from '../types/vpn';

export function formatBytesPerSec(bytesPerSec: number): string {
  const b = Math.max(0, bytesPerSec);
  if (b < 1024) return `${Math.round(b)} B/s`;
  if (b < 1024 * 1024) return `${(b / 1024).toFixed(1)} KB/s`;
  return `${(b / (1024 * 1024)).toFixed(2)} MB/s`;
}

export function formatTotalUsage(bytes: number): string {
  const b = Math.max(0, bytes);
  if (b === 0) return '0 MB';
  const mb = b / (1024 * 1024);
  if (mb < 1024) return `${mb.toFixed(1)} MB`;
  return `${(mb / 1024).toFixed(2)} GB`;
}

export function countryCodeToFlag(countryCode: string): string {
  const clean = countryCode.trim().toUpperCase();
  if (clean === 'AUTO' || clean === 'ALL') return '⚡';
  if (!/^[A-Z]{2}$/.test(clean)) return '🌐';
  const first = clean.codePointAt(0)! - 65 + 0x1f1e6;
  const second = clean.codePointAt(1)! - 65 + 0x1f1e6;
  return String.fromCodePoint(first, second);
}

export function countryNameFromCode(code: string): string {
  const clean = code.trim().toUpperCase();
  if (clean === 'AUTO') return 'Global Auto';
  if (clean === 'UK') return 'United Kingdom';
  if (!/^[A-Z]{2}$/.test(clean)) return clean || 'Global';
  try {
    return new Intl.DisplayNames(['en'], { type: 'region' }).of(clean) || clean;
  } catch {
    return clean;
  }
}

export function sanitizeLogMessage(msg: string): string {
  return msg
    .trim()
    .replace(
      /(privatekey|presharedkey|password|pass|bearer|token)\s*[:=]\s*[^\s,;]+/gi,
      (_m, key: string) => `${key}=[REDACTED]`
    );
}

export function parseCredentialsText(rawText: string): { username: string; password: string } | null {
  const lines = rawText
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l.length > 0 && !l.startsWith('#'));

  if (lines.length === 0) return null;

  let username: string | null = null;
  let password: string | null = null;

  for (const line of lines) {
    const lower = line.toLowerCase();
    if (lower.startsWith('username-')) username = line.slice('username-'.length).trim();
    else if (lower.startsWith('password-')) password = line.slice('password-'.length).trim();
    else if (lower.startsWith('username=')) username = line.slice('username='.length).trim();
    else if (lower.startsWith('password=')) password = line.slice('password='.length).trim();
    else if (lower.startsWith('username:')) username = line.slice('username:'.length).trim();
    else if (lower.startsWith('password:')) password = line.slice('password:'.length).trim();
  }

  if (username && password) {
    return { username, password };
  }

  if (lines.length >= 2 && !lines[0].includes(' ') && !lines[1].includes(' ')) {
    return { username: lines[0], password: lines[1] };
  }

  return null;
}

export function parseClientOvpnProfile(fileName: string, rawConfig: string): OpenVpnProfileItem {
  const trimmed = rawConfig.trim();
  const id = `custom_${fileName}`;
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
      latencyMs: -1,
      isAvailable: false,
      isSelected: true,
      isBundled: false,
    };
  }

  let remoteHost = '';
  let remotePort = 1194;
  let proto = 'udp';
  let cipher = 'AES-256-GCM';
  let auth = 'SHA256';
  let requiresAuth = false;
  let hasCa = false;
  let hasCert = false;
  let hasKey = false;
  let hasTlsAuth = false;

  for (const line of trimmed.split(/\r?\n/)) {
    const clean = line.trim();
    if (!clean || clean.startsWith('#') || clean.startsWith(';')) continue;
    if (clean.toLowerCase() === '<ca>') hasCa = true;
    if (clean.toLowerCase() === '<cert>') hasCert = true;
    if (clean.toLowerCase() === '<key>') hasKey = true;
    if (clean.toLowerCase() === '<tls-auth>' || clean.toLowerCase() === '<tls-crypt>') hasTlsAuth = true;

    const parts = clean.split(/\s+/);
    const dir = parts[0].toLowerCase();
    if (dir === 'remote') {
      remoteHost = parts[1] || '';
      remotePort = Number(parts[2]) || 1194;
      if (parts[3]) proto = parts[3].toLowerCase();
    } else if (dir === 'proto' && parts[1]) {
      proto = parts[1].toLowerCase();
    } else if ((dir === 'cipher' || dir === 'data-ciphers') && parts[1]) {
      cipher = parts[1];
    } else if (dir === 'auth' && parts[1]) {
      auth = parts[1];
    } else if (dir === 'auth-user-pass') {
      requiresAuth = true;
    }
  }

  let parseError: string | null = null;
  if (!remoteHost) parseError = "Missing 'remote' directive.";
  else if (remotePort < 1 || remotePort > 65535) parseError = `Invalid port: ${remotePort}`;
  else if (!hasCa && !/\bca\s+/i.test(trimmed)) parseError = 'Missing CA certificate (<ca>).';

  const ccMatch = fileName.toLowerCase().match(/(?:^|[-_])(ca|de|fr|uk|gb|us|nl|sg|jp|ch|se|pl|au|in)\d*(?:[-_.]|$)/);
  const rawCc = ccMatch?.[1]?.toUpperCase();
  const countryCode = rawCc === 'UK' ? 'GB' : rawCc || 'XX';

  return {
    id,
    name: fileName.replace(/\.ovpn$/i, '').replace(/-/g, ' ').toUpperCase(),
    fileName,
    countryCode,
    countryName: countryNameFromCode(countryCode),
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
    certExpiredWarning: null,
    parseError,
    unsupportedDirectives: [],
    rawConfig,
    latencyMs: -1,
    isAvailable: false,
    isSelected: parseError === null,
    isBundled: false,
  };
}

export function parseWireGuardConfig(
  rawText: string,
  name: string,
  countryCode: string,
  source: VpnServerProfile['source'] = 'manual'
): { ok: true; profile: VpnServerProfile } | { ok: false; error: string } {
  const trimmed = rawText.trim();
  if (!trimmed) return { ok: false, error: 'WireGuard configuration is empty.' };

  let section = '';
  let privateKey = '';
  let address = '';
  let dns = '1.1.1.1, 1.0.0.1';
  let mtu = 1280;
  let publicKey = '';
  let presharedKey: string | undefined;
  let endpoint = '';
  let allowedIps = '0.0.0.0/0, ::/0';
  let keepalive = 25;

  for (const rawLine of trimmed.split(/\r?\n/)) {
    const line = rawLine.split('#')[0].trim();
    if (!line) continue;
    if (line.toLowerCase() === '[interface]') {
      section = 'interface';
      continue;
    }
    if (line.toLowerCase() === '[peer]') {
      section = 'peer';
      continue;
    }
    const eq = line.indexOf('=');
    if (eq === -1) continue;
    const key = line.slice(0, eq).trim().toLowerCase();
    const val = line.slice(eq + 1).trim();

    if (section === 'interface') {
      if (key === 'privatekey') privateKey = val;
      else if (key === 'address') address = val;
      else if (key === 'dns' && val) dns = val;
      else if (key === 'mtu') mtu = Math.min(1500, Math.max(1200, Number(val) || 1280));
    } else if (section === 'peer') {
      if (key === 'publickey') publicKey = val;
      else if (key === 'presharedkey' && val) presharedKey = val;
      else if (key === 'endpoint') endpoint = val;
      else if (key === 'allowedips' && val) allowedIps = val;
      else if (key === 'persistentkeepalive') keepalive = Math.min(120, Math.max(0, Number(val) || 25));
    }
  }

  if (privateKey.length < 40 || privateKey.length > 64) {
    return { ok: false, error: 'Invalid or missing WireGuard PrivateKey.' };
  }
  if (!address) {
    return { ok: false, error: 'Interface Address is required.' };
  }
  if (publicKey.length < 40 || publicKey.length > 64) {
    return { ok: false, error: 'Invalid or missing Peer PublicKey.' };
  }
  if (!endpoint.includes(':')) {
    return { ok: false, error: 'Peer Endpoint must include host:port.' };
  }

  const normalizedCc = (countryCode.trim().toUpperCase() || 'US').slice(0, 2);
  const resolvedName = name.trim() || `${countryNameFromCode(normalizedCc)} WG (${endpoint.split(':')[0]})`;

  return {
    ok: true,
    profile: {
      id: `wg_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
      name: resolvedName,
      countryCode: normalizedCc,
      countryName: countryNameFromCode(normalizedCc),
      city: '',
      endpoint,
      serverPublicKey: publicKey,
      clientAddress: address,
      clientPrivateKey: privateKey,
      presharedKey,
      dns,
      allowedIps,
      mtu,
      persistentKeepalive: keepalive,
      latencyMs: -1,
      source,
    },
  };
}
