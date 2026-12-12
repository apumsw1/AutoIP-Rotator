import React, { useState } from 'react';
import { ArrowLeft, KeyRound, RotateCcw, Upload } from 'lucide-react';
import type {
  AppSettings,
  OpenVpnCredentialStatus,
  ThemeStyle,
  TrafficMetrics,
  TunnelProtocol,
} from '../types/vpn';
import { formatTotalUsage } from '../utils/vpnParsers';

interface SettingsViewProps {
  connectedTheme: boolean;
  settings: AppSettings;
  trafficMetrics: TrafficMetrics;
  credentialStatus: OpenVpnCredentialStatus;
  ovpnCount: number;
  onBack: () => void;
  onUpdateSettings: (patch: Partial<AppSettings>) => void;
  onResetDataUsage: () => void;
  onImportOvpnFiles: (files: FileList) => void;
  onImportCredentialFile: (file: File) => void;
  onOpenCredentialModal: () => void;
}

export const SettingsView: React.FC<SettingsViewProps> = ({
  connectedTheme,
  settings,
  trafficMetrics,
  credentialStatus,
  ovpnCount,
  onBack,
  onUpdateSettings,
  onResetDataUsage,
  onImportOvpnFiles,
  onImportCredentialFile,
  onOpenCredentialModal,
}) => {
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const accentText = connectedTheme ? 'text-[#52FFAE]' : 'text-[#FF5C77]';
  const accentBg = connectedTheme ? 'bg-[#00FF88] text-black' : 'bg-[#FF2E4D] text-white';
  const [dnsDraft, setDnsDraft] = useState(settings.customDns);

  return (
    <div className="space-y-4 pb-6">
      <div className="flex items-center gap-3">
        <button
          type="button"
          onClick={onBack}
          aria-label="Back to Home"
          className={`${panelClass} flex h-11 w-11 items-center justify-center rounded-xl text-white`}
        >
          <ArrowLeft className={`h-5 w-5 ${accentText}`} />
        </button>
        <h2 className="font-display text-lg font-bold tracking-wider text-white">
          ULTRA VPN SETTINGS
        </h2>
      </div>

      {/* 1. APP SETTINGS */}
      <div className={`${panelClass} rounded-2xl p-4 space-y-3`}>
        <h3 className={`font-display text-xs font-bold tracking-widest ${accentText}`}>
          APP SETTINGS
        </h3>
        <div className="grid grid-cols-2 gap-2">
          {(['CYBER_3D', 'HIGH_CONTRAST'] as ThemeStyle[]).map((style) => (
            <button
              key={style}
              type="button"
              onClick={() => onUpdateSettings({ themeStyle: style })}
              className={`min-h-[40px] rounded-xl border px-3 py-2 text-xs font-medium ${
                settings.themeStyle === style
                  ? 'border-white/70 bg-white/15 text-white'
                  : 'border-white/20 bg-black/30 text-white/65'
              }`}
            >
              {style === 'CYBER_3D' ? 'Cyber 3D Neon' : 'High Contrast 3D'}
            </button>
          ))}
        </div>
        <ToggleRow
          label="3D Wave & Ring Animations"
          description="Animated shield orbital rings and radial transitions"
          checked={settings.animationsEnabled}
          accentBg={accentBg}
          onChange={(v) => onUpdateSettings({ animationsEnabled: v })}
        />
        <ToggleRow
          label="Notifications"
          description="Show tunnel status and failover alerts"
          checked={settings.notificationsEnabled}
          accentBg={accentBg}
          onChange={(v) => onUpdateSettings({ notificationsEnabled: v })}
        />
      </div>

      {/* 2. BACKGROUND OPERATION */}
      <div className={`${panelClass} rounded-2xl p-4 space-y-3`}>
        <h3 className={`font-display text-xs font-bold tracking-widest ${accentText}`}>
          BACKGROUND OPERATION
        </h3>
        <ToggleRow
          label="Background Session Persistence"
          description="Preserve connection settings and data counters across reloads"
          checked={settings.backgroundServiceEnabled}
          accentBg={accentBg}
          onChange={(v) => onUpdateSettings({ backgroundServiceEnabled: v })}
        />
        <ToggleRow
          label="Auto-Reconnect"
          description="Retry automatically on transient tunnel probe failures"
          checked={settings.autoReconnectEnabled}
          accentBg={accentBg}
          onChange={(v) => onUpdateSettings({ autoReconnectEnabled: v })}
        />
        <ToggleRow
          label="Network Change Handling"
          description="Re-verify DNS and public IP on connectivity events"
          checked={settings.networkChangeHandlingEnabled}
          accentBg={accentBg}
          onChange={(v) => onUpdateSettings({ networkChangeHandlingEnabled: v })}
        />
      </div>

      {/* 3. CONNECTION SETTINGS */}
      <div className={`${panelClass} rounded-2xl p-4 space-y-3`}>
        <h3 className={`font-display text-xs font-bold tracking-widest ${accentText}`}>
          CONNECTION SETTINGS
        </h3>
        <div className="grid grid-cols-3 gap-2">
          {(['TOR', 'WIREGUARD', 'OPENVPN'] as TunnelProtocol[]).map((p) => (
            <button
              key={p}
              type="button"
              onClick={() => onUpdateSettings({ defaultProtocol: p })}
              className={`min-h-[40px] rounded-xl border px-2 py-2 text-xs font-medium ${
                settings.defaultProtocol === p
                  ? 'border-white/70 bg-white/15 text-white'
                  : 'border-white/20 bg-black/30 text-white/65'
              }`}
            >
              {p}
            </button>
          ))}
        </div>
        <ToggleRow
          label="Auto Server Selection"
          description="Automatically choose health-verified servers"
          checked={settings.autoServerSelection}
          accentBg={accentBg}
          onChange={(v) => onUpdateSettings({ autoServerSelection: v })}
        />
        <ToggleRow
          label="Strict Kill Switch"
          description="Enforce strict blocking routing in Android runtime policy"
          checked={settings.killSwitchEnabled}
          accentBg={accentBg}
          onChange={(v) => onUpdateSettings({ killSwitchEnabled: v })}
        />
        <div className="flex gap-2">
          <input
            type="text"
            value={dnsDraft}
            onChange={(e) => setDnsDraft(e.target.value)}
            placeholder="Custom DNS (1.1.1.1)"
            className="font-mono-tabular flex-1 rounded-xl border border-white/20 bg-black/40 px-3 py-2 text-xs text-white focus:border-white/50 focus:outline-none"
          />
          <button
            type="button"
            onClick={() => onUpdateSettings({ customDns: dnsDraft.trim() || '1.1.1.1' })}
            className={`min-h-[40px] rounded-xl px-4 text-xs font-bold ${accentBg}`}
          >
            Apply DNS
          </button>
        </div>
      </div>

      {/* 4. DATA SETTINGS */}
      <div className={`${panelClass} rounded-2xl p-4 space-y-3`}>
        <h3 className={`font-display text-xs font-bold tracking-widest ${accentText}`}>
          DATA SETTINGS
        </h3>
        <ToggleRow
          label="Live Traffic Monitoring"
          description="Track session Upload / Download telemetry"
          checked={settings.trafficMonitoringEnabled}
          accentBg={accentBg}
          onChange={(v) => onUpdateSettings({ trafficMonitoringEnabled: v })}
        />
        <button
          type="button"
          onClick={onResetDataUsage}
          className="flex min-h-[42px] w-full items-center justify-center gap-2 rounded-xl border border-amber-400/60 bg-black/35 px-4 py-2 text-xs font-semibold text-amber-300 hover:bg-black/55"
        >
          <RotateCcw className="h-4 w-4" />
          <span>Reset Persisted Used ({formatTotalUsage(trafficMetrics.totalUsedBytes)})</span>
        </button>
      </div>

      {/* 5. SECURITY SETTINGS */}
      <div className={`${panelClass} rounded-2xl p-4 space-y-3`}>
        <h3 className={`font-display text-xs font-bold tracking-widest ${accentText}`}>
          SECURITY SETTINGS
        </h3>
        <div className="font-mono-tabular text-xs text-white/80">
          {credentialStatus.hasCredentials
            ? `Encrypted Vault User: ${credentialStatus.maskedUsername} (AES-GCM)`
            : 'No OpenVPN credentials stored in encrypted vault.'}
        </div>
        <div className="grid grid-cols-2 gap-2">
          <button
            type="button"
            onClick={onOpenCredentialModal}
            className="flex min-h-[40px] items-center justify-center gap-1.5 rounded-xl border border-white/25 bg-black/35 px-3 text-xs font-medium text-white hover:bg-white/10"
          >
            <KeyRound className={`h-4 w-4 ${accentText}`} />
            <span>Manage Creds</span>
          </button>
          <label className="flex min-h-[40px] cursor-pointer items-center justify-center gap-1.5 rounded-xl border border-white/25 bg-black/35 px-3 text-xs font-medium text-white hover:bg-white/10">
            <Upload className={`h-4 w-4 ${accentText}`} />
            <span>Import Pass File</span>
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
        </div>
        <label className="flex min-h-[40px] cursor-pointer items-center justify-center gap-1.5 rounded-xl border border-white/25 bg-black/35 px-3 text-xs font-medium text-white hover:bg-white/10">
          <span>Import Private .ovpn Profile ({ovpnCount} loaded)</span>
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
    </div>
  );
};

