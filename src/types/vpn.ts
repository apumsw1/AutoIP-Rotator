export type MainNavTab = 'LOGS' | 'INFO' | 'ULTRA_VPN' | 'ABOUT' | 'MORE';

export type ServerCategory = 'PUBLIC' | 'PRIVATE';

export type PublicServerMode =
  | 'TOR'
  | 'WIREGUARD'
  | 'FASTEST'
  | 'GLOBAL'
  | 'STABLE'
  | 'AUTO_SELECT';

export type TunnelProtocol = 'TOR' | 'WIREGUARD' | 'OPENVPN';

export type TunnelStatus =
  | 'DISCONNECTED'
  | 'AUTO_SELECTING'
  | 'CONNECTING'
  | 'CONNECTED'
  | 'CONNECTED_NO_INTERNET'
  | 'DISCONNECTING'
  | 'ERROR';

export type ThemeStyle = 'CYBER_3D' | 'HIGH_CONTRAST';

export type LogLevel = 'INFO' | 'OK' | 'WARN' | 'ERROR';

export interface VpnLogEntry {
  id: number;
  timestampMillis: number;
  level: LogLevel;
  source: string;
  message: string;
}

export interface AppSettings {
  themeStyle: ThemeStyle;
  animationsEnabled: boolean;
  languageCode: 'en' | 'hi' | 'es';
  notificationsEnabled: boolean;
  backgroundServiceEnabled: boolean;
  persistentNotificationEnabled: boolean;
  autoReconnectEnabled: boolean;
  startOnBootEnabled: boolean;
  networkChangeHandlingEnabled: boolean;
  defaultProtocol: TunnelProtocol;
  autoServerSelection: boolean;
  preferFastest: boolean;
  preferStable: boolean;
  connectionTimeoutSec: number;
  retryAttempts: number;
  customDns: string;
  killSwitchEnabled: boolean;
  trafficMonitoringEnabled: boolean;
  pollingIntervalMs: number;
  workerBaseUrl: string;
}

export interface TrafficMetrics {
  uploadBytesPerSec: number;
  downloadBytesPerSec: number;
  sessionRxBytes: number;
  sessionTxBytes: number;
  totalUsedBytes: number;
}

export interface IpVerificationInfo {
  ip: string;
  countryCode: string;
  countryName: string;
  city: string;
  isp: string;
  dnsResolved: boolean;
  dnsLatencyMs: number;
  verifiedAtMillis: number;
  source: string;
}

export interface OpenVpnProfileItem {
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
  latencyMs: number;
  isAvailable: boolean;
  isSelected: boolean;
  isBundled: boolean;
}

export interface VpnServerProfile {
  id: string;
  name: string;
  countryCode: string;
  countryName: string;
  city: string;
  endpoint: string;
  serverPublicKey: string;
  clientAddress: string;
  clientPrivateKey: string;
  presharedKey?: string;
  dns: string;
  allowedIps: string;
  mtu: number;
  persistentKeepalive: number;
  latencyMs: number;
  source: 'open' | 'worker' | 'qr' | 'manual';
  lastFailedAtMillis?: number;
}

export interface OpenVpnCredentialStatus {
  hasCredentials: boolean;
  maskedUsername: string;
}

export const DEFAULT_SETTINGS: AppSettings = {
  themeStyle: 'CYBER_3D',
  animationsEnabled: true,
  languageCode: 'en',
  notificationsEnabled: true,
  backgroundServiceEnabled: true,
  persistentNotificationEnabled: true,
  autoReconnectEnabled: false,
  startOnBootEnabled: false,
  networkChangeHandlingEnabled: true,
  defaultProtocol: 'TOR',
  autoServerSelection: true,
  preferFastest: true,
  preferStable: false,
  connectionTimeoutSec: 30,
  retryAttempts: 2,
  customDns: '1.1.1.1',
  killSwitchEnabled: true,
  trafficMonitoringEnabled: true,
  pollingIntervalMs: 1000,
  workerBaseUrl: '',
};

export function isConnectedStatus(status: TunnelStatus): boolean {
  return status === 'CONNECTED' || status === 'CONNECTED_NO_INTERNET';
}
