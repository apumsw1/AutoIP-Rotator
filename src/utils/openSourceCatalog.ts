import type { VpnServerProfile } from '../types/vpn';
import { countryNameFromCode } from '../types/vpn';

export interface OpenTorCountrySpec {
  id: string;
  countryCode: string;
  name: string;
  city: string;
  loadPercent: number;
}

export const OPEN_TOR_SPECS: OpenTorCountrySpec[] = [
  { id: 'tor_open_auto', countryCode: 'AUTO', name: 'Auto Fastest (Open Tor)', city: 'Lowest-Ping Multi-Hop', loadPercent: 18 },
  { id: 'tor_open_sg', countryCode: 'SG', name: 'Singapore Open Node', city: 'Singapore', loadPercent: 24 },
  { id: 'tor_open_us', countryCode: 'US', name: 'United States Open Node', city: 'New York / Ashburn', loadPercent: 31 },
  { id: 'tor_open_de', countryCode: 'DE', name: 'Germany Open Node', city: 'Frankfurt / Berlin', loadPercent: 27 },
  { id: 'tor_open_nl', countryCode: 'NL', name: 'Netherlands Open Node', city: 'Amsterdam', loadPercent: 29 },
  { id: 'tor_open_gb', countryCode: 'GB', name: 'United Kingdom Open Node', city: 'London', loadPercent: 34 },
  { id: 'tor_open_jp', countryCode: 'JP', name: 'Japan Open Node', city: 'Tokyo', loadPercent: 38 },
  { id: 'tor_open_ca', countryCode: 'CA', name: 'Canada Open Node', city: 'Toronto', loadPercent: 33 },
  { id: 'tor_open_fr', countryCode: 'FR', name: 'France Open Node', city: 'Paris', loadPercent: 36 },
  { id: 'tor_open_ch', countryCode: 'CH', name: 'Switzerland Open Node', city: 'Zurich', loadPercent: 28 },
  { id: 'tor_open_se', countryCode: 'SE', name: 'Sweden Open Node', city: 'Stockholm', loadPercent: 25 },
];

const LATENCIES_KEY = 'ultra_vpn_open_nodes_latencies';
const FAVORITES_KEY = 'ultra_vpn_open_nodes_favorites';

export function getOpenNodeLatencies(): Record<string, number> {
  try {
    const raw = localStorage.getItem(LATENCIES_KEY);
    return raw ? (JSON.parse(raw) as Record<string, number>) : {};
  } catch {
    return {};
  }
}

export function setOpenNodeLatency(nodeId: string, latencyMs: number): void {
  const current = getOpenNodeLatencies();
  current[nodeId] = latencyMs;
  try {
    localStorage.setItem(LATENCIES_KEY, JSON.stringify(current));
  } catch {
    // ignore quota errors
  }
}

export function getOpenNodeFavorites(): Set<string> {
  try {
    const raw = localStorage.getItem(FAVORITES_KEY);
    const arr = raw ? (JSON.parse(raw) as string[]) : [];
    return new Set(arr);
  } catch {
    return new Set();
  }
}

export function setOpenNodeFavorite(nodeId: string, favorite: boolean): void {
  const set = getOpenNodeFavorites();
  if (favorite) set.add(nodeId);
  else set.delete(nodeId);
  try {
    localStorage.setItem(FAVORITES_KEY, JSON.stringify([...set]));
  } catch {
    // ignore quota errors
  }
}

export function buildOpenSourceTorProfiles(userId: string): VpnServerProfile[] {
  const latencies = getOpenNodeLatencies();
  const favorites = getOpenNodeFavorites();

  return OPEN_TOR_SPECS.map((spec) => {
    const cc = spec.countryCode.toUpperCase();
    return {
      id: spec.id,
      userId,
      name: spec.name,
      countryCode: cc,
      countryName: cc === 'AUTO' ? 'Global Auto Fastest' : countryNameFromCode(cc),
      city: spec.city,
      endpoint: cc === 'AUTO' ? 'tor-onion://auto-fastest' : `tor-onion://exit.${cc.toLowerCase()}`,
      serverPublicKey: 'TOR_ONION_NO_VPS',
      clientAddress: '10.10.0.2/32',
      clientPrivateKey: 'TOR_LOCAL_CIRCUIT',
      dns: '1.1.1.1',
      allowedIps: '0.0.0.0/0',
      mtu: 1500,
      persistentKeepalive: 0,
      latencyMs: typeof latencies[spec.id] === 'number' ? latencies[spec.id] : -1,
      loadPercent: spec.loadPercent,
      source: 'open',
      favorite: favorites.has(spec.id),
    };
  });
}
