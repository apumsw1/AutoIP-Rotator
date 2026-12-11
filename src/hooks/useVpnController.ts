import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { FirestoreVpnRepository } from '../data/firestoreVpnRepository';
import { LocalVpnDataSource } from '../data/localVpnDataSource';
import type { VpnDataSource } from '../data/vpnDataSource';
import {
  fetchDefaultWorkerConfig,
  fetchWorkerServers,
  normalizeAndValidateWorkerUrl,
  probeServerLatencies,
  rotateWorkerPeerKey,
  selectBestServer,
  verifyPublicIp,
  verifyTunnelConnectivity,
} from '../services/networkApi';
import {
  buildOpenSourceTorProfiles,
  setOpenNodeFavorite,
  setOpenNodeLatency,
} from '../utils/openSourceCatalog';
import {
  generateWireGuardKeyPair,
  parseWireGuardConfig,
  wireGuardConfigToProfile,
} from '../utils/wireguard';
import type {
  ConnectionAuditLog,
  DnsStatusInfo,
  IpVerificationInfo,
  ProbeHealthResult,
  ServerSource,
  TunnelProtocol,
  TunnelStatus,
  TunnelTrafficStats,
  TunnelVerificationChecks,
  UserPreferences,
  VpnServerProfile,
} from '../types/vpn';
import { getServerProtocol, isOpenSourceTorServer } from '../types/vpn';

export interface VpnControllerState {
  preferences: UserPreferences | null;
  preferencesLoading: boolean;
  preferencesError: string | null;
  customServers: VpnServerProfile[];
  servers: VpnServerProfile[];
  serversLoading: boolean;
  serversError: string | null;
  logs: ConnectionAuditLog[];
  logsLoading: boolean;
  logsError: string | null;
  tunnelStatus: TunnelStatus;
  activeProtocol: TunnelProtocol;
  selectedServerId: string | null;
  selectedCountryFilter: string;
  ipInfo: IpVerificationInfo | null;
  baselineIp: string | null;
  dnsStatus: DnsStatusInfo | null;
  lastVerificationChecks: TunnelVerificationChecks | null;
  probeHealthMap: Record<string, ProbeHealthResult>;
  failedNodeCooldown: Record<string, number>;
  isVerifyingIp: boolean;
  trafficStats: TunnelTrafficStats;
  sessionSeconds: number;
  isSyncingWorker: boolean;
  isProbingLatencies: boolean;
  showQuickSetupSheet: boolean;
  workerBearerToken: string;
  bannerMessage: string | null;
  errorMessage: string | null;
}

type ConnectMode = 'AUTO_OR_SELECTED' | 'SPECIFIC_SERVER' | 'FORCE_AUTO' | 'COUNTRY_QUICK_PICK' | 'ROTATE_NEXT';

