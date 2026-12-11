import type {
  AuditEventType,
  ConnectionAuditLog,
  ServerSource,
  UserPreferences,
  VpnServerProfile,
} from '../types/vpn';
import type { VpnDataSource } from './vpnDataSource';

const KEY_PREFS = 'ultra_vpn_local_prefs';
const KEY_SERVERS = 'ultra_vpn_local_servers';
const KEY_LOGS = 'ultra_vpn_local_logs';

function sortServers(list: VpnServerProfile[]): VpnServerProfile[] {
  return [...list].sort((a, b) => {
    if (a.favorite !== b.favorite) return a.favorite ? -1 : 1;
    const aLat = a.latencyMs < 0 ? Number.MAX_SAFE_INTEGER : a.latencyMs;
    const bLat = b.latencyMs < 0 ? Number.MAX_SAFE_INTEGER : b.latencyMs;
    if (aLat !== bLat) return aLat - bLat;
    return a.countryName.localeCompare(b.countryName);
  });
}

function sanitizeId(raw: string): string {
  const clean = raw.replace(/[^a-zA-Z0-9_-]/g, '_').slice(0, 120);
  return clean || `srv_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
}

export class LocalVpnDataSource implements VpnDataSource {
  private prefsListeners = new Set<(prefs: UserPreferences | null) => void>();
  private serverListeners = new Set<(servers: VpnServerProfile[]) => void>();
  private logListeners = new Set<(logs: ConnectionAuditLog[]) => void>();

  private loadPreferences(): UserPreferences | null {
    try {
      const raw = localStorage.getItem(KEY_PREFS);
      return raw ? (JSON.parse(raw) as UserPreferences) : null;
    } catch {
      return null;
    }
  }

  private savePreferences(prefs: UserPreferences): void {
    try {
      localStorage.setItem(KEY_PREFS, JSON.stringify(prefs));
    } catch {
      // ignore storage errors
    }
    this.prefsListeners.forEach((cb) => cb(prefs));
  }

  private loadServers(): VpnServerProfile[] {
    try {
      const raw = localStorage.getItem(KEY_SERVERS);
      return raw ? sortServers(JSON.parse(raw) as VpnServerProfile[]) : [];
    } catch {
      return [];
    }
  }

  private saveServers(list: VpnServerProfile[]): void {
    const sorted = sortServers(list);
    try {
      localStorage.setItem(KEY_SERVERS, JSON.stringify(sorted));
    } catch {
      // ignore storage errors
    }
    this.serverListeners.forEach((cb) => cb(sorted));
  }

  private loadLogs(): ConnectionAuditLog[] {
    try {
      const raw = localStorage.getItem(KEY_LOGS);
      return raw ? (JSON.parse(raw) as ConnectionAuditLog[]) : [];
    } catch {
      return [];
    }
  }

  private saveLogs(list: ConnectionAuditLog[]): void {
    try {
      localStorage.setItem(KEY_LOGS, JSON.stringify(list));
    } catch {
      // ignore storage errors
    }
    this.logListeners.forEach((cb) => cb(list));
  }

  observeUserPreferences(
    _userId: string,
    onData: (prefs: UserPreferences | null) => void,
    _onError: (err: Error) => void
  ): () => void {
    this.prefsListeners.add(onData);
    onData(this.loadPreferences());
    return () => {
      this.prefsListeners.delete(onData);
    };
  }

  async ensureUserPreferences(
    userId: string,
    displayName: string,
    email: string | null,
    defaultWorkerUrl = ''
  ): Promise<void> {
    const existing = this.loadPreferences();
    if (!existing) {
      const now = Date.now();
      this.savePreferences({
        id: userId,
        userId,
        displayName: displayName || 'LOCAL OPERATOR',
        email,
        workerBaseUrl: defaultWorkerUrl.trim(),
        autoSelectEnabled: true,
        preferredCountryCode: 'AUTO',
        createdAt: now,
        updatedAt: now,
      });
    }
  }

  async updateWorkerSettings(
    userId: string,
    workerBaseUrl: string,
    autoSelectEnabled: boolean,
    preferredCountryCode: string
  ): Promise<void> {
    const existing = this.loadPreferences();
    const now = Date.now();
    this.savePreferences({
      id: existing?.id || userId,
      userId: existing?.userId || userId,
      displayName: existing?.displayName || 'LOCAL OPERATOR',
      email: existing?.email ?? null,
      workerBaseUrl: workerBaseUrl.trim().slice(0, 500),
      autoSelectEnabled,
      preferredCountryCode: (preferredCountryCode.trim().toUpperCase() || 'AUTO').slice(0, 12),
      createdAt: existing?.createdAt || now,
      updatedAt: now,
    });
  }

  observeServers(
    _userId: string,
    onData: (servers: VpnServerProfile[]) => void,
    _onError: (err: Error) => void
  ): () => void {
    this.serverListeners.add(onData);
    onData(this.loadServers());
    return () => {
      this.serverListeners.delete(onData);
    };
  }

  async upsertServer(userId: string, server: VpnServerProfile): Promise<string> {
    if (!server.name.trim()) throw new Error('Server name is required.');
    if (server.endpoint.length < 3) throw new Error('Endpoint is invalid.');
    if (server.serverPublicKey.length < 40) throw new Error('Server public key is invalid.');
    if (server.clientPrivateKey.length < 40) throw new Error('Client private key is invalid.');

    const cleanId = sanitizeId(server.id);
    const current = this.loadServers();
    const idx = current.findIndex((s) => s.id === cleanId);
    const now = Date.now();

    const normalizedSource: ServerSource =
      server.source === 'worker' || server.source === 'qr' || server.source === 'manual'
        ? server.source
        : 'manual';

    const normalized: VpnServerProfile = {
      ...server,
      id: cleanId,
      userId,
      name: server.name.slice(0, 100),
      countryCode: server.countryCode.toUpperCase().slice(0, 8),
      countryName: server.countryName.slice(0, 80),
      city: server.city.slice(0, 80),
      endpoint: server.endpoint.slice(0, 200),
      serverPublicKey: server.serverPublicKey.slice(0, 64),
      clientAddress: server.clientAddress.slice(0, 120),
      clientPrivateKey: server.clientPrivateKey.slice(0, 64),
      presharedKey: server.presharedKey?.trim() ? server.presharedKey.trim().slice(0, 64) : null,
      dns: server.dns.slice(0, 120),
      allowedIps: server.allowedIps.slice(0, 120),
      mtu: Math.round(Math.min(1500, Math.max(1200, server.mtu))),
      persistentKeepalive: Math.round(Math.min(120, Math.max(0, server.persistentKeepalive))),
      latencyMs: Math.round(Math.min(60000, Math.max(-1, server.latencyMs))),
      loadPercent: Math.round(Math.min(100, Math.max(0, server.loadPercent))),
      source: normalizedSource,
      createdAt: idx >= 0 ? current[idx].createdAt || now : now,
      updatedAt: now,
    };

    if (idx >= 0) {
      current[idx] = normalized;
    } else {
      current.push(normalized);
    }
    this.saveServers(current);
    return cleanId;
  }

  async toggleFavorite(_userId: string, serverId: string, favorite: boolean): Promise<void> {
    const updated = this.loadServers().map((s) =>
      s.id === serverId ? { ...s, favorite, updatedAt: Date.now() } : s
    );
    this.saveServers(updated);
  }

  async updateServerLatency(_userId: string, serverId: string, latencyMs: number): Promise<void> {
    const bounded = Math.round(Math.min(60000, Math.max(-1, latencyMs)));
    const updated = this.loadServers().map((s) =>
      s.id === serverId ? { ...s, latencyMs: bounded, updatedAt: Date.now() } : s
    );
    this.saveServers(updated);
  }

  async rotateClientKey(
    _userId: string,
    serverId: string,
    newPrivateKey: string,
    newClientAddress?: string | null
  ): Promise<void> {
    if (newPrivateKey.length < 40 || newPrivateKey.length > 64) {
      throw new Error('Invalid rotated private key.');
    }
    const updated = this.loadServers().map((s) =>
      s.id === serverId
        ? {
            ...s,
            clientPrivateKey: newPrivateKey,
            clientAddress: newClientAddress?.trim()
              ? newClientAddress.trim().slice(0, 120)
              : s.clientAddress,
            updatedAt: Date.now(),
          }
        : s
    );
    this.saveServers(updated);
  }

  async deleteServer(_userId: string, serverId: string): Promise<void> {
    const updated = this.loadServers().filter((s) => s.id !== serverId);
    this.saveServers(updated);
  }

  observeLogs(
    _userId: string,
    onData: (logs: ConnectionAuditLog[]) => void,
    _onError: (err: Error) => void
  ): () => void {
    this.logListeners.add(onData);
    onData(this.loadLogs());
    return () => {
      this.logListeners.delete(onData);
    };
  }

  async appendLog(params: {
    userId: string;
    serverName: string;
    countryCode: string;
    verifiedIp: string;
    verifiedCountry: string;
    eventType: AuditEventType;
  }): Promise<void> {
    const entry: ConnectionAuditLog = {
      id: `log_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
      userId: params.userId,
      serverName: (params.serverName.trim() || 'WireGuard Node').slice(0, 100),
      countryCode: (params.countryCode.trim().toUpperCase() || 'XX').slice(0, 8),
      verifiedIp: params.verifiedIp.trim().slice(0, 64),
      verifiedCountry: params.verifiedCountry.trim().slice(0, 80),
      eventType: params.eventType,
      createdAt: Date.now(),
    };
    const updated = [entry, ...this.loadLogs()].slice(0, 25);
    this.saveLogs(updated);
  }
}
