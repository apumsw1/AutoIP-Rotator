import React from 'react';
import {
  AlertTriangle,
  CheckSquare,
  Globe,
  KeyRound,
  Lock,
  Plus,
  RefreshCw,
  Square,
  Trash2,
  Upload,
} from 'lucide-react';
import type {
  OpenVpnCredentialStatus,
  OpenVpnProfileItem,
  PublicServerMode,
  ServerCategory,
  VpnServerProfile,
} from '../types/vpn';
import { countryCodeToFlag } from '../utils/vpnParsers';

const PUBLIC_MODES: Array<{ id: PublicServerMode; label: string; subtitle: string }> = [
  { id: 'TOR', label: 'Tor', subtitle: 'Onion circuit + directory anchors' },
  { id: 'WIREGUARD', label: 'WireGuard', subtitle: 'Kernel-grade UDP peer profiles' },
  { id: 'FASTEST', label: 'Fastest', subtitle: 'Lowest measured latency' },
  { id: 'GLOBAL', label: 'Global', subtitle: 'Multi-region public pool' },
  { id: 'STABLE', label: 'Stable', subtitle: 'Highest uptime & low jitter' },
  { id: 'AUTO_SELECT', label: 'Auto Select', subtitle: 'Health-verified selection' },
];

interface ServerCategoryTabsProps {
  selectedCategory: ServerCategory;
  selectedOvpnCount: number;
  totalOvpnCount: number;
  connectedTheme: boolean;
  onSelectCategory: (cat: ServerCategory) => void;
}

export const ServerCategoryTabs: React.FC<ServerCategoryTabsProps> = ({
  selectedCategory,
  selectedOvpnCount,
  totalOvpnCount,
  connectedTheme,
  onSelectCategory,
}) => {
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const accentText = connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]';
  const activeBg = connectedTheme
    ? 'bg-[#0B5030]/90 border-[#33FF9E]'
    : 'bg-[#5A111D]/90 border-[#FF4D6A]';

  return (
    <div className="grid grid-cols-2 gap-3">
      <button
        type="button"
        onClick={() => onSelectCategory('PUBLIC')}
        className={`${panelClass} ${
          selectedCategory === 'PUBLIC' ? activeBg : 'opacity-85 hover:opacity-100'
        } flex min-h-[54px] items-center gap-3 rounded-2xl px-4 py-3 text-left transition-all`}
      >
        <Globe className={`h-5 w-5 shrink-0 ${selectedCategory === 'PUBLIC' ? accentText : 'text-white/60'}`} />
        <div className="min-w-0">
          <div className="font-display truncate text-xs font-bold tracking-wider text-white sm:text-sm">
            PUBLIC SERVER
          </div>
          <div className={`font-mono-tabular truncate text-[11px] ${accentText}`}>
            Tor · WireGuard
          </div>
        </div>
      </button>

      <button
        type="button"
        onClick={() => onSelectCategory('PRIVATE')}
        className={`${panelClass} ${
          selectedCategory === 'PRIVATE' ? activeBg : 'opacity-85 hover:opacity-100'
        } flex min-h-[54px] items-center gap-3 rounded-2xl px-4 py-3 text-left transition-all`}
      >
        <Lock className={`h-5 w-5 shrink-0 ${selectedCategory === 'PRIVATE' ? accentText : 'text-white/60'}`} />
        <div className="min-w-0">
          <div className="font-display truncate text-xs font-bold tracking-wider text-white sm:text-sm">
            PRIVATE SERVER
          </div>
          <div className={`font-mono-tabular truncate text-[11px] ${accentText}`}>
            {selectedOvpnCount} / {totalOvpnCount} .ovpn
          </div>
        </div>
      </button>
    </div>
  );
};

interface PublicServerPanelProps {
  connectedTheme: boolean;
  selectedMode: PublicServerMode;
  selectedServerId: string | null;
  torNodes: VpnServerProfile[];
  wireGuardServers: VpnServerProfile[];
  isProbing: boolean;
  onSelectMode: (mode: PublicServerMode) => void;
  onSelectServer: (id: string) => void;
  onProbe: () => void;
  onDeleteWireGuard: (id: string) => void;
}

