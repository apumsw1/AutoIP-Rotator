import { useMemo, useState } from 'react';
import {
  AlertTriangle,
  CloudDownload,
  Download,
  Globe,
  KeyRound,
  QrCode,
  RefreshCw,
  Search,
  Sparkles,
  Star,
  Trash2,
} from 'lucide-react';
import type { ProbeHealthResult, TunnelStatus, VpnServerProfile } from '../types/vpn';
import {
  buildWireGuardConfigString,
  countryCodeToFlag,
  isOpenSourceTorServer,
} from '../types/vpn';

interface CountriesViewProps {
  servers: VpnServerProfile[];
  serversLoading: boolean;
  serversError: string | null;
  selectedServerId: string | null;
  selectedCountryFilter: string;
  tunnelStatus: TunnelStatus;
  isProbingLatencies: boolean;
  probeHealthMap: Record<string, ProbeHealthResult>;
  failedNodeCooldown: Record<string, number>;
  onSelectCountryFilter: (code: string) => void;
  onProbeLatencies: () => void;
  onAutoSelectConnect: () => void;
  onConnectServer: (server: VpnServerProfile) => void;
  onToggleFavorite: (server: VpnServerProfile) => void;
  onRotateKey: (server: VpnServerProfile) => void;
  onDeleteServer: (server: VpnServerProfile) => void;
  onOpenQrScanner: () => void;
  onOpenWorkerSettings: () => void;
}

