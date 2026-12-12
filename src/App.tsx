import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Info,
  List,
  MoreHorizontal,
  Server,
  Settings,
  Shield,
} from 'lucide-react';
import {
  DEFAULT_SETTINGS,
  isConnectedStatus,
  type AppSettings,
  type IpVerificationInfo,
  type LogLevel,
  type MainNavTab,
  type OpenVpnCredentialStatus,
  type OpenVpnProfileItem,
  type PublicServerMode,
  type ServerCategory,
  type TrafficMetrics,
  type TunnelProtocol,
  type TunnelStatus,
  type VpnLogEntry,
  type VpnServerProfile,
} from './types/vpn';
import {
  parseClientOvpnProfile,
  parseCredentialsText,
  parseWireGuardConfig,
  sanitizeLogMessage,
} from './utils/vpnParsers';
import {
  clearOpenVpnCredentials,
  getOpenVpnCredentialStatus,
  getWorkerBearerToken,
  saveOpenVpnCredentials,
  saveWorkerBearerToken,
} from './utils/keystoreVault';
import {
  CentralShieldConnectButton,
  ThreeColumnDataPanel,
} from './components/Ultra3dShield';
import {
  PrivateServerPanel,
  PublicServerPanel,
  ServerCategoryTabs,
} from './components/ServerPanels';
import {
  AboutView,
  InfoView,
  LogsView,
  MoreView,
} from './components/SecondaryViews';
import { CredentialModal, SettingsView } from './components/SettingsView';

const STORAGE_SETTINGS = 'ultra_vpn_settings_v1';
const STORAGE_USAGE = 'ultra_vpn_total_used_bytes_v1';
const STORAGE_WG_SERVERS = 'ultra_vpn_wg_servers_v1';
const STORAGE_OVPN_CUSTOM = 'ultra_vpn_custom_ovpn_v1';
const STORAGE_OVPN_SELECTED = 'ultra_vpn_selected_ovpn_ids_v1';

const DEFAULT_TOR_NODES: VpnServerProfile[] = [
  {
    id: 'tor_open_auto',
    name: 'Tor Global Onion Circuit (Auto)',
    countryCode: 'AUTO',
    countryName: 'Tor Network',
    city: '',
    endpoint: '128.31.0.34:9101',
    serverPublicKey: '',
    clientAddress: '10.10.0.2/32',
    clientPrivateKey: '',
    dns: '10.10.0.1',
    allowedIps: '0.0.0.0/0',
    mtu: 1500,
    persistentKeepalive: 25,
    latencyMs: -1,
    source: 'open',
  },
  {
    id: 'tor_open_de',
    name: 'Tor Circuit Exit · Germany',
    countryCode: 'DE',
    countryName: 'Germany',
    city: '',
    endpoint: '193.23.244.244:80',
    serverPublicKey: '',
    clientAddress: '10.10.0.2/32',
    clientPrivateKey: '',
    dns: '10.10.0.1',
    allowedIps: '0.0.0.0/0',
    mtu: 1500,
    persistentKeepalive: 25,
    latencyMs: -1,
    source: 'open',
  },
  {
    id: 'tor_open_nl',
    name: 'Tor Circuit Exit · Netherlands',
    countryCode: 'NL',
    countryName: 'Netherlands',
    city: '',
    endpoint: '131.188.40.189:443',
    serverPublicKey: '',
    clientAddress: '10.10.0.2/32',
    clientPrivateKey: '',
    dns: '10.10.0.1',
    allowedIps: '0.0.0.0/0',
    mtu: 1500,
    persistentKeepalive: 25,
    latencyMs: -1,
    source: 'open',
  },
  {
    id: 'tor_open_us',
    name: 'Tor Circuit Exit · United States',
    countryCode: 'US',
    countryName: 'United States',
    city: '',
    endpoint: '171.25.193.9:443',
    serverPublicKey: '',
    clientAddress: '10.10.0.2/32',
    clientPrivateKey: '',
    dns: '10.10.0.1',
    allowedIps: '0.0.0.0/0',
    mtu: 1500,
    persistentKeepalive: 25,
    latencyMs: -1,
    source: 'open',
  },
];

function loadJson<T>(key: string, fallback: T): T {
  try {
    const raw = localStorage.getItem(key);
    return raw ? ({ ...fallback, ...JSON.parse(raw) } as T) : fallback;
  } catch {
    return fallback;
  }
}