const ToggleRow: React.FC<{
  label: string;
  description: string;
  checked: boolean;
  accentBg: string;
  onChange: (next: boolean) => void;
}> = ({ label, description, checked, accentBg, onChange }) => (
  <div className="flex items-center justify-between gap-4">
    <div>
      <div className="text-xs font-semibold text-white">{label}</div>
      <div className="text-[11px] text-white/60">{description}</div>
    </div>
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      onClick={() => onChange(!checked)}
      className={`relative h-7 w-12 shrink-0 rounded-full transition-colors ${
        checked ? accentBg : 'bg-white/20'
      }`}
    >
      <span
        className={`block h-5 w-5 rounded-full bg-white shadow transition-transform ${
          checked ? 'translate-x-6' : 'translate-x-1'
        }`}
      />
    </button>
  </div>
);

interface CredentialModalProps {
  connectedTheme: boolean;
  credentialStatus: OpenVpnCredentialStatus;
  onClose: () => void;
  onSave: (username: string, password: string) => Promise<void>;
  onClear: () => Promise<void>;
  onImportFile: (file: File) => Promise<void>;
}

export const CredentialModal: React.FC<CredentialModalProps> = ({
  connectedTheme,
  credentialStatus,
  onClose,
  onSave,
  onClear,
  onImportFile,
}) => {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const panelClass = connectedTheme ? 'ultra-panel-green' : 'ultra-panel-red';
  const accentBg = connectedTheme ? 'bg-[#00FF88] text-black' : 'bg-[#FF2E4D] text-white';

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className={`${panelClass} w-full max-w-md rounded-2xl p-5 space-y-4`}>
        <h3 className="font-display text-base font-bold text-white">
          OpenVPN Encrypted Vault Credentials
        </h3>
        <p className="text-xs text-white/70">
          {credentialStatus.hasCredentials
            ? `Active encrypted user: ${credentialStatus.maskedUsername}. Enter new values to overwrite or import openbook id pass.txt.`
            : 'Credentials are encrypted via WebCrypto AES-GCM before storage and never logged or displayed.'}
        </p>
        <input
          type="text"
          value={username}
          onChange={(e) => setUsername(e.target.value)}
          placeholder="OpenVPN Username"
          className="w-full rounded-xl border border-white/20 bg-black/45 px-3 py-2.5 text-xs text-white focus:border-white/50 focus:outline-none"
        />
        <input
          type="password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          placeholder="OpenVPN Password"
          className="w-full rounded-xl border border-white/20 bg-black/45 px-3 py-2.5 text-xs text-white focus:border-white/50 focus:outline-none"
        />
        <label className="flex min-h-[40px] cursor-pointer items-center justify-center gap-2 rounded-xl border border-white/25 bg-black/35 px-3 text-xs text-white hover:bg-white/10">
          <Upload className="h-4 w-4" />
          <span>Import openbook id pass.txt</span>
          <input
            type="file"
            accept=".txt,text/plain"
            className="hidden"
            onChange={async (e) => {
              const f = e.target.files?.[0];
              if (f) await onImportFile(f);
              e.target.value = '';
              onClose();
            }}
          />
        </label>
        <div className="flex items-center justify-end gap-2 pt-1">
          {credentialStatus.hasCredentials && (
            <button
              type="button"
              onClick={async () => {
                await onClear();
                onClose();
              }}
              className="min-h-[38px] rounded-xl px-3 text-xs font-medium text-amber-300 hover:bg-white/10"
            >
              Clear
            </button>
          )}
          <button
            type="button"
            onClick={onClose}
            className="min-h-[38px] rounded-xl px-3 text-xs font-medium text-white/75 hover:bg-white/10"
          >
            Cancel
          </button>
          <button
            type="button"
            disabled={!username.trim() || !password.trim()}
            onClick={async () => {
              await onSave(username, password);
              onClose();
            }}
            className={`min-h-[38px] rounded-xl px-4 text-xs font-bold ${accentBg} disabled:opacity-45`}
          >
            Save
          </button>
        </div>
      </div>
    </div>
  );
};
