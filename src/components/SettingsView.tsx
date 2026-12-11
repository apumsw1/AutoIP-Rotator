import { useEffect, useState } from 'react';
import {
  CloudDownload,
  History,
  KeyRound,
  LogIn,
  LogOut,
  ShieldCheck,
} from 'lucide-react';
import type { ConnectionAuditLog, UserPreferences } from '../types/vpn';
import { countryCodeToFlag } from '../types/vpn';

interface SettingsViewProps {
  isSignedIn: boolean;
  isSigningIn: boolean;
  authErrorMessage: string | null;
  userDisplayName: string;
  userEmail: string | null;
  preferences: UserPreferences | null;
  logs: ConnectionAuditLog[];
  logsLoading: boolean;
  logsError: string | null;
  workerBearerToken: string;
  isSyncingWorker: boolean;
  onBearerTokenChange: (token: string) => void;
  onSavePreferences: (workerUrl: string, autoSelect: boolean, preferredCountry: string) => void;
  onSyncWorker: (workerUrl: string, token: string) => void;
  onSignInClick: () => void;
  onSignOutClick: () => void;
}

export function SettingsView({
  isSignedIn,
  isSigningIn,
  authErrorMessage,
  userDisplayName,
  userEmail,
  preferences,
  logs,
  logsLoading,
  logsError,
  workerBearerToken,
  isSyncingWorker,
  onBearerTokenChange,
  onSavePreferences,
  onSyncWorker,
  onSignInClick,
  onSignOutClick,
}: SettingsViewProps) {
  const [workerUrl, setWorkerUrl] = useState(preferences?.workerBaseUrl || '');
  const [autoSelectEnabled, setAutoSelectEnabled] = useState(
    preferences?.autoSelectEnabled ?? true
  );
  const [preferredCountry, setPreferredCountry] = useState(
    preferences?.preferredCountryCode || 'AUTO'
  );

  useEffect(() => {
    if (preferences) {
      setWorkerUrl(preferences.workerBaseUrl);
      setAutoSelectEnabled(preferences.autoSelectEnabled);
      setPreferredCountry(preferences.preferredCountryCode);
    }
  }, [preferences]);

  return (
    <div className="max-w-3xl mx-auto space-y-5">
      {/* Operator Session / Google Cloud Sync Card */}
      <section className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-5 space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <div className="w-11 h-11 rounded-lg bg-[#00FF88]/15 border border-[#00FF88]/50 flex items-center justify-center shrink-0">
              <ShieldCheck className="w-5 h-5 text-[#00FF88]" />
            </div>
            <div>
              <h2 className="text-base font-semibold text-[#E6FFF3]">
                {isSignedIn ? userDisplayName || 'Operator Session' : 'Local Device Mode'}
              </h2>
              <p className="text-xs font-mono text-[#00F0FF] mt-0.5">
                {isSignedIn
                  ? userEmail || 'Google Cloud Sync Active'
                  : 'No sign-in required · Stored in browser localStorage'}
              </p>
            </div>
          </div>

          {isSignedIn && (
            <button
              type="button"
              onClick={onSignOutClick}
              className="inline-flex items-center gap-2 px-4 py-2 rounded-lg border border-[#FF385C]/70 text-[#FF385C] text-xs font-mono font-semibold hover:bg-[#3E101C]/40 transition-colors"
            >
              <LogOut className="w-4 h-4" />
              <span>Sign Out</span>
            </button>
          )}
        </div>

        {!isSignedIn && (
          <div className="space-y-2">
            <button
              type="button"
              disabled={isSigningIn}
              onClick={onSignInClick}
              className="w-full flex items-center justify-center gap-2 py-2.5 px-4 rounded-lg border border-[#00FF88]/70 text-[#00FF88] text-sm font-medium hover:bg-[#00FF88]/10 transition-colors disabled:opacity-50"
            >
              <LogIn className="w-4 h-4" />
              <span>
                {isSigningIn ? 'Connecting Google Sync…' : 'Optional: Enable Google Cloud Sync'}
              </span>
            </button>
            {authErrorMessage && (
              <p className="text-xs font-mono text-[#FF385C]">{authErrorMessage}</p>
            )}
          </div>
        )}
      </section>

      {/* Cloudflare Worker Management API Console */}
      <section className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-5 space-y-4">
        <div className="flex items-center gap-2">
          <CloudDownload className="w-5 h-5 text-[#00F0FF]" />
          <h2 className="text-base font-semibold text-[#E6FFF3]">Cloudflare Worker API</h2>
        </div>

        <p className="text-sm text-[#83B89E]">
          Used strictly for node discovery, peer public-key registration, and Curve25519 key
          rotation. Bearer tokens stay in memory only and are never written to Firestore or localStorage.
        </p>

        <div className="space-y-3">
          <div>
            <label htmlFor="cfg-worker-url" className="block text-xs font-mono text-[#83B89E] mb-1.5">
              Worker HTTPS URL
            </label>
            <input
              id="cfg-worker-url"
              type="url"
              value={workerUrl}
              onChange={(e) => setWorkerUrl(e.target.value)}
              placeholder="https://ultra-vpn-api.yourname.workers.dev"
              className="w-full px-3.5 py-2.5 rounded-lg bg-[#07130E] border border-[#1A4633] text-sm text-[#E6FFF3] focus:outline-none focus:border-[#00FF88]"
            />
          </div>

          <div>
            <label htmlFor="cfg-worker-token" className="block text-xs font-mono text-[#83B89E] mb-1.5">
              Bearer Token (In-Memory)
            </label>
            <input
              id="cfg-worker-token"
              type="password"
              value={workerBearerToken}
              onChange={(e) => onBearerTokenChange(e.target.value)}
              placeholder="Optional if worker PUBLIC_CATALOG=true"
              className="w-full px-3.5 py-2.5 rounded-lg bg-[#07130E] border border-[#1A4633] text-sm text-[#E6FFF3] focus:outline-none focus:border-[#00F0FF]"
            />
          </div>

          <div className="flex items-center justify-between gap-4 py-2">
            <div>
              <div className="text-sm font-medium text-[#00FF88]">Auto Server Selection</div>
              <div className="text-xs text-[#83B89E]">
                Automatically probe and select the healthiest lowest-latency node on connect
              </div>
            </div>
            <button
              type="button"
              role="switch"
              aria-checked={autoSelectEnabled}
              onClick={() => setAutoSelectEnabled((v) => !v)}
              className={`w-12 h-6 rounded-full transition-colors p-0.5 shrink-0 ${
                autoSelectEnabled ? 'bg-[#00FF88]' : 'bg-[#1A4633]'
              }`}
            >
              <span
                className={`block w-5 h-5 rounded-full bg-[#030806] transition-transform ${
                  autoSelectEnabled ? 'translate-x-6' : 'translate-x-0'
                }`}
              />
            </button>
          </div>

          <div>
            <label htmlFor="cfg-pref-country" className="block text-xs font-mono text-[#83B89E] mb-1.5">
              Preferred Country (AUTO, SG, US, DE)
            </label>
            <input
              id="cfg-pref-country"
              type="text"
              maxLength={4}
              value={preferredCountry}
              onChange={(e) => setPreferredCountry(e.target.value.toUpperCase())}
              className="w-full px-3.5 py-2.5 rounded-lg bg-[#07130E] border border-[#1A4633] text-sm font-mono text-[#E6FFF3] focus:outline-none focus:border-[#00FF88]"
            />
          </div>

          <div className="flex flex-wrap gap-3 pt-1">
            <button
              type="button"
              onClick={() => onSavePreferences(workerUrl, autoSelectEnabled, preferredCountry)}
              className="flex-1 min-w-[140px] py-2.5 px-4 rounded-lg border border-[#00F0FF]/70 text-[#00F0FF] text-sm font-medium hover:bg-[#00F0FF]/10 transition-colors"
            >
              Save Preferences
            </button>
            <button
              type="button"
              disabled={isSyncingWorker || !workerUrl.trim()}
              onClick={() => onSyncWorker(workerUrl, workerBearerToken)}
              className="flex-1 min-w-[140px] py-2.5 px-4 rounded-lg bg-[#00FF88] text-[#030806] text-sm font-semibold hover:opacity-90 disabled:opacity-45 transition-opacity"
            >
              {isSyncingWorker ? 'Syncing Nodes…' : 'Sync Worker Nodes'}
            </button>
          </div>
        </div>
      </section>

      {/* Key Hygiene Card */}
      <section className="bg-[#073B22]/40 border border-[#00FF88]/50 rounded-xl p-5 space-y-2">
        <div className="flex items-center gap-2 text-[#00FF88]">
          <KeyRound className="w-4 h-4" />
          <h2 className="text-sm font-semibold">Key Hygiene Active</h2>
        </div>
        <p className="text-xs text-[#E6FFF3]/90 leading-relaxed">
          Client Curve25519 keypairs are generated locally via TweetNaCl X25519 without sending
          private keys to your Cloudflare Worker. Use the key icon on any WireGuard node to rotate
          credentials and export an updated <code className="text-[#00FF88]">.conf</code>.
        </p>
      </section>

      {/* Connection Audit Stream */}
      <section className="bg-[#0B1C15] border border-[#1A4633] rounded-xl p-5 space-y-3">
        <div className="flex items-center gap-2">
          <History className="w-4 h-4 text-[#00FF88]" />
          <h2 className="text-base font-semibold text-[#E6FFF3]">Connection Audit Log</h2>
        </div>

        {logsLoading ? (
          <p className="text-xs font-mono text-[#83B89E]">Loading audit events…</p>
        ) : logsError ? (
          <p className="text-xs font-mono text-[#FF385C]">{logsError}</p>
        ) : logs.length === 0 ? (
          <p className="text-xs font-mono text-[#83B89E]">
            No connection or key rotation events recorded yet.
          </p>
        ) : (
          <div className="divide-y divide-[#1A4633]">
            {logs.slice(0, 10).map((log) => (
              <div
                key={log.id}
                className="py-3 flex items-center justify-between gap-3 text-sm"
              >
                <div className="min-w-0">
                  <div className="font-medium text-[#E6FFF3] truncate">
                    {countryCodeToFlag(log.countryCode)} {log.serverName}
                  </div>
                  <div className="text-xs font-mono text-[#83B89E] truncate tabular-nums">
                    {log.verifiedIp
                      ? `${log.verifiedIp} · ${log.verifiedCountry}`
                      : 'Credential event'}
                    {log.createdAt
                      ? ` · ${new Date(log.createdAt).toLocaleTimeString([], {
                          hour: '2-digit',
                          minute: '2-digit',
                        })}`
                      : ''}
                  </div>
                </div>
                <span className="text-xs font-mono uppercase text-[#00FF88] shrink-0">
                  {log.eventType.replace('_', ' ')}
                </span>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
