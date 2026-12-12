import React, { useState } from 'react';
import {
  CloudUpload,
  Copy,
  KeyRound,
  ShieldCheck,
  Trash2,
} from 'lucide-react';
import type {
  AppSettings,
  IpVerificationInfo,
  TunnelProtocol,
  TunnelStatus,
  VpnLogEntry,
} from '../types/vpn';

interface LogsViewProps {
  connectedTheme: boolean;
  logs: VpnLogEntry[];
  onClearLogs: () => void;
}

export const LogsView: React.FC<LogsViewProps> = ({ connectedTheme, logs, onClearLogs }) => {
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const accentText = connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]';

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h2 className="font-display text-lg font-bold tracking-wider text-white">
          TUNNEL DIAGNOSTIC LOGS
        </h2>
        <button
          type="button"
          onClick={onClearLogs}
          className={`flex min-h-[40px] items-center gap-1.5 rounded-xl border border-white/20 px-3 py-1.5 text-xs font-medium ${accentText} hover:bg-white/10`}
        >
          <Trash2 className="h-3.5 w-3.5" />
          <span>Clear</span>
        </button>
      </div>

      <div className={`${panelClass} max-h-[520px] overflow-y-auto rounded-2xl p-4`}>
        {logs.length === 0 ? (
          <div className="py-12 text-center text-xs text-white/60">No logs recorded yet.</div>
        ) : (
          <div className="space-y-2">
            {logs.map((entry) => {
              const badgeColor =
                entry.level === 'OK'
                  ? 'text-[#00FF88]'
                  : entry.level === 'WARN'
                  ? 'text-amber-300'
                  : entry.level === 'ERROR'
                  ? 'text-[#FF4D6A]'
                  : accentText;
              const time = new Date(entry.timestampMillis).toLocaleTimeString([], {
                hour12: false,
                hour: '2-digit',
                minute: '2-digit',
                second: '2-digit',
              });
              return (
                <div
                  key={entry.id}
                  className="font-mono-tabular flex flex-wrap items-baseline gap-2 rounded-lg bg-black/35 px-3 py-2 text-xs"
                >
                  <span className="text-white/50">{time}</span>
                  <span className={`font-semibold ${badgeColor}`}>[{entry.level}]</span>
                  <span className="text-white/90">
                    {entry.source}: {entry.message}
                  </span>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
};

interface InfoViewProps {
  connectedTheme: boolean;
  tunnelStatus: TunnelStatus;
  activeProtocol: TunnelProtocol | null;
  activeServerLabel: string | null;
  settings: AppSettings;
  lastVerification: IpVerificationInfo | null;
  isVerifying: boolean;
  onVerifyNow: () => void;
}

export const InfoView: React.FC<InfoViewProps> = ({
  connectedTheme,
  tunnelStatus,
  activeProtocol,
  activeServerLabel,
  settings,
  lastVerification,
  isVerifying,
  onVerifyNow,
}) => {
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const accentBg = connectedTheme ? 'bg-[#00FF88] text-black' : 'bg-[#FF2E4D] text-white';

  return (
    <div className="space-y-4">
      <h2 className="font-display text-lg font-bold tracking-wider text-white">
        TUNNEL DIAGNOSTICS & IP INFO
      </h2>

      <div className={`${panelClass} rounded-2xl p-4 space-y-2.5`}>
        <InfoLine label="Session State" value={tunnelStatus} />
        <InfoLine label="Active Engine" value={activeProtocol || 'Idle'} />
        <InfoLine label="Selected Node" value={activeServerLabel || 'None'} />
        <InfoLine
          label="Kill Switch Policy"
          value={settings.killSwitchEnabled ? 'Strict (setBlocking)' : 'Standard'}
        />
        <InfoLine label="Custom DNS" value={settings.customDns} />
        <InfoLine
          label="Runtime Mode"
          value="Web Control Console (Node probes + Android APK TUN engine)"
        />
      </div>

      <div className={`${panelClass} rounded-2xl p-4 space-y-3`}>
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h3 className="font-display text-sm font-bold tracking-wider text-white">
            LIVE IP & DNS VERIFICATION
          </h3>
          <button
            type="button"
            disabled={isVerifying}
            onClick={onVerifyNow}
            className={`flex min-h-[40px] items-center gap-1.5 rounded-xl px-4 py-1.5 text-xs font-bold whitespace-nowrap transition ${accentBg} disabled:opacity-60`}
          >
            <ShieldCheck className="h-4 w-4" />
            <span>{isVerifying ? 'Checking...' : 'Verify Now'}</span>
          </button>
        </div>

        {!lastVerification ? (
          <p className="text-xs text-white/70">
            Click Verify Now to run a real DNS resolution check and query your live public egress IP via HTTPS.
          </p>
        ) : (
          <div className="space-y-2 pt-1">
            <InfoLine label="Public IP" value={lastVerification.ip} />
            <InfoLine
              label="Country"
              value={`${lastVerification.countryName} (${lastVerification.countryCode})`}
            />
            <InfoLine label="City / ISP" value={`${lastVerification.city} · ${lastVerification.isp}`} />
            <InfoLine
              label="DNS Check"
              value={
                lastVerification.dnsResolved
                  ? `Resolved (${lastVerification.dnsLatencyMs} ms)`
                  : 'Failed'
              }
            />
            <InfoLine label="Source" value={lastVerification.source} />
          </div>
        )}
      </div>
    </div>
  );
};

const InfoLine: React.FC<{ label: string; value: string }> = ({ label, value }) => (
  <div className="flex items-center justify-between gap-4 border-b border-white/10 pb-2 text-xs last:border-b-0 last:pb-0">
    <span className="font-mono-tabular text-white/60">{label}</span>
    <span className="font-mono-tabular text-right font-medium text-white">{value}</span>
  </div>
);

export const AboutView: React.FC<{ connectedTheme: boolean }> = ({ connectedTheme }) => {
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const accentText = connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]';

  return (
    <div className="space-y-4">
      <h2 className="font-display text-lg font-bold tracking-wider text-white">
        ABOUT ULTRA VPN
      </h2>
      <div className={`${panelClass} rounded-2xl p-5 space-y-2.5`}>
        <div className={`font-display text-base font-bold ${accentText}`}>ULTRA VPN v3.0.0</div>
        <p className="text-xs leading-relaxed text-white/85">
          Multi-protocol VPN workspace ported from the native Android architecture. Supports OpenVPN{' '}
          <span className="font-mono-tabular">.ovpn</span> failover profile inspection, WireGuard{' '}
          <span className="font-mono-tabular">.conf</span> parsing & X25519 key generation, Tor
          directory authority reachability checks, AES-GCM encrypted credential storage, and
          Cloudflare Worker server synchronization.
        </p>
        <p className="text-xs leading-relaxed text-white/70">
          Browser sandboxes cannot open raw OS kernel TUN/TAP interfaces directly; live TCP probes,
          DNS verification, public IP checks, and X25519 key generation execute on the Express
          backend, while full device-wide packet tunneling runs in the native Android client.
        </p>
      </div>

      <div className={`${panelClass} rounded-2xl p-5 space-y-2`}>
        <div className="font-display text-sm font-bold text-amber-300">SECURITY NOTICE</div>
        <p className="text-xs leading-relaxed text-white/75">
          Plaintext OpenVPN credentials in <span className="font-mono-tabular">config/openbook id pass.txt</span>{' '}
          are never exposed automatically by the server or UI. Import credentials explicitly into the
          AES-GCM encrypted vault, and rotate provider credentials if they have been committed to Git.
        </p>
      </div>
    </div>
  );
};

interface MoreViewProps {
  connectedTheme: boolean;
  initialWorkerUrl: string;
  onImportWireGuardConf: (rawText: string, name: string, cc: string) => void;
  onGenerateWireGuardKeys: () => Promise<{ publicKey: string; privateKey: string } | null>;
  onCheckWorkerHealth: (url: string) => Promise<void>;
  onSyncWorkerServers: (url: string, bearerToken: string) => Promise<void>;
}

export const MoreView: React.FC<MoreViewProps> = ({
  connectedTheme,
  initialWorkerUrl,
  onImportWireGuardConf,
  onGenerateWireGuardKeys,
  onCheckWorkerHealth,
  onSyncWorkerServers,
}) => {
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const accentBg = connectedTheme ? 'bg-[#00FF88] text-black' : 'bg-[#FF2E4D] text-white';
  const accentText = connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]';

  const [wgName, setWgName] = useState('');
  const [wgCountry, setWgCountry] = useState('US');
  const [wgConf, setWgConf] = useState('');
  const [keys, setKeys] = useState<{ publicKey: string; privateKey: string } | null>(null);
  const [workerUrl, setWorkerUrl] = useState(initialWorkerUrl);
  const [workerToken, setWorkerToken] = useState('');

  return (
    <div className="space-y-4">
      <h2 className="font-display text-lg font-bold tracking-wider text-white">
        WIREGUARD TOOLS & WORKER API
      </h2>

      {/* Import WireGuard Config */}
      <div className={`${panelClass} rounded-2xl p-4 space-y-3`}>
        <div className="font-display text-sm font-bold text-white">ADD WIREGUARD SERVER (.CONF)</div>
        <div className="grid grid-cols-3 gap-2">
          <input
            type="text"
            value={wgName}
            onChange={(e) => setWgName(e.target.value)}
            placeholder="Server label"
            className="col-span-2 rounded-xl border border-white/20 bg-black/40 px-3 py-2 text-xs text-white placeholder:text-white/40 focus:border-white/50 focus:outline-none"
          />
          <input
            type="text"
            value={wgCountry}
            maxLength={2}
            onChange={(e) => setWgCountry(e.target.value.toUpperCase())}
            placeholder="CC"
            className="font-mono-tabular rounded-xl border border-white/20 bg-black/40 px-3 py-2 text-xs text-white placeholder:text-white/40 focus:border-white/50 focus:outline-none"
          />
        </div>
        <textarea
          rows={4}
          value={wgConf}
          onChange={(e) => setWgConf(e.target.value)}
          placeholder="Paste [Interface] and [Peer] WireGuard config..."
          className="font-mono-tabular w-full rounded-xl border border-white/20 bg-black/40 p-3 text-xs text-white placeholder:text-white/40 focus:border-white/50 focus:outline-none"
        />
        <button
          type="button"
          disabled={!wgConf.trim()}
          onClick={() => {
            onImportWireGuardConf(wgConf, wgName || 'WireGuard Node', wgCountry || 'XX');
            setWgConf('');
          }}
          className={`min-h-[42px] w-full rounded-xl px-4 py-2 text-xs font-bold transition ${accentBg} disabled:opacity-45`}
        >
          Import WireGuard Config
        </button>
      </div>

      {/* Curve25519 Keypair Generator */}
      <div className={`${panelClass} rounded-2xl p-4 space-y-3`}>
        <div className="flex items-center justify-between">
          <span className="font-display text-sm font-bold text-white">X25519 KEYPAIR GENERATOR</span>
          <button
            type="button"
            onClick={async () => {
              const generated = await onGenerateWireGuardKeys();
              if (generated) setKeys(generated);
            }}
            className={`flex min-h-[38px] items-center gap-1.5 rounded-xl border border-white/25 px-3 py-1.5 text-xs font-medium ${accentText} hover:bg-white/10`}
          >
            <KeyRound className="h-3.5 w-3.5" />
            <span>Generate</span>
          </button>
        </div>
        {keys && (
          <div className="space-y-2">
            <div className="flex items-center justify-between gap-2 rounded-xl border border-white/15 bg-black/40 px-3 py-2">
              <div className="min-w-0">
                <div className={`font-mono-tabular text-[10px] ${accentText}`}>PUBLIC KEY</div>
                <div className="font-mono-tabular truncate text-xs text-white">{keys.publicKey}</div>
              </div>
              <button
                type="button"
                aria-label="Copy Public Key"
                onClick={() => navigator.clipboard?.writeText(keys.publicKey)}
                className="rounded-lg p-1.5 text-white/70 hover:bg-white/10 hover:text-white"
              >
                <Copy className="h-4 w-4" />
              </button>
            </div>
            <div className="flex items-center justify-between gap-2 rounded-xl border border-white/15 bg-black/40 px-3 py-2">
              <div className="min-w-0">
                <div className={`font-mono-tabular text-[10px] ${accentText}`}>PRIVATE KEY</div>
                <div className="font-mono-tabular truncate text-xs text-white/80">
                  •••••••••••••••• (click copy)
                </div>
              </div>
              <button
                type="button"
                aria-label="Copy Private Key"
                onClick={() => navigator.clipboard?.writeText(keys.privateKey)}
                className="rounded-lg p-1.5 text-white/70 hover:bg-white/10 hover:text-white"
              >
                <Copy className="h-4 w-4" />
              </button>
            </div>
          </div>
        )}
      </div>

      {/* Cloudflare Worker Management API */}
      <div className={`${panelClass} rounded-2xl p-4 space-y-3`}>
        <div className="font-display text-sm font-bold text-white">CLOUDFLARE WORKER API</div>
        <p className="text-xs text-white/70">
          Control plane only: fetches real WireGuard servers provisioned on your Cloudflare Worker +
          Node Agent.
        </p>
        <input
          type="url"
          value={workerUrl}
          onChange={(e) => setWorkerUrl(e.target.value)}
          placeholder="https://your-worker.workers.dev"
          className="w-full rounded-xl border border-white/20 bg-black/40 px-3 py-2 text-xs text-white placeholder:text-white/40 focus:border-white/50 focus:outline-none"
        />
        <input
          type="password"
          value={workerToken}
          onChange={(e) => setWorkerToken(e.target.value)}
          placeholder="Bearer token (optional)"
          className="w-full rounded-xl border border-white/20 bg-black/40 px-3 py-2 text-xs text-white placeholder:text-white/40 focus:border-white/50 focus:outline-none"
        />
        <div className="grid grid-cols-2 gap-2">
          <button
            type="button"
            disabled={!workerUrl.trim()}
            onClick={() => onCheckWorkerHealth(workerUrl)}
            className="min-h-[40px] rounded-xl border border-white/25 px-3 py-2 text-xs font-semibold text-white hover:bg-white/10 disabled:opacity-45"
          >
            Check Health
          </button>
          <button
            type="button"
            disabled={!workerUrl.trim()}
            onClick={() => onSyncWorkerServers(workerUrl, workerToken)}
            className={`flex min-h-[40px] items-center justify-center gap-1.5 rounded-xl px-3 py-2 text-xs font-bold ${accentBg} disabled:opacity-45`}
          >
            <CloudUpload className="h-4 w-4" />
            <span>Sync Nodes</span>
          </button>
        </div>
      </div>
    </div>
  );
};