export const PublicServerPanel: React.FC<PublicServerPanelProps> = ({
  connectedTheme,
  selectedMode,
  selectedServerId,
  torNodes,
  wireGuardServers,
  isProbing,
  onSelectMode,
  onSelectServer,
  onProbe,
  onDeleteWireGuard,
}) => {
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const accentText = connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]';
  const activeBorder = connectedTheme ? 'border-[#33FF9E] bg-[#0B5030]/75' : 'border-[#FF4D6A] bg-[#5A111D]/75';
  const inactiveBorder = connectedTheme ? 'border-[#33FF9E]/25 bg-black/30' : 'border-[#FF4D6A]/25 bg-black/30';

  const modeMeta = PUBLIC_MODES.find((m) => m.id === selectedMode) || PUBLIC_MODES[0];
  const visibleNodes =
    selectedMode === 'TOR'
      ? torNodes
      : selectedMode === 'WIREGUARD'
      ? wireGuardServers
      : [...wireGuardServers, ...torNodes];

  return (
    <div className={`${panelClass} rounded-2xl p-4 sm:p-5`}>
      <div className="mb-3 flex items-center justify-between gap-3">
        <div>
          <h2 className="font-display text-sm font-bold tracking-wider text-white">
            PUBLIC SERVER ROUTING
          </h2>
          <p className="font-mono-tabular text-xs text-white/65">{modeMeta.subtitle}</p>
        </div>
        <button
          type="button"
          onClick={onProbe}
          disabled={isProbing}
          className={`flex min-h-[40px] items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-medium whitespace-nowrap transition ${
            connectedTheme
              ? 'border-[#33FF9E]/50 text-[#52FFAE] hover:bg-[#0B5030]'
              : 'border-[#FF4D6A]/50 text-[#FF5C77] hover:bg-[#5A111D]'
          }`}
        >
          <RefreshCw className={`h-3.5 w-3.5 ${isProbing ? 'animate-spin' : ''}`} />
          <span>{isProbing ? 'Probing...' : 'Probe'}</span>
        </button>
      </div>

      {/* 6 Modes Grid */}
      <div className="mb-4 grid grid-cols-3 gap-2 sm:grid-cols-6">
        {PUBLIC_MODES.map((m) => {
          const active = m.id === selectedMode;
          return (
            <button
              key={m.id}
              type="button"
              onClick={() => onSelectMode(m.id)}
              className={`min-h-[40px] rounded-xl border px-2 py-1.5 text-xs font-medium whitespace-nowrap transition ${
                active ? `${activeBorder} text-white` : `${inactiveBorder} text-white/70 hover:text-white`
              }`}
            >
              {m.label}
            </button>
          );
        })}
      </div>

      {selectedMode === 'WIREGUARD' && wireGuardServers.length === 0 ? (
        <div className="rounded-xl border border-amber-400/45 bg-black/35 p-4 text-xs leading-relaxed text-white/80">
          No WireGuard peer configured yet. Import a real <span className="font-mono-tabular text-amber-300">.conf</span>{' '}
          profile in <span className="font-semibold text-white">More</span> or sync a deployed Cloudflare Worker + Node
          Agent. Fake WireGuard endpoints are intentionally excluded.
        </div>
      ) : (
        <div className="space-y-2">
          {visibleNodes.map((node) => {
            const isSelected = node.id === selectedServerId;
            const isTor = node.id.startsWith('tor_open_');
            return (
              <div
                key={node.id}
                onClick={() => onSelectServer(node.id)}
                role="button"
                tabIndex={0}
                onKeyDown={(e) => {
                  if (e.key === 'Enter' || e.key === ' ') onSelectServer(node.id);
                }}
                className={`flex min-h-[54px] cursor-pointer items-center justify-between gap-3 rounded-xl border px-3.5 py-2.5 transition ${
                  isSelected ? activeBorder : `${inactiveBorder} hover:border-white/40`
                }`}
              >
                <div className="flex min-w-0 items-center gap-3">
                  <span className="text-xl" aria-hidden="true">
                    {countryCodeToFlag(node.countryCode)}
                  </span>
                  <div className="min-w-0">
                    <div className="truncate text-sm font-semibold text-white">{node.name}</div>
                    <div className="font-mono-tabular truncate text-[11px] text-white/65">
                      {isTor ? `TOR ANCHOR · ${node.endpoint}` : `WG · ${node.endpoint}`}
                    </div>
                  </div>
                </div>
                <div className="flex shrink-0 items-center gap-2">
                  <span
                    className={`font-mono-tabular text-xs font-medium ${
                      node.latencyMs > 0 ? accentText : 'text-white/55'
                    }`}
                  >
                    {node.latencyMs > 0 ? `${node.latencyMs} ms` : 'READY'}
                  </span>
                  {!isTor && (
                    <button
                      type="button"
                      aria-label={`Remove ${node.name}`}
                      onClick={(e) => {
                        e.stopPropagation();
                        onDeleteWireGuard(node.id);
                      }}
                      className="rounded-lg p-1.5 text-white/55 hover:bg-black/40 hover:text-white"
                    >
                      <Trash2 className="h-4 w-4" />
                    </button>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
};

interface PrivateServerPanelProps {
  connectedTheme: boolean;
  profiles: OpenVpnProfileItem[];
  credentialStatus: OpenVpnCredentialStatus;
  isProbing: boolean;
  onToggleProfile: (id: string) => void;
  onSelectAll: () => void;
  onClearSelection: () => void;
  onProbe: () => void;
  onImportOvpnFiles: (files: FileList) => void;
  onDeleteCustomOvpn: (id: string) => void;
  onOpenCredentialModal: () => void;
  onImportCredentialFile: (file: File) => void;
}

export const PrivateServerPanel: React.FC<PrivateServerPanelProps> = ({
  connectedTheme,
  profiles,
  credentialStatus,
  isProbing,
  onToggleProfile,
  onSelectAll,
  onClearSelection,
  onProbe,
  onImportOvpnFiles,
  onDeleteCustomOvpn,
  onOpenCredentialModal,
  onImportCredentialFile,
}) => {
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const accentText = connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]';
  const activeBorder = connectedTheme ? 'border-[#33FF9E] bg-[#0B5030]/70' : 'border-[#FF4D6A] bg-[#5A111D]/70';
  const inactiveBorder = connectedTheme ? 'border-[#33FF9E]/25 bg-black/30' : 'border-[#FF4D6A]/25 bg-black/30';
  const selectedCount = profiles.filter((p) => p.isSelected).length;

  return (
    <div className={`${panelClass} rounded-2xl p-4 sm:p-5`}>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="font-display text-sm font-bold tracking-wider text-white">
            PRIVATE SERVER (.OVPN FAILOVER)
          </h2>
          <p className={`font-mono-tabular text-xs ${accentText}`}>
            Selected: {selectedCount} of {profiles.length} · Sequential Failover Ready
          </p>
        </div>

        <label
          className={`flex min-h-[40px] cursor-pointer items-center gap-1.5 rounded-xl border px-3 py-1.5 text-xs font-medium whitespace-nowrap transition ${
            connectedTheme
              ? 'border-[#33FF9E]/60 text-white hover:bg-[#0B5030]'
              : 'border-[#FF4D6A]/60 text-white hover:bg-[#5A111D]'
          }`}
        >
          <Plus className={`h-4 w-4 ${accentText}`} />
          <span>Import .ovpn</span>
          <input
            type="file"
            accept=".ovpn,text/plain"
            multiple
            className="hidden"
            onChange={(e) => {
              if (e.target.files?.length) onImportOvpnFiles(e.target.files);
              e.target.value = '';
            }}
          />
        </label>
      </div>

      {/* Encrypted Credential Bar (never displays plaintext password) */}
      <div
        className={`mb-3 flex flex-wrap items-center justify-between gap-3 rounded-xl border px-3.5 py-2.5 ${
          credentialStatus.hasCredentials
            ? 'border-white/20 bg-black/35'
            : 'border-amber-400/70 bg-black/40'
        }`}
      >
        <div className="flex items-center gap-2.5">
          <KeyRound
            className={`h-4 w-4 shrink-0 ${
              credentialStatus.hasCredentials ? accentText : 'text-amber-300'
            }`}
          />
          <div>
            <div className="font-mono-tabular text-xs font-medium text-white">
              {credentialStatus.hasCredentials
                ? `Vault Credentials: ${credentialStatus.maskedUsername}`
                : 'OpenVPN Credentials Required'}
            </div>
            <div className="text-[11px] text-white/60">
              {credentialStatus.hasCredentials
                ? 'Encrypted in browser AES-GCM WebCrypto vault'
                : 'Import openbook id pass.txt or enter credentials manually'}
            </div>
          </div>
        </div>
        <div className="flex items-center gap-2">
          <label className="flex min-h-[36px] cursor-pointer items-center gap-1 rounded-lg border border-white/20 px-2.5 py-1 text-xs text-white/90 hover:bg-white/10">
            <Upload className={`h-3.5 w-3.5 ${accentText}`} />
            <span>Import File</span>
            <input
              type="file"
              accept=".txt,text/plain"
              className="hidden"
              onChange={(e) => {
                const file = e.target.files?.[0];
                if (file) onImportCredentialFile(file);
                e.target.value = '';
              }}
            />
          </label>
          <button
            type="button"
            onClick={onOpenCredentialModal}
            className={`min-h-[36px] rounded-lg border border-white/20 px-3 py-1 text-xs font-medium ${accentText} hover:bg-white/10`}
          >
            Edit
          </button>
        </div>
      </div>

      {/* Multi-Select Toolbar */}
      <div className="mb-3 grid grid-cols-3 gap-2">
        <button
          type="button"
          onClick={onSelectAll}
          className={`min-h-[38px] rounded-xl border border-white/15 bg-black/35 text-xs font-medium ${accentText} hover:bg-black/55`}
        >
          Select All
        </button>
        <button
          type="button"
          onClick={onClearSelection}
          className={`min-h-[38px] rounded-xl border border-white/15 bg-black/35 text-xs font-medium ${accentText} hover:bg-black/55`}
        >
          Clear
        </button>
        <button
          type="button"
          onClick={onProbe}
          disabled={isProbing}
          className={`min-h-[38px] rounded-xl border border-white/15 bg-black/35 text-xs font-medium ${accentText} hover:bg-black/55`}
        >
          {isProbing ? 'Checking...' : 'Check All'}
        </button>
      </div>

      {profiles.length === 0 ? (
        <div className="rounded-xl border border-white/15 bg-black/30 p-4 text-xs text-white/70">
          No OpenVPN profiles loaded. Import a `.ovpn` file above.
        </div>
      ) : (
        <div className="max-h-96 space-y-2 overflow-y-auto pr-1">
          {profiles.map((profile) => (
            <div
              key={profile.id}
              onClick={() => {
                if (!profile.parseError) onToggleProfile(profile.id);
              }}
              role="checkbox"
              aria-checked={profile.isSelected}
              tabIndex={0}
              onKeyDown={(e) => {
                if ((e.key === 'Enter' || e.key === ' ') && !profile.parseError) {
                  e.preventDefault();
                  onToggleProfile(profile.id);
                }
              }}
              className={`flex min-h-[56px] cursor-pointer items-center gap-3 rounded-xl border px-3 py-2.5 transition ${
                profile.isSelected ? activeBorder : `${inactiveBorder} hover:border-white/40`
              }`}
            >
              {profile.isSelected ? (
                <CheckSquare className={`h-5 w-5 shrink-0 ${accentText}`} />
              ) : (
                <Square className="h-5 w-5 shrink-0 text-white/45" />
              )}
              <span className="text-xl" aria-hidden="true">
                {countryCodeToFlag(profile.countryCode)}
              </span>
              <div className="min-w-0 flex-1">
                <div className="truncate text-sm font-semibold text-white">{profile.name}</div>
                <div className="font-mono-tabular truncate text-[11px] text-white/65">
                  {profile.fileName} · {profile.proto} {profile.remotePort} · {profile.cipher}
                </div>
                {(profile.parseError || profile.certExpiredWarning) && (
                  <div className="mt-0.5 flex items-center gap-1 text-[11px] text-amber-300">
                    <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
                    <span className="truncate">
                      {profile.parseError || profile.certExpiredWarning}
                    </span>
                  </div>
                )}
              </div>
              <div className="flex shrink-0 items-center gap-2">
                <span
                  className={`font-mono-tabular text-xs font-medium ${
                    profile.isAvailable ? accentText : 'text-white/55'
                  }`}
                >
                  {profile.parseError
                    ? 'INVALID'
                    : profile.isAvailable && profile.latencyMs > 0
                    ? `${profile.latencyMs}ms`
                    : profile.isAvailable
                    ? 'ONLINE'
                    : 'UNCHECKED'}
                </span>
                {!profile.isBundled && (
                  <button
                    type="button"
                    aria-label={`Delete ${profile.fileName}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      onDeleteCustomOvpn(profile.id);
                    }}
                    className="rounded-lg p-1.5 text-white/55 hover:bg-black/40 hover:text-white"
                  >
                    <Trash2 className="h-4 w-4" />
                  </button>
                )}
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};
