import {
  ArrowDown,
  ArrowUp,
  CheckCircle2,
  ChevronRight,
  Download,
  Globe,
  RefreshCw,
  ArrowLeftRight,
  Shield,
  ShieldCheck,
  Sparkles,
  Zap,
} from 'lucide-react';
import type {
  DnsStatusInfo,
  IpVerificationInfo,
  TunnelStatus,
  TunnelTrafficStats,
  TunnelVerificationChecks,
  VpnServerProfile,
} from '../types/vpn';
import {
  buildWireGuardConfigString,
  countryCodeToFlag,
  formatBytes,
  formatDuration,
  isOpenSourceTorServer,
} from '../types/vpn';
import { PowerCoreOrb, WaveformCanvas } from './WaveformCanvas';

interface DashboardViewProps {
  tunnelStatus: TunnelStatus;
  activeServer: VpnServerProfile | null;
  servers: VpnServerProfile[];
  autoSelectEnabled: boolean;
  sessionSeconds: number;
  ipInfo: IpVerificationInfo | null;
  baselineIp: string | null;
  dnsStatus: DnsStatusInfo | null;
  lastVerificationChecks: TunnelVerificationChecks | null;
  isVerifyingIp: boolean;
  trafficStats: TunnelTrafficStats;
  onConnectClick: () => void;
  onAutoConnectClick: () => void;
  onQuickCountryConnect: (countryCode: string) => void;
  onRotateNodeClick: () => void;
  onDisconnectClick: () => void;
  onVerifyIpClick: () => void;
  onOpenCountries: () => void;
  onOpenQuickSetup: () => void;
}

