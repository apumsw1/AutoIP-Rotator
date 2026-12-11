import { useState } from 'react';
import { CloudDownload, QrCode, X, Zap } from 'lucide-react';

interface QuickSetupModalProps {
  open: boolean;
  initialWorkerUrl: string;
  initialToken: string;
  isSyncing: boolean;
  onClose: () => void;
  onSyncAndAutoConnect: (workerUrl: string, bearerToken: string) => void;
  onOpenQrOrConf: () => void;
}

export function QuickSetupModal({
  open,
  initialWorkerUrl,
  initialToken,
  isSyncing,
  onClose,
  onSyncAndAutoConnect,
  onOpenQrOrConf,
}: QuickSetupModalProps) {
  const [workerUrl, setWorkerUrl] = useState(initialWorkerUrl);
  const [token, setToken] = useState(initialToken);

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 backdrop-blur-xs p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="quick-setup-title"
    >
      <div className="w-full max-w-lg bg-[#07130E] border border-[#00F0FF]/50 rounded-xl p-6 space-y-5 shadow-2xl">
        <div className="flex items-center justify-between gap-4">
          <div className="flex items-center gap-2.5">
            <Zap className="w-5 h-5 text-[#00FF88]" />
            <h2 id="quick-setup-title" className="text-lg font-semibold text-[#E6FFF3]">
              One-Tap Auto Provision
            </h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            className="p-2 rounded-lg text-[#83B89E] hover:text-[#E6FFF3] hover:bg-[#10281E] transition-colors"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        <p className="text-sm text-[#83B89E] leading-relaxed">
          Link your Cloudflare Worker Management API once to auto-discover your multi-country
          WireGuard nodes and connect in one tap, or import a WireGuard QR or configuration file.
        </p>

        <div className="space-y-3">
          <div>
            <label
              htmlFor="quick-worker-url"
              className="block text-xs font-mono text-[#83B89E] mb-1.5"
            >
              Worker HTTPS URL
            </label>
            <input
              id="quick-worker-url"
              type="url"
              value={workerUrl}
              onChange={(e) => setWorkerUrl(e.target.value)}
              placeholder="https://ultra-vpn-api.yourname.workers.dev"
              className="w-full px-3.5 py-2.5 rounded-lg bg-[#0B1C15] border border-[#1A4633] text-sm text-[#E6FFF3] placeholder:text-[#83B89E]/50 focus:outline-none focus:border-[#00FF88]"
            />
          </div>

          <div>
            <label
              htmlFor="quick-worker-token"
              className="block text-xs font-mono text-[#83B89E] mb-1.5"
            >
              Bearer Token (held in memory only)
            </label>
            <input
              id="quick-worker-token"
              type="password"
              value={token}
              onChange={(e) => setToken(e.target.value)}
              placeholder="Optional if worker is public"
              className="w-full px-3.5 py-2.5 rounded-lg bg-[#0B1C15] border border-[#1A4633] text-sm text-[#E6FFF3] placeholder:text-[#83B89E]/50 focus:outline-none focus:border-[#00F0FF]"
            />
          </div>
        </div>

        <div className="space-y-3 pt-1">
          <button
            type="button"
            disabled={!workerUrl.trim() || isSyncing}
            onClick={() => onSyncAndAutoConnect(workerUrl, token)}
            className="w-full flex items-center justify-center gap-2 px-4 py-3 rounded-lg bg-[#00FF88] text-[#030806] text-sm font-semibold hover:opacity-90 disabled:opacity-45 transition-opacity"
          >
            <CloudDownload className="w-4 h-4" />
            <span>{isSyncing ? 'Syncing Nodes…' : 'Sync Nodes & Auto-Connect'}</span>
          </button>

          <div className="border-t border-[#1A4633]" />

          <button
            type="button"
            onClick={() => {
              onClose();
              onOpenQrOrConf();
            }}
            className="w-full flex items-center justify-center gap-2 px-4 py-2.5 rounded-lg border border-[#00F0FF]/60 text-[#00F0FF] text-sm font-medium hover:bg-[#00F0FF]/10 transition-colors"
          >
            <QrCode className="w-4 h-4" />
            <span>Scan QR or Paste Config</span>
          </button>
        </div>
      </div>
    </div>
  );
}