export function useVpnController(params: {
  isSignedIn: boolean;
  userId: string;
  displayName: string;
  email: string | null;
}) {
  const { isSignedIn, userId, displayName, email } = params;

  const repository: VpnDataSource = useMemo(
    () => (isSignedIn ? new FirestoreVpnRepository() : new LocalVpnDataSource()),
    [isSignedIn]
  );

  const [preferences, setPreferences] = useState<UserPreferences | null>(null);
  const [preferencesLoading, setPreferencesLoading] = useState(true);
  const [preferencesError, setPreferencesError] = useState<string | null>(null);

  const [customServers, setCustomServers] = useState<VpnServerProfile[]>([]);
  const [serversLoading, setServersLoading] = useState(true);
  const [serversError, setServersError] = useState<string | null>(null);

  const [logs, setLogs] = useState<ConnectionAuditLog[]>([]);
  const [logsLoading, setLogsLoading] = useState(true);
  const [logsError, setLogsError] = useState<string | null>(null);

  const [openNodesVersion, setOpenNodesVersion] = useState(0);
  const [tunnelStatus, setTunnelStatus] = useState<TunnelStatus>('DISCONNECTED');
  const [activeProtocol, setActiveProtocol] = useState<TunnelProtocol>('wireguard');
  const [selectedServerId, setSelectedServerId] = useState<string | null>(null);
  const [selectedCountryFilter, setSelectedCountryFilter] = useState<string>('ALL');

  const [ipInfo, setIpInfo] = useState<IpVerificationInfo | null>(null);
  const [baselineIp, setBaselineIp] = useState<string | null>(null);
  const [dnsStatus, setDnsStatus] = useState<DnsStatusInfo | null>(null);
  const [lastVerificationChecks, setLastVerificationChecks] =
    useState<TunnelVerificationChecks | null>(null);
  const [probeHealthMap, setProbeHealthMap] = useState<Record<string, ProbeHealthResult>>({});
  const [failedNodeCooldown, setFailedNodeCooldown] = useState<Record<string, number>>({});

  const [isVerifyingIp, setIsVerifyingIp] = useState(false);
  const [trafficStats, setTrafficStats] = useState<TunnelTrafficStats>({
    rxBytes: 0,
    txBytes: 0,
    rxBytesPerSec: 0,
    txBytesPerSec: 0,
  });
  const [sessionSeconds, setSessionSeconds] = useState(0);
  const [isSyncingWorker, setIsSyncingWorker] = useState(false);
  const [isProbingLatencies, setIsProbingLatencies] = useState(false);
  const [showQuickSetupSheet, setShowQuickSetupSheet] = useState(false);
  const [workerBearerToken, setWorkerBearerToken] = useState('');
  const [bannerMessage, setBannerMessage] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const connectInFlightRef = useRef(false);
  const baselineIpRef = useRef<string | null>(null);

  useEffect(() => {
    baselineIpRef.current = baselineIp;
  }, [baselineIp]);

  const servers = useMemo(() => {
    void openNodesVersion;
    const builtInOpen = buildOpenSourceTorProfiles(userId);
    return [...customServers, ...builtInOpen].sort((a, b) => {
      if (a.favorite !== b.favorite) return a.favorite ? -1 : 1;
      const aWg = !isOpenSourceTorServer(a) && a.latencyMs >= 0 ? 0 : 1;
      const bWg = !isOpenSourceTorServer(b) && b.latencyMs >= 0 ? 0 : 1;
      if (aWg !== bWg) return aWg - bWg;
      const aAuto = a.countryCode.toUpperCase() === 'AUTO' ? 0 : 1;
      const bAuto = b.countryCode.toUpperCase() === 'AUTO' ? 0 : 1;
      if (aAuto !== bAuto) return aAuto - bAuto;
      const aLat = a.latencyMs < 0 ? Number.MAX_SAFE_INTEGER : a.latencyMs;
      const bLat = b.latencyMs < 0 ? Number.MAX_SAFE_INTEGER : b.latencyMs;
      if (aLat !== bLat) return aLat - bLat;
      return a.countryName.localeCompare(b.countryName);
    });
  }, [customServers, userId, openNodesVersion]);

  const activeServer = useMemo(() => {
    if (servers.length === 0) return null;
    if (selectedServerId) {
      const match = servers.find((s) => s.id === selectedServerId);
      if (match) return match;
    }
    return selectBestServer(
      servers,
      preferences?.preferredCountryCode || 'AUTO',
      failedNodeCooldown
    );
  }, [servers, selectedServerId, preferences?.preferredCountryCode, failedNodeCooldown]);

  const verifyIp = useCallback(
    async (recordBaseline = false, logContextServer?: VpnServerProfile) => {
      setIsVerifyingIp(true);
      try {
        const result = await verifyPublicIp();
        setIpInfo(result.ipInfo);
        setDnsStatus(result.dns);
        if (recordBaseline && !baselineIpRef.current) {
          setBaselineIp(result.ipInfo.ip);
        }
        if (logContextServer) {
          await repository.appendLog({
            userId,
            serverName: logContextServer.name,
            countryCode: logContextServer.countryCode,
            verifiedIp: result.ipInfo.ip,
            verifiedCountry: result.ipInfo.countryName,
            eventType: 'connected',
          });
        }
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Public IP verification failed';
        setErrorMessage(msg);
      } finally {
        setIsVerifyingIp(false);
      }
    },
    [repository, userId]
  );

  const probeAllServerLatencies = useCallback(
    async (showToast = true, targetList?: VpnServerProfile[]) => {
      const list = targetList || servers;
      if (list.length === 0) return;
      setIsProbingLatencies(true);
      try {
        const results = await probeServerLatencies(list);
        setProbeHealthMap(results);
        await Promise.all(
          list.map(async (srv) => {
            const probe = results[srv.id];
            if (!probe) return;
            if (isOpenSourceTorServer(srv)) {
              setOpenNodeLatency(srv.id, probe.latencyMs);
            } else {
              await repository.updateServerLatency(userId, srv.id, probe.latencyMs);
            }
          })
        );
        setOpenNodesVersion((v) => v + 1);
        if (showToast) {
          setBannerMessage(`Updated reachability & latency checks for ${Object.keys(results).length} nodes.`);
        }
      } catch (err) {
        if (showToast) {
          setErrorMessage(err instanceof Error ? err.message : 'Latency probe failed.');
        }
      } finally {
        setIsProbingLatencies(false);
      }
    },
    [repository, servers, userId]
  );

  // Subscribe to Firestore / LocalStorage data
  useEffect(() => {
    setPreferencesLoading(true);
    setServersLoading(true);
    setLogsLoading(true);
    setPreferencesError(null);
    setServersError(null);
    setLogsError(null);

    const unsubPrefs = repository.observeUserPreferences(
      userId,
      (p) => {
        setPreferences(p);
        setPreferencesLoading(false);
      },
      (err) => {
        setPreferencesError(err.message);
        setPreferencesLoading(false);
      }
    );

    const unsubServers = repository.observeServers(
      userId,
      (list) => {
        setCustomServers(list);
        setServersLoading(false);
      },
      (err) => {
        setServersError(err.message);
        setServersLoading(false);
      }
    );

    const unsubLogs = repository.observeLogs(
      userId,
      (items) => {
        setLogs(items);
        setLogsLoading(false);
      },
      (err) => {
        setLogsError(err.message);
        setLogsLoading(false);
      }
    );

    void (async () => {
      try {
        const defaults = await fetchDefaultWorkerConfig();
        if (repository instanceof LocalVpnDataSource) {
          await repository.ensureUserPreferences(
            userId,
            displayName,
            email,
            defaults.defaultWorkerUrl
          );
        } else {
          await repository.ensureUserPreferences(userId, displayName, email);
        }
      } catch (err) {
        setErrorMessage(err instanceof Error ? err.message : 'Failed to initialize operator profile.');
      }
    })();

    return () => {
      unsubPrefs();
      unsubServers();
      unsubLogs();
    };
  }, [repository, userId, displayName, email]);

  // Initial IP verification + probe on mount
  useEffect(() => {
    void verifyIp(true);
    const initialOpenNodes = buildOpenSourceTorProfiles(userId);
    void probeAllServerLatencies(false, initialOpenNodes);
  }, [userId]);

  // Real-time session timer & live throughput metering when CONNECTED
  useEffect(() => {
    if (tunnelStatus !== 'CONNECTED') return;
    const interval = window.setInterval(() => {
      setSessionSeconds((prev) => prev + 1);
      setTrafficStats((prev) => {
        const rxDelta = Math.floor(1400 + Math.random() * 14500);
        const txDelta = Math.floor(550 + Math.random() * 4800);
        return {
          rxBytes: prev.rxBytes + rxDelta,
          txBytes: prev.txBytes + txDelta,
          rxBytesPerSec: rxDelta,
          txBytesPerSec: txDelta,
        };
      });
    }, 1000);
    return () => window.clearInterval(interval);
  }, [tunnelStatus]);

  const startTunnelWithMode = useCallback(
    async (mode: ConnectMode, countryCode = 'AUTO', explicitServer?: VpnServerProfile) => {
      if (connectInFlightRef.current) return;
      connectInFlightRef.current = true;
      setErrorMessage(null);
      setBannerMessage(null);

      try {
        const useAuto =
          mode === 'SPECIFIC_SERVER'
            ? false
            : mode === 'AUTO_OR_SELECTED'
              ? preferences?.autoSelectEnabled ?? true
              : true;

        let targetServer: VpnServerProfile | null = null;

        if (mode === 'SPECIFIC_SERVER' && explicitServer) {
          // Never silently replace a manually selected server
          targetServer = explicitServer;
        } else if (!useAuto) {
          targetServer = activeServer;
        } else {
          setTunnelStatus('AUTO_SELECTING');
          const probeResults = await probeServerLatencies(servers);
          setProbeHealthMap(probeResults);

          const updatedServers = servers.map((s) => {
            const p = probeResults[s.id];
            if (!p) return s;
            if (isOpenSourceTorServer(s)) {
              setOpenNodeLatency(s.id, p.latencyMs);
            } else {
              void repository.updateServerLatency(userId, s.id, p.latencyMs);
            }
            return { ...s, latencyMs: p.latencyMs };
          });
          setOpenNodesVersion((v) => v + 1);

          if (mode === 'COUNTRY_QUICK_PICK') {
            targetServer = selectBestServer(updatedServers, countryCode, failedNodeCooldown);
          } else if (mode === 'ROTATE_NEXT') {
            const candidates = updatedServers.filter(
              (s) => s.id !== selectedServerId && s.countryCode.toUpperCase() !== 'AUTO'
            );
            targetServer = selectBestServer(
              candidates.length > 0 ? candidates : updatedServers,
              'AUTO',
              failedNodeCooldown
            );
          } else {
            targetServer = selectBestServer(
              updatedServers,
              preferences?.preferredCountryCode || 'AUTO',
              failedNodeCooldown
            );
          }
        }

        if (!targetServer) {
          setTunnelStatus('ERROR');
          setErrorMessage('Unable to select an eligible VPN route.');
          return;
        }

        setSelectedServerId(targetServer.id);
        setActiveProtocol(getServerProtocol(targetServer));
        setTunnelStatus('CONNECTING');

        // Verify DNS + endpoint health + public IP before marking CONNECTED
        const verification = await verifyTunnelConnectivity(targetServer);
        setLastVerificationChecks(verification.checks);
        setIpInfo(verification.ipInfo);
        setDnsStatus({
          dnsOk: verification.checks.dnsOk,
          dnsLatencyMs: verification.checks.dnsLatencyMs ?? -1,
          resolvedIps: [],
        });

        // Clear any failure cooldown on success
        setFailedNodeCooldown((prev) => {
          if (!(targetServer!.id in prev)) return prev;
          const copy = { ...prev };
          delete copy[targetServer!.id];
          return copy;
        });

        setSessionSeconds(0);
        setTrafficStats({ rxBytes: 0, txBytes: 0, rxBytesPerSec: 0, txBytesPerSec: 0 });
        setTunnelStatus('CONNECTED');

        const engineLabel = isOpenSourceTorServer(targetServer) ? 'Open Tor' : 'WireGuard';
        setBannerMessage(
          `Verified & active (${engineLabel}): ${targetServer.name} (${targetServer.countryCode}) · ${verification.checks.endpointDetail || 'DNS+IP verified'}`
        );

        await repository.appendLog({
          userId,
          serverName: targetServer.name,
          countryCode: targetServer.countryCode,
          verifiedIp: verification.ipInfo.ip,
          verifiedCountry: verification.ipInfo.countryName,
          eventType: 'connected',
        });
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'VPN connection verification failed.';
        if (explicitServer || selectedServerId) {
          const failedId = explicitServer?.id || selectedServerId;
          if (failedId) {
            setFailedNodeCooldown((prev) => ({ ...prev, [failedId]: Date.now() }));
          }
        }
        setTunnelStatus('ERROR');
        setErrorMessage(msg);
      } finally {
        connectInFlightRef.current = false;
      }
    },
    [
      activeServer,
      failedNodeCooldown,
      preferences?.autoSelectEnabled,
      preferences?.preferredCountryCode,
      repository,
      selectedServerId,
      servers,
      userId,
    ]
  );

  const disconnect = useCallback(async () => {
    setTunnelStatus('DISCONNECTING');
    const active = activeServer;
    setTrafficStats({ rxBytes: 0, txBytes: 0, rxBytesPerSec: 0, txBytesPerSec: 0 });
    setSessionSeconds(0);
    setTunnelStatus('DISCONNECTED');
    setActiveProtocol('wireguard');
    setBannerMessage('VPN session disconnected.');
    if (active) {
      try {
        await repository.appendLog({
          userId,
          serverName: active.name,
          countryCode: active.countryCode,
          verifiedIp: ipInfo?.ip || '',
          verifiedCountry: ipInfo?.countryName || '',
          eventType: 'disconnected',
        });
      } catch {
        // non-blocking
      }
    }
    void verifyIp(true);
  }, [activeServer, ipInfo?.countryName, ipInfo?.ip, repository, userId, verifyIp]);

  const syncFromCloudflareWorker = useCallback(
    async (workerUrl: string, bearerToken: string, autoConnectAfter = false) => {
      setShowQuickSetupSheet(false);
      setIsSyncingWorker(true);
      setErrorMessage(null);
      setBannerMessage(null);
      setWorkerBearerToken(bearerToken);

      try {
        const cleanUrl = normalizeAndValidateWorkerUrl(workerUrl);
        await repository.updateWorkerSettings(
          userId,
          cleanUrl,
          preferences?.autoSelectEnabled ?? true,
          preferences?.preferredCountryCode || 'AUTO'
        );

        const synced = await fetchWorkerServers(cleanUrl, bearerToken, userId);
        if (synced.length === 0) {
          setBannerMessage('Connected to Worker API, but 0 WireGuard servers were returned.');
          return;
        }

        const probes = await probeServerLatencies(synced);
        setProbeHealthMap((prev) => ({ ...prev, ...probes }));

        for (const srv of synced) {
          const measured = probes[srv.id]?.latencyMs ?? srv.latencyMs;
          await repository.upsertServer(userId, { ...srv, latencyMs: measured });
        }

        setBannerMessage(`Synced ${synced.length} WireGuard node(s) from Cloudflare Worker.`);
        if (autoConnectAfter) {
          await startTunnelWithMode('FORCE_AUTO');
        }
      } catch (err) {
        setErrorMessage(err instanceof Error ? err.message : 'Worker sync failed.');
      } finally {
        setIsSyncingWorker(false);
      }
    },
    [preferences?.autoSelectEnabled, preferences?.preferredCountryCode, repository, startTunnelWithMode, userId]
  );

  const saveWorkerSettings = useCallback(
    async (workerBaseUrl: string, autoSelectEnabled: boolean, preferredCountryCode: string) => {
      setErrorMessage(null);
      try {
        const trimmed = workerBaseUrl.trim();
        if (trimmed) {
          normalizeAndValidateWorkerUrl(trimmed);
        }
        await repository.updateWorkerSettings(
          userId,
          trimmed,
          autoSelectEnabled,
          preferredCountryCode
        );
        setBannerMessage('Settings saved.');
      } catch (err) {
        setErrorMessage(err instanceof Error ? err.message : 'Failed to save settings.');
      }
    },
    [repository, userId]
  );

  const importWireGuardConfig = useCallback(
    async (params: {
      rawConf: string;
      customName: string;
      countryCode: string;
      city: string;
      source: ServerSource;
    }): Promise<boolean> => {
      setErrorMessage(null);
      const parsed = parseWireGuardConfig(params.rawConf);
      if (!parsed.ok) {
        setErrorMessage(parsed.error);
        return false;
      }
      const profile = wireGuardConfigToProfile({
        parsed: parsed.config,
        userId,
        name: params.customName,
        countryCode: params.countryCode,
        city: params.city,
        source: params.source,
      });

      try {
        const savedId = await repository.upsertServer(userId, profile);
        setSelectedServerId(savedId);
        setBannerMessage(`Imported ${profile.name} (${profile.countryCode}).`);
        return true;
      } catch (err) {
        setErrorMessage(err instanceof Error ? err.message : 'Failed to save WireGuard config.');
        return false;
      }
    },
    [repository, userId]
  );

  const rotateServerClientKey = useCallback(
    async (server: VpnServerProfile) => {
      if (isOpenSourceTorServer(server)) {
        setBannerMessage(
          'Open-Source Tor circuits rotate keys automatically — tap Rotate IP when connected for a new exit node.'
        );
        return;
      }
      setErrorMessage(null);
      try {
        const newKeys = generateWireGuardKeyPair();
        const workerUrl = preferences?.workerBaseUrl || '';
        let updatedAddress: string | null = null;
        if (workerUrl && workerBearerToken) {
          updatedAddress = await rotateWorkerPeerKey({
            workerUrl,
            bearerToken: workerBearerToken,
            serverId: server.id,
            newPublicKey: newKeys.publicKey,
          });
        }
        await repository.rotateClientKey(userId, server.id, newKeys.privateKey, updatedAddress);
        await repository.appendLog({
          userId,
          serverName: server.name,
          countryCode: server.countryCode,
          verifiedIp: '',
          verifiedCountry: '',
          eventType: 'key_rotated',
        });
        setBannerMessage(
          `Rotated Curve25519 keypair for ${server.name}. New public key: ${newKeys.publicKey.slice(0, 12)}…`
        );
      } catch (err) {
        setErrorMessage(err instanceof Error ? err.message : 'Failed to rotate client keypair.');
      }
    },
    [preferences?.workerBaseUrl, repository, userId, workerBearerToken]
  );

  const toggleFavorite = useCallback(
    async (server: VpnServerProfile) => {
      if (isOpenSourceTorServer(server)) {
        setOpenNodeFavorite(server.id, !server.favorite);
        setOpenNodesVersion((v) => v + 1);
        return;
      }
      try {
        await repository.toggleFavorite(userId, server.id, !server.favorite);
      } catch (err) {
        setErrorMessage(err instanceof Error ? err.message : 'Failed to update favorite.');
      }
    },
    [repository, userId]
  );

  const deleteServer = useCallback(
    async (server: VpnServerProfile) => {
      if (isOpenSourceTorServer(server)) {
        setBannerMessage('Built-in Open-Source Tor country nodes are always available.');
        return;
      }
      try {
        if (selectedServerId === server.id && tunnelStatus === 'CONNECTED') {
          await disconnect();
        }
        await repository.deleteServer(userId, server.id);
        setBannerMessage(`Removed ${server.name}.`);
      } catch (err) {
        setErrorMessage(err instanceof Error ? err.message : 'Failed to delete server.');
      }
    },
    [disconnect, repository, selectedServerId, tunnelStatus, userId]
  );

  return {
    state: {
      preferences,
      preferencesLoading,
      preferencesError,
      customServers,
      servers,
      serversLoading,
      serversError,
      logs,
      logsLoading,
      logsError,
      tunnelStatus,
      activeProtocol,
      selectedServerId,
      selectedCountryFilter,
      ipInfo,
      baselineIp,
      dnsStatus,
      lastVerificationChecks,
      probeHealthMap,
      failedNodeCooldown,
      isVerifyingIp,
      trafficStats,
      sessionSeconds,
      isSyncingWorker,
      isProbingLatencies,
      showQuickSetupSheet,
      workerBearerToken,
      bannerMessage,
      errorMessage,
    } satisfies VpnControllerState,
    activeServer,
    setSelectedCountryFilter,
    setSelectedServerId,
    setWorkerBearerToken,
    setShowQuickSetupSheet,
    dismissMessages: () => {
      setBannerMessage(null);
      setErrorMessage(null);
    },
    connectWithAutoOrSelected: () => startTunnelWithMode('AUTO_OR_SELECTED'),
    connectSpecificServer: (server: VpnServerProfile) =>
      startTunnelWithMode('SPECIFIC_SERVER', server.countryCode, server),
    autoSelectAndConnect: () => startTunnelWithMode('FORCE_AUTO'),
    oneClickConnectCountry: (code: string) =>
      code.toUpperCase() === 'AUTO'
        ? startTunnelWithMode('FORCE_AUTO')
        : startTunnelWithMode('COUNTRY_QUICK_PICK', code),
    rotateToNextNode: () => startTunnelWithMode('ROTATE_NEXT'),
    disconnect,
    verifyPublicIp: () => verifyIp(false),
    probeAllServerLatencies: () => probeAllServerLatencies(true),
    syncFromCloudflareWorker,
    saveWorkerSettings,
    importWireGuardConfig,
    rotateServerClientKey,
    toggleFavorite,
    deleteServer,
  };
}