export function DashboardView({
  tunnelStatus,
  activeServer,
  servers,
  autoSelectEnabled,
  sessionSeconds,
  ipInfo,
  baselineIp,
  dnsStatus,
  lastVerificationChecks,
  isVerifyingIp,
  trafficStats,
  onConnectClick,
  onAutoConnectClick,
  onQuickCountryConnect,
  onRotateNodeClick,
  onDisconnectClick,
  onVerifyIpClick,
  onOpenCountries,
  onOpenQuickSetup,
}: DashboardViewProps) {
  const isConnected = tunnelStatus === 'CONNECTED';
  const isBusy =
    tunnelStatus === 'CONNECTING' ||
    tunnelStatus === 'AUTO_SELECTING' ||
    tunnelStatus === 'DISCONNECTING';
  const isError = tunnelStatus === 'ERROR';

  const statusLabel =
    tunnelStatus === 'CONNECTED'
      ? 'Tunnel Verified'
      : tunnelStatus === 'CONNECTING'
        ? 'Verifying Handshake & DNS…'
        : tunnelStatus === 'AUTO_SELECTING'
          ? 'Probing Best Node…'
          : tunnelStatus === 'DISCONNECTING'
            ? 'Closing Session…'
            : tunnelStatus === 'ERROR'
              ? 'Verification Fault'
              : 'Ready to Connect';

  const statusColorClass = isError
    ? 'text-[#FF385C] border-[#FF385C]/60 bg-[#3E101C]/60'
    : isBusy
      ? 'text-[#FFB800] border-[#FFB800]/60 bg-[#3A2906]/60'
      : isConnected
        ? 'text-[#00FF88] border-[#00FF88]/60 bg-[#073B22]/60'
        : 'text-[#00F0FF] border-[#00F0FF]/50 bg-[#063B44]/50';

  const countryBuckets = (() => {
    const map = new Map<string, { name: string; minPing: number | null }>();
    for (const s of servers) {
      const code = s.countryCode.toUpperCase();
      if (code === 'AUTO') continue;
      const existing = map.get(code);
      const ping = s.latencyMs >= 0 ? s.latencyMs : null;
      if (!existing) {
        map.set(code, { name: s.countryName, minPing: ping });
      } else if (ping !== null && (existing.minPing === null || ping < existing.minPing)) {
        existing.minPing = ping;
      }
    }
    return [...map.entries()].sort((a, b) => {
      const ap = a[1].minPing ?? Number.MAX_SAFE_INTEGER;
      const bp = b[1].minPing ?? Number.MAX_SAFE_INTEGER;
      return ap - bp;
    });
  })();

  const ipChanged = Boolean(isConnected && baselineIp && ipInfo && baselineIp !== ipInfo.ip);

  const handleDownloadConf = () => {
    if (!activeServer || isOpenSourceTorServer(activeServer)) return;
    const content = buildWireGuardConfigString(activeServer);
    const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${activeServer.countryCode.toLowerCase()}-${activeServer.id}.conf`;
    a.click();
    URL.revokeObjectURL(url);
  };

  return (
    <div className="max-w-5xl mx-auto space-y-5">
      {/* 1-Tap Country & Auto-Connect Strip */}
      <div className="flex items-center gap-2 overflow-x-auto pb-1">
        <button
          type="button"
          disabled={isBusy}
          onClick={() => (servers.length > 0 ? onAutoConnectClick() : onOpenQuickSetup())}
          className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border text-xs font-mono font-semibold whitespace-nowrap shrink-0 transition-colors ${
            isConnected && autoSelectEnabled
              ? 'bg-[#00FF88]/20 border-[#00FF88] text-[#00FF88]'
              : 'bg-[#0B1C15] border-[#00FF88]/50 text-[#00FF88] hover:bg-[#10281E]'
          }`}
        >
          <Zap className="w-3.5 h-3.5" />
          <span>Auto Fastest</span>
        </button>

        {countryBuckets.map(([code, meta]) => {
          const active =
            isConnected && activeServer?.countryCode.toUpperCase() === code.toUpperCase();
          return (
            <button
              key={code}
              type="button"
              disabled={isBusy}
              onClick={() => onQuickCountryConnect(code)}
              className={`inline-flex items-center gap-1.5 px-3 py-2 rounded-lg border text-xs font-mono whitespace-nowrap shrink-0 transition-colors tabular-nums ${
                active
                  ? 'bg-[#00FF88]/20 border-[#00FF88] text-[#00FF88]'
                  : 'bg-[#0B1C15] border-[#1A4633] text-[#E6FFF3] hover:border-[#00F0FF]/60 hover:bg-[#10281E]'
              }`}
            >
              <span>{countryCodeToFlag(code)}</span>
              <span>{code}</span>
              {meta.minPing !== null && (
                <span className="text-[#83B89E]">· {meta.minPing} ms</span>
              )}
            </button>
          );
        })}
      </div>

      {/* Main Split Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-5 items-stretch">
        {/* Hero Tunnel Control HUD */}
        <section className="lg:col-span-7 bg-[#0B1C15] border border-[#1A4633] rounded-xl p-6 flex flex-col justify-between gap-5">
          <div className="flex items-center justify-between gap-3">
            <div
              className={`inline-flex items-center gap-2 px-3 py-1.5 rounded-lg border text-xs font-mono font-medium ${statusColorClass}`}
            >
              {isConnected ? (
                <ShieldCheck className="w-4 h-4 shrink-0" />
              ) : (
                <Shield className="w-4 h-4 shrink-0" />
              )}
              <span>{statusLabel}</span>
            </div>

            <div className="px-3 py-1.5 rounded-lg bg-[#10281E] border border-[#1A4633] font-mono text-xs font-semibold tabular-nums text-[#E6FFF3]">
              {isConnected ? formatDuration(sessionSeconds) : '00:00:00'}
            </div>
          </div>

          <div className="flex flex-col items-center justify-center py-2 gap-4">
            <PowerCoreOrb
              status={tunnelStatus}
              onClick={() => (isConnected ? onDisconnectClick() : onConnectClick())}
            />

            {(isConnected || isBusy) && (
              <div className="w-full space-y-2">
                <div className="flex items-center justify-between text-xs font-mono text-[#83B89E]">
                  <span>
                    {activeServer && isOpenSourceTorServer(activeServer)
                      ? 'Open Tor Circuit Verification'
                      : 'WireGuard Peer & DNS Verification'}
                  </span>
                  {lastVerificationChecks?.dnsLatencyMs && (
                    <span className="tabular-nums text-[#00FF88]">
                      DNS {lastVerificationChecks.dnsLatencyMs} ms
                    </span>
                  )}
                </div>
                <WaveformCanvas
                  isActive={isConnected || isBusy}
                  accentColor={isConnected ? '#00FF88' : '#FFB800'}
                  secondaryColor="#00F0FF"
                />
              </div>
            )}
          </div>

          {/* Active Server Selector */}
          <div className="space-y-3">
            <button
              type="button"
              onClick={onOpenCountries}
              className="w-full flex items-center justify-between gap-3 px-4 py-3 rounded-lg bg-[#10281E] border border-[#1A4633] hover:border-[#00F0FF]/60 transition-colors text-left"
            >
              <div className="flex items-center gap-3 min-w-0">
                <span className="text-2xl shrink-0">
                  {activeServer ? countryCodeToFlag(activeServer.countryCode) : '🌐'}
                </span>
                <div className="min-w-0">
                  <div className="text-sm font-semibold text-[#E6FFF3] truncate">
                    {activeServer ? activeServer.name : 'Smart Auto Node'}
                  </div>
                  <div className="text-xs font-mono text-[#83B89E] truncate tabular-nums">
                    {activeServer
                      ? `${activeServer.countryName} · ${
                          activeServer.latencyMs >= 0 ? `${activeServer.latencyMs} ms` : 'Unprobed'
                        } · ${isOpenSourceTorServer(activeServer) ? 'Open Tor' : 'WireGuard'}`
                      : 'Select or sync a node to begin'}
                  </div>
                </div>
              </div>
              <ChevronRight className="w-4 h-4 text-[#00FF88] shrink-0" />
            </button>

            <div className="flex flex-wrap items-center gap-3">
              <button
                type="button"
                disabled={isBusy}
                onClick={() => (isConnected ? onDisconnectClick() : onConnectClick())}
                className={`flex-1 min-w-[160px] h-12 px-5 rounded-lg font-semibold text-sm transition-opacity whitespace-nowrap ${
                  isConnected
                    ? 'bg-[#FF385C] text-[#030806] hover:opacity-90'
                    : 'bg-[#00FF88] text-[#030806] hover:opacity-90'
                } disabled:opacity-50`}
              >
                {isConnected ? 'Disconnect' : 'One-Tap Connect'}
              </button>

              <button
                type="button"
                disabled={isBusy}
                onClick={() => (isConnected ? onRotateNodeClick() : onAutoConnectClick())}
                className="h-12 px-4 rounded-lg border border-[#00F0FF]/60 text-[#00F0FF] text-sm font-medium inline-flex items-center justify-center gap-2 hover:bg-[#00F0FF]/10 transition-colors whitespace-nowrap disabled:opacity-50"
              >
                {isConnected ? (
                  <>
                    <ArrowLeftRight className="w-4 h-4" />
                    <span>Rotate Node</span>
                  </>
                ) : (
                  <>
                    <Sparkles className="w-4 h-4" />
                    <span>Auto Best</span>
                  </>
                )}
              </button>

              {activeServer && !isOpenSourceTorServer(activeServer) && (
                <button
                  type="button"
                  onClick={handleDownloadConf}
                  title="Download WireGuard .conf"
                  className="h-12 px-3.5 rounded-lg border border-[#1A4633] text-[#E6FFF3] hover:border-[#00FF88]/60 hover:text-[#00FF88] inline-flex items-center justify-center gap-1.5 text-xs font-mono transition-colors whitespace-nowrap"
                >
                  <Download className="w-4 h-4" />
                  <span>.conf</span>
                </button>
              )}
            </div>
          </div>
        </section>

        {/* Right Column: Throughput & Real IP/DNS Verification */}
        <div className="lg:col-span-5 flex flex-col gap-5">
          {/* Speedometer Pair */}
          <div className="grid grid-cols-2 gap-4">
            <div className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-4 space-y-1.5">
              <div className="flex items-center gap-1.5 text-xs font-mono text-[#00FF88]">
                <ArrowDown className="w-3.5 h-3.5" />
                <span>Downlink RX</span>
              </div>
              <div className="text-lg font-mono font-bold tabular-nums text-[#E6FFF3]">
                {formatBytes(trafficStats.rxBytesPerSec)}/s
              </div>
              <div className="text-xs font-mono tabular-nums text-[#83B89E]">
                Total {formatBytes(trafficStats.rxBytes)}
              </div>
            </div>

            <div className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-4 space-y-1.5">
              <div className="flex items-center gap-1.5 text-xs font-mono text-[#00F0FF]">
                <ArrowUp className="w-3.5 h-3.5" />
                <span>Uplink TX</span>
              </div>
              <div className="text-lg font-mono font-bold tabular-nums text-[#E6FFF3]">
                {formatBytes(trafficStats.txBytesPerSec)}/s
              </div>
              <div className="text-xs font-mono tabular-nums text-[#83B89E]">
                Total {formatBytes(trafficStats.txBytes)}
              </div>
            </div>
          </div>

          {/* IP & Geo Trace Card */}
          <section className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-5 flex-1 flex flex-col justify-between gap-4">
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <Globe className="w-4 h-4 text-[#00F0FF]" />
                <h2 className="text-base font-semibold text-[#E6FFF3]">IP & Geo Trace</h2>
              </div>
              <button
                type="button"
                disabled={isVerifyingIp}
                onClick={onVerifyIpClick}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-[#1A4633] text-xs font-mono text-[#00FF88] hover:border-[#00FF88]/60 transition-colors disabled:opacity-50"
              >
                <RefreshCw className={`w-3.5 h-3.5 ${isVerifyingIp ? 'animate-spin' : ''}`} />
                <span>Verify IP</span>
              </button>
            </div>

            {ipChanged && (
              <div className="flex items-center gap-2 px-3 py-2 rounded-lg bg-[#073B22] border border-[#00FF88]/60 text-xs font-mono text-[#00FF88] tabular-nums">
                <CheckCircle2 className="w-4 h-4 shrink-0" />
                <span>
                  IP Changed: {baselineIp} → {ipInfo?.ip}
                </span>
              </div>
            )}

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <div>
                <div className="text-xs font-mono text-[#83B89E] mb-1">Public Exit IP</div>
                <div className="text-base font-mono font-bold tabular-nums text-[#E6FFF3] break-all">
                  {ipInfo ? ipInfo.ip : isVerifyingIp ? 'Verifying…' : 'Unavailable'}
                </div>
              </div>

              <div>
                <div className="text-xs font-mono text-[#83B89E] mb-1">Geo Location</div>
                <div className="text-sm font-semibold text-[#E6FFF3]">
                  {ipInfo
                    ? `${countryCodeToFlag(ipInfo.countryCode)} ${ipInfo.countryName}`
                    : isVerifyingIp
                      ? 'Verifying…'
                      : 'Unavailable'}
                </div>
                {ipInfo?.city && (
                  <div className="text-xs text-[#83B89E] mt-0.5">{ipInfo.city}</div>
                )}
              </div>
            </div>

            <div className="pt-3 border-t border-[#1A4633] flex flex-wrap items-center justify-between gap-2 text-xs font-mono text-[#83B89E]">
              <span>
                DNS:{' '}
                {dnsStatus?.dnsOk ? (
                  <span className="text-[#00FF88] tabular-nums">
                    Verified ({dnsStatus.dnsLatencyMs} ms)
                  </span>
                ) : (
                  <span className="text-[#FFB800]">Pending</span>
                )}
              </span>
              {ipInfo?.source && <span>Source: {ipInfo.source}</span>}
            </div>
          </section>

          {/* Runtime Verification Scope Notice */}
          <div className="bg-[#07130E] border border-[#1A4633] rounded-xl p-4 text-xs text-[#83B89E] leading-relaxed">
            Live DNS resolution, endpoint reachability, Curve25519 key generation, Cloudflare
            Worker peer registration, and multi-endpoint IP tracing run directly via the server.
            Device-wide OS kernel packet routing requires exporting your <code className="text-[#E6FFF3]">.conf</code> to a native WireGuard client.
          </div>
        </div>
      </div>
    </div>
  );
}
