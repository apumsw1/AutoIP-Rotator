import type {
  AuditEventType,
  ConnectionAuditLog,
  UserPreferences,
  VpnServerProfile,
} from '../types/vpn';

export interface VpnDataSource {
  observeUserPreferences(
    userId: string,
    onData: (prefs: UserPreferences | null) => void,
    onError: (err: Error) => void
  ): () => void;

  ensureUserPreferences(
    userId: string,
    displayName: string,
    email: string | null
  ): Promise<void>;

  updateWorkerSettings(
    userId: string,
    workerBaseUrl: string,
    autoSelectEnabled: boolean,
    preferredCountryCode: string
  ): Promise<void>;

  observeServers(
    userId: string,
    onData: (servers: VpnServerProfile[]) => void,
    onError: (err: Error) => void
  ): () => void;

  upsertServer(userId: string, server: VpnServerProfile): Promise<string>;
  toggleFavorite(userId: string, serverId: string, favorite: boolean): Promise<void>;
  updateServerLatency(userId: string, serverId: string, latencyMs: number): Promise<void>;
  rotateClientKey(
    userId: string,
    serverId: string,
    newPrivateKey: string,
    newClientAddress?: string | null
  ): Promise<void>;
  deleteServer(userId: string, serverId: string): Promise<void>;

  observeLogs(
    userId: string,
    onData: (logs: ConnectionAuditLog[]) => void,
    onError: (err: Error) => void
  ): () => void;

  appendLog(params: {
    userId: string;
    serverName: string;
    countryCode: string;
    verifiedIp: string;
    verifiedCountry: string;
    eventType: AuditEventType;
  }): Promise<void>;
}