export function CountriesView({
  servers,
  serversLoading,
  serversError,
  selectedServerId,
  selectedCountryFilter,
  tunnelStatus,
  isProbingLatencies,
  probeHealthMap,
  failedNodeCooldown,
  onSelectCountryFilter,
  onProbeLatencies,
  onAutoSelectConnect,
  onConnectServer,
  onToggleFavorite,
  onRotateKey,
  onDeleteServer,
  onOpenQrScanner,
  onOpenWorkerSettings,
}: CountriesViewProps) {
  const [searchQuery, setSearchQuery] = useState('');

  const countryBuckets = useMemo(() => {
    const map = new Map<string, VpnServerProfile[]>();
    for (const s of servers) {
      if (s.countryCode.toUpperCase() === 'AUTO') continue;
      const list = map.get(s.countryCode) || [];
      list.push(s);
      map.set(s.countryCode, list);
    }
    return [...map.entries()].sort((a, b) => {
      const an = a[1][0]?.countryName || a[0];
      const bn = b[1][0]?.countryName || b[0];
      return an.localeCompare(bn);
    });
  }, [servers]);

  const filteredServers = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return servers.filter((srv) => {
      const matchesCountry =
        selectedCountryFilter === 'ALL' ||
        srv.countryCode.toUpperCase() === selectedCountryFilter.toUpperCase();
      const matchesQuery =
        !q ||
        srv.name.toLowerCase().includes(q) ||
        srv.countryName.toLowerCase().includes(q) ||
        srv.countryCode.toLowerCase().includes(q) ||
        srv.city.toLowerCase().includes(q) ||
        srv.endpoint.toLowerCase().includes(q);
      return matchesCountry && matchesQuery;
    });
  }, [servers, selectedCountryFilter, searchQuery]);

  const handleDownloadConf = (server: VpnServerProfile) => {
    const text = buildWireGuardConfigString(server);
    const blob = new Blob([text], { type: 'text/plain;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `${server.countryCode.toLowerCase()}-${server.id}.conf`;
    a.click();
    URL.revokeObjectURL(url);
  };

  if (serversLoading && servers.length === 0) {
    return (
      <div className="max-w-5xl mx-auto py-16 text-center text-sm font-mono text-[#83B89E]">
        Loading server nodes…
      </div>
    );
  }

  if (serversError && servers.length === 0) {
    return (
      <div className="max-w-5xl mx-auto p-6 rounded-xl bg-[#3E101C]/50 border border-[#FF385C]/60 text-sm font-mono text-[#FF385C]">
        {serversError}
      </div>
    );
  }

  return (
    <div className="max-w-5xl mx-auto space-y-5">
      {/* Search & Probe Bar */}
      <div className="flex flex-col sm:flex-row gap-3">
        <div className="relative flex-1">
          <Search className="w-4 h-4 text-[#00FF88] absolute left-3.5 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search country, city, node, or endpoint…"
            className="w-full pl-10 pr-4 py-2.5 rounded-lg bg-[#0B1C15] border border-[#1A4633] text-sm text-[#E6FFF3] placeholder:text-[#83B89E]/60 focus:outline-none focus:border-[#00FF88]"
          />
        </div>

        <button
          type="button"
          disabled={isProbingLatencies || servers.length === 0}
          onClick={onProbeLatencies}
          className="inline-flex items-center justify-center gap-2 px-4 py-2.5 rounded-lg bg-[#0B1C15] border border-[#00FF88]/50 text-[#00FF88] text-sm font-medium hover:bg-[#10281E] transition-colors whitespace-nowrap disabled:opacity-50"
        >
          <RefreshCw className={`w-4 h-4 ${isProbingLatencies ? 'animate-spin' : ''}`} />
          <span>{isProbingLatencies ? 'Probing Nodes…' : 'Probe Latencies'}</span>
        </button>
      </div>

      {/* Auto Server Selection Card */}
      <button
        type="button"
        disabled={servers.length === 0}
        onClick={onAutoSelectConnect}
        className="w-full text-left bg-[#10281E] border border-[#00FF88]/60 rounded-xl p-4 flex items-center justify-between gap-4 hover:border-[#00FF88] transition-colors disabled:opacity-50"
      >
        <div className="flex items-center gap-3.5">
          <div className="w-11 h-11 rounded-lg bg-[#00FF88]/15 border border-[#00FF88]/50 flex items-center justify-center shrink-0">
            <Sparkles className="w-5 h-5 text-[#00FF88]" />
          </div>
          <div>
            <div className="text-sm font-semibold text-[#00FF88]">Auto Server Selection</div>
            <div className="text-xs text-[#83B89E] mt-0.5">
              Probes {servers.length} node(s), skips recently failed nodes, and connects to the lowest verified ping.
            </div>
          </div>
        </div>
        <span className="text-xs font-mono font-semibold text-[#00FF88] whitespace-nowrap shrink-0">
          Connect Best →
        </span>
      </button>

      {/* Country Filter Tabs */}
      {countryBuckets.length > 0 && (
        <div className="flex items-center gap-2 overflow-x-auto pb-1">
          <button
            type="button"
            onClick={() => onSelectCountryFilter('ALL')}
            className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border text-xs font-mono whitespace-nowrap shrink-0 transition-colors tabular-nums ${
              selectedCountryFilter === 'ALL'
                ? 'bg-[#00FF88]/20 border-[#00FF88] text-[#00FF88]'
                : 'bg-[#0B1C15] border-[#1A4633] text-[#83B89E] hover:text-[#E6FFF3]'
            }`}
          >
            <Globe className="w-3.5 h-3.5" />
            <span>All ({servers.length})</span>
          </button>

          {countryBuckets.map(([code, list]) => {
            const active = selectedCountryFilter.toUpperCase() === code.toUpperCase();
            return (
              <button
                key={code}
                type="button"
                onClick={() => onSelectCountryFilter(code)}
                className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border text-xs font-mono whitespace-nowrap shrink-0 transition-colors tabular-nums ${
                  active
                    ? 'bg-[#00FF88]/20 border-[#00FF88] text-[#00FF88]'
                    : 'bg-[#0B1C15] border-[#1A4633] text-[#83B89E] hover:text-[#E6FFF3]'
                }`}
              >
                <span>{countryCodeToFlag(code)}</span>
                <span>
                  {list[0]?.countryName || code} ({list.length})
                </span>
              </button>
            );
          })}
        </div>
      )}

      {/* Server List or Empty State */}
      {servers.length === 0 ? (
        <div className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-8 text-center space-y-4">
          <Globe className="w-10 h-10 text-[#00FF88] mx-auto" />
          <h3 className="text-base font-semibold text-[#E6FFF3]">No VPN Nodes Configured</h3>
          <p className="text-sm text-[#83B89E] max-w-md mx-auto">
            Scan a WireGuard QR code, paste a .conf file, or sync your Cloudflare Worker node catalog.
          </p>
          <div className="flex flex-wrap items-center justify-center gap-3">
            <button
              type="button"
              onClick={onOpenQrScanner}
              className="inline-flex items-center gap-2 px-4 py-2.5 rounded-lg bg-[#00FF88] text-[#030806] text-sm font-semibold"
            >
              <QrCode className="w-4 h-4" />
              <span>Scan QR / Paste Config</span>
            </button>
            <button
              type="button"
              onClick={onOpenWorkerSettings}
              className="inline-flex items-center gap-2 px-4 py-2.5 rounded-lg border border-[#00F0FF]/60 text-[#00F0FF] text-sm font-medium"
            >
              <CloudDownload className="w-4 h-4" />
              <span>Worker API Settings</span>
            </button>
          </div>
        </div>
      ) : filteredServers.length === 0 ? (
        <div className="py-12 text-center text-sm font-mono text-[#83B89E]">
          No nodes matched “{searchQuery}”.
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {filteredServers.map((server) => {
            const isSelected = selectedServerId === server.id;
            const isActive = isSelected && tunnelStatus === 'CONNECTED';
            const isTor = isOpenSourceTorServer(server);
            const probe = probeHealthMap[server.id];
            const isCooldown = Boolean(
              failedNodeCooldown[server.id] &&
                Date.now() - failedNodeCooldown[server.id] < 2 * 60 * 1000
            );

            const latencyColor =
              server.latencyMs < 0
                ? 'text-[#83B89E]'
                : server.latencyMs < 90
                  ? 'text-[#00FF88]'
                  : server.latencyMs < 200
                    ? 'text-[#FFB800]'
                    : 'text-[#FF385C]';

            return (
              <div
                key={server.id}
                className={`rounded-xl border p-4 flex flex-col justify-between gap-3 transition-colors ${
                  isActive
                    ? 'bg-[#073B22]/55 border-[#00FF88]'
                    : isSelected
                      ? 'bg-[#0B1C15] border-[#00F0FF]/70'
                      : 'bg-[#0B1C15] border-[#1A4633] hover:border-[#00F0FF]/45'
                }`}
              >
                <div className="flex items-start justify-between gap-3">
                  <div className="flex items-start gap-3 min-w-0">
                    <span className="text-2xl leading-none mt-0.5 shrink-0">
                      {countryCodeToFlag(server.countryCode)}
                    </span>
                    <div className="min-w-0">
                      <h3 className="text-sm font-semibold text-[#E6FFF3] truncate">
                        {server.name}
                      </h3>
                      <div className="text-xs text-[#83B89E] mt-0.5 flex flex-wrap items-center gap-1.5">
                        <span>{server.countryName}</span>
                        {server.city && (
                          <>
                            <span aria-hidden="true">·</span>
                            <span>{server.city}</span>
                          </>
                        )}
                        <span aria-hidden="true">·</span>
                        <span className={isTor ? 'text-[#00FF88]' : 'text-[#00F0FF]'}>
                          {isTor ? 'Open Tor' : server.source.toUpperCase()}
                        </span>
                      </div>
                      <div className="text-xs font-mono text-[#83B89E]/90 truncate mt-1">
                        {server.endpoint}
                      </div>
                    </div>
                  </div>

                  <div className="text-right shrink-0">
                    <div className={`text-sm font-mono font-bold tabular-nums ${latencyColor}`}>
                      {server.latencyMs >= 0 ? `${server.latencyMs} ms` : '— ms'}
                    </div>
                    {server.loadPercent > 0 && (
                      <div className="text-[11px] font-mono tabular-nums text-[#83B89E]">
                        Load {server.loadPercent}%
                      </div>
                    )}
                  </div>
                </div>

                {(probe?.healthNote || isCooldown) && (
                  <div className="text-xs font-mono text-[#83B89E] flex items-center gap-1.5">
                    {isCooldown && (
                      <span className="inline-flex items-center gap-1 text-[#FFB800]">
                        <AlertTriangle className="w-3.5 h-3.5" />
                        <span>Recent fault cooldown ·</span>
                      </span>
                    )}
                    {probe?.healthNote && <span className="truncate">{probe.healthNote}</span>}
                  </div>
                )}

                <div className="flex items-center justify-between gap-2 pt-2 border-t border-[#1A4633]/80">
                  <div className="flex items-center gap-1">
                    <button
                      type="button"
                      onClick={() => onToggleFavorite(server)}
                      aria-label={server.favorite ? 'Unpin favorite server' : 'Pin favorite server'}
                      className="p-2 rounded-lg text-[#83B89E] hover:bg-[#10281E] transition-colors"
                    >
                      <Star
                        className={`w-4 h-4 ${
                          server.favorite ? 'fill-[#FFB800] text-[#FFB800]' : ''
                        }`}
                      />
                    </button>

                    {!isTor && (
                      <>
                        <button
                          type="button"
                          onClick={() => onRotateKey(server)}
                          title="Rotate Curve25519 Client Keypair"
                          aria-label="Rotate Curve25519 Client Keypair"
                          className="p-2 rounded-lg text-[#00F0FF] hover:bg-[#10281E] transition-colors"
                        >
                          <KeyRound className="w-4 h-4" />
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDownloadConf(server)}
                          title="Download WireGuard .conf"
                          aria-label="Download WireGuard configuration"
                          className="p-2 rounded-lg text-[#83B89E] hover:text-[#00FF88] hover:bg-[#10281E] transition-colors"
                        >
                          <Download className="w-4 h-4" />
                        </button>
                        <button
                          type="button"
                          onClick={() => onDeleteServer(server)}
                          title="Delete Server"
                          aria-label="Delete Server"
                          className="p-2 rounded-lg text-[#FF385C] hover:bg-[#3E101C]/50 transition-colors"
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      </>
                    )}
                  </div>

                  <button
                    type="button"
                    onClick={() => onConnectServer(server)}
                    className={`px-4 py-2 rounded-lg text-xs font-mono font-semibold whitespace-nowrap transition-opacity ${
                      isActive
                        ? 'bg-[#00FF88] text-[#030806]'
                        : 'bg-[#10281E] border border-[#00FF88]/70 text-[#00FF88] hover:bg-[#00FF88] hover:text-[#030806]'
                    }`}
                  >
                    {isActive ? 'Active' : 'Connect'}
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