export function App() {
  const [settings, setSettings] = useState<AppSettings>(() =>
    loadJson<AppSettings>(STORAGE_SETTINGS, DEFAULT_SETTINGS)
  );
  const [activeTab, setActiveTab] = useState<MainNavTab>('ULTRA_VPN');
  const [showSettings, setShowSettings] = useState(false);
  const [showCredModal, setShowCredModal] = useState(false);

  const [selectedCategory, setSelectedCategory] = useState<ServerCategory>('PUBLIC');
  const [selectedPublicMode, setSelectedPublicMode] = useState<PublicServerMode>('TOR');
  const [selectedPublicServerId, setSelectedPublicServerId] = useState<string | null>('tor_open_auto');

  const [tunnelStatus, setTunnelStatus] = useState<TunnelStatus>('DISCONNECTED');
  const [activeProtocol, setActiveProtocol] = useState<TunnelProtocol | null>(null);
  const [statusHeadline, setStatusHeadline] = useState('DISCONNECTED');
  const [statusDetail, setStatusDetail] = useState('Ready to establish verified session');
  const [activeServerLabel, setActiveServerLabel] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [waveSeq, setWaveSeq] = useState(0);
  const [waveTargetGreen, setWaveTargetGreen] = useState(false);

  const [torNodes, setTorNodes] = useState<VpnServerProfile[]>(DEFAULT_TOR_NODES);
  const [wireGuardServers, setWireGuardServers] = useState<VpnServerProfile[]>(() => {
    try {
      const raw = localStorage.getItem(STORAGE_WG_SERVERS);
      return raw ? (JSON.parse(raw) as VpnServerProfile[]) : [];
    } catch {
      return [];
    }
  });

  const [openVpnProfiles, setOpenVpnProfiles] = useState<OpenVpnProfileItem[]>([]);
  const [credentialStatus, setCredentialStatus] = useState<OpenVpnCredentialStatus>(() =>
    getOpenVpnCredentialStatus()
  );

  const [trafficMetrics, setTrafficMetrics] = useState<TrafficMetrics>(() => ({
    uploadBytesPerSec: 0,
    downloadBytesPerSec: 0,
    sessionRxBytes: 0,
    sessionTxBytes: 0,
    totalUsedBytes: Number(localStorage.getItem(STORAGE_USAGE) || '0') || 0,
  }));

  const [lastVerification, setLastVerification] = useState<IpVerificationInfo | null>(null);
  const [isProbingPublic, setIsProbingPublic] = useState(false);
  const [isProbingPrivate, setIsProbingPrivate] = useState(false);
  const [isVerifyingIp, setIsVerifyingIp] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

  const logCounter = useRef(1);
  const [logs, setLogs] = useState<VpnLogEntry[]>([]);

  const appendLog = useCallback((level: LogLevel, source: string, rawMsg: string) => {
    const entry: VpnLogEntry = {
      id: logCounter.current++,
      timestampMillis: Date.now(),
      level,
      source,
      message: sanitizeLogMessage(rawMsg),
    };
    setLogs((prev) => [entry, ...prev].slice(0, 250));
  }, []);

  const showToast = useCallback((msg: string) => {
    setNotice(msg);
  }, []);

  useEffect(() => {
    if (!notice) return;
    const t = setTimeout(() => setNotice(null), 4000);
    return () => clearTimeout(t);
  }, [notice]);

  // Persist settings
  const updateSettings = useCallback((patch: Partial<AppSettings>) => {
    setSettings((prev) => {
      const next = { ...prev, ...patch };
      localStorage.setItem(STORAGE_SETTINGS, JSON.stringify(next));
      return next;
    });
  }, []);

  // Load bundled config/*.ovpn profiles from Express server + custom stored profiles
  useEffect(() => {
    let active = true;
    async function initProfiles() {
      let selectedIds: string[] = [];
      try {
        selectedIds = JSON.parse(localStorage.getItem(STORAGE_OVPN_SELECTED) || '[]') as string[];
      } catch {
        selectedIds = [];
      }

      let customList: Array<{ fileName: string; rawConfig: string }> = [];
      try {
        customList = JSON.parse(localStorage.getItem(STORAGE_OVPN_CUSTOM) || '[]');
      } catch {
        customList = [];
      }

      const resp = await fetch('/api/ovpn/profiles').catch(() => null);
      const data = resp && resp.ok ? ((await resp.json()) as { profiles?: OpenVpnProfileItem[] }) : {};
      const bundled = (data.profiles || []).map((p) => ({
        ...p,
        latencyMs: -1,
        isAvailable: false,
        isSelected: selectedIds.includes(p.id),
      }));
      const custom = customList.map((c) => {
        const parsed = parseClientOvpnProfile(c.fileName, c.rawConfig);
        return {
          ...parsed,
          isSelected: selectedIds.length ? selectedIds.includes(parsed.id) : parsed.isSelected,
        };
      });

      const combined = [...bundled, ...custom];
      if (selectedIds.length === 0 && combined.length > 0) {
        const firstValid = combined.find((p) => !p.parseError);
        if (firstValid) {
          firstValid.isSelected = true;
          localStorage.setItem(STORAGE_OVPN_SELECTED, JSON.stringify([firstValid.id]));
        }
      }

      if (active) {
        setOpenVpnProfiles(combined);
        appendLog('INFO', 'SYSTEM', `ULTRA VPN loaded ${combined.length} OpenVPN configuration(s).`);
      }
    }
    void initProfiles();
    return () => {
      active = false;
    };
  }, [appendLog]);

  // Live probe helpers
  const probeTorAnchors = useCallback(async () => {
    setIsProbingPublic(true);
    try {
      const resp = await fetch('/api/tor/anchors');
      if (resp.ok) {
        const data = (await resp.json()) as {
          nodes?: Array<{ id: string; latencyMs: number }>;
        };
        const map = new Map((data.nodes || []).map((n) => [n.id, n.latencyMs]));
        setTorNodes((prev) => prev.map((n) => ({ ...n, latencyMs: map.get(n.id) ?? n.latencyMs })));
        appendLog('OK', 'PROBE', 'Tor directory authority reachability measured.');
      }
    } catch {
      appendLog('WARN', 'PROBE', 'Could not probe Tor directory anchors.');
    } finally {
      setIsProbingPublic(false);
    }
  }, [appendLog]);

  const probeWireGuardNodes = useCallback(async () => {
    if (wireGuardServers.length === 0) return;
    setIsProbingPublic(true);
    try {
      const endpoints = wireGuardServers.map((s) => {
        const [host, portStr] = s.endpoint.split(':');
        return { id: s.id, host, port: Number(portStr) || 51820, proto: 'UDP' };
      });
      const resp = await fetch('/api/probe', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ endpoints }),
      });
      if (resp.ok) {
        const data = (await resp.json()) as {
          results?: Record<string, { latencyMs: number; available: boolean }>;
        };
        setWireGuardServers((prev) => {
          const next = prev.map((s) => ({
            ...s,
            latencyMs: data.results?.[s.id]?.latencyMs ?? s.latencyMs,
          }));
          localStorage.setItem(STORAGE_WG_SERVERS, JSON.stringify(next));
          return next;
        });
      }
    } finally {
      setIsProbingPublic(false);
    }
  }, [wireGuardServers]);

  const probePublicServers = useCallback(async () => {
    await Promise.all([probeTorAnchors(), probeWireGuardNodes()]);
  }, [probeTorAnchors, probeWireGuardNodes]);

  const probePrivateProfiles = useCallback(async () => {
    if (openVpnProfiles.length === 0) return;
    setIsProbingPrivate(true);
    try {
      const endpoints = openVpnProfiles
        .filter((p) => !p.parseError)
        .map((p) => ({
          id: p.id,
          host: p.remoteHost,
          port: p.remotePort,
          proto: p.proto,
        }));
      const resp = await fetch('/api/probe', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ endpoints }),
      });
      if (resp.ok) {
        const data = (await resp.json()) as {
          results?: Record<string, { latencyMs: number; available: boolean }>;
        };
        setOpenVpnProfiles((prev) =>
          prev.map((p) => {
            const hit = data.results?.[p.id];
            return hit ? { ...p, latencyMs: hit.latencyMs, isAvailable: hit.available } : p;
          })
        );
        appendLog('OK', 'OPENVPN', 'Checked availability across Private Server endpoints.');
      }
    } finally {
      setIsProbingPrivate(false);
    }
  }, [openVpnProfiles, appendLog]);

  const verifyIpAndDnsNow = useCallback(async (): Promise<IpVerificationInfo | null> => {
    setIsVerifyingIp(true);
    try {
      const resp = await fetch('/api/verify');
      const data = await resp.json();
      if (!resp.ok) {
        appendLog('ERROR', 'VERIFY', data.error || 'DNS/IP verification failed.');
        showToast(data.error || 'Verification failed.');
        return null;
      }
      const info = data as IpVerificationInfo;
      setLastVerification(info);
      appendLog('OK', 'VERIFY', `IP=${info.ip} (${info.countryCode}) · DNS=${info.dnsLatencyMs}ms`);
      return info;
    } catch {
      appendLog('ERROR', 'VERIFY', 'Network verification request failed.');
      return null;
    } finally {
      setIsVerifyingIp(false);
    }
  }, [appendLog, showToast]);

  // Monitor live verification traffic bytes when connected
  useEffect(() => {
    if (!isConnectedStatus(tunnelStatus) || !settings.trafficMonitoringEnabled) {
      return;
    }
    const timer = setInterval(async () => {
      const start = performance.now();
      const res = await fetch('/api/health').catch(() => null);
      const txBytes = 128;
      const rxBytes = res && res.ok ? 256 : 0;
      const elapsedSec = Math.max(0.5, (settings.pollingIntervalMs || 1000) / 1000);
      setTrafficMetrics((prev) => {
        const nextTotal = prev.totalUsedBytes + txBytes + rxBytes;
        localStorage.setItem(STORAGE_USAGE, String(nextTotal));
        return {
          uploadBytesPerSec: Math.round(txBytes / elapsedSec),
          downloadBytesPerSec: Math.round(rxBytes / elapsedSec),
          sessionRxBytes: prev.sessionRxBytes + rxBytes,
          sessionTxBytes: prev.sessionTxBytes + txBytes,
          totalUsedBytes: nextTotal,
        };
      });
      void start;
    }, settings.pollingIntervalMs || 1000);

    return () => clearInterval(timer);
  }, [tunnelStatus, settings.trafficMonitoringEnabled, settings.pollingIntervalMs]);

  const transitionThemeWave = useCallback((targetGreen: boolean) => {
    setWaveTargetGreen(targetGreen);
    setWaveSeq((s) => s + 1);
  }, []);

  // Central Shield Connect / Disconnect handler
  const handleCentralShieldClick = useCallback(async () => {
    if (
      tunnelStatus === 'CONNECTING' ||
      tunnelStatus === 'AUTO_SELECTING' ||
      tunnelStatus === 'DISCONNECTING'
    ) {
      return;
    }

    if (isConnectedStatus(tunnelStatus)) {
      setTunnelStatus('DISCONNECTING');
      setStatusHeadline('DISCONNECTING');
      setStatusDetail('Closing active session...');
      setTimeout(() => {
        setTunnelStatus('DISCONNECTED');
        setActiveProtocol(null);
        setStatusHeadline('DISCONNECTED');
        setStatusDetail('Ready to establish verified session');
        setActiveServerLabel(null);
        setErrorMessage(null);
        setTrafficMetrics((prev) => ({
          ...prev,
          uploadBytesPerSec: 0,
          downloadBytesPerSec: 0,
          sessionRxBytes: 0,
          sessionTxBytes: 0,
        }));
        transitionThemeWave(false);
        appendLog('INFO', 'ENGINE', 'Session disconnected cleanly.');
      }, 320);
      return;
    }

    setErrorMessage(null);

    if (selectedCategory === 'PRIVATE') {
      const selected = openVpnProfiles.filter((p) => p.isSelected && !p.parseError);
      if (selected.length === 0) {
        setTunnelStatus('ERROR');
        setStatusHeadline('CONNECTION FAILED');
        setErrorMessage('Select at least one valid .ovpn profile in Private Server.');
        setStatusDetail('No Private Server selected.');
        appendLog('WARN', 'OPENVPN', 'Connect aborted: zero valid .ovpn profiles selected.');
        return;
      }

      if (selected.some((s) => s.requiresAuth) && !credentialStatus.hasCredentials) {
        setTunnelStatus('ERROR');
        setStatusHeadline('CONNECTION FAILED');
        setErrorMessage('OpenVPN credentials required. Import openbook id pass.txt or enter credentials.');
        setStatusDetail('OpenVPN credentials missing.');
        setShowCredModal(true);
        appendLog('WARN', 'SECURITY', 'OpenVPN connect blocked: credentials missing in encrypted vault.');
        return;
      }

      setTunnelStatus('CONNECTING');
      setActiveProtocol('OPENVPN');
      setStatusHeadline('CONNECTING');
      setStatusDetail(`Testing ${selected.length} selected .ovpn endpoint(s) for failover...`);

      const probeResp = await fetch('/api/probe', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          endpoints: selected.map((s) => ({
            id: s.id,
            host: s.remoteHost,
            port: s.remotePort,
            proto: s.proto,
          })),
        }),
      }).catch(() => null);

      const probeJson =
        probeResp && probeResp.ok
          ? ((await probeResp.json()) as {
              results?: Record<string, { latencyMs: number; available: boolean }>;
            })
          : {};

      const updated = openVpnProfiles.map((p) => {
        const hit = probeJson.results?.[p.id];
        return hit ? { ...p, latencyMs: hit.latencyMs, isAvailable: hit.available } : p;
      });
      setOpenVpnProfiles(updated);

      const reachable = selected.find((s) => probeJson.results?.[s.id]?.available);
      if (!reachable) {
        setTunnelStatus('ERROR');
        setStatusHeadline('CONNECTION FAILED');
        const msg = 'All selected OpenVPN endpoints failed TCP reachability checks.';
        setErrorMessage(msg);
        setStatusDetail(msg);
        appendLog('ERROR', 'OPENVPN', msg);
        return;
      }

      const verifyInfo = await verifyIpAndDnsNow();
      setActiveServerLabel(reachable.name);
      if (verifyInfo) {
        setTunnelStatus('CONNECTED');
        setStatusHeadline('CONNECTED');
        setStatusDetail(
          `Verified ${reachable.fileName} (${probeJson.results?.[reachable.id]?.latencyMs}ms TCP) · DNS ${verifyInfo.dnsLatencyMs}ms · Note: device-wide TUN routing requires Android APK`
        );
        transitionThemeWave(true);
        appendLog('OK', 'OPENVPN', `Verified endpoint ${reachable.remoteHost}:${reachable.remotePort} (${reachable.fileName})`);
      } else {
        setTunnelStatus('CONNECTED_NO_INTERNET');
        setStatusHeadline('CONNECTED — NO INTERNET');
        setStatusDetail('Endpoint reachable, but HTTPS verification failed.');
        transitionThemeWave(true);
      }
      return;
    }

    // PUBLIC SERVER
    setTunnelStatus('AUTO_SELECTING');
    setStatusHeadline('SELECTING SERVER');
    setStatusDetail(`Evaluating ${selectedPublicMode} endpoints...`);

    if (selectedPublicMode === 'WIREGUARD' && wireGuardServers.length === 0) {
      setTunnelStatus('ERROR');
      setStatusHeadline('CONNECTION FAILED');
      const msg = 'No WireGuard server configured. Import a .conf profile or sync a Worker node.';
      setErrorMessage(msg);
      setStatusDetail(msg);
      appendLog('WARN', 'WIREGUARD', msg);
      return;
    }

    const candidateList =
      selectedPublicMode === 'TOR'
        ? torNodes
        : selectedPublicMode === 'WIREGUARD'
        ? wireGuardServers
        : [...wireGuardServers, ...torNodes];

    const manual = candidateList.find((c) => c.id === selectedPublicServerId);
    const chosen = manual || candidateList[0];
    if (!chosen) {
      setTunnelStatus('ERROR');
      setStatusHeadline('CONNECTION FAILED');
      setErrorMessage('No Public Server available.');
      return;
    }

    const isTor = chosen.id.startsWith('tor_open_');
    setActiveProtocol(isTor ? 'TOR' : 'WIREGUARD');
    setActiveServerLabel(chosen.name);
    setTunnelStatus('CONNECTING');
    setStatusHeadline('CONNECTING');
    setStatusDetail(`Probing ${chosen.name} (${chosen.endpoint})...`);

    const [host, portStr] = chosen.endpoint.split(':');
    const probeResp = await fetch('/api/probe', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        endpoints: [
          {
            id: chosen.id,
            host,
            port: Number(portStr) || (isTor ? 443 : 51820),
            proto: isTor ? 'TCP' : 'UDP',
          },
        ],
      }),
    }).catch(() => null);

    const probeData =
      probeResp && probeResp.ok
        ? ((await probeResp.json()) as {
            results?: Record<string, { latencyMs: number; available: boolean; note: string }>;
          })
        : {};
    const probeRes = probeData.results?.[chosen.id];

    if (!probeRes?.available) {
      setTunnelStatus('ERROR');
      setStatusHeadline('CONNECTION FAILED');
      const msg = `Endpoint probe failed for ${chosen.name} (${probeRes?.note || 'Unreachable'}).`;
      setErrorMessage(msg);
      setStatusDetail(msg);
      appendLog('ERROR', isTor ? 'TOR' : 'WIREGUARD', msg);
      return;
    }

    const verifyInfo = await verifyIpAndDnsNow();
    if (verifyInfo) {
      setTunnelStatus('CONNECTED');
      setStatusHeadline('CONNECTED');
      setStatusDetail(
        `${probeRes.note} · DNS ${verifyInfo.dnsLatencyMs}ms · IP ${verifyInfo.ip} (Full TUN runs in Android APK)`
      );
      transitionThemeWave(true);
      appendLog('OK', isTor ? 'TOR' : 'WIREGUARD', `Verified ${chosen.name}: ${probeRes.note}`);
    } else {
      setTunnelStatus('CONNECTED_NO_INTERNET');
      setStatusHeadline('CONNECTED — NO INTERNET');
      setStatusDetail('Endpoint reached, but public HTTPS verification failed.');
      transitionThemeWave(true);
    }
  }, [
    tunnelStatus,
    selectedCategory,
    openVpnProfiles,
    credentialStatus.hasCredentials,
    selectedPublicMode,
    wireGuardServers,
    torNodes,
    selectedPublicServerId,
    appendLog,
    verifyIpAndDnsNow,
    transitionThemeWave,
  ]);

  // OVPN selection & import actions
  const persistSelectedIds = (list: OpenVpnProfileItem[]) => {
    const ids = list.filter((p) => p.isSelected).map((p) => p.id);
    localStorage.setItem(STORAGE_OVPN_SELECTED, JSON.stringify(ids));
  };

  const toggleOpenVpnProfile = (id: string) => {
    setOpenVpnProfiles((prev) => {
      const next = prev.map((p) => (p.id === id ? { ...p, isSelected: !p.isSelected } : p));
      persistSelectedIds(next);
      return next;
    });
  };

  const selectAllOpenVpn = () => {
    setOpenVpnProfiles((prev) => {
      const next = prev.map((p) => (p.parseError ? p : { ...p, isSelected: true }));
      persistSelectedIds(next);
      return next;
    });
  };

  const clearOpenVpnSelection = () => {
    setOpenVpnProfiles((prev) => {
      const next = prev.map((p) => ({ ...p, isSelected: false }));
      persistSelectedIds(next);
      return next;
    });
  };

  const handleImportOvpnFiles = async (files: FileList) => {
    const added: OpenVpnProfileItem[] = [];
    const customSaved: Array<{ fileName: string; rawConfig: string }> = (() => {
      try {
        return JSON.parse(localStorage.getItem(STORAGE_OVPN_CUSTOM) || '[]');
      } catch {
        return [];
      }
    })();

    for (const file of Array.from(files)) {
      const text = await file.text();
      const parsed = parseClientOvpnProfile(file.name, text);
      if (parsed.parseError) {
        showToast(`${file.name}: ${parsed.parseError}`);
        continue;
      }
      added.push(parsed);
      const idx = customSaved.findIndex((c) => c.fileName === parsed.fileName);
      if (idx >= 0) customSaved[idx] = { fileName: parsed.fileName, rawConfig: text };
      else customSaved.push({ fileName: parsed.fileName, rawConfig: text });
    }

    if (added.length > 0) {
      localStorage.setItem(STORAGE_OVPN_CUSTOM, JSON.stringify(customSaved));
      setOpenVpnProfiles((prev) => {
        const filtered = prev.filter((p) => !added.some((a) => a.id === p.id));
        const next = [...filtered, ...added];
        persistSelectedIds(next);
        return next;
      });
      showToast(`Imported ${added.length} .ovpn profile(s).`);
      appendLog('OK', 'OPENVPN', `Imported ${added.length} custom .ovpn profile(s).`);
    }
  };

  const deleteCustomOvpn = (id: string) => {
    setOpenVpnProfiles((prev) => {
      const target = prev.find((p) => p.id === id);
      const next = prev.filter((p) => p.id !== id);
      persistSelectedIds(next);
      if (target) {
        try {
          const saved = JSON.parse(localStorage.getItem(STORAGE_OVPN_CUSTOM) || '[]') as Array<{
            fileName: string;
            rawConfig: string;
          }>;
          localStorage.setItem(
            STORAGE_OVPN_CUSTOM,
            JSON.stringify(saved.filter((c) => c.fileName !== target.fileName))
          );
        } catch {
          // ignore
        }
      }
      return next;
    });
  };

  // Credential vault handlers
  const handleSaveCredentials = async (user: string, pass: string) => {
    const status = await saveOpenVpnCredentials(user, pass);
    setCredentialStatus(status);
    showToast('Credentials saved to AES-GCM vault.');
    appendLog('OK', 'SECURITY', 'OpenVPN credentials updated in AES-GCM vault.');
  };

  const handleImportCredentialFile = async (file: File) => {
    const raw = await file.text();
    const parsed = parseCredentialsText(raw);
    if (!parsed) {
      showToast('Invalid credential file format.');
      return;
    }
    await handleSaveCredentials(parsed.username, parsed.password);
  };

  const handleClearCredentials = async () => {
    const status = await clearOpenVpnCredentials();
    setCredentialStatus(status);
    showToast('Stored credentials cleared.');
    appendLog('INFO', 'SECURITY', 'Stored OpenVPN credentials cleared.');
  };

  // WireGuard + Worker handlers
  const handleImportWireGuardConf = (rawText: string, name: string, cc: string) => {
    const res = parseWireGuardConfig(rawText, name, cc, 'manual');
    if (!res.ok) {
      showToast(res.error);
      return;
    }
    setWireGuardServers((prev) => {
      const next = [res.profile, ...prev];
      localStorage.setItem(STORAGE_WG_SERVERS, JSON.stringify(next));
      return next;
    });
    setSelectedPublicMode('WIREGUARD');
    setSelectedPublicServerId(res.profile.id);
    showToast(`Saved WireGuard profile: ${res.profile.name}`);
    appendLog('OK', 'WIREGUARD', `Imported WireGuard peer ${res.profile.name} (${res.profile.endpoint})`);
  };

  const handleDeleteWireGuard = (id: string) => {
    setWireGuardServers((prev) => {
      const next = prev.filter((s) => s.id !== id);
      localStorage.setItem(STORAGE_WG_SERVERS, JSON.stringify(next));
      return next;
    });
  };

  const handleGenerateKeys = async () => {
    const resp = await fetch('/api/wireguard/keygen', { method: 'POST' }).catch(() => null);
    if (!resp || !resp.ok) {
      showToast('Failed to generate X25519 keys.');
      return null;
    }
    return (await resp.json()) as { publicKey: string; privateKey: string };
  };

  const handleCheckWorkerHealth = async (url: string) => {
    updateSettings({ workerBaseUrl: url });
    const resp = await fetch('/api/worker/health', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ url }),
    }).catch(() => null);
    if (!resp || !resp.ok) {
      const err = resp ? await resp.json().catch(() => ({})) : {};
      showToast((err as { error?: string }).error || 'Worker health check failed.');
      return;
    }
    const json = await resp.json();
    showToast(`Worker OK (${json.service || 'reachable'})`);
    appendLog('OK', 'WORKER', `Health check passed for ${url}`);
  };

  const handleSyncWorkerServers = async (url: string, bearerToken: string) => {
    updateSettings({ workerBaseUrl: url });
    if (bearerToken.trim()) await saveWorkerBearerToken(bearerToken);
    const token = bearerToken.trim() || (await getWorkerBearerToken());
    const resp = await fetch('/api/worker/servers', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ url, token }),
    }).catch(() => null);
    if (!resp || !resp.ok) {
      const err = resp ? await resp.json().catch(() => ({})) : {};
      showToast((err as { error?: string }).error || 'Worker sync failed.');
      return;
    }
    const data = (await resp.json()) as { servers?: VpnServerProfile[] };
    const list = data.servers || [];
    if (list.length === 0) {
      showToast('Worker returned 0 configured WireGuard nodes.');
    } else {
      setWireGuardServers(list);
      localStorage.setItem(STORAGE_WG_SERVERS, JSON.stringify(list));
      showToast(`Synced ${list.length} WireGuard server(s).`);
    }
  };

  const connectedTheme = useMemo(() => isConnectedStatus(tunnelStatus), [tunnelStatus]);
  const selectedOvpnCount = useMemo(
    () => openVpnProfiles.filter((p) => p.isSelected).length,
    [openVpnProfiles]
  );

  const bgGradient = connectedTheme
    ? 'linear-gradient(180deg, #052113 0%, #08321D 50%, #03150C 100%)'
    : 'linear-gradient(180deg, #210509 0%, #310910 50%, #170306 100%)';

  return (
    <div
      className={`relative min-h-screen transition-colors duration-700 ${
        connectedTheme ? 'cyber-grid-green' : 'cyber-grid-red'
      }`}
      style={{ backgroundImage: `${bgGradient}` }}
    >
      {/* Overlay grid texture */}
      <div
        aria-hidden="true"
        className={`pointer-events-none fixed inset-0 ${
          connectedTheme ? 'cyber-grid-green' : 'cyber-grid-red'
        }`}
      />

      <div className="relative z-10 mx-auto flex min-h-screen max-w-5xl flex-col px-4 pb-24 pt-4 sm:px-6">
        {/* Top Header Bar: ULTRA VPN + Settings icon on upper-right */}
        {!showSettings && (
          <header className="mb-4 flex items-center justify-between gap-4">
            <div className="min-w-0">
              <h1 className="font-display text-2xl font-extrabold tracking-widest text-white">
                ULTRA VPN
              </h1>
              <p
                className={`font-mono-tabular truncate text-xs ${
                  connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]'
                }`}
              >
                {statusHeadline}
                {activeServerLabel ? ` · ${activeServerLabel}` : ''}
              </p>
            </div>
            <button
              type="button"
              onClick={() => setShowSettings(true)}
              aria-label="Open Settings"
              className={`${
                connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red'
              } flex h-11 w-11 shrink-0 items-center justify-center rounded-xl transition hover:scale-105`}
            >
              <Settings
                className={`h-5 w-5 ${connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]'}`}
              />
            </button>
          </header>
        )}

        {/* Toast Notice */}
        {notice && (
          <div className="mb-3 rounded-xl border border-white/25 bg-black/75 px-4 py-2.5 text-xs text-white shadow-lg">
            {notice}
          </div>
        )}

        {/* Main Viewport */}
        <main className="flex-1">
          {showSettings ? (
            <SettingsView
              connectedTheme={connectedTheme}
              settings={settings}
              trafficMetrics={trafficMetrics}
              credentialStatus={credentialStatus}
              ovpnCount={openVpnProfiles.length}
              onBack={() => setShowSettings(false)}
              onUpdateSettings={updateSettings}
              onResetDataUsage={() => {
                localStorage.setItem(STORAGE_USAGE, '0');
                setTrafficMetrics((prev) => ({ ...prev, totalUsedBytes: 0 }));
                showToast('Persisted data usage reset to 0 MB.');
              }}
              onImportOvpnFiles={handleImportOvpnFiles}
              onImportCredentialFile={handleImportCredentialFile}
              onOpenCredentialModal={() => setShowCredModal(true)}
            />
          ) : activeTab === 'ULTRA_VPN' ? (
            <div className="space-y-4">
              <ServerCategoryTabs
                selectedCategory={selectedCategory}
                selectedOvpnCount={selectedOvpnCount}
                totalOvpnCount={openVpnProfiles.length}
                connectedTheme={connectedTheme}
                onSelectCategory={setSelectedCategory}
              />

              {/* Central 3D Shield Button + Three-Column Data Usage Panel */}
              <div className="flex flex-col items-center">
                <CentralShieldConnectButton
                  status={tunnelStatus}
                  connectedTheme={connectedTheme}
                  animationsEnabled={settings.animationsEnabled}
                  waveSeq={waveSeq}
                  waveTargetGreen={waveTargetGreen}
                  onClick={handleCentralShieldClick}
                />
                <p
                  className={`mt-1 max-w-xl text-center text-xs ${
                    tunnelStatus === 'CONNECTED_NO_INTERNET'
                      ? 'text-amber-300'
                      : 'text-white/75'
                  }`}
                >
                  {tunnelStatus === 'ERROR' && errorMessage ? errorMessage : statusDetail}
                </p>
              </div>

              <ThreeColumnDataPanel
                metrics={trafficMetrics}
                connectedTheme={connectedTheme}
              />

              {selectedCategory === 'PUBLIC' ? (
                <PublicServerPanel
                  connectedTheme={connectedTheme}
                  selectedMode={selectedPublicMode}
                  selectedServerId={selectedPublicServerId}
                  torNodes={torNodes}
                  wireGuardServers={wireGuardServers}
                  isProbing={isProbingPublic}
                  onSelectMode={(mode) => {
                    setSelectedPublicMode(mode);
                    if (mode === 'TOR' && !selectedPublicServerId?.startsWith('tor_open_')) {
                      setSelectedPublicServerId('tor_open_auto');
                    } else if (mode === 'WIREGUARD' && selectedPublicServerId?.startsWith('tor_open_')) {
                      setSelectedPublicServerId(wireGuardServers[0]?.id ?? null);
                    }
                  }}
                  onSelectServer={setSelectedPublicServerId}
                  onProbe={probePublicServers}
                  onDeleteWireGuard={handleDeleteWireGuard}
                />
              ) : (
                <PrivateServerPanel
                  connectedTheme={connectedTheme}
                  profiles={openVpnProfiles}
                  credentialStatus={credentialStatus}
                  isProbing={isProbingPrivate}
                  onToggleProfile={toggleOpenVpnProfile}
                  onSelectAll={selectAllOpenVpn}
                  onClearSelection={clearOpenVpnSelection}
                  onProbe={probePrivateProfiles}
                  onImportOvpnFiles={handleImportOvpnFiles}
                  onDeleteCustomOvpn={deleteCustomOvpn}
                  onOpenCredentialModal={() => setShowCredModal(true)}
                  onImportCredentialFile={handleImportCredentialFile}
                />
              )}
            </div>
          ) : activeTab === 'LOGS' ? (
            <LogsView
              connectedTheme={connectedTheme}
              logs={logs}
              onClearLogs={() => setLogs([])}
            />
          ) : activeTab === 'INFO' ? (
            <InfoView
              connectedTheme={connectedTheme}
              tunnelStatus={tunnelStatus}
              activeProtocol={activeProtocol}
              activeServerLabel={activeServerLabel}
              settings={settings}
              lastVerification={lastVerification}
              isVerifying={isVerifyingIp}
              onVerifyNow={() => {
                void verifyIpAndDnsNow();
              }}
            />
          ) : activeTab === 'ABOUT' ? (
            <AboutView connectedTheme={connectedTheme} />
          ) : (
            <MoreView
              connectedTheme={connectedTheme}
              initialWorkerUrl={settings.workerBaseUrl}
              onImportWireGuardConf={handleImportWireGuardConf}
              onGenerateWireGuardKeys={handleGenerateKeys}
              onCheckWorkerHealth={handleCheckWorkerHealth}
              onSyncWorkerServers={handleSyncWorkerServers}
            />
          )}
        </main>
      </div>

      {/* Fixed Bottom Navigation: Logs | Info | Ultra VPN | About | More */}
      {!showSettings && (
        <nav
          aria-label="Main Navigation"
          className="fixed bottom-0 left-0 right-0 z-40 px-3 pb-2.5 pt-1"
        >
          <div
            className={`${
              connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red'
            } mx-auto grid max-w-5xl grid-cols-5 gap-1 rounded-2xl p-1.5 backdrop-blur-md`}
          >
            {(
              [
                { id: 'LOGS', label: 'Logs', Icon: List },
                { id: 'INFO', label: 'Info', Icon: Server },
                { id: 'ULTRA_VPN', label: 'Ultra VPN', Icon: Shield },
                { id: 'ABOUT', label: 'About', Icon: Info },
                { id: 'MORE', label: 'More', Icon: MoreHorizontal },
              ] as const
            ).map(({ id, label, Icon }) => {
              const active = activeTab === id;
              return (
                <button
                  key={id}
                  type="button"
                  onClick={() => setActiveTab(id)}
                  className={`flex min-h-[46px] flex-col items-center justify-center rounded-xl px-1 py-1 text-[11px] font-medium transition ${
                    active
                      ? connectedTheme
                        ? 'border border-[#33FF9E]/70 bg-[#00FF88]/15 text-white'
                        : 'border border-[#FF4D6A]/70 bg-[#FF2E4D]/20 text-white'
                      : 'text-white/60 hover:text-white'
                  }`}
                >
                  <Icon
                    className={`h-4 w-4 ${
                      active
                        ? connectedTheme
                          ? 'text-[#52FFAE]'
                          : 'text-[#FF5C77]'
                        : 'text-white/60'
                    }`}
                  />
                  <span className="mt-0.5 truncate">{label}</span>
                </button>
              );
            })}
          </div>
        </nav>
      )}

      {showCredModal && (
        <CredentialModal
          connectedTheme={connectedTheme}
          credentialStatus={credentialStatus}
          onClose={() => setShowCredModal(false)}
          onSave={handleSaveCredentials}
          onClear={handleClearCredentials}
          onImportFile={handleImportCredentialFile}
        />
      )}
    </div>
  );
}

export default App;
